package com.studynotes.app.ui.viewer

import androidx.compose.runtime.compositionLocalOf
import com.studynotes.app.data.model.defaultSizePresets

class SizePresetsState(
    val values: Map<String, List<Float>>,
    val update: (key: String, index: Int, value: Float) -> Unit
)

val LocalSizePresets = compositionLocalOf { SizePresetsState(defaultSizePresets()) { _, _, _ -> } }
