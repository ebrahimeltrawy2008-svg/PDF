package com.studynotes.app.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the floating bar shows about the audio that is playing (or paused) in another app. */
data class AudioState(
    val packageName: String,
    val title: String,
    val playing: Boolean,
    val positionMs: Long,
    /** 0 when the player does not tell the length. */
    val durationMs: Long,
    val speed: Float,
    val canSeek: Boolean
)

/**
 * Finds the audio that is playing on the phone and controls it. Works for any player that publishes
 * a media session (Telegram, the files app, music apps). Needs the user to give the app
 * "notification access" once.
 */
class AudioSessionMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val component = ComponentName(appContext, MediaListenerService::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var users = 0
    private var controller: MediaController? = null

    private val _state = MutableStateFlow<AudioState?>(null)
    val state: StateFlow<AudioState?> = _state

    fun hasAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(appContext).contains(appContext.packageName)

    /** Call when a screen that shows the bar appears. Polling only runs while at least one is on screen. */
    fun start() {
        users++
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                refresh()
                delay(if (_state.value != null) 400L else 1200L)
            }
        }
    }

    fun stop() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) {
            job?.cancel()
            job = null
            controller = null
            _state.value = null
        }
    }

    private fun refresh() {
        if (!hasAccess()) {
            controller = null
            _state.value = null
            return
        }
        val sessions: List<MediaController> = try {
            val manager = appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            manager.getActiveSessions(component)
        } catch (e: SecurityException) {
            emptyList()
        } catch (e: RuntimeException) {
            emptyList()
        }
        val candidates = sessions.filter { it.packageName != appContext.packageName }
        fun stateOf(c: MediaController) = c.playbackState?.state
        val pick = candidates.firstOrNull { stateOf(it) == PlaybackState.STATE_PLAYING || stateOf(it) == PlaybackState.STATE_BUFFERING }
            ?: candidates.firstOrNull { stateOf(it) == PlaybackState.STATE_PAUSED }
        if (pick == null) {
            controller = null
            _state.value = null
            return
        }
        controller = pick
        val pb = pick.playbackState
        val meta = pick.metadata
        val playing = pb?.state == PlaybackState.STATE_PLAYING || pb?.state == PlaybackState.STATE_BUFFERING
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
        val speed = pb?.playbackSpeed?.takeIf { it > 0f } ?: 1f
        var position = pb?.position ?: 0L
        if (position < 0L) position = 0L
        if (playing && pb != null) {
            position += ((SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime) * speed).toLong()
        }
        if (duration > 0L) position = position.coerceIn(0L, duration)
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: ""
        val canSeek = pb != null && (pb.actions and PlaybackState.ACTION_SEEK_TO) != 0L
        _state.value = AudioState(pick.packageName, title, playing, position, duration, speed, canSeek)
    }

    fun togglePlay() {
        val c = controller ?: return
        if (_state.value?.playing == true) c.transportControls.pause() else c.transportControls.play()
    }

    fun seekTo(ms: Long) {
        val c = controller ?: return
        val max = _state.value?.durationMs ?: 0L
        val target = if (max > 0L) ms.coerceIn(0L, max) else ms.coerceAtLeast(0L)
        c.transportControls.seekTo(target)
        // Show the new position right away instead of waiting for the next poll.
        _state.value = _state.value?.copy(positionMs = target)
    }

    fun skipBy(deltaMs: Long) {
        val current = _state.value?.positionMs ?: return
        seekTo(current + deltaMs)
    }

    /** Best effort: many players (Telegram included) ignore this. The bar shows the speed they report. */
    fun setSpeed(speed: Float) {
        val c = controller ?: return
        if (Build.VERSION.SDK_INT >= 29) c.transportControls.setPlaybackSpeed(speed)
    }
}
