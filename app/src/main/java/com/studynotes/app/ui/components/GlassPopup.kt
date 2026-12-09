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

/** Which edge of a panel a chat-bubble tail grows out of. */
enum class TailSide { Left, Right, Bottom }

/**
 * A tail on the panel's own edge, aimed at the tool the panel belongs to. [centerY] is measured
 * from the panel's top and [centerX] from its left, both in pixels, so the tail follows the anchor
 * along the edge it grows from.
 */
@Immutable
class GlassTail(val side: TailSide, val centerY: Float = 0f, val centerX: Float = 0f)

val LocalGlassTail = staticCompositionLocalOf<GlassTail?> { null }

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
    /** Opens above the anchor when there is room; used by a bar that hangs off a selection. */
    above: Boolean = false,
    /** Touches outside go to the page and the panel stays: for a bar that follows the selection. */
    passThrough: Boolean = false,
    /** Pins the tail to this edge of the panel instead of the side facing the anchor. */
    tailSide: TailSide? = null,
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
    val placement = remember(anchor, gapPx, marginPx, beside, above) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                if (beside) {
                    // Beside the anchor, never over it: the panel opens to its left when there is
                    // room, otherwise to its right, and is centred on it vertically. The gap is
                    // small because the panel's own tail reaches the rest of the way.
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
                val aboveY = top - popupContentSize.height - gapPx
                val fitsAbove = aboveY >= marginPx
                val fitsBelow = below + popupContentSize.height <= windowSize.height - marginPx
                val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
                val y = when {
                    above && fitsAbove -> aboveY
                    above -> (below).coerceAtMost(maxY)
                    else -> if (fitsBelow) below else aboveY.coerceAtLeast(marginPx)
                }
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = placement,
        properties = PopupProperties(
            focusable = !passThrough,
            dismissOnClickOutside = !passThrough,
            dismissOnBackPress = !passThrough
        ),
        onDismissRequest = onDismiss
    ) {
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            when {
                tailSide != null -> FixedTail(anchor, hostView, tailSide) { content() }
                beside -> BesideAnchor(anchor, hostView) { content() }
                else -> content()
            }
        }
    }
}

/**
 * Aims a tail on one named edge of the panel at the anchor: a bar that hangs above something gets a
 * tail under its middle. Measured in the same screen space as [BesideAnchor].
 */
@Composable
private fun FixedTail(
    anchor: Rect?,
    hostView: android.view.View,
    side: TailSide,
    content: @Composable () -> Unit
) {
    var tail by remember { mutableStateOf<GlassTail?>(null) }
    val popupView = LocalView.current
    CompositionLocalProvider(LocalGlassTail provides tail) {
        Box(
            Modifier.onGloballyPositioned { coords ->
                if (anchor != null) {
                    val hostOrigin = IntArray(2)
                    runCatching { hostView.getLocationOnScreen(hostOrigin) }
                    val popupOrigin = IntArray(2)
                    runCatching { popupView.getLocationOnScreen(popupOrigin) }
                    val place = coords.positionInWindow()
                    val panelLeft = popupOrigin[0] - hostOrigin[0] + place.x
                    val panelTop = popupOrigin[1] - hostOrigin[1] + place.y
                    val next = GlassTail(side, anchor.center.y - panelTop, anchor.center.x - panelLeft)
                    if (tail?.centerX != next.centerX || tail?.centerY != next.centerY) tail = next
                }
            }
        ) {
            content()
        }
    }
}

/**
 * Works out which edge of the panel faces the anchor and how far down that edge the anchor sits,
 * then hands it to the panel as a tail. Nothing is drawn here: the tail is part of the panel's own
 * shape, so it takes the same glass, the same rim and the same rounded corners as the panel.
 */
@Composable
private fun BesideAnchor(anchor: Rect?, hostView: android.view.View, content: @Composable () -> Unit) {
    var tail by remember { mutableStateOf<GlassTail?>(null) }
    val popupView = LocalView.current
    CompositionLocalProvider(LocalGlassTail provides tail) {
        Box(
            Modifier.onGloballyPositioned { coords ->
                if (anchor != null) {
                    // The anchor is measured in the host window, the panel in the popup window, and
                    // those two do not share an origin. Both are brought to screen coordinates first,
                    // so the tail lands on the tool instead of near it.
                    val hostOrigin = IntArray(2)
                    runCatching { hostView.getLocationOnScreen(hostOrigin) }
                    val popupOrigin = IntArray(2)
                    runCatching { popupView.getLocationOnScreen(popupOrigin) }
                    val place = coords.positionInWindow()
                    val panelLeft = popupOrigin[0] - hostOrigin[0] + place.x
                    val panelTop = popupOrigin[1] - hostOrigin[1] + place.y
                    val panelRight = panelLeft + coords.size.width
                    // The side is settled once, so the panel never flips while it is open. The height
                    // keeps following the layout: the popup window's place on screen is not always
                    // ready on the first frame, and a wrong first read has to correct itself.
                    val side = tail?.side
                        ?: if (panelRight < anchor.center.x) TailSide.Right else TailSide.Left
                    val next = GlassTail(side, anchor.center.y - panelTop)
                    if (tail?.side != next.side || tail?.centerY != next.centerY) tail = next
                }
            }
        ) {
            content()
        }
    }
}
