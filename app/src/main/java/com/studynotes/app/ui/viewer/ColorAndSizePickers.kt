package com.studynotes.app.ui.viewer

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon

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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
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

/** Vivid highlighter hues, one column each: fully saturated colors only, no grays or muted tones. */
private val vividHues = listOf(
    0xFFFF1744.toInt(), 0xFFFF9100.toInt(), 0xFFFFFF00.toInt(), 0xFF76FF03.toInt(),
    0xFF00FF66.toInt(), 0xFF00CFFF.toInt(), 0xFF2979FF.toInt(), 0xFF7C4DFF.toInt(),
    0xFFD500F9.toInt(), 0xFFFF4DA6.toInt()
)

/**
 * The highlighter's own palette rows: every hue in three strengths (soft, pure, deep).
 * Unlike the regular palette there are no grays and no dark or washed-out shades.
 */
internal fun vividPaletteRows(): List<List<Int>> {
    val white = 0xFFFFFFFF.toInt()
    val black = 0xFF000000.toInt()
    val mixes = listOf(
        { c: Int -> ColorUtils.blendARGB(c, white, 0.35f) },
        { c: Int -> c },
        { c: Int -> ColorUtils.blendARGB(c, black, 0.15f) }
    )
    return mixes.map { mix -> vividHues.map(mix) }
}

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

/**
 * Connected square swatches: one block with a single rounded outline, no gaps between cells.
 * Every row has [columns] equal cells that fill the available width.
 */
@Composable
private fun SwatchBlock(
    rows: List<List<Int>>,
    columns: Int,
    selectedRgb: Int,
    onPick: (Int) -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    ) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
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
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = if (ColorUtils.calculateLuminance(argb or (0xFF shl 24)) > 0.5) Color.Black else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The full color grid: grays on top, hues below in dark-to-light rows, as one connected block. */
@Composable
internal fun FullColorGrid(selectedRgb: Int, onPick: (Int) -> Unit) {
    SwatchBlock(fullPaletteRows(), paletteHues.size, selectedRgb, onPick)
}

/** The highlighter palette: vivid swatches only, as one connected block. */
@Composable
internal fun VividColorGrid(selectedRgb: Int, onPick: (Int) -> Unit) {
    SwatchBlock(vividPaletteRows(), vividHues.size, selectedRgb, onPick)
}

/** Ten plain basic colors in one connected row. */
private val basicColors = listOf(
    0xFFFF0000.toInt(), 0xFFFF9800.toInt(), 0xFFFFEB3B.toInt(), 0xFF4CAF50.toInt(),
    0xFF2196F3.toInt(), 0xFF9C27B0.toInt(), 0xFFE91E63.toInt(), 0xFF795548.toInt(),
    0xFF000000.toInt(), 0xFFFFFFFF.toInt()
)

@Composable
internal fun BasicColorsRow(selectedRgb: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Basic colors",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SwatchBlock(listOf(basicColors), basicColors.size, selectedRgb, onPick)
    }
}

/** The last colors saved from the full palette, most recent first. Shown only when not empty. */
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
        SwatchBlock(listOf(recent.take(10)), 10, selectedRgb, onPick)
    }
}

/**
 * The colour window opened by a long press on a colour dot: the Swatches and Spectrum tabs, the
 * current colour as a sample, the eyedropper, and, for tools that have transparency, an opacity
 * slider. Every change is applied right away through [onPick]. It opens as a small frosted panel
 * under the toolbar's colour dots so the page text being written on stays visible.
 * For highlighters a stored fully opaque value means "default highlighter strength".
 */
@Composable
internal fun ColorShadePopup(
    base: Int,
    current: Int,
    opacity: Boolean,
    highlighter: Boolean,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
    onDone: (Int) -> Unit = {},
    palette: List<Int> = emptyList(),
    anchor: Rect? = null
) {
    var rgb by remember { mutableIntStateOf(current and 0xFFFFFF) }
    val eyedropper = LocalEyedropper.current
    // The tool keeps its own transparency when the colour comes from the page instead of the panel.
    val keepAlpha = ((current ushr 24) and 0xFF).let { if (it == 0) 255 else it }
    // One picture of the screen, taken when the panel opens, is what the glass blurs behind it.
    val hostView = LocalView.current
    val backdropOrigin = remember { IntArray(2) }
    val backdrop = remember {
        runCatching {
            val root = hostView.rootView
            if (root.width <= 0 || root.height <= 0) null
            else Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { bitmap ->
                root.draw(android.graphics.Canvas(bitmap))
                root.getLocationOnScreen(backdropOrigin)
            }
        }.getOrNull()
    }
    // The panel opens right under the dot that was held down, so it belongs to that colour and
    // never jumps around the screen. When the dot is low on the screen it opens above instead.
    val placement = remember(anchor) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val margin = 10
                val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
                if (anchor == null) return IntOffset(maxX, margin)
                val x = anchor.left.roundToInt().coerceIn(margin, maxX)
                val below = anchor.bottom.roundToInt() + 6
                val above = anchor.top.roundToInt() - popupContentSize.height - 6
                val y = if (below + popupContentSize.height <= windowSize.height - margin) below
                else above.coerceAtLeast(margin)
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = placement,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = true, dismissOnBackPress = true),
        onDismissRequest = {
            // Tapping outside (or Back) saves, same as Done.
            onDone(rgb)
            onDismiss()
        }
    ) {
        ColorPanel(
            palette = palette,
            backdrop = backdrop,
            backdropX = backdropOrigin[0],
            backdropY = backdropOrigin[1],
            current = current,
            opacity = opacity,
            highlighter = highlighter,
            onPick = { argb ->
                rgb = argb and 0xFFFFFF
                onPick(argb)
            },
            onEyedropper = {
                onDismiss()
                eyedropper.start?.invoke { sampled ->
                    onPick((keepAlpha shl 24) or (sampled and 0xFFFFFF))
                }
            },
            onDone = {
                onDone(rgb)
                onDismiss()
            }
        )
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
