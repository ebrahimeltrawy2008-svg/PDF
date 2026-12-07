package com.studynotes.app.ui.viewer

import androidx.compose.runtime.compositionLocalOf
import com.studynotes.app.data.model.defaultPalettes
import com.studynotes.app.data.model.defaultSizePresets

class SizePresetsState(
    val values: Map<String, List<Float>>,
    val update: (key: String, index: Int, value: Float) -> Unit
)

val LocalSizePresets = compositionLocalOf { SizePresetsState(defaultSizePresets()) { _, _, _ -> } }

class PaletteState(
    val values: Map<String, List<Int>>,
    val update: (key: String, index: Int, argb: Int) -> Unit
)

val LocalPalettes = compositionLocalOf { PaletteState(defaultPalettes()) { _, _, _ -> } }

class RecentColorsState(
    val colors: List<Int>,
    val add: (argb: Int) -> Unit
)

val LocalRecentColors = compositionLocalOf { RecentColorsState(emptyList()) {} }

/**
 * The eyedropper: the colour window asks for a sample, the viewer arms the page and hands the
 * colour that was tapped back through the callback it was given.
 */
class EyedropperState {
    var start: ((apply: (Int) -> Unit) -> Unit)? = null
}

val LocalEyedropper = compositionLocalOf { EyedropperState() }
