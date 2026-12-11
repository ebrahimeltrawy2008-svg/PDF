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
import com.studynotes.app.R
import com.studynotes.app.data.model.EraserMode
import com.studynotes.app.data.model.QuickSlot
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Whether a tool has settings worth opening a section for at all. A tool whose only setting was its
 * size is left out: the size bar above already sets it, so a second one would be the same control
 * twice.
 */
internal fun hasToolSettings(tool: ToolMode): Boolean = when (tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN, ToolMode.HIGHLIGHTER,
    ToolMode.ERASER, ToolMode.TAPE -> true
    else -> false
}

/**
 * The settings of one quick slot, edited in place. Everything here belongs to the slot, not to the
 * tool: two pen slots can glow differently, and changing one leaves the other alone. A slot that
 * has never been touched shows the tool's current value and takes it over as soon as it is moved.
 */
@Composable
internal fun ToolSettingsSection(
    slot: QuickSlot,
    toolState: ToolState,
    onChange: (QuickSlot) -> Unit,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val label = if (dark) Color(0xFFAFB5BE) else Color(0xFF5A6068)
    val track = if (dark) Color(0x33FFFFFF) else Color(0x33000000)
    val accent = MaterialTheme.colorScheme.primary
    val alpha = ((slot.colorArgb ushr 24) and 0xFF).let { if (it == 0) 255 else it } / 255f
    val stabilization = slot.stabilization ?: if (slot.tool == ToolMode.HIGHLIGHTER) {
        toolState.highlighterStabilization
    } else {
        toolState.penStabilization
    }
    val neon = slot.neon ?: toolState.penNeon
    val neonStrength = slot.neonStrength ?: toolState.penNeonStrength
    val scale = slot.scale ?: toolState.penScale
    val intensity = slot.intensity ?: toolState.highlighterIntensity

    Column(modifier.fillMaxWidth()) {
        when (slot.tool) {
            ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> {
                SettingSlider(
                    name = stringResource(R.string.pen_settings_opacity),
                    value = alpha,
                    range = 0.15f..1f,
                    label = (alpha * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { v ->
                    val a = (v * 255f).roundToInt().coerceIn(1, 255)
                    onChange(slot.copy(colorArgb = (a shl 24) or (slot.colorArgb and 0xFFFFFF)))
                }
                SettingSlider(
                    name = stringResource(R.string.pen_settings_stabilization),
                    value = stabilization,
                    range = 0f..0.9f,
                    label = (stabilization * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { v -> onChange(slot.copy(stabilization = v)) }
                SettingSwitch(
                    name = stringResource(R.string.pen_settings_neon),
                    checked = neon, accent = label, track = track
                ) { v -> onChange(slot.copy(neon = v)) }
                if (neon) {
                    SettingSlider(
                        name = stringResource(R.string.pen_settings_neon_strength),
                        value = neonStrength,
                        range = 0f..1f,
                        label = (neonStrength * 100f).roundToInt().toString() + "%",
                        textColor = label, accent = accent, track = track
                    ) { v -> onChange(slot.copy(neonStrength = v)) }
                }
                SettingSlider(
                    name = stringResource(R.string.pen_settings_scale),
                    value = scale,
                    range = 0.5f..2.5f,
                    label = String.format(Locale.US, "%.1f", scale) + "x",
                    textColor = label, accent = accent, track = track
                ) { v -> onChange(slot.copy(scale = v)) }
            }

            ToolMode.HIGHLIGHTER -> {
                SettingSlider(
                    name = stringResource(R.string.pen_settings_opacity),
                    value = alpha,
                    range = 0.15f..1f,
                    label = (alpha * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { v ->
                    val a = (v * 255f).roundToInt().coerceIn(1, 255)
                    onChange(slot.copy(colorArgb = (a shl 24) or (slot.colorArgb and 0xFFFFFF)))
                }
                SettingSlider(
                    name = stringResource(R.string.highlighter_settings_intensity),
                    value = intensity,
                    range = 0.1f..1f,
                    label = (intensity * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { v -> onChange(slot.copy(intensity = v)) }
                SettingSwitch(
                    name = stringResource(R.string.highlighter_settings_straight),
                    checked = slot.straight ?: toolState.highlighterStraight, accent = label, track = track
                ) { v -> onChange(slot.copy(straight = v)) }
                SettingSwitch(
                    name = stringResource(R.string.highlighter_settings_inverse),
                    checked = slot.inverse ?: toolState.highlighterInverse, accent = label, track = track
                ) { v -> onChange(slot.copy(inverse = v)) }
                SettingSwitch(
                    name = stringResource(R.string.highlighter_settings_zoom_lock),
                    checked = slot.zoomLock ?: toolState.highlighterZoomLock, accent = label, track = track
                ) { v -> onChange(slot.copy(zoomLock = v)) }
                SettingSlider(
                    name = stringResource(R.string.highlighter_settings_stabilization),
                    value = stabilization,
                    range = 0f..0.9f,
                    label = (stabilization * 100f).roundToInt().toString() + "%",
                    textColor = label, accent = accent, track = track
                ) { v -> onChange(slot.copy(stabilization = v)) }
            }

            ToolMode.ERASER -> {
                SettingSwitch(
                    name = stringResource(R.string.eraser_area),
                    checked = toolState.eraserMode == EraserMode.AREA, accent = label, track = track
                ) { on -> onToolUpdate { s -> s.copy(eraserMode = if (on) EraserMode.AREA else EraserMode.STROKE) } }
            }

            ToolMode.TAPE -> {
                SettingSwitch(
                    name = stringResource(R.string.tape_striped),
                    checked = toolState.tapeStriped, accent = label, track = track
                ) { on -> onToolUpdate { s -> s.copy(tapeStriped = on) } }
            }

            else -> Text(
                text = stringResource(R.string.quick_settings_none),
                style = MaterialTheme.typography.labelMedium,
                color = label
            )
        }
    }
}
