package com.studynotes.app.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** The blur strength, in pixels, of what sits behind the glass. */
private const val BLUR_RADIUS = 26f

/** Below Android 12 the backdrop is blurred by shrinking it and drawing it back large. */
private const val FALLBACK_SHRINK = 14

/**
 * A frosted glass panel: what is behind it is really blurred, not only darkened.
 *
 * The blur is done once, when the panel opens: [backdrop] is a picture of the screen taken at that
 * moment, and it is drawn under the panel and blurred as a whole. Nothing is re-blurred while the
 * panel is open, so moving a slider costs nothing. Android 12 and newer blurs it on the GPU;
 * older versions shrink the picture and stretch it back, which is a close, cheap stand-in.
 */
@Composable
fun FrostedPanel(
    modifier: Modifier = Modifier,
    backdrop: Bitmap? = null,
    backdropX: Int = 0,
    backdropY: Int = 0,
    shape: Shape = RoundedCornerShape(26.dp),
    tint: Color = Color(0xC4161A20),
    shadowElevation: Dp = 20.dp,
    contentPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    // Where this window sits on the screen, so the picture lines up with what is behind the panel.
    val hostView = LocalView.current
    val location = remember(hostView) {
        val point = IntArray(2)
        runCatching { hostView.rootView.getLocationOnScreen(point) }
        point
    }
    val image = remember(backdrop) { backdrop?.asImageBitmap() }
    val shown = remember(backdrop) {
        when {
            backdrop == null -> null
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> backdrop
            else -> runCatching {
                Bitmap.createScaledBitmap(
                    backdrop,
                    max(1, backdrop.width / FALLBACK_SHRINK),
                    max(1, backdrop.height / FALLBACK_SHRINK),
                    true
                )
            }.getOrDefault(backdrop)
        }
    }
    val shownImage = remember(shown) { shown?.asImageBitmap() }

    Box(
        modifier = modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.2f),
                spotColor = Color.Black.copy(alpha = 0.26f)
            )
            .clip(shape)
    ) {
        if (image != null && shownImage != null) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            renderEffect = BlurEffect(BLUR_RADIUS, BLUR_RADIUS, TileMode.Clamp)
                        }
                    }
            ) {
                drawImage(
                    image = shownImage,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(shownImage.width, shownImage.height),
                    dstOffset = IntOffset(backdropX - location[0], backdropY - location[1]),
                    dstSize = IntSize(image.width, image.height),
                    filterQuality = FilterQuality.Low
                )
            }
        }
        // The glass itself: a dark sheet over the blurred picture.
        Box(Modifier.matchParentSize().background(tint))
        // The light catching the edge.
        Box(Modifier.matchParentSize().border(1.dp, Color(0x33FFFFFF), shape))
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}
