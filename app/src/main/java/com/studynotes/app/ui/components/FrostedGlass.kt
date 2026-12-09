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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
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
import kotlin.math.max
import kotlin.math.roundToInt

/** How strongly what is behind the panel is blurred. */
private val BLUR = 30.dp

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
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val shot = backdrop ?: LocalGlassBackdrop.current
    val tint = if (dark) Color(0x701A1820) else Color(0x7AFFFFFF)
    val rim = if (dark) Color(0x3DFFFFFF) else Color(0x66FFFFFF)
    val blurPx = with(LocalDensity.current) { BLUR.toPx() }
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
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.25f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.3f else 0.18f)
            )
            .clip(shape)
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
        Box(Modifier.matchParentSize().border(1.dp, rim, shape))
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}
