package com.studynotes.app.ui.theme

import androidx.compose.ui.graphics.Color

// Soft Warm Paper (Light)
val PaperBackground = Color(0xFFF7F1E3)
val PaperSurface = Color(0xFFFBF7EC)
val PaperSurfaceVariant = Color(0xFFEDE4CF)
val PaperSurfaceContainerLowest = Color(0xFFFFFCF4)
val PaperSurfaceContainerLow = Color(0xFFF9F3E4)
val PaperSurfaceContainer = Color(0xFFF3EBD8)
val PaperSurfaceContainerHigh = Color(0xFFEDE4CF)
val PaperSurfaceContainerHighest = Color(0xFFE6DCC4)
val PaperPrimary = Color(0xFF8C5A2B)
val PaperOnPrimary = Color(0xFFFFFFFF)
val PaperPrimaryContainer = Color(0xFFFFDCBF)
val PaperOnPrimaryContainer = Color(0xFF2E1500)
val PaperSecondary = Color(0xFF5F6B4E)
val PaperOnSecondary = Color(0xFFFFFFFF)
val PaperSecondaryContainer = Color(0xFFE1EACB)
val PaperOnSecondaryContainer = Color(0xFF1B2310)
val PaperTertiary = Color(0xFF2F6B73)
val PaperOnTertiary = Color(0xFFFFFFFF)
val PaperTertiaryContainer = Color(0xFFB9EBF3)
val PaperOnTertiaryContainer = Color(0xFF001F24)
val PaperOnBackground = Color(0xFF2B2418)
val PaperOnSurface = Color(0xFF2B2418)
val PaperOnSurfaceVariant = Color(0xFF5B5141)
val PaperOutline = Color(0xFF8D8269)
val PaperOutlineVariant = Color(0xFFD3C8AE)
val PaperError = Color(0xFFB3261E)
val PaperOnError = Color(0xFFFFFFFF)
val PaperErrorContainer = Color(0xFFF9DEDC)
val PaperOnErrorContainer = Color(0xFF410E0B)
val PaperInverseSurface = Color(0xFF3A3326)
val PaperInverseOnSurface = Color(0xFFF7F1E3)
val PaperInversePrimary = Color(0xFFF5BA85)
val PaperScrim = Color(0xFF000000)

// OLED Dark
val OledBackground = Color(0xFF000000)
val OledSurface = Color(0xFF0B0B0D)
val OledSurfaceVariant = Color(0xFF26252B)
val OledSurfaceContainerLowest = Color(0xFF000000)
val OledSurfaceContainerLow = Color(0xFF111114)
val OledSurfaceContainer = Color(0xFF16161A)
val OledSurfaceContainerHigh = Color(0xFF1D1D22)
val OledSurfaceContainerHighest = Color(0xFF26262C)
val OledPrimary = Color(0xFFF5BA85)
val OledOnPrimary = Color(0xFF4A2800)
val OledPrimaryContainer = Color(0xFF6A3E12)
val OledOnPrimaryContainer = Color(0xFFFFDCBF)
val OledSecondary = Color(0xFFC5CEB0)
val OledOnSecondary = Color(0xFF2F3722)
val OledSecondaryContainer = Color(0xFF454E37)
val OledOnSecondaryContainer = Color(0xFFE1EACB)
val OledTertiary = Color(0xFF9ECFD7)
val OledOnTertiary = Color(0xFF00363D)
val OledTertiaryContainer = Color(0xFF134F57)
val OledOnTertiaryContainer = Color(0xFFB9EBF3)
val OledOnBackground = Color(0xFFE8E1D3)
val OledOnSurface = Color(0xFFE8E1D3)
val OledOnSurfaceVariant = Color(0xFFC9C2B3)
val OledOutline = Color(0xFF938C7E)
val OledOutlineVariant = Color(0xFF3F3B33)
val OledError = Color(0xFFF2B8B5)
val OledOnError = Color(0xFF601410)
val OledErrorContainer = Color(0xFF8C1D18)
val OledOnErrorContainer = Color(0xFFF9DEDC)
val OledInverseSurface = Color(0xFFE8E1D3)
val OledInverseOnSurface = Color(0xFF2B2418)
val OledInversePrimary = Color(0xFF8C5A2B)
val OledScrim = Color(0xFF000000)

// Folder color-coding palette
val FolderRed = Color(0xFFE57373)
val FolderOrange = Color(0xFFFFB74D)
val FolderYellow = Color(0xFFFFD54F)
val FolderGreen = Color(0xFF81C784)
val FolderTeal = Color(0xFF4DB6AC)
val FolderBlue = Color(0xFF64B5F6)
val FolderPurple = Color(0xFFBA68C8)
val FolderPink = Color(0xFFF06292)
val FolderBrown = Color(0xFFA1887F)
val FolderGrey = Color(0xFF90A4AE)

// One sweep round the wheel, each family light to dark: greens, teals, blues, violets, pinks,
// reds, oranges and yellows, with the brown, grey and plum neutrals closing the last row. Read
// right to left in Arabic the colours then travel from green to yellow without jumping back and
// forth, and the shades of one family sit next to each other.
val FolderPalette: List<Color> = listOf(
    // greens
    Color(0xFF98BF43), FolderGreen, Color(0xFF337D52),
    // teals
    Color(0xFF67CCAE), FolderTeal, Color(0xFF12868D),
    // blues
    FolderBlue, Color(0xFF2D70C4),
    // indigo and violets
    Color(0xFF3E4EAC), Color(0xFF9164DB), FolderPurple,
    // pinks
    FolderPink, Color(0xFFCC769D), Color(0xFFAD416D),
    // reds
    FolderRed, Color(0xFFD84343),
    // oranges and yellows
    FolderOrange, Color(0xFFE87528), Color(0xFFD3A173), FolderYellow, Color(0xFFBE8E20),
    // neutrals
    FolderBrown, FolderGrey, Color(0xFF524156)
)

// Pen / ink swatches
val InkBlack = Color(0xFF1A1A1A)
val InkBlue = Color(0xFF1E5FD8)
val InkRed = Color(0xFFD32F2F)
val InkGreen = Color(0xFF2E7D32)
val InkOrange = Color(0xFFEF6C00)
val InkPurple = Color(0xFF6A1B9A)
val InkWhite = Color(0xFFF5F5F5)

val InkPalette: List<Color> = listOf(
    InkBlack, InkBlue, InkRed, InkGreen, InkOrange, InkPurple, InkWhite
)

// Highlighter swatches
val HighlightYellow = Color(0xFFFFFF00)
val HighlightGreen = Color(0xFF00FF66)
val HighlightPink = Color(0xFFFF4DA6)
val HighlightBlue = Color(0xFF00CFFF)
val HighlightOrange = Color(0xFFFF9100)

val HighlightPalette: List<Color> = listOf(
    HighlightYellow, HighlightGreen, HighlightPink, HighlightBlue, HighlightOrange
)

// Laser pointer
val LaserRed = Color(0xFFFF1744)
val LaserCyan = Color(0xFF00E5FF)

// Study Tape
val TapeRed = Color(0xFFE53935)
val TapeBlue = Color(0xFF1E88E5)
val TapeGreen = Color(0xFF43A047)
val TapeYellow = Color(0xFFFDD835)
val TapeBlack = Color(0xFF212121)

val TapePalette: List<Color> = listOf(
    TapeRed, TapeBlue, TapeGreen, TapeYellow, TapeBlack
)

// Glass toolbar
val GlassLight = Color(0xD9FFFCF4)
val GlassLightBorder = Color(0x33FFFFFF)
val GlassDark = Color(0xD916161A)
val GlassDarkBorder = Color(0x22FFFFFF)
