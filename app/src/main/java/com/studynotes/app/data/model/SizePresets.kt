package com.studynotes.app.data.model

/**
 * Four size slots per tool family. Slot 4 starts empty (0) and can be filled in by the user;
 * every slot can be changed with a long press.
 */
fun defaultSizePresets(): Map<String, List<Float>> = mapOf(
    "pen" to listOf(2f, 4.5f, 9f, 0f),
    "highlighter" to listOf(10f, 18f, 30f, 0f),
    "eraser" to listOf(20f, 40f, 80f, 0f),
    "text" to listOf(16f, 24f, 36f, 0f)
)

fun sizePresetKey(tool: ToolMode): String? = when (tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> "pen"
    ToolMode.HIGHLIGHTER -> "highlighter"
    ToolMode.ERASER -> "eraser"
    ToolMode.TEXT -> "text"
    else -> null
}

/** Size slider range for a tool, or null when the tool has no size. */
fun sizeRangeFor(tool: ToolMode): ClosedFloatingPointRange<Float>? = when (tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> 1f..24f
    ToolMode.HIGHLIGHTER -> 4f..120f
    ToolMode.ERASER -> 6f..160f
    ToolMode.TEXT -> 8f..120f
    else -> null
}

/** True when the tool's color carries an opacity the user can change. */
fun hasOpacity(tool: ToolMode): Boolean = when (tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN, ToolMode.HIGHLIGHTER, ToolMode.TEXT -> true
    else -> false
}
