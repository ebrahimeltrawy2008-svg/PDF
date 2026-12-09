package com.studynotes.app.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt

/**
 * One picture of what is on screen, taken the moment a glass panel opens, and where that picture
 * sits on the screen. The panel blurs it behind itself, so the blur is real and its cost is paid
 * once per opening instead of once per frame.
 */
@Immutable
class GlassBackdrop(val bitmap: Bitmap, val x: Int, val y: Int)

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/**
 * A popup that opens directly under [anchor], centred on it, and hands its content the picture the
 * glass blurs. When the anchor is too low on the screen the panel opens above it instead, and it is
 * always kept a margin away from the screen edges.
 */
@Composable
fun GlassPopup(
    anchor: Rect?,
    gap: Dp = 6.dp,
    beside: Boolean = false,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val hostView = LocalView.current
    val density = LocalDensity.current
    val gapPx = with(density) { gap.roundToPx() }
    val marginPx = with(density) { 12.dp.roundToPx() }
    val backdrop = remember {
        runCatching {
            val root = hostView.rootView
            if (root.width <= 0 || root.height <= 0) {
                null
            } else {
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                root.draw(android.graphics.Canvas(bitmap))
                val point = IntArray(2)
                root.getLocationOnScreen(point)
                GlassBackdrop(bitmap, point[0], point[1])
            }
        }.getOrNull()
    }
    val placement = remember(anchor, gapPx, marginPx, beside) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                if (beside) {
                    // Beside the anchor, never over it: the panel opens to its left when there is
                    // room, otherwise to its right, and is centred on it vertically.
                    val top = anchor?.top?.roundToInt() ?: marginPx
                    val bottom = anchor?.bottom?.roundToInt() ?: marginPx
                    val left = anchor?.left?.roundToInt() ?: marginPx
                    val right = anchor?.right?.roundToInt() ?: marginPx
                    val rawY = (top + bottom) / 2 - popupContentSize.height / 2
                    val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
                    val y = rawY.coerceIn(marginPx, maxY)
                    val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
                    val leftX = left - popupContentSize.width - gapPx
                    val x = if (leftX >= marginPx) leftX else (right + gapPx).coerceAtMost(maxX)
                    return IntOffset(x.coerceIn(marginPx, maxX), y)
                }
                // Centred on the dot that was held down: its exact centre, minus half the panel.
                val centerX = anchor?.center?.x ?: (windowSize.width / 2f)
                val rawX = (centerX - popupContentSize.width / 2f).roundToInt()
                val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
                val x = rawX.coerceIn(marginPx, maxX)
                val top = anchor?.top?.roundToInt() ?: marginPx
                val bottom = anchor?.bottom?.roundToInt() ?: marginPx
                val below = bottom + gapPx
                val above = top - popupContentSize.height - gapPx
                val y = if (below + popupContentSize.height <= windowSize.height - marginPx) below
                else above.coerceAtLeast(marginPx)
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = placement,
        properties = PopupProperties(
            focusable = true,
            dismissOnClickOutside = true,
            dismissOnBackPress = true
        ),
        onDismissRequest = onDismiss
    ) {
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            if (beside) BesideAnchor(anchor) { content() } else content()
        }
    }
}

/** The gap the pointer lives in, on the side of the panel that faces the anchor. */
private val ARROW_SPACE = 11.dp

/**
 * Puts a pointer on the panel's edge, aimed at the anchor it was opened from, the way a chat app's
 * reaction popup does. The triangle is placed from the panel's own place in the window and the
 * anchor's centre, so it stays aimed at the right tool wherever that tool sits in the bar.
 */
@Composable
private fun BesideAnchor(anchor: Rect?, content: @Composable () -> Unit) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val fill = if (dark) Color(0xFF23262E) else Color(0xFFFFFFFF)
    val edge = if (dark) Color(0x3DFFFFFF) else Color(0x66FFFFFF)
    var panel by remember { mutableStateOf(Rect.Zero) }
    Box {
        // The pointer lives in the gap beside the panel, so the panel is inset by that gap and the
        // canvas covers the whole popup.
        Box(
            Modifier
                .padding(horizontal = ARROW_SPACE)
                .onGloballyPositioned { panel = Rect(it.positionInWindow(), it.size.toSize()) }
        ) {
            content()
        }
        if (anchor != null) {
            Canvas(Modifier.matchParentSize()) {
                val arrowOnRight = panel.right < anchor.center.x
                val inset = 14.dp.toPx()
                val y = (anchor.center.y - panel.top).coerceIn(inset, (size.height - inset).coerceAtLeast(inset))
                val s = 9.dp.toPx()
                val path = Path()
                if (arrowOnRight) {
                    path.moveTo(size.width, y)
                    path.lineTo(size.width - s, y - s * 0.75f)
                    path.lineTo(size.width - s, y + s * 0.75f)
                } else {
                    path.moveTo(0f, y)
                    path.lineTo(s, y - s * 0.75f)
                    path.lineTo(s, y + s * 0.75f)
                }
                path.close()
                drawPath(path, fill)
                drawPath(path, edge, style = Stroke(width = 1.dp.toPx()))
            }
        }
    }
}
