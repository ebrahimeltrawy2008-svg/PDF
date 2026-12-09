package com.studynotes.app.ui.viewer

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.studynotes.app.R
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.ui.components.FrostedPanel
import kotlin.math.sin
import kotlin.math.roundToInt

/** A small row: the setting's name on the left, its value on the right. */
@Composable
internal fun SettingLabel(name: String, value: String?, color: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            color = color,
            modifier = Modifier.weight(1f)
        )
        if (value != null) {
            Text(text = value, style = MaterialTheme.typography.labelMedium, color = color.copy(alpha = 0.7f))
        }
    }
}

/** A labelled slider, laid out like the settings rows in the reference panel. */
@Composable
internal fun SettingSlider(
    name: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: String,
    textColor: Color,
    accent: Color,
    track: Color,
    onChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        SettingLabel(name, label, textColor)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth().height(28.dp),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = track
            )
        )
    }
}

/** A labelled on/off row with the pill on the right. */
@Composable
internal fun SettingSwitch(
    name: String,
    checked: Boolean,
    accent: Color,
    track: Color,
    onChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            color = accent,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = Color(0xFFD8DCE2),
                uncheckedTrackColor = track
            )
        )
    }
}

/**
 * The pen's own settings, opened by holding the pen tool: width, pressure and how strongly it
 * changes the line, stabilisation, opacity, the neon glow, and a scale for the whole width. Every
 * change applies to the next stroke straight away.
 */
@Composable
internal fun PenSettingsPanel(
    toolState: ToolState,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    onDismiss: () -> Unit
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val label = if (dark) Color(0xFFAFB5BE) else Color(0xFF5A6068)
    val strong = if (dark) Color(0xFFE8EBF0) else Color(0xFF1F2328)
    val track = if (dark) Color(0x33FFFFFF) else Color(0x33000000)
    val accent = MaterialTheme.colorScheme.primary
    val penColor = Color(toolState.penColorArgb)
    val ink = remember { com.studynotes.app.ink.InkRenderer() }

    FrostedPanel(modifier = Modifier.width(272.dp), contentPadding = 14.dp) {
        Text(
            text = stringResource(R.string.pen_settings_title),
            style = MaterialTheme.typography.titleSmall,
            color = strong
        )
        Spacer(Modifier.height(8.dp))

        // A live line in the chosen colour, width and neon, over paper on the left and a dark page
        // on the right, so the ink can be judged in both before drawing.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(12.dp))
        ) {
            Canvas(Modifier.fillMaxWidth().height(58.dp)) {
                val half = size.width / 2f
                drawIntoCanvas { c ->
                    val nc = c.nativeCanvas
                    val paper = android.graphics.Paint().apply { color = 0xFFFFFFFF.toInt() }
                    nc.drawRect(0f, 0f, half, size.height, paper)
                    paper.color = 0xFF14161B.toInt()
                    nc.drawRect(half, 0f, size.width, size.height, paper)
                }
                val mid = size.height / 2f
                val path = android.graphics.Path()
                val steps = 60
                for (i in 0..steps) {
                    val t = i / steps.toFloat()
                    val x = t * size.width
                    val y = mid + sin(t * 6.283f) * size.height * 0.2f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                val widthPx = toolState.penWidth * toolState.penScale.coerceIn(0.4f, 3f) * density * 0.9f
                drawIntoCanvas { c ->
                    ink.drawSampleStroke(
                        c.nativeCanvas, path, widthPx, penColor.toArgb(),
                        toolState.penNeon, toolState.penNeonStrength
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(penColor)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.pen_settings_colour),
                style = MaterialTheme.typography.labelLarge,
                color = label
            )
        }

        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(8.dp))
            SettingSlider(
                name = stringResource(R.string.pen_settings_width),
                value = toolState.penWidth,
                range = 1f..24f,
                label = toolState.penWidth.roundToInt().toString(),
                textColor = label,
                accent = accent,
                track = track
            ) { onToolUpdate { state -> state.copy(penWidth = it) } }

            SettingSwitch(
                name = stringResource(R.string.pen_settings_pressure),
                checked = toolState.penPressure,
                accent = label,
                track = track
            ) { onToolUpdate { state -> state.copy(penPressure = it) } }

            if (toolState.penPressure) {
                SettingSlider(
                    name = stringResource(R.string.pen_settings_sensitivity),
                    value = toolState.penSensitivity,
                    range = 0f..1f,
                    label = (toolState.penSensitivity * 100f).roundToInt().toString() + "%",
                    textColor = label,
                    accent = accent,
                    track = track
                ) { onToolUpdate { state -> state.copy(penSensitivity = it) } }
            }

            SettingSlider(
                name = stringResource(R.string.pen_settings_stabilization),
                value = toolState.penStabilization,
                range = 0f..0.9f,
                label = (toolState.penStabilization * 100f).roundToInt().toString() + "%",
                textColor = label,
                accent = accent,
                track = track
            ) { onToolUpdate { state -> state.copy(penStabilization = it) } }

            val alpha = ((toolState.penColorArgb ushr 24) and 0xFF).let { if (it == 0) 255 else it } / 255f
            SettingSlider(
                name = stringResource(R.string.pen_settings_opacity),
                value = alpha,
                range = 0.15f..1f,
                label = (alpha * 100f).roundToInt().toString() + "%",
                textColor = label,
                accent = accent,
                track = track
            ) { value ->
                val a = (value * 255f).roundToInt().coerceIn(1, 255)
                onToolUpdate { state ->
                    state.copy(penColorArgb = (a shl 24) or (state.penColorArgb and 0xFFFFFF))
                }
            }

            SettingSwitch(
                name = stringResource(R.string.pen_settings_neon),
                checked = toolState.penNeon,
                accent = label,
                track = track
            ) { onToolUpdate { state -> state.copy(penNeon = it) } }

            if (toolState.penNeon) {
                SettingSlider(
                    name = stringResource(R.string.pen_settings_neon_strength),
                    value = toolState.penNeonStrength,
                    range = 0f..1f,
                    label = (toolState.penNeonStrength * 100f).roundToInt().toString() + "%",
                    textColor = label,
                    accent = accent,
                    track = track
                ) { onToolUpdate { state -> state.copy(penNeonStrength = it) } }
            }

            SettingSlider(
                name = stringResource(R.string.pen_settings_scale),
                value = toolState.penScale,
                range = 0.5f..2.5f,
                label = String.format(java.util.Locale.US, "%.1f", toolState.penScale) + "x",
                textColor = label,
                accent = accent,
                track = track
            ) { onToolUpdate { state -> state.copy(penScale = it) } }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.done), color = strong)
            }
        }
    }
}
