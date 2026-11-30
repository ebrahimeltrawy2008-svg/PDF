package com.studynotes.app.data.model

/** One of the five quick-access tools: a tool plus the color and size it should switch to. */
data class QuickSlot(
    val tool: ToolMode,
    val colorArgb: Int,
    val size: Float
)

fun defaultQuickSlots(): List<QuickSlot> = listOf(
    QuickSlot(ToolMode.BALLPOINT, 0xFF1A1A1A.toInt(), 4.5f),
    QuickSlot(ToolMode.BALLPOINT, 0xFFD32F2F.toInt(), 4.5f),
    QuickSlot(ToolMode.HIGHLIGHTER, 0xFFFFEB3B.toInt(), 18f),
    QuickSlot(ToolMode.ERASER, 0xFF000000.toInt(), 40f),
    QuickSlot(ToolMode.LASER, 0xFFFF1744.toInt(), 0f)
)

/** Switches to the slot's tool and applies its color and size. */
fun ToolState.withSlot(slot: QuickSlot): ToolState = when (slot.tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN ->
        copy(mode = slot.tool, penColorArgb = slot.colorArgb, penWidth = slot.size)
    ToolMode.HIGHLIGHTER ->
        copy(mode = slot.tool, highlighterColorArgb = slot.colorArgb, highlighterWidth = slot.size)
    ToolMode.ERASER -> copy(mode = slot.tool, eraserWidth = slot.size)
    ToolMode.LASER -> copy(mode = slot.tool, laserColorArgb = slot.colorArgb)
    ToolMode.TAPE -> copy(mode = slot.tool, tapeColorArgb = slot.colorArgb)
    ToolMode.TEXT -> copy(mode = slot.tool, textColorArgb = slot.colorArgb, textSize = slot.size)
    ToolMode.IMAGE, ToolMode.HAND -> copy(mode = slot.tool)
}

/** The tool that is active right now, as a slot (used by "use current tool"). */
fun ToolState.toSlot(): QuickSlot = when (mode) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> QuickSlot(mode, penColorArgb, penWidth)
    ToolMode.HIGHLIGHTER -> QuickSlot(mode, highlighterColorArgb, highlighterWidth)
    ToolMode.ERASER -> QuickSlot(mode, 0xFF000000.toInt(), eraserWidth)
    ToolMode.LASER -> QuickSlot(mode, laserColorArgb, 0f)
    ToolMode.TAPE -> QuickSlot(mode, tapeColorArgb, 0f)
    ToolMode.TEXT -> QuickSlot(mode, textColorArgb, textSize)
    ToolMode.IMAGE, ToolMode.HAND -> QuickSlot(mode, 0xFF000000.toInt(), 0f)
}

/** True when the slot describes exactly the tool settings that are active now. */
fun ToolState.matches(slot: QuickSlot): Boolean {
    if (mode != slot.tool) return false
    val current = toSlot()
    return when (slot.tool) {
        ToolMode.BALLPOINT, ToolMode.FOUNTAIN, ToolMode.HIGHLIGHTER, ToolMode.TEXT ->
            current.colorArgb == slot.colorArgb && kotlin.math.abs(current.size - slot.size) < 0.01f
        ToolMode.ERASER -> kotlin.math.abs(current.size - slot.size) < 0.01f
        ToolMode.LASER, ToolMode.TAPE -> current.colorArgb == slot.colorArgb
        ToolMode.IMAGE, ToolMode.HAND -> true
    }
}
