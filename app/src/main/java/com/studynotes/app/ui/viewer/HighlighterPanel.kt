package com.studynotes.app.ui.viewer

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.studynotes.app.R
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.ui.components.FrostedPanel
import kotlin.math.roundToInt

/**
 * The highlighter's own settings, opened by holding the highlighter tool: width, strength, the
 * straight-line lock, the inverse blend for dark pages, a fixed on-screen size, and stabilization.
 * The band at the top is drawn with the settings as they are, so the result is judged before the
 * next stroke. Every change applies to the next stroke straight away.
 */
@Composable
internal fun HighlighterPanel(
    toolState: ToolState,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    onDismiss: () -> Unit
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val label = if (dark) Color(0xFFAFB5BE) else Color(0xFF5A6068)
    val strong = if (dark) Color(0xFFE8EBF0) else Color(0xFF1F2328)
    val track = if (dark) Color(0x33FFFFFF) else Color(0x33000000)
    val accent = MaterialTheme.colorScheme.primary
    val ink = Color(toolState.highlighterColorArgb)

    FrostedPanel(modifier = Modifier.width(272.dp), contentPadding = 14.dp) {
        Text(
            text = stringResource(R.string.highlighter_settings_title),
            style = MaterialTheme.typography.titleSmall,
            color = strong
        )
        Spacer(Modifier.height(8.dp))

        // A page-like sample with the highlight laid over it, blended the way the real stroke is.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(12.dp))
        ) {
            Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                val w = size.width
                val h = size.height
                val band = (toolState.highlighterWidth * 1.6f).coerceIn(4f, h * 0.7f)
                val strength = toolState.highlighterIntensity.coerceIn(0.1f, 1f)
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    nc.drawColor(if (dark) 0xFF14161B.toInt() else 0xFFFFFFFF.toInt())
                    // Two lines of sample text, drawn as bars so the blend can be judged.
                    val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (dark) 0xFFD7DBE2.toInt() else 0xFF2A2E35.toInt()
                    }
                    val barH = h * 0.055f
                    val line1 = h * 0.34f
                    val line2 = h * 0.66f
                    var x = w * 0.08f
                    val seg = w * 0.16f
                    while (x < w * 0.9f) {
                        nc.drawRoundRect(x, line1, (x + seg).coerceAtMost(w * 0.9f), line1 + barH, barH, barH, barPaint)
                        nc.drawRoundRect(x, line2, (x + seg * 0.85f).coerceAtMost(w * 0.9f), line2 + barH, barH, barH, barPaint)
                        x += seg * 1.18f
                    }
                    // The highlight itself: the same colour at the same strength, same blend.
                    val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ink.copy(alpha = strength).toArgb()
                        xfermode = PorterDuffXfermode(
                            if (toolState.highlighterInverse) PorterDuff.Mode.SCREEN else PorterDuff.Mode.MULTIPLY
                        )
                    }
                    val top = line1 - barH * 1.4f
                    nc.drawRoundRect(w * 0.06f, top, w * 0.94f, top + band, band * 0.4f, band * 0.4f, bandPaint)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(ink))
            Spacer(Modifier.width(8.dp))
            Text(
                text = (toolState.highlighterIntensity * 100f).roundToInt().toString() + "%",
                style = MaterialTheme.typography.labelLarge,
                color = label
            )
        }

        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            SettingSlider(
                name = stringResource(R.string.highlighter_settings_width),
                value = toolState.highlighterWidth,
                range = 4f..120f,
                label = toolState.highlighterWidth.roundToInt().toString(),
                textColor = label,
                accent = accent,
                track = track
            ) { onToolUpdate { state -> state.copy(highlighterWidth = it) } }

            SettingSlider(
                name = stringResource(R.string.highlighter_settings_intensity),
                value = toolState.highlighterIntensity,
                range = 0.1f..1f,
                label = (toolState.highlighterIntensity * 100f).roundToInt().toString() + "%",
                textColor = label,
                accent = accent,
                track = track
            ) { onToolUpdate { state -> state.copy(highlighterIntensity = it) } }

            SettingSwitch(
                name = stringResource(R.string.highlighter_settings_straight),
                checked = toolState.highlighterStraight,
                accent = label,
                track = track
            ) { onToolUpdate { state -> state.copy(highlighterStraight = it) } }

            SettingSwitch(
                name = stringResource(R.string.highlighter_settings_inverse),
                checked = toolState.highlighterInverse,
                accent = label,
                track = track
            ) { onToolUpdate { state -> state.copy(highlighterInverse = it) } }

            SettingSwitch(
                name = stringResource(R.string.highlighter_settings_zoom_lock),
                checked = toolState.highlighterZoomLock,
                accent = label,
                track = track
            ) { onToolUpdate { state -> state.copy(highlighterZoomLock = it) } }

            SettingSlider(
                name = stringResource(R.string.highlighter_settings_stabilization),
                value = toolState.penStabilization,
                range = 0f..0.9f,
                label = (toolState.penStabilization * 100f).roundToInt().toString() + "%",
                textColor = label,
                accent = accent,
                track = track
            ) { onToolUpdate { state -> state.copy(penStabilization = it) } }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.done), color = strong)
            }
        }
    }
}
