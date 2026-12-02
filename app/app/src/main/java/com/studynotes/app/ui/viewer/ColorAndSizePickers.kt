package com.studynotes.app.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.ColorUtils
import com.studynotes.app.R
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Base hues of the full palette grid, one column each. */
private val paletteHues = listOf(
    0xFFF44336.toInt(), 0xFFFF9800.toInt(), 0xFFFFEB3B.toInt(), 0xFF4CAF50.toInt(),
    0xFF009688.toInt(), 0xFF00BCD4.toInt(), 0xFF2196F3.toInt(), 0xFF3F51B5.toInt(),
    0xFF9C27B0.toInt(), 0xFFE91E63.toInt()
)

/** Grays from white to black, shown as the top row of the full palette. */
private val paletteGrays = listOf(
    0xFFFFFFFF.toInt(), 0xFFE0E0E0.toInt(), 0xFFBDBDBD.toInt(), 0xFF9E9E9E.toInt(),
    0xFF757575.toInt(), 0xFF616161.toInt(), 0xFF424242.toInt(), 0xFF303030.toInt(),
    0xFF212121.toInt(), 0xFF000000.toInt()
)

/**
 * Rows of the full palette: the gray row first, then each hue in five steps from dark to light,
 * one row per step. Every row has one cell per hue column.
 */
internal fun fullPaletteRows(): List<List<Int>> {
    val black = 0xFF000000.toInt()
    val white = 0xFFFFFFFF.toInt()
    val mixes = listOf(
        { c: Int -> ColorUtils.blendARGB(c, black, 0.45f) },
        { c: Int -> ColorUtils.blendARGB(c, black, 0.22f) },
        { c: Int -> c },
        { c: Int -> ColorUtils.blendARGB(c, white, 0.32f) },
        { c: Int -> ColorUtils.blendARGB(c, white, 0.58f) }
    )
    return listOf(paletteGrays) + mixes.map { mix -> paletteHues.map(mix) }
}

/** The full color grid: grays on top, hues below in dark-to-light rows. */
@Composable
internal fun FullColorGrid(selectedRgb: Int, onPick: (Int) -> Unit) {
    Column(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        fullPaletteRows().forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { argb ->
                    val selected = (argb and 0xFFFFFF) == selectedRgb
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            )
                            .clickable { onPick(argb) }
                    )
                }
            }
        }
    }
}

/** The last colors picked from the full palette, most recent first. Shown only when not empty. */
@Composable
internal fun RecentColorsRow(selectedRgb: Int, onPick: (Int) -> Unit) {
    val recent = LocalRecentColors.current.colors
    if (recent.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.recent_colors),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            recent.forEach { argb ->
                val selected = (argb and 0xFFFFFF) == selectedRgb
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                        .clickable { onPick(argb) }
                )
            }
        }
    }
}

/**
 * Full palette opened by a long press on a color dot: the gray row, every hue from dark to light,
 * the last ten picked colors, and, when [opacity] is true, a transparency slider. Every change is
 * applied right away through [onPick].
 * For highlighters a stored fully opaque value means "default highlighter strength".
 */
@Composable
internal fun ColorShadePopup(
    base: Int,
    current: Int,
    opacity: Boolean,
    highlighter: Boolean,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit
) {
    var rgb by remember { mutableIntStateOf(current and 0xFFFFFF) }
    val startAlpha = run {
        val a = ((current ushr 24) and 0xFF) / 255f
        when {
            a <= 0f -> 1f
            highlighter && a >= 0.99f -> 0xB4 / 255f
            else -> a
        }
    }
    var alpha by remember { mutableFloatStateOf(startAlpha) }
    val minAlpha = 0.1f
    val maxAlpha = if (highlighter) 0.98f else 1f

    fun emit() {
        val a = if (opacity) (alpha * 255f).roundToInt().coerceIn(1, 255) else 255
        onPick((a shl 24) or rgb)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FullColorGrid(selectedRgb = rgb) { argb ->
                    rgb = argb and 0xFFFFFF
                    emit()
                }
                RecentColorsRow(selectedRgb = rgb) { argb ->
                    rgb = argb and 0xFFFFFF
                    emit()
                }
                if (opacity) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFCFCFCF))
                        ) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .background(Color(rgb or (0xFF shl 24)).copy(alpha = alpha))
                            )
                        }
                        Text(
                            text = stringResource(R.string.opacity) + "  " + (alpha * 100f).roundToInt() + "%",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                    Slider(
                        value = alpha.coerceIn(minAlpha, maxAlpha),
                        onValueChange = {
                            alpha = it
                            emit()
                        },
                        valueRange = minAlpha..maxAlpha
                    )
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.done))
                }
            }
        }
    }
}

/** Slider dialog used to set what one of the size slots means. */
@Composable
internal fun SizeEditDialog(
    initial: Float,
    range: ClosedFloatingPointRange<Float>,
    onDismiss: () -> Unit,
    onSave: (Float) -> Unit,
    onReset: () -> Unit
) {
    var value by remember { mutableFloatStateOf(initial.coerceIn(range.start, range.endInclusive)) }
    val t = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.size_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size((6f + sqrt(t) * 44f).dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface)
                    )
                }
                Text(
                    text = if (range.endInclusive <= 30f) String.format(Locale.US, "%.1f", value) else value.roundToInt().toString(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    valueRange = range
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(value) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onReset) { Text(stringResource(R.string.size_reset)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
}
