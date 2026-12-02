package com.studynotes.app.data.model

/** The floating quick-tools bar holds at most this many tools. */
const val MAX_QUICK_SLOTS = 9

/**
 * The color rows shown in the toolbars, as ARGB, keyed so the user's own colors
 * (swapped in with a long press) can be stored per slot. Mirrors the palettes in
 * ui/theme/Color.kt.
 */
fun defaultPalettes(): Map<String, List<Int>> = mapOf(
    "ink" to listOf(
        0xFF1A1A1A.toInt(), 0xFF1E5FD8.toInt(), 0xFFD32F2F.toInt(), 0xFF2E7D32.toInt(),
        0xFFEF6C00.toInt(), 0xFF6A1B9A.toInt(), 0xFFF5F5F5.toInt()
    ),
    "highlight" to listOf(
        0xFFFFFF00.toInt(), 0xFF00FF66.toInt(), 0xFFFF4DA6.toInt(), 0xFF00CFFF.toInt(),
        0xFFFF9100.toInt()
    ),
    "laser" to listOf(0xFFFF1744.toInt(), 0xFF00E5FF.toInt()),
    "tape" to listOf(
        0xFFE53935.toInt(), 0xFF1E88E5.toInt(), 0xFF43A047.toInt(), 0xFFFDD835.toInt(),
        0xFF212121.toInt()
    )
)

/** Palette key for a tool, or null when the tool has no colors. */
fun paletteKeyFor(tool: ToolMode): String? = when (tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN, ToolMode.TEXT -> "ink"
    ToolMode.HIGHLIGHTER -> "highlight"
    ToolMode.LASER -> "laser"
    ToolMode.TAPE -> "tape"
    else -> null
}
