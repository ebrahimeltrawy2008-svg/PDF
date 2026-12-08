package com.studynotes.app.ui.viewer

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.studynotes.app.R
import com.studynotes.app.ui.components.FrostedPanel
import kotlin.math.roundToInt

/** Text on the dark glass. */
private val PanelLabel = Color(0xFFAFB5BE)

/** The seven stops of the hue bar, one every 60 degrees, wrapping back to red. */
private val hueStops = listOf(0f, 60f, 120f, 180f, 240f, 300f, 360f).map { Color.hsv(it % 360f, 1f, 1f) }

private fun hsvOf(rgb: Int): FloatArray =
    FloatArray(3).also { AndroidColor.colorToHSV(0xFF000000.toInt() or (rgb and 0xFFFFFF), it) }

/** A round colour dot, outlined while it is the current colour. */
@Composable
private fun SwatchDot(argb: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color(argb or (0xFF shl 24)))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}

/** The palette's own colours as one scrolling row of dots. */
@Composable
private fun PaletteDotRow(colors: List<Int>, selectedRgb: Int, onPick: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        colors.forEach { argb ->
            SwatchDot(argb = argb, selected = (argb and 0xFFFFFF) == selectedRgb) { onPick(argb) }
        }
    }
}

/** Square swatches joined into one grid: no gaps inside, one rounded outline around it all. */
@Composable
private fun SwatchSquareGrid(rows: List<List<Int>>, columns: Int, selectedRgb: Int, onPick: (Int) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
    ) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until columns) {
                    val argb = row.getOrNull(i)
                    val selected = argb != null && (argb and 0xFFFFFF) == selectedRgb
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .background(if (argb != null) Color(argb or (0xFF shl 24)) else Color.Transparent)
                            .then(if (argb != null) Modifier.clickable { onPick(argb) } else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected && argb != null) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (ColorUtils.calculateLuminance(argb or (0xFF shl 24)) > 0.5) Color.Black
                                        else Color.White
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Saturation across, brightness down, with a ring on the current colour. */
@Composable
private fun SpectrumArea(hue: Float, saturation: Float, value: Float, onDrag: (Float, Float) -> Unit) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onDrag(down.position.x / size.width, down.position.y / size.height)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.pressed } ?: break
                        onDrag(change.position.x / size.width, change.position.y / size.height)
                        change.consume()
                    }
                }
            }
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val center = Offset(
            saturation.coerceIn(0f, 1f) * size.width,
            (1f - value.coerceIn(0f, 1f)) * size.height
        )
        drawCircle(Color.Black.copy(alpha = 0.28f), radius = 13.dp.toPx(), center = center, style = Stroke(1.dp.toPx()))
        drawCircle(Color.White, radius = 11.dp.toPx(), center = center, style = Stroke(2.5.dp.toPx()))
    }
}

/** The hue strip: every hue left to right, with a ring on the current one. */
@Composable
private fun HueBar(hue: Float, onHue: (Float) -> Unit) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onHue((down.position.x / size.width).coerceIn(0f, 1f) * 360f)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.pressed } ?: break
                        onHue((change.position.x / size.width).coerceIn(0f, 1f) * 360f)
                        change.consume()
                    }
                }
            }
    ) {
        drawRect(Brush.horizontalGradient(hueStops))
        val center = Offset((hue / 360f).coerceIn(0f, 1f) * size.width, size.height / 2f)
        drawCircle(Color.Black.copy(alpha = 0.3f), radius = 9.dp.toPx(), center = center, style = Stroke(1.dp.toPx()))
        drawCircle(Color.White, radius = 8.dp.toPx(), center = center, style = Stroke(2.5.dp.toPx()))
    }
}

/** One of the two tabs at the top of the panel. */
@Composable
private fun TabChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
                else Color.Transparent
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else PanelLabel
        )
    }
}

/**
 * The colour window: a Swatches tab with the tool's own palette and the full grid, a Spectrum tab
 * with saturation/brightness and a hue strip, the current colour as a sample, and the eyedropper.
 * Every change is applied right away through [onPick]; [onDone] saves the colour as a recent one.
 */
@Composable
internal fun ColorPanel(
    palette: List<Int>,
    backdrop: Bitmap? = null,
    backdropX: Int = 0,
    backdropY: Int = 0,
    current: Int,
    opacity: Boolean,
    highlighter: Boolean,
    onPick: (Int) -> Unit,
    onEyedropper: () -> Unit,
    onDone: () -> Unit
) {
    val startRgb = current and 0xFFFFFF
    var rgb by remember { mutableIntStateOf(startRgb) }
    val startHsv = remember { hsvOf(startRgb) }
    var hue by remember { mutableFloatStateOf(startHsv[0]) }
    var saturation by remember { mutableFloatStateOf(startHsv[1]) }
    var brightness by remember { mutableFloatStateOf(startHsv[2]) }
    val startAlpha = remember {
        val a = ((current ushr 24) and 0xFF) / 255f
        when {
            a <= 0f -> 1f
            highlighter && a >= 0.99f -> 0xB4 / 255f
            else -> a
        }
    }
    var alpha by remember { mutableFloatStateOf(startAlpha) }
    var onSpectrum by remember { mutableStateOf(false) }
    val minAlpha = 0.1f
    val maxAlpha = if (highlighter) 0.98f else 1f

    fun emit() {
        val a = if (opacity) (alpha * 255f).roundToInt().coerceIn(1, 255) else 255
        onPick((a shl 24) or rgb)
    }

    fun takeRgb(argb: Int) {
        rgb = argb and 0xFFFFFF
        val hsv = hsvOf(rgb)
        hue = hsv[0]
        saturation = hsv[1]
        brightness = hsv[2]
        emit()
    }

    fun takeSpectrum(newHue: Float, newSaturation: Float, newBrightness: Float) {
        hue = newHue
        saturation = newSaturation
        brightness = newBrightness
        rgb = AndroidColor.HSVToColor(floatArrayOf(newHue, newSaturation, newBrightness)) and 0xFFFFFF
        emit()
    }

    FrostedPanel(
        modifier = Modifier.width(296.dp),
        backdrop = backdrop,
        backdropX = backdropX,
        backdropY = backdropY,
        tint = Color(0xC4161A20),
        contentPadding = 12.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = Modifier.weight(1f)) {
                TabChip(stringResource(R.string.color_tab_swatches), !onSpectrum, Modifier.weight(1f)) {
                    onSpectrum = false
                }
                TabChip(stringResource(R.string.color_tab_spectrum), onSpectrum, Modifier.weight(1f)) {
                    onSpectrum = true
                }
            }
            IconButton(onClick = onEyedropper, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Colorize,
                    contentDescription = stringResource(R.string.color_eyedropper),
                    tint = PanelLabel,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (onSpectrum) {
            SpectrumArea(hue = hue, saturation = saturation, value = brightness) { x, y ->
                takeSpectrum(hue, x.coerceIn(0f, 1f), (1f - y).coerceIn(0f, 1f))
            }
            Spacer(Modifier.height(12.dp))
            HueBar(hue = hue) { newHue ->
                takeSpectrum(newHue, saturation.coerceAtLeast(0.15f), brightness.coerceAtLeast(0.15f))
            }
        } else {
            if (palette.isNotEmpty()) {
                PaletteDotRow(colors = palette, selectedRgb = rgb) { takeRgb(it) }
                Spacer(Modifier.height(10.dp))
            }
            val rows = if (highlighter) vividPaletteRows() else fullPaletteRows()
            val columns = if (highlighter) vividPaletteRows().first().size else fullPaletteRows().first().size
            SwatchSquareGrid(rows = rows, columns = columns, selectedRgb = rgb) { takeRgb(it) }
        }

        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = 54.dp, height = 34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(rgb or (0xFF shl 24)))
            )
            if (opacity) {
                Spacer(Modifier.width(10.dp))
                Slider(
                    value = alpha.coerceIn(minAlpha, maxAlpha),
                    onValueChange = {
                        alpha = it
                        emit()
                    },
                    valueRange = minAlpha..maxAlpha,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color(0x33FFFFFF)
                    )
                )
                Text(
                    text = (alpha * 100f).roundToInt().toString() + "%",
                    style = MaterialTheme.typography.labelMedium,
                    color = PanelLabel
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            TextButton(onClick = onDone) {
                Text(stringResource(R.string.done), color = Color(0xFFE8EBF0))
            }
        }
    }
}
