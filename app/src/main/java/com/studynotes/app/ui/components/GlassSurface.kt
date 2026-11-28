package com.studynotes.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.studynotes.app.ui.theme.GlassToolbarShape
import com.studynotes.app.ui.theme.LocalGlassColors

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = GlassToolbarShape,
    shadowElevation: Dp = 6.dp,
    content: @Composable () -> Unit
) {
    val glass = LocalGlassColors.current
    Surface(
        modifier = modifier,
        shape = shape,
        color = glass.container,
        border = BorderStroke(1.dp, glass.border),
        tonalElevation = 0.dp,
        shadowElevation = shadowElevation,
        content = content
    )
}
