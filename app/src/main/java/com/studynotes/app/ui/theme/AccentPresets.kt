package com.studynotes.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.studynotes.app.R

/** One of the twelve colours the app can be tinted with. [color] is the seed the whole look follows. */
data class AccentPreset(val nameRes: Int, val color: Color)

/**
 * The twelve presets, in the order they are laid out on the settings screen. Each one is a seed: the
 * accent, the container behind it and the text on top are all worked out from it, so every preset
 * reads well on the paper look and on both dark looks.
 */
val AccentPresets: List<AccentPreset> = listOf(
    AccentPreset(R.string.accent_rose, Color(0xFFE5487B)),
    AccentPreset(R.string.accent_blue, Color(0xFF2F6FE0)),
    AccentPreset(R.string.accent_lime, Color(0xFFA9C61F)),
    AccentPreset(R.string.accent_sky, Color(0xFF25B6D6)),
    AccentPreset(R.string.accent_sand, Color(0xFFC6A15B)),
    AccentPreset(R.string.accent_orange, Color(0xFFF07C1E)),
    AccentPreset(R.string.accent_emerald, Color(0xFF17A36B)),
    AccentPreset(R.string.accent_olive, Color(0xFF7C8B2A)),
    AccentPreset(R.string.accent_honey, Color(0xFFD6A21B)),
    AccentPreset(R.string.accent_violet, Color(0xFF8B5CF6)),
    AccentPreset(R.string.accent_navy, Color(0xFF1F3C88)),
    AccentPreset(R.string.accent_copper, Color(0xFFB4632A))
)
