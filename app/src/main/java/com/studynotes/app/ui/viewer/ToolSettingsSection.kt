package com.studynotes.app.ui.viewer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.studynotes.app.R
import com.studynotes.app.data.model.EraserMode
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import java.util.Locale
import kotlin.math.roundToInt

/** Whether a tool has settings worth opening a section for at all. */
internal fun hasToolSettings(tool: ToolMode): Boolean = when (tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN, ToolMode.HIGHLIGHTER,
    ToolMode.ERASER, ToolMode.TAPE, ToolMode.TEXT -> true
    else -> false
}

/**
 * The settings of one tool, shown inside another panel (the quick-tool window) instead of on their
 * own. Each tool keeps its own set: the pen's width and pressure are not the highlighter's strength,
 * and the eraser's size is its own too. Changes apply to the next stroke straight away.
 */
@Composable
internal fun ToolSettingsSection(
    tool: ToolMode,
    toolState: ToolState,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val label = if (dark) Color(0xFFAFB5BE) else Color(0xFF5A6068)
    val track = if (dark) Color(0x33FFFFFF) else Color(0x33000000)
    val accent = MaterialTheme.colorScheme.primary
    val alpha = ((toolState.penColorArgb ushr 24) and 0xFF).let { if (it == 0) 255 else it } / 255f

    Column(modifier.fillMaxWidth()) {
        when (tool) {
            ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> {
                SettingSlider(
                    name = stringResource(R.string.pen_settings_width),
                    value = toolState.penWidth,
                    range = 1f..24f,
                    label = toolState.penWidth.roundToInt().toString(),
                    textColor = label, accent = accent, track = track
                ) { onToolUpdate { s -> s.copy(penWidth = it) } }
                SettingSwitch(
                    name = stringResource(R.string.pen_settings_pressure),
                    checked = toolState.penPressure, accent = label, track = track
                ) { onToolUpdate { s -> s.copy(penPressure = it) } }
                if (toolState.penPressure) {
                    SettingSlider(
                        name = stringResource(R.string.pen_settings_sensitivity),
                        value = toolState.penSensitivity,
                        range = 0f..1f,
                        label = (toolState.penSensitivity * 100f).roundToInt().toString() + "%",
                        textColor = label, accent = accent, track = track
                    ) { onToolUpdate { s -> s.copy(penSensitivity = it) } }
                }
                SettingSlider(
                    name = stringResource(R.string.pen_settings_stabilization),
                    value = toolState.penStabilization,
                    range = 0f..0.9f,
                    label = (toolState.penStabilization * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { onToolUpdate { s -> s.copy(penStabilization = it) } }
                SettingSlider(
                    name = stringResource(R.string.pen_settings_opacity),
                    value = alpha,
                    range = 0.15f..1f,
                    label = (alpha * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { value ->
                    val a = (value * 255f).roundToInt().coerceIn(1, 255)
                    onToolUpdate { s -> s.copy(penColorArgb = (a shl 24) or (s.penColorArgb and 0xFFFFFF)) }
                }
                SettingSwitch(
                    name = stringResource(R.string.pen_settings_neon),
                    checked = toolState.penNeon, accent = label, track = track
                ) { onToolUpdate { s -> s.copy(penNeon = it) } }
                if (toolState.penNeon) {
                    SettingSlider(
                        name = stringResource(R.string.pen_settings_neon_strength),
                        value = toolState.penNeonStrength,
                        range = 0f..1f,
                        label = (toolState.penNeonStrength * 100f).roundToInt().toString() + "%",
                        textColor = label, accent = accent, track = track
                    ) { onToolUpdate { s -> s.copy(penNeonStrength = it) } }
                }
                SettingSlider(
                    name = stringResource(R.string.pen_settings_scale),
                    value = toolState.penScale,
                    range = 0.5f..2.5f,
                    label = String.format(Locale.US, "%.1f", toolState.penScale) + "x",
                    textColor = label, accent = accent, track = track
                ) { onToolUpdate { s -> s.copy(penScale = it) } }
            }

            ToolMode.HIGHLIGHTER -> {
                SettingSlider(
                    name = stringResource(R.string.highlighter_settings_width),
                    value = toolState.highlighterWidth,
                    range = 4f..120f,
                    label = toolState.highlighterWidth.roundToInt().toString(),
                    textColor = label, accent = accent, track = track
                ) { onToolUpdate { s -> s.copy(highlighterWidth = it) } }
                SettingSlider(
                    name = stringResource(R.string.highlighter_settings_intensity),
                    value = toolState.highlighterIntensity,
                    range = 0.1f..1f,
                    label = (toolState.highlighterIntensity * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { onToolUpdate { s -> s.copy(highlighterIntensity = it) } }
                SettingSwitch(
                    name = stringResource(R.string.highlighter_settings_straight),
                    checked = toolState.highlighterStraight, accent = label, track = track
                ) { onToolUpdate { s -> s.copy(highlighterStraight = it) } }
                SettingSwitch(
                    name = stringResource(R.string.highlighter_settings_inverse),
                    checked = toolState.highlighterInverse, accent = label, track = track
                ) { onToolUpdate { s -> s.copy(highlighterInverse = it) } }
                SettingSwitch(
                    name = stringResource(R.string.highlighter_settings_zoom_lock),
                    checked = toolState.highlighterZoomLock, accent = label, track = track
                ) { onToolUpdate { s -> s.copy(highlighterZoomLock = it) } }
                SettingSlider(
                    name = stringResource(R.string.highlighter_settings_stabilization),
                    value = toolState.penStabilization,
                    range = 0f..0.9f,
                    label = (toolState.penStabilization * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { onToolUpdate { s -> s.copy(penStabilization = it) } }
            }

            ToolMode.ERASER -> {
                SettingSlider(
                    name = stringResource(R.string.pen_settings_width),
                    value = toolState.eraserWidth,
                    range = 1f..80f,
                    label = toolState.eraserWidth.roundToInt().toString(),
                    textColor = label, accent = accent, track = track
                ) { onToolUpdate { s -> s.copy(eraserWidth = it) } }
                SettingSwitch(
                    name = stringResource(R.string.eraser_area),
                    checked = toolState.eraserMode == EraserMode.AREA, accent = label, track = track
                ) { on -> onToolUpdate { s -> s.copy(eraserMode = if (on) EraserMode.AREA else EraserMode.STROKE) } }
            }

            ToolMode.TAPE -> {
                SettingSwitch(
                    name = stringResource(R.string.tape_striped),
                    checked = toolState.tapeStriped, accent = label, track = track
                ) { onToolUpdate { s -> s.copy(tapeStriped = it) } }
            }

            ToolMode.TEXT -> {
                SettingSlider(
                    name = stringResource(R.string.quick_settings_text_size),
                    value = toolState.textSize,
                    range = 10f..72f,
                    label = toolState.textSize.roundToInt().toString(),
                    textColor = label, accent = accent, track = track
                ) { onToolUpdate { s -> s.copy(textSize = it) } }
            }

            else -> Text(
                text = stringResource(R.string.quick_settings_none),
                style = MaterialTheme.typography.labelMedium,
                color = label
            )
        }
    }
}
