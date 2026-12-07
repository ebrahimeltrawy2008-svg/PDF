package com.studynotes.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.random.Random

/** One grain speck: where it sits in the panel (0..1) and how big it is. */
private class Speck(val x: Float, val y: Float, val radius: Float, val light: Boolean)

private val specks: List<Speck> = run {
    val random = Random(20261207)
    List(1100) {
        Speck(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radius = 0.5f + random.nextFloat() * 1.3f,
            light = random.nextBoolean()
        )
    }
}

/**
 * A frosted glass panel: translucent surface, a fine grain over it so it reads as rough glass
 * rather than a flat translucent card, a soft light edge, and rounded corners.
 *
 * It is one plain composable with no dependency on where it is used, so the same panel can carry
 * the other popups later without changing any of them.
 */
@Composable
fun FrostedPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    shadowElevation: Dp = 22.dp,
    contentPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val base = if (dark) Color(0xFF1F1D1B) else Color(0xFFFFFDF9)
    val grainLight = if (dark) Color.White else Color(0xFFFF7A59)
    val grainDark = if (dark) Color.Black else Color(0xFF3B3630)

    Box(
        modifier = modifier
            .shadow(shadowElevation, shape, clip = false)
            .clip(shape)
            .background(base.copy(alpha = if (dark) 0.88f else 0.9f))
    ) {
        Canvas(Modifier.matchParentSize()) {
            specks.forEach { speck ->
                drawCircle(
                    color = (if (speck.light) grainLight else grainDark).copy(alpha = if (dark) 0.05f else 0.035f),
                    radius = speck.radius,
                    center = Offset(speck.x * size.width, speck.y * size.height)
                )
            }
        }
        // The light catching the top edge of the glass.
        Box(
            Modifier
                .matchParentSize()
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.22f else 0.9f),
                            Color.White.copy(alpha = if (dark) 0.06f else 0.25f)
                        )
                    ),
                    shape = shape
                )
        )
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}
