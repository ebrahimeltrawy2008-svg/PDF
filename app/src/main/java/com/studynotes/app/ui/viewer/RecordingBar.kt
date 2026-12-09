package com.studynotes.app.ui.viewer

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studynotes.app.ui.components.GlassAlertDialog
import com.studynotes.app.R
import com.studynotes.app.StudyNotesApp
import com.studynotes.app.media.RecordingInfo
import com.studynotes.app.media.RecordingPlayer
import com.studynotes.app.media.RecordingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

private val BarBackground: Color @Composable get() = if (BarIsDark) Color(0xD9171A21) else Color(0xE6FFFFFF)
private val BarBorder: Color @Composable get() = if (BarIsDark) Color(0x3DFFFFFF) else Color(0x66FFFFFF)
/** The bar follows the app's theme: a light bar on the paper theme, a dark one in dark mode. */
private val BarIsDark: Boolean @Composable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

private val BarText: Color @Composable get() = if (BarIsDark) Color(0xFFF1F3F7) else Color(0xFF1F2328)
private val BarTextDim: Color @Composable get() = if (BarIsDark) Color(0xFF9AA3B2) else Color(0xFF5A6068)
private val BarTrack: Color @Composable get() = if (BarIsDark) Color(0x33FFFFFF) else Color(0x22000000)
private val SKIP_STEP_MS = 10_000L
private const val MIN_SPEED = 0.5f
private const val MAX_SPEED = 3.0f

/**
 * Small dark floating bar over the PDF that plays the recording the user shared with the app.
 * Collapsed: grip to move it, play/pause, title and a thin track that can be dragged to seek. Tap it
 * and it opens into a small pop-up panel with back 10 s, forward 10 s, a bigger seek track and the
 * speed. Nothing shows when no recording is loaded or the setting is off.
 */
@Composable
fun BoxScope.RecordingBarOverlay(containerSize: IntSize) {
    val context = LocalContext.current
    val app = context.applicationContext as StudyNotesApp
    val settings = app.settings
    val player = app.recorder
    val scope = rememberCoroutineScope()
    val audio by player.state.collectAsStateWithLifecycle()
    val savedPosition by settings.audioBarPosition.collectAsStateWithLifecycle(initialValue = 0.5f to 0.12f)
    var expanded by remember { mutableStateOf(false) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var offset by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(containerSize, savedPosition) {
        if (offset == null && containerSize.width > 0) {
            offset = Offset(
                savedPosition.first.coerceIn(0f, 1f) * max(0, containerSize.width - barSize.width),
                savedPosition.second.coerceIn(0f, 1f) * max(0, containerSize.height - barSize.height)
            )
        }
    }
    val state = audio ?: run {
        if (expanded) expanded = false
        return
    }

    val current = offset ?: Offset.Zero
    val maxX = max(0, containerSize.width - barSize.width).toFloat()
    val maxY = max(0, containerSize.height - barSize.height).toFloat()
    val shown = Offset(current.x.coerceIn(0f, maxX), current.y.coerceIn(0f, maxY))
    val moveModifier = Modifier.pointerInput(containerSize, barSize) {
        detectDragGestures(
            onDragEnd = {
                val o = offset
                if (o != null) scope.launch {
                    settings.setAudioBarPosition(
                        o.x / max(1, containerSize.width - barSize.width),
                        o.y / max(1, containerSize.height - barSize.height)
                    )
                }
            }
        ) { change, delta ->
            change.consume()
            val cur = offset ?: Offset.Zero
            offset = Offset(
                (cur.x + delta.x).coerceIn(0f, max(0, containerSize.width - barSize.width).toFloat()),
                (cur.y + delta.y).coerceIn(0f, max(0, containerSize.height - barSize.height).toFloat())
            )
        }
    }

    Box(
        modifier = Modifier
            .align(AbsoluteAlignment.TopLeft)
            .absoluteOffset { IntOffset(shown.x.roundToInt(), shown.y.roundToInt()) }
            .onSizeChanged { barSize = it }
    ) {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                (fadeIn(spring(stiffness = 600f)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = 500f), initialScale = 0.85f)) togetherWith
                    (fadeOut(spring(stiffness = 800f)) + scaleOut(targetScale = 0.9f))
            },
            label = "recordingBar"
        ) { isExpanded ->
            if (isExpanded) {
                ExpandedPanel(
                    state = state,
                    moveModifier = moveModifier,
                    onCollapse = { expanded = false },
                    onClose = {
                        expanded = false
                        player.close()
                    },
                    onTogglePlay = player::togglePlay,
                    onSkip = player::skipBy,
                    onSeek = player::seekTo,
                    onSpeed = { player.setSpeed(it) }
                )
            } else {
                CollapsedBar(
                    state = state,
                    moveModifier = moveModifier,
                    onExpand = { expanded = true },
                    onTogglePlay = player::togglePlay,
                    onSeek = player::seekTo
                )
            }
        }
    }
}

@Composable
private fun CollapsedBar(
    state: RecordingState,
    moveModifier: Modifier,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val title = state.name.ifBlank { stringResource(R.string.audio_bar_default_title) }
    Surface(
        modifier = Modifier.width(230.dp).shadow(8.dp, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        color = BarBackground,
        border = BorderStroke(1.dp, BarBorder)
    ) {
        Row(
            modifier = Modifier.padding(start = 2.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(moveModifier.size(28.dp, 40.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.DragIndicator, contentDescription = null, tint = BarTextDim, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = BarText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(onClick = onExpand)
                )
                SeekTrack(
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    thick = false,
                    onSeek = onSeek,
                    onTap = onExpand,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            PlayButton(state.playing, 34.dp, onTogglePlay, Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun ExpandedPanel(
    state: RecordingState,
    moveModifier: Modifier,
    onCollapse: () -> Unit,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onSkip: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    onSpeed: (Float) -> Unit
) {
    val title = state.name.ifBlank { stringResource(R.string.audio_bar_default_title) }
    Surface(
        modifier = Modifier.width(280.dp).shadow(18.dp, RoundedCornerShape(26.dp)),
        shape = RoundedCornerShape(26.dp),
        color = BarBackground,
        border = BorderStroke(1.dp, BarBorder)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(moveModifier.size(28.dp, 32.dp), contentAlignment = Alignment.CenterStart) {
                    Icon(Icons.Rounded.DragIndicator, contentDescription = null, tint = BarTextDim, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = title,
                    color = BarText,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onCollapse),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.audio_bar_minimize), tint = BarTextDim)
                }
                Box(
                    Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.audio_bar_close), tint = BarTextDim)
                }
            }
            Box(Modifier.height(8.dp))
            SeekTrack(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                thick = true,
                onSeek = onSeek,
                onTap = null,
                modifier = Modifier.fillMaxWidth()
            )
            // Times read left to right under a left-to-right track, whatever the app language is.
            ForceLeftToRight {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(state.positionMs), color = BarTextDim, fontSize = 11.sp)
                    Text(if (state.durationMs > 0L) formatTime(state.durationMs) else "--:--", color = BarTextDim, fontSize = 11.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkipButton(true) { onSkip(-SKIP_STEP_MS) }
                Box(Modifier.width(14.dp))
                PlayButton(state.playing, 44.dp, onTogglePlay, Modifier)
                Box(Modifier.width(14.dp))
                SkipButton(false) { onSkip(SKIP_STEP_MS) }
            }
            SpeedSlider(
                speed = state.speed,
                onSpeed = onSpeed,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
            )
        }
    }
}

/** The list behind the toolbar button: every saved recording, with the days left before it is deleted. */
@Composable
fun RecordingsDialog(
    recordings: List<RecordingInfo>,
    currentPath: String?,
    onSelect: (RecordingInfo) -> Unit,
    onDelete: (RecordingInfo) -> Unit,
    onRename: (RecordingInfo, String) -> Unit,
    onDismiss: () -> Unit
) {
    var renaming by remember { mutableStateOf<RecordingInfo?>(null) }
    var deleting by remember { mutableStateOf<RecordingInfo?>(null) }
    deleting?.let { target ->
        GlassAlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.recordings_delete_title)) },
            text = { Text(stringResource(R.string.recordings_delete_message, target.name)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target)
                    deleting = null
                }) { Text(stringResource(R.string.recordings_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    renaming?.let { target ->
        RenameDialog(
            initial = target.name,
            onConfirm = { name ->
                onRename(target, name)
                renaming = null
            },
            onDismiss = { renaming = null }
        )
    }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.recordings_title)) },
        text = {
            if (recordings.isEmpty()) {
                Text(stringResource(R.string.recordings_empty), style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                    items(recordings, key = { it.path }) { item ->
                        RecordingRow(
                            item = item,
                            current = item.path == currentPath,
                            onSelect = { onSelect(item) },
                            onRename = { renaming = item },
                            onDelete = { deleting = item }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.recordings_close)) }
        }
    )
}

@Composable
private fun RecordingRow(
    item: RecordingInfo,
    current: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    // Length of the recording, read from the file off the main thread. Blank until it is known.
    val durationMs by produceState<Long?>(null, item.path) {
        value = withContext(Dispatchers.IO) { readDurationMs(item.path) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = recordingSubtitle(item, current, durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onRename),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.recordings_rename),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Delete,
                contentDescription = stringResource(R.string.recordings_delete),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun recordingSubtitle(item: RecordingInfo, current: Boolean, durationMs: Long?): String {
    val daysLeft = daysLeft(item.importedAt)
    val expiry = if (daysLeft <= 0) {
        stringResource(R.string.recordings_deleted_today)
    } else {
        stringResource(R.string.recordings_days_left, daysLeft)
    }
    val parts = mutableListOf<String>()
    if (durationMs != null && durationMs > 0L) parts += formatTime(durationMs)
    parts += formatSize(item.sizeBytes)
    parts += formatAdded(item.importedAt)
    parts += expiry
    if (current) parts += stringResource(R.string.recordings_current)
    return parts.joinToString(" · ")
}

/** Length of an audio file in milliseconds, or null when it cannot be read. */
private fun readDurationMs(path: String): Long? {
    val retriever = android.media.MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    } catch (e: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

/** Days until the 10-day cleanup removes the file. */
private fun daysLeft(importedAt: Long): Int {
    val elapsedDays = ((System.currentTimeMillis() - importedAt) / (24L * 60L * 60L * 1000L)).toInt()
    return (RecordingPlayer.KEEP_DAYS - elapsedDays).coerceAtLeast(0)
}

/** Day and time the recording was added, without seconds, in the phone's language. */
private fun formatAdded(millis: Long): String {
    val locale = Locale.getDefault()
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMMyhm")
    return SimpleDateFormat(pattern, locale).format(Date(millis))
}

@Composable
private fun RenameDialog(initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.recordings_rename_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank()
            ) { Text(stringResource(R.string.recordings_rename_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.recordings_rename_cancel)) }
        }
    )
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) "%.1f MB".format(mb) else "${(bytes / 1024).coerceAtLeast(1)} KB"
}

@Composable
private fun SkipButton(back: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (back) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
            contentDescription = stringResource(if (back) R.string.audio_bar_back_10 else R.string.audio_bar_forward_10),
            tint = BarText,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun PlayButton(playing: Boolean, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(if (playing) R.string.audio_bar_pause else R.string.audio_bar_play),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(size * 0.6f)
        )
    }
}

/**
 * Seek track. It is always laid out left to right, so the filled part, the thumb and the finger move
 * the same way even when the app runs in Arabic: drag right and the recording moves forward.
 * Drag to scrub (the audio jumps when the finger lifts); a tap seeks there, or runs [onTap] when
 * given (the collapsed bar uses it to open the panel).
 */
@Composable
private fun SeekTrack(
    positionMs: Long,
    durationMs: Long,
    thick: Boolean,
    onSeek: (Long) -> Unit,
    onTap: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val enabled = durationMs > 0L
    val fraction = dragFraction ?: if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val trackHeight = if (thick) 6.dp else 4.dp
    val touchHeight = if (thick) 30.dp else 22.dp
    val accent = MaterialTheme.colorScheme.primary
    ForceLeftToRight {
        Box(
            modifier
                .fillMaxWidth()
                .height(touchHeight)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled, durationMs, onTap) {
                    detectTapGestures { p ->
                        if (onTap != null) onTap()
                        else if (enabled) onSeek((p.x / widthPx).coerceIn(0f, 1f).let { (it * durationMs).toLong() })
                    }
                }
                .pointerInput(enabled, durationMs) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { p -> dragFraction = (p.x / widthPx).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragFraction?.let { onSeek((it * durationMs).toLong()) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null }
                    ) { change, delta ->
                        change.consume()
                        dragFraction = ((dragFraction ?: 0f) + delta / widthPx).coerceIn(0f, 1f)
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(Modifier.fillMaxWidth().height(trackHeight).clip(CircleShape).background(BarTrack))
            Box(Modifier.fillMaxWidth(fraction).height(trackHeight).clip(CircleShape).background(accent))
            if (thick || dragFraction != null) {
                val thumb = if (thick) 14.dp else 10.dp
                Box(
                    Modifier
                        .absoluteOffset { IntOffset((fraction * widthPx - thumb.toPx() / 2f).roundToInt(), 0) }
                        .size(thumb)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
    }
}

/**
 * Speed control in the shape of Telegram's: a straight track from 0.5x to 3.0x that can be tapped
 * or dragged, with 0.1x steps, so any value such as 0.8x can be picked and left there. The value
 * shown at the end of the row follows the thumb while it moves.
 */
@Composable
private fun SpeedSlider(speed: Float, onSpeed: (Float) -> Unit, modifier: Modifier = Modifier) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val value = (dragValue ?: speed).coerceIn(MIN_SPEED, MAX_SPEED)
    val fraction = ((value - MIN_SPEED) / (MAX_SPEED - MIN_SPEED)).coerceIn(0f, 1f)
    val dragging = dragValue != null

    fun speedAt(x: Float): Float =
        snapSpeed(MIN_SPEED + (x / widthPx).coerceIn(0f, 1f) * (MAX_SPEED - MIN_SPEED))

    ForceLeftToRight {
        Column(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.audio_bar_speed), color = BarTextDim, fontSize = 11.sp)
                Box(Modifier.weight(1f))
                Text("${formatSpeed(value)}x", color = BarText, fontSize = 12.sp)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(Unit) { detectTapGestures { p -> onSpeed(speedAt(p.x)) } }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { p -> dragValue = speedAt(p.x) },
                            onDragEnd = {
                                dragValue?.let(onSpeed)
                                dragValue = null
                            },
                            onDragCancel = { dragValue = null }
                        ) { change, delta ->
                            change.consume()
                            val from = dragValue ?: value
                            val step = (delta / widthPx) * (MAX_SPEED - MIN_SPEED)
                            dragValue = snapSpeed((from + step).coerceIn(MIN_SPEED, MAX_SPEED))
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(BarTrack))
                Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                // A small tick at 1x, the natural speed.
                Box(
                    Modifier
                        .absoluteOffset {
                            IntOffset((widthPx * ((1f - MIN_SPEED) / (MAX_SPEED - MIN_SPEED))).roundToInt(), 0)
                        }
                        .size(width = 1.dp, height = 10.dp)
                        .background(BarTextDim)
                )
                val thumb = if (dragging) 16.dp else 12.dp
                Box(
                    Modifier
                        .absoluteOffset { IntOffset((fraction * widthPx - thumb.toPx() / 2f).roundToInt(), 0) }
                        .size(thumb)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
    }
}

/** Lays its content out left to right whatever the app language is, so media controls do not mirror. */
@Composable
private fun ForceLeftToRight(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { content() }
}

/** Rounds a speed to the nearest 0.1x, which is the step the slider works in. */
private fun snapSpeed(value: Float): Float = (value * 10f).roundToInt() / 10f


private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun formatSpeed(speed: Float): String {
    val r = (speed * 100).roundToInt() / 100f
    return if (r == r.toInt().toFloat()) r.toInt().toString() else r.toString().trimEnd('0')
}
