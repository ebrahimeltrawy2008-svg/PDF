package com.studynotes.app.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.studynotes.app.data.DocumentNaming
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** One saved recording: the file in the app's storage and when it arrived. */
data class RecordingInfo(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    /** When the recording was copied into the app. It is deleted [KEEP_DAYS] days later. */
    val importedAt: Long
)

/** What the floating bar shows about the recording that is loaded. */
data class RecordingState(
    val path: String,
    val name: String,
    val playing: Boolean,
    val positionMs: Long,
    /** 0 until the player has read the file. */
    val durationMs: Long,
    val speed: Float
)

/**
 * Plays recordings the user shared with the app. Each one is copied into the app's own storage on
 * the way in, so it keeps playing after Telegram or the recorder drops the original, and it is
 * deleted automatically [KEEP_DAYS] days after it arrived.
 */
class RecordingPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var player: MediaPlayer? = null
    private var prepared = false
    private var currentFile: File? = null
    private var ticker: Job? = null
    private var speed = 1f
    private var focusRequest: AudioFocusRequest? = null
    private var lastSavedAt = 0L

    /** Remembers where each recording stopped, and which one was loaded last. */
    private val prefs = appContext.getSharedPreferences("recording_resume", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<RecordingState?>(null)
    val state: StateFlow<RecordingState?> = _state

    private val _recordings = MutableStateFlow<List<RecordingInfo>>(emptyList())
    val recordings: StateFlow<List<RecordingInfo>> = _recordings

    /**
     * Called once at app start: drops recordings past their 10 days, lists the rest, and brings back the
     * recording that was loaded when the app closed, paused at the point where it stopped. When the user
     * closed the bar on purpose, nothing is loaded until they pick or share a recording.
     */
    fun init() {
        scope.launch {
            withContext(Dispatchers.IO) { refresh() }
            val last = prefs.getString(KEY_LAST, null)
            val target = when {
                last == null -> _recordings.value.firstOrNull()
                last.isEmpty() -> null
                else -> _recordings.value.firstOrNull { File(it.path).name == last }
            }
            if (target != null) load(File(target.path), savedPosition(File(target.path)))
        }
    }

    private fun savedPosition(file: File): Long = prefs.getLong(KEY_POS + file.name, 0L).coerceAtLeast(0L)

    /** Writes the current spot of the loaded recording. Cheap, so the player calls it often. */
    fun saveProgress() {
        val file = currentFile ?: return
        val state = _state.value ?: return
        val position = if (state.playing) safePosition() else state.positionMs
        prefs.edit()
            .putLong(KEY_POS + file.name, position)
            .putString(KEY_LAST, file.name)
            .apply()
    }

    /** The X on the bar: saves the spot, stops the player and hides the bar. The recording stays in the list. */
    fun close() {
        saveProgress()
        releasePlayer()
        currentFile = null
        _state.value = null
        prefs.edit().putString(KEY_LAST, "").apply()
    }

    /**
     * Re-reads the folder. Expired files are deleted here, so they never show in the list even when
     * the app has stayed open past their 10 days. Cheap enough to call whenever the list is shown.
     */
    fun refresh() {
        val cutoff = System.currentTimeMillis() - KEEP_DAYS * 24L * 60L * 60L * 1000L
        val files = recordingsDir().listFiles()
            ?.filter { it.isFile && it.name != TEMP_NAME }
            ?: emptyList()
        files.filter { it.lastModified() < cutoff }.forEach { it.delete() }
        val alive = files
            .filter { it.lastModified() >= cutoff }
            .sortedByDescending { it.lastModified() }
        _recordings.value = alive.map {
            RecordingInfo(
                path = it.absolutePath,
                name = it.nameWithoutExtension,
                sizeBytes = it.length(),
                importedAt = it.lastModified()
            )
        }
    }

    /**
     * Copies a recording handed over by another app into the app's storage and loads it.
     * Returns the name shown in the bar.
     */
    suspend fun import(uri: Uri, hints: DocumentNaming.Hints? = null): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = recordingsDir().apply { mkdirs() }
            val temp = File(dir, TEMP_NAME)
            try {
                val input = appContext.contentResolver.openInputStream(uri)
                    ?: error("This recording cannot be opened")
                input.use { src -> temp.outputStream().use { out -> src.copyTo(out) } }
                if (temp.length() == 0L) error("The recording is empty")
            } catch (e: Exception) {
                temp.delete()
                throw e
            }
            // The copy is on disk now, so its own tags can be read for a name when the share offered
            // none. A recording handed over by another app often arrives named after a number.
            val displayName = queryDisplayName(uri)
            val title = DocumentNaming.resolveName(
                providerName = displayName,
                lastPathSegment = uri.lastPathSegment,
                hints = hints,
                embeddedTitle = taggedTitle(temp),
                fallback = "recording"
            )
            val target = File(dir, uniqueName(fileNameFor(title, displayName, uri)))
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            withContext(Dispatchers.Main) {
                refresh()
                // A new recording never replaces the one on the bar. It only loads when the bar is empty.
                if (currentFile == null) {
                    play(_recordings.value.firstOrNull { it.path == target.absolutePath })
                }
            }
            target.nameWithoutExtension
        }
    }

    fun play(info: RecordingInfo?) {
        if (info == null) return
        val file = File(info.path)
        // A recording that ran out its 10 days while the app stayed open is dropped, not played.
        if (!file.exists() || isExpired(file)) {
            file.delete()
            refresh()
            return
        }
        saveProgress()
        load(file, savedPosition(file))
    }

    /** Deletes one saved recording, and stops the player if it was the one loaded. */
    fun delete(info: RecordingInfo) {
        if (currentFile?.absolutePath == info.path) {
            releasePlayer()
            currentFile = null
            _state.value = null
            prefs.edit().putString(KEY_LAST, "").apply()
        }
        File(info.path).delete()
        prefs.edit().remove(KEY_POS + File(info.path).name).apply()
        refresh()
    }

    /**
     * Renames a saved recording. The extension stays, and the added time stays too (the 10 days
     * still count from when it arrived). Returns false when the name is empty or the file is gone.
     */
    fun rename(info: RecordingInfo, newName: String): Boolean {
        val file = File(info.path)
        if (!file.exists()) {
            refresh()
            return false
        }
        val cleaned = newName.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().take(80)
        if (cleaned.isBlank()) return false
        val extension = file.extension
        val targetName = if (extension.isBlank()) cleaned else "$cleaned.$extension"
        if (targetName == file.name) return true
        val addedAt = file.lastModified()
        val target = File(file.parentFile, uniqueName(targetName))
        if (!file.renameTo(target)) return false
        target.setLastModified(addedAt)
        // The saved spot follows the new name.
        val savedSpot = prefs.getLong(KEY_POS + file.name, 0L)
        val wasLast = prefs.getString(KEY_LAST, null) == file.name
        prefs.edit().apply {
            remove(KEY_POS + file.name)
            putLong(KEY_POS + target.name, savedSpot)
            if (wasLast) putString(KEY_LAST, target.name)
        }.apply()
        if (currentFile?.absolutePath == info.path) {
            currentFile = target
            _state.value = _state.value?.copy(path = target.absolutePath, name = target.nameWithoutExtension)
        }
        refresh()
        return true
    }

    private fun isExpired(file: File): Boolean =
        file.lastModified() < System.currentTimeMillis() - KEEP_DAYS * 24L * 60L * 60L * 1000L

    private fun load(file: File, startMs: Long = 0L) {
        releasePlayer()
        currentFile = file
        speed = 1f
        val mp = MediaPlayer()
        player = mp
        _state.value = RecordingState(
            path = file.absolutePath,
            name = file.nameWithoutExtension,
            playing = false,
            positionMs = startMs,
            durationMs = 0L,
            speed = 1f
        )
        prefs.edit().putString(KEY_LAST, file.name).apply()
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        mp.setOnPreparedListener { p ->
            prepared = true
            val duration = try {
                p.duration.toLong().coerceAtLeast(0L)
            } catch (e: IllegalStateException) {
                0L
            }
            // Resume where it stopped, unless it had already played to the end.
            val resumeAt = if (duration > 0L && startMs >= duration - 500L) 0L else startMs
            if (resumeAt > 0L) runCatching { p.seekTo(resumeAt.toInt()) }
            _state.value = _state.value?.copy(durationMs = duration, positionMs = resumeAt)
        }
        mp.setOnCompletionListener {
            stopTicker()
            val duration = _state.value?.durationMs ?: 0L
            _state.value = _state.value?.copy(playing = false, positionMs = duration)
            // Finished: next time it starts from the beginning.
            currentFile?.let { prefs.edit().putLong(KEY_POS + it.name, 0L).apply() }
        }
        mp.setOnErrorListener { _, _, _ ->
            stopTicker()
            prepared = false
            _state.value = null
            true
        }
        try {
            mp.setDataSource(file.absolutePath)
            mp.prepareAsync()
        } catch (e: Exception) {
            releasePlayer()
            currentFile = null
            _state.value = null
        }
    }

    fun togglePlay() {
        val p = player ?: return
        val current = _state.value ?: return
        if (!prepared) return
        if (current.playing) {
            runCatching { p.pause() }
            stopTicker()
            _state.value = current.copy(playing = false, positionMs = safePosition())
            saveProgress()
            return
        }
        if (!requestFocus()) return
        val atEnd = current.durationMs > 0L && current.positionMs >= current.durationMs - 200L
        if (atEnd) runCatching { p.seekTo(0) }
        val started = runCatching { p.start() }.isSuccess
        if (!started) return
        applySpeed()
        _state.value = current.copy(playing = true, positionMs = if (atEnd) 0L else current.positionMs)
        startTicker()
    }

    fun seekTo(ms: Long) {
        val p = player ?: return
        if (!prepared) return
        val max = _state.value?.durationMs ?: 0L
        val target = if (max > 0L) ms.coerceIn(0L, max) else ms.coerceAtLeast(0L)
        runCatching { p.seekTo(target.toInt()) }
        _state.value = _state.value?.copy(positionMs = target)
        saveProgress()
    }

    fun skipBy(deltaMs: Long) {
        val current = _state.value?.positionMs ?: return
        seekTo(current + deltaMs)
    }

    /** Playback speed. This really works now: the app owns the player, unlike another app's audio. */
    fun setSpeed(value: Float) {
        speed = value.coerceIn(0.5f, 3.0f)
        applySpeed()
        _state.value = _state.value?.copy(speed = speed)
    }

    private fun applySpeed() {
        val p = player ?: return
        if (!prepared) return
        runCatching {
            val wasPlaying = p.isPlaying
            p.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f)
            // Setting playback params starts a paused player on some phones.
            if (!wasPlaying) p.pause()
        }
    }

    private fun safePosition(): Long = try {
        player?.currentPosition?.toLong()?.coerceAtLeast(0L) ?: 0L
    } catch (e: IllegalStateException) {
        0L
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                val current = _state.value ?: break
                if (!current.playing) break
                _state.value = current.copy(positionMs = safePosition())
                val now = System.currentTimeMillis()
                if (now - lastSavedAt > SAVE_EVERY_MS) {
                    lastSavedAt = now
                    saveProgress()
                }
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private fun requestFocus(): Boolean {
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                if (change <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    val p = player ?: return@setOnAudioFocusChangeListener
                    if (_state.value?.playing == true) {
                        runCatching { p.pause() }
                        stopTicker()
                        _state.value = _state.value?.copy(playing = false)
                    }
                }
            }
            .build()
            .also { focusRequest = it }
        return runCatching {
            audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
    }

    private fun releasePlayer() {
        stopTicker()
        prepared = false
        player?.let { p ->
            runCatching { p.stop() }
            runCatching { p.reset() }
            runCatching { p.release() }
        }
        player = null
        focusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        focusRequest = null
    }

    /** noBackupFilesDir: the copies are temporary, so they stay out of Auto Backup. */
    private fun recordingsDir() = File(appContext.noBackupFilesDir, "recordings")

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
    }.getOrNull()

    /**
     * The stored file name: the resolved name plus the extension the shared file carried. The
     * extension comes from the display name first, then from the type the provider reports.
     */
    private fun fileNameFor(base: String, displayName: String?, uri: Uri): String {
        val cleaned = base.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().take(80)
        val name = cleaned.ifBlank { "recording" }
        if (name.contains('.')) return name
        val fromDisplay = displayName?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() && it.length <= 5 }
        val mime = appContext.contentResolver.getType(uri)
        val extension = fromDisplay
            ?: mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?: uri.lastPathSegment?.substringAfterLast('.', "")
        return if (!extension.isNullOrBlank() && extension.length <= 5) "$name.$extension" else name
    }

    /** The title an audio file carries in its own tags, when it has one. */
    private fun taggedTitle(file: File): String? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private fun uniqueName(name: String): String {
        val dir = recordingsDir()
        if (!File(dir, name).exists()) return name
        val base = name.substringBeforeLast('.', name)
        val extension = if (name.contains('.')) ".${name.substringAfterLast('.')}" else ""
        var index = 1
        while (File(dir, "$base ($index)$extension").exists()) index++
        return "$base ($index)$extension"
    }

    companion object {
        const val KEEP_DAYS = 10
        private const val TEMP_NAME = "incoming.tmp"
        private const val TICK_MS = 300L
        private const val SAVE_EVERY_MS = 1500L
        private const val KEY_LAST = "last"
        private const val KEY_POS = "pos:"
    }
}
