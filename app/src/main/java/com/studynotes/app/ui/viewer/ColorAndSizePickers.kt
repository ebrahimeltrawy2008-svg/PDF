package com.studynotes.app.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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

/** Ten shades of one color: four tints, the color itself, five darker shades. */
internal fun shadesOf(baseArgb: Int): List<Int> {
    val base = baseArgb or (0xFF shl 24)
    val white = 0xFFFFFFFF.toInt()
    val black = 0xFF000000.toInt()
    return listOf(
        ColorUtils.blendARGB(base, white, 0.80f),
        ColorUtils.blendARGB(base, white, 0.60f),
        ColorUtils.blendARGB(base, white, 0.40f),
        ColorUtils.blendARGB(base, white, 0.20f),
        base,
        ColorUtils.blendARGB(base, black, 0.15f),
        ColorUtils.blendARGB(base, black, 0.30f),
        ColorUtils.blendARGB(base, black, 0.45f),
        ColorUtils.blendARGB(base, black, 0.60f),
        ColorUtils.blendARGB(base, black, 0.75f)
    )
}

/**
 * Shows more shades of a color (opened by a long press on a color dot) and, when [opacity] is true,
 * a transparency slider. Every change is applied right away through [onPick].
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
            highlighter && a >= 0.99f -> 0x66 / 255f
            else -> a
        }
    }
    var alpha by remember { mutableFloatStateOf(startAlpha) }
    val shades = remember(base) { shadesOf(base) }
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
                shades.chunked(5).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { argb ->
                            val selected = (argb and 0xFFFFFF) == rgb
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        rgb = argb and 0xFFFFFF
                                        emit()
                                    }
                            )
                        }
                    }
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
