package com.studynotes.app.ui.viewer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// Same look as Material Rounded icons: 24x24, filled, rounded corners.

internal val MarkerIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "MarkerRounded",
        defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f
    ).apply {
        // marker body
        path(fill = SolidColor(Color.Black)) {
            moveTo(14.6f, 3.4f)
            curveTo(15.4f, 2.6f, 16.6f, 2.6f, 17.4f, 3.4f)
            lineTo(20.6f, 6.6f)
            curveTo(21.4f, 7.4f, 21.4f, 8.6f, 20.6f, 9.4f)
            lineTo(12.4f, 17.6f)
            lineTo(6.4f, 11.6f)
            close()
        }
        // nib
        path(fill = SolidColor(Color.Black)) {
            moveTo(5.0f, 13.0f)
            lineTo(11.0f, 19.0f)
            lineTo(9.6f, 20.4f)
            curveTo(9.2f, 20.8f, 8.7f, 21.0f, 8.2f, 21.0f)
            horizontalLineTo(4.0f)
            curveTo(3.2f, 21.0f, 2.8f, 20.1f, 3.4f, 19.5f)
            lineTo(4.4f, 18.5f)
            curveTo(4.8f, 18.1f, 5.0f, 17.6f, 5.0f, 17.1f)
            close()
        }
        // underline stroke
        path(fill = SolidColor(Color.Black)) {
            moveTo(13.0f, 20.0f)
            horizontalLineTo(20.0f)
            curveTo(20.55f, 20.0f, 21.0f, 20.45f, 21.0f, 21.0f)
            curveTo(21.0f, 21.55f, 20.55f, 22.0f, 20.0f, 22.0f)
            horizontalLineTo(13.0f)
            curveTo(12.45f, 22.0f, 12.0f, 21.55f, 12.0f, 21.0f)
            curveTo(12.0f, 20.45f, 12.45f, 20.0f, 13.0f, 20.0f)
            close()
        }
    }.build()
}

internal val EraserIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "EraserRounded",
        defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f
    ).apply {
        // eraser block, tilted, with a lower half
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.24f, 3.56f)
            lineTo(21.19f, 8.5f)
            curveTo(21.97f, 9.29f, 21.97f, 10.55f, 21.19f, 11.34f)
            lineTo(12.0f, 20.53f)
            curveTo(10.44f, 22.09f, 7.9f, 22.09f, 6.34f, 20.53f)
            lineTo(2.81f, 17.0f)
            curveTo(2.03f, 16.21f, 2.03f, 14.95f, 2.81f, 14.16f)
            lineTo(13.41f, 3.56f)
            curveTo(14.2f, 2.78f, 15.46f, 2.78f, 16.24f, 3.56f)
            close()
            moveTo(4.22f, 15.58f)
            lineTo(7.76f, 19.11f)
            curveTo(8.54f, 19.9f, 9.8f, 19.9f, 10.59f, 19.11f)
            lineTo(14.12f, 15.58f)
            lineTo(9.17f, 10.63f)
            close()
        }
    }.build()
}
