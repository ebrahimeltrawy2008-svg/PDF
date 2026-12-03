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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studynotes.app.R
import com.studynotes.app.StudyNotesApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private val BarBackground = Color(0xF2171A21)
private val BarBorder = Color(0x26FFFFFF)
private val BarText = Color(0xFFF1F3F7)
private val BarTextDim = Color(0xFF9AA3B2)
private val BarTrack = Color(0x33FFFFFF)
private val SKIP_STEP_MS = 10_000L
private val SPEEDS = listOf(1f, 1.25f, 1.5f, 1.75f, 2f)

/**
 * Small dark floating bar over the PDF that controls the audio playing in another app (Telegram
 * recording, a file player...). Collapsed: grip to move it, play/pause, title and a thin track that
 * can be dragged to seek. Tap it and it opens into a small pop-up panel with back 10 s, forward 10 s,
 * a bigger seek track and the speed. Nothing shows when no audio is playing, the setting is off or
 * notification access has not been given.
 */
@Composable
fun BoxScope.AudioControllerOverlay(containerSize: IntSize) {
    val context = LocalContext.current
    val app = context.applicationContext as StudyNotesApp
    val settings = app.settings
    val monitor = app.audio
    val scope = rememberCoroutineScope()
    val enabled by settings.audioBarEnabled.collectAsStateWithLifecycle(initialValue = true)
    val audio by monitor.state.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var offset by remember { mutableStateOf<Offset?>(null) }

    DisposableEffect(enabled) {
        if (enabled) monitor.start()
        onDispose { if (enabled) monitor.stop() }
    }
    LaunchedEffect(containerSize) {
        if (offset == null && containerSize.width > 0) {
            val (fx, fy) = settings.audioBarPosition.first()
            offset = Offset(
                fx.coerceIn(0f, 1f) * max(0, containerSize.width - barSize.width),
                fy.coerceIn(0f, 1f) * max(0, containerSize.height - barSize.height)
            )
        }
    }
    val state = audio
    if (!enabled || state == null || offset == null) {
        if (state == null) expanded = false
        return
    }

    val maxX = max(0, containerSize.width - barSize.width).toFloat()
    val maxY = max(0, containerSize.height - barSize.height).toFloat()
    val shown = Offset(offset!!.x.coerceIn(0f, maxX), offset!!.y.coerceIn(0f, maxY))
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
            .absoluteOffset { androidx.compose.ui.unit.IntOffset(shown.x.roundToInt(), shown.y.roundToInt()) }
            .onSizeChanged { barSize = it }
    ) {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                (fadeIn(spring(stiffness = 600f)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = 500f), initialScale = 0.85f)) togetherWith
                    (fadeOut(spring(stiffness = 800f)) + scaleOut(targetScale = 0.9f))
            },
            label = "audioBar"
        ) { isExpanded ->
            if (isExpanded) {
                ExpandedPanel(
                    state = state,
                    moveModifier = moveModifier,
                    onCollapse = { expanded = false },
                    onTogglePlay = monitor::togglePlay,
                    onSkip = monitor::skipBy,
                    onSeek = monitor::seekTo,
                    onSpeed = { monitor.setSpeed(it) }
                )
            } else {
                CollapsedBar(
                    state = state,
                    moveModifier = moveModifier,
                    onExpand = { expanded = true },
                    onTogglePlay = monitor::togglePlay,
                    onSeek = monitor::seekTo
                )
            }
        }
    }
}

@Composable
private fun CollapsedBar(
    state: com.studynotes.app.media.AudioState,
    moveModifier: Modifier,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val title = state.title.ifBlank { stringResource(R.string.audio_bar_default_title) }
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
                    enabled = state.durationMs > 0L,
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
    state: com.studynotes.app.media.AudioState,
    moveModifier: Modifier,
    onCollapse: () -> Unit,
    onTogglePlay: () -> Unit,
    onSkip: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    onSpeed: (Float) -> Unit
) {
    val title = state.title.ifBlank { stringResource(R.string.audio_bar_default_title) }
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
            }
            Spacer8()
            SeekTrack(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                enabled = state.durationMs > 0L,
                thick = true,
                onSeek = onSeek,
                onTap = null,
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(state.positionMs), color = BarTextDim, fontSize = 11.sp)
                Text(if (state.durationMs > 0L) formatTime(state.durationMs) else "--:--", color = BarTextDim, fontSize = 11.sp)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val next = SPEEDS.firstOrNull { it > state.speed + 0.01f } ?: SPEEDS.first()
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x1FFFFFFF))
                        .clickable { onSpeed(next) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("${formatSpeed(state.speed)}x", color = BarText, fontSize = 12.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkipButton(true) { onSkip(-SKIP_STEP_MS) }
                    PlayButton(state.playing, 44.dp, onTogglePlay, Modifier)
                    SkipButton(false) { onSkip(SKIP_STEP_MS) }
                }
                Box(Modifier.width(44.dp))
            }
        }
    }
}

@Composable
private fun Spacer8() = Box(Modifier.height(8.dp))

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
 * Seek track. Drag to scrub (the audio jumps when the finger lifts); a tap seeks there, or runs
 * [onTap] when given (the collapsed bar uses it to open the panel).
 */
@Composable
private fun SeekTrack(
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    thick: Boolean,
    onSeek: (Long) -> Unit,
    onTap: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fraction = dragFraction ?: if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val trackHeight = if (thick) 6.dp else 4.dp
    val touchHeight = if (thick) 30.dp else 22.dp
    val accent = MaterialTheme.colorScheme.primary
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
                    .absoluteOffset { androidx.compose.ui.unit.IntOffset((fraction * widthPx - thumb.toPx() / 2f).roundToInt(), 0) }
                    .size(thumb)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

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
