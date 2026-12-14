package com.studynotes.app.ui.components

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.studynotes.app.ui.theme.LocalGlassColors
import kotlin.math.max
import kotlin.math.roundToInt

/** How strongly what is behind the panel is blurred, per theme: the dark glass is denser, so it
 *  can take a wider blur without turning to mud. */
private val BLUR_LIGHT = 30.dp
private val BLUR_DARK = 40.dp

/** The chat-bubble tail's reach and how tall it is where it meets the panel. */
private val TAIL_WIDTH = 12.dp
private val TAIL_HEIGHT = 22.dp

/** Below Android 12 the backdrop is shrunk and drawn back large, which is a cheap blur. */
private const val FALLBACK_SHRINK = 14

/**
 * A frosted glass panel: what is behind it is really blurred, then tinted.
 *
 * The blur happens once, when the panel opens. [backdrop] (or the one the surrounding [GlassPopup]
 * took) is a picture of the screen from that moment; it is drawn under the panel and blurred as a
 * whole, so dragging a slider costs nothing. Two looks: dark glass over a dark app, light glass over
 * the paper theme. Android 12 and newer blurs on the GPU and lifts the colours a little; older
 * versions shrink the picture and stretch it back.
 */
@Composable
fun FrostedPanel(
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = null,
    shape: Shape = RoundedCornerShape(26.dp),
    shadowElevation: Dp = 20.dp,
    contentPadding: Dp = 14.dp,
    /** How the rows sit across the panel: start by default, centred for a panel that is wider than
     *  its content. */
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val shot = backdrop ?: LocalGlassBackdrop.current
    // A tail turns the panel's outline into one continuous surface: the same shape is used for the
    // clip, the glass tint, the blurred backdrop and the rim.
    val tail = LocalGlassTail.current
    val panelShape: Shape = if (tail == null) shape else RoundedTailShape(
        corner = 26.dp,
        side = tail.side,
        centerY = tail.centerY,
        centerX = tail.centerX,
        tailWidth = TAIL_WIDTH,
        tailHeight = TAIL_HEIGHT
    )
    // The tail sits on a physical edge, so the body's padding has to be physical too: start/end
    // would swap sides in an Arabic layout and push the content away from the middle.
    val tailPadLeft = if (tail?.side == TailSide.Left) TAIL_WIDTH else 0.dp
    val tailPadRight = if (tail?.side == TailSide.Right) TAIL_WIDTH else 0.dp
    val tailPadBottom = if (tail?.side == TailSide.Bottom) TAIL_HEIGHT else 0.dp
    // Dark mode wears the same glass as the toolbars: mostly opaque, so the page behind the panel
    // stops competing with the controls in front of it. The light glass is left exactly as it was.
    val tint = if (dark) LocalGlassColors.current.container else Color(0x7AFFFFFF)
    val rim = if (dark) Color(0x3DFFFFFF) else Color(0x66FFFFFF)
    val blurPx = with(LocalDensity.current) { (if (dark) BLUR_DARK else BLUR_LIGHT).toPx() }
    val hostView = LocalView.current
    // A glass panel usually lives in its own popup window, so the picture of the screen has to be
    // placed relative to THIS window: where the panel sits inside it, plus where the window sits on
    // the screen. Measuring the host root instead is what made the glass show the top of the page.
    var panelInWindow by remember { mutableStateOf(Offset.Zero) }
    val bitmap = shot?.bitmap
    val effect = remember(blurPx, dark) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Colours are lifted before the blur so the glass does not read as flat grey.
            val saturation = ColorMatrix().apply { setSaturation(if (dark) 1.3f else 1.15f) }
            val lift = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(saturation))
            val blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
            RenderEffect.createChainEffect(lift, blur).asComposeRenderEffect()
        } else {
            null
        }
    }
    val shrunk = remember(bitmap) {
        when {
            bitmap == null -> null
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> bitmap
            else -> runCatching {
                Bitmap.createScaledBitmap(
                    bitmap,
                    max(1, bitmap.width / FALLBACK_SHRINK),
                    max(1, bitmap.height / FALLBACK_SHRINK),
                    true
                )
            }.getOrDefault(bitmap)
        }
    }
    val image = remember(shrunk) { shrunk?.asImageBitmap() }

    Box(
        modifier = modifier
            .onGloballyPositioned { panelInWindow = it.positionInWindow() }
            .shadow(
                elevation = shadowElevation,
                shape = panelShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.25f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.3f else 0.18f)
            )
            .clip(panelShape)
    ) {
        if (bitmap != null && image != null && shot != null) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { renderEffect = effect }
            ) {
                // Read at draw time: the popup window only has its place on screen once it is shown.
                val windowOnScreen = IntArray(2)
                runCatching { hostView.getLocationOnScreen(windowOnScreen) }
                drawImage(
                    image = image,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(image.width, image.height),
                    dstOffset = IntOffset(
                        shot.x - (windowOnScreen[0] + panelInWindow.x.roundToInt()),
                        shot.y - (windowOnScreen[1] + panelInWindow.y.roundToInt())
                    ),
                    dstSize = IntSize(bitmap.width, bitmap.height),
                    filterQuality = FilterQuality.Low
                )
            }
        }
        Box(Modifier.matchParentSize().background(tint))
        Box(Modifier.matchParentSize().border(1.dp, rim, panelShape))
        Column(
            modifier = Modifier
                .padding(contentPadding)
                .absolutePadding(left = tailPadLeft, right = tailPadRight, bottom = tailPadBottom),
            horizontalAlignment = horizontalAlignment,
            content = content
        )
    }
}

/**
 * A rounded panel with a chat-bubble tail growing out of one edge. The tail is part of the same
 * outline, so the panel's clip, its glass tint, its blurred backdrop and its rim all follow the one
 * shape: a single continuous surface, not a triangle stuck to the side.
 */
class RoundedTailShape(
    private val corner: Dp,
    private val side: TailSide,
    /** Where the tail's tip sits, measured from the panel's top in pixels. */
    private val centerY: Float,
    /** The same along the bottom edge, measured from the panel's left in pixels. */
    private val centerX: Float = 0f,
    private val tailWidth: Dp,
    private val tailHeight: Dp
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { corner.toPx() }.coerceAtMost(minOf(size.width, size.height) / 2f)
        val tw = with(density) { tailWidth.toPx() }.coerceAtMost(size.width / 3f)
        val th = with(density) { tailHeight.toPx() }.coerceAtMost(size.height / 3f)
        if (side == TailSide.Bottom) {
            // A tail under the panel, aimed down at what the panel belongs to.
            val half = tw / 2f
            val bodyBottom = size.height - th
            val body = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, bodyBottom, CornerRadius(r))) }
            val cx = centerX.coerceIn(r + half, (size.width - r - half).coerceAtLeast(r + half))
            val tailPath = Path().apply {
                moveTo(cx - half, bodyBottom)
                cubicTo(cx - half * 0.8f, bodyBottom + th * 0.55f, cx - half * 0.3f, bodyBottom + th * 0.95f, cx, size.height)
                cubicTo(cx + half * 0.3f, bodyBottom + th * 0.95f, cx + half * 0.8f, bodyBottom + th * 0.55f, cx + half, bodyBottom)
                close()
            }
            return Outline.Generic(Path().apply { op(body, tailPath, PathOperation.Union) })
        }
        val half = th / 2f
        val bodyLeft = if (side == TailSide.Left) tw else 0f
        val bodyRight = if (side == TailSide.Right) size.width - tw else size.width
        val body = Path().apply { addRoundRect(RoundRect(bodyLeft, 0f, bodyRight, size.height, CornerRadius(r))) }
        val cy = centerY.coerceIn(r + half, (size.height - r - half).coerceAtLeast(r + half))
        val tail = Path().apply {
            if (side == TailSide.Left) {
                moveTo(bodyLeft, cy - half)
                cubicTo(bodyLeft - tw * 0.55f, cy - half * 0.8f, bodyLeft - tw * 0.95f, cy - half * 0.3f, 0f, cy)
                cubicTo(bodyLeft - tw * 0.95f, cy + half * 0.3f, bodyLeft - tw * 0.55f, cy + half * 0.8f, bodyLeft, cy + half)
            } else {
                moveTo(bodyRight, cy - half)
                cubicTo(bodyRight + tw * 0.55f, cy - half * 0.8f, bodyRight + tw * 0.95f, cy - half * 0.3f, size.width, cy)
                cubicTo(bodyRight + tw * 0.95f, cy + half * 0.3f, bodyRight + tw * 0.55f, cy + half * 0.8f, bodyRight, cy + half)
            }
            close()
        }
        return Outline.Generic(Path().apply { op(body, tail, PathOperation.Union) })
    }
}
