package com.studynotes.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** SYSTEM follows the phone, DARK is a soft grey dark, OLED is true black. */
enum class ThemeMode { SYSTEM, LIGHT, DARK, OLED }

@Immutable
data class GlassColors(
    val container: Color,
    val border: Color
)

val LocalGlassColors = staticCompositionLocalOf {
    GlassColors(container = GlassLight, border = GlassLightBorder)
}

private val PaperColorScheme = lightColorScheme(
    primary = PaperPrimary,
    onPrimary = PaperOnPrimary,
    primaryContainer = PaperPrimaryContainer,
    onPrimaryContainer = PaperOnPrimaryContainer,
    inversePrimary = PaperInversePrimary,
    secondary = PaperSecondary,
    onSecondary = PaperOnSecondary,
    secondaryContainer = PaperSecondaryContainer,
    onSecondaryContainer = PaperOnSecondaryContainer,
    tertiary = PaperTertiary,
    onTertiary = PaperOnTertiary,
    tertiaryContainer = PaperTertiaryContainer,
    onTertiaryContainer = PaperOnTertiaryContainer,
    background = PaperBackground,
    onBackground = PaperOnBackground,
    surface = PaperSurface,
    onSurface = PaperOnSurface,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = PaperOnSurfaceVariant,
    surfaceTint = PaperPrimary,
    inverseSurface = PaperInverseSurface,
    inverseOnSurface = PaperInverseOnSurface,
    error = PaperError,
    onError = PaperOnError,
    errorContainer = PaperErrorContainer,
    onErrorContainer = PaperOnErrorContainer,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    scrim = PaperScrim,
    surfaceContainerLowest = PaperSurfaceContainerLowest,
    surfaceContainerLow = PaperSurfaceContainerLow,
    surfaceContainer = PaperSurfaceContainer,
    surfaceContainerHigh = PaperSurfaceContainerHigh,
    surfaceContainerHighest = PaperSurfaceContainerHighest
)

private val OledColorScheme = darkColorScheme(
    primary = OledPrimary,
    onPrimary = OledOnPrimary,
    primaryContainer = OledPrimaryContainer,
    onPrimaryContainer = OledOnPrimaryContainer,
    inversePrimary = OledInversePrimary,
    secondary = OledSecondary,
    onSecondary = OledOnSecondary,
    secondaryContainer = OledSecondaryContainer,
    onSecondaryContainer = OledOnSecondaryContainer,
    tertiary = OledTertiary,
    onTertiary = OledOnTertiary,
    tertiaryContainer = OledTertiaryContainer,
    onTertiaryContainer = OledOnTertiaryContainer,
    background = OledBackground,
    onBackground = OledOnBackground,
    surface = OledSurface,
    onSurface = OledOnSurface,
    surfaceVariant = OledSurfaceVariant,
    onSurfaceVariant = OledOnSurfaceVariant,
    surfaceTint = OledPrimary,
    inverseSurface = OledInverseSurface,
    inverseOnSurface = OledInverseOnSurface,
    error = OledError,
    onError = OledOnError,
    errorContainer = OledErrorContainer,
    onErrorContainer = OledOnErrorContainer,
    outline = OledOutline,
    outlineVariant = OledOutlineVariant,
    scrim = OledScrim,
    surfaceContainerLowest = OledSurfaceContainerLowest,
    surfaceContainerLow = OledSurfaceContainerLow,
    surfaceContainer = OledSurfaceContainer,
    surfaceContainerHigh = OledSurfaceContainerHigh,
    surfaceContainerHighest = OledSurfaceContainerHighest
)

/** Soft grey dark: the same ink as OLED, on surfaces that are not pure black. */
private val DarkColorScheme = OledColorScheme.copy(
    background = Color(0xFF121216),
    surface = Color(0xFF17171C),
    surfaceVariant = Color(0xFF2A2A31),
    surfaceContainerLowest = Color(0xFF0D0D10),
    surfaceContainerLow = Color(0xFF16161B),
    surfaceContainer = Color(0xFF1B1B21),
    surfaceContainerHigh = Color(0xFF22222A),
    surfaceContainerHighest = Color(0xFF2B2B34),
    onBackground = Color(0xFFE8E1D3),
    onSurface = Color(0xFFE8E1D3)
)

/**
 * Puts one chosen colour on top of a finished scheme: the accent, its container and the text that
 * sits on each are all derived from the same seed, so any of the twelve presets stays readable in
 * both the paper and the dark looks.
 */
private fun ColorScheme.withAccent(seed: Color): ColorScheme {
    val dark = background.luminance() < 0.5f
    val accent = if (dark) lerp(seed, Color.White, 0.35f) else lerp(seed, Color.Black, 0.08f)
    val onAccent = if (accent.luminance() > 0.55f) Color(0xFF1A1A1A) else Color.White
    val container = if (dark) lerp(surface, seed, 0.34f) else lerp(Color.White, seed, 0.24f)
    val onContainer = if (dark) lerp(seed, Color.White, 0.82f) else lerp(seed, Color.Black, 0.64f)
    return copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        inversePrimary = lerp(seed, Color.White, 0.55f),
        surfaceTint = accent
    )
}

@Composable
fun StudyNotesTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** The chosen colour preset, or null for the app's own warm paper and amber look. */
    accent: Color? = null,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.OLED -> true
    }
    val baseScheme = when {
        themeMode == ThemeMode.OLED -> OledColorScheme
        darkTheme -> DarkColorScheme
        else -> PaperColorScheme
    }
    val colorScheme = if (accent == null) baseScheme else baseScheme.withAccent(accent)
    val glass = if (darkTheme) {
        GlassColors(container = GlassDark, border = GlassDarkBorder)
    } else {
        GlassColors(container = GlassLight, border = GlassLightBorder)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalGlassColors provides glass) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
