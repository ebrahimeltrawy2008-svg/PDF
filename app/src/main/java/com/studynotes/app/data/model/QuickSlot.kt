package com.studynotes.app.data.model

/**
 * One of the quick-access tools: a tool plus the color and size it should switch to, and the tool
 * settings it should switch to as well. The settings are nullable: a slot that was saved before
 * they existed (or that has never been touched) leaves the tool's current ones alone.
 */
data class QuickSlot(
    val tool: ToolMode,
    val colorArgb: Int,
    val size: Float,
    /** Pen: the glow, its strength, the stabilisation and the width scale. */
    val neon: Boolean? = null,
    val neonStrength: Float? = null,
    val stabilization: Float? = null,
    val scale: Float? = null,
    /** Highlighter: strength, straight band, dark-page mode, zoom lock. */
    val intensity: Float? = null,
    val straight: Boolean? = null,
    val inverse: Boolean? = null,
    val zoomLock: Boolean? = null
)

fun defaultQuickSlots(): List<QuickSlot> = listOf(
    QuickSlot(ToolMode.BALLPOINT, 0xFF1A1A1A.toInt(), 4.5f),
    QuickSlot(ToolMode.BALLPOINT, 0xFFD32F2F.toInt(), 4.5f),
    QuickSlot(ToolMode.HIGHLIGHTER, 0xFFFFEB3B.toInt(), 18f),
    QuickSlot(ToolMode.ERASER, 0xFF000000.toInt(), 40f),
    QuickSlot(ToolMode.LASER, 0xFFFF1744.toInt(), 0f)
)

/** Switches to the slot's tool and applies its color, size and its own settings. */
fun ToolState.withSlot(slot: QuickSlot): ToolState = when (slot.tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN ->
        copy(
            mode = slot.tool,
            penColorArgb = slot.colorArgb,
            penWidth = slot.size,
            penNeon = slot.neon ?: penNeon,
            penNeonStrength = slot.neonStrength ?: penNeonStrength,
            penStabilization = slot.stabilization ?: penStabilization,
            penScale = slot.scale ?: penScale
        )
    ToolMode.HIGHLIGHTER ->
        copy(
            mode = slot.tool,
            highlighterColorArgb = slot.colorArgb,
            highlighterWidth = slot.size,
            highlighterIntensity = slot.intensity ?: highlighterIntensity,
            highlighterStraight = slot.straight ?: highlighterStraight,
            highlighterInverse = slot.inverse ?: highlighterInverse,
            highlighterZoomLock = slot.zoomLock ?: highlighterZoomLock,
            highlighterStabilization = slot.stabilization ?: highlighterStabilization
        )
    ToolMode.ERASER -> copy(mode = slot.tool, eraserWidth = slot.size)
    ToolMode.LASER -> copy(mode = slot.tool, laserColorArgb = slot.colorArgb)
    ToolMode.TAPE -> copy(mode = slot.tool, tapeColorArgb = slot.colorArgb)
    ToolMode.TEXT -> copy(mode = slot.tool, textColorArgb = slot.colorArgb, textSize = slot.size)
    ToolMode.IMAGE, ToolMode.HAND -> copy(mode = slot.tool)
}

/** The tool that is active right now, as a slot (used by "use current tool" and by the plus). */
fun ToolState.toSlot(): QuickSlot = when (mode) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> QuickSlot(
        mode, penColorArgb, penWidth,
        neon = penNeon, neonStrength = penNeonStrength,
        stabilization = penStabilization, scale = penScale
    )
    ToolMode.HIGHLIGHTER -> QuickSlot(
        mode, highlighterColorArgb, highlighterWidth,
        intensity = highlighterIntensity, straight = highlighterStraight,
        inverse = highlighterInverse, zoomLock = highlighterZoomLock,
        stabilization = highlighterStabilization
    )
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
        ToolMode.BALLPOINT, ToolMode.FOUNTAIN ->
            current.colorArgb == slot.colorArgb &&
                kotlin.math.abs(current.size - slot.size) < 0.01f &&
                (slot.neon == null || slot.neon == penNeon)
        ToolMode.HIGHLIGHTER ->
            current.colorArgb == slot.colorArgb &&
                kotlin.math.abs(current.size - slot.size) < 0.01f &&
                (slot.intensity == null || kotlin.math.abs(slot.intensity - highlighterIntensity) < 0.01f)
        ToolMode.ERASER -> kotlin.math.abs(current.size - slot.size) < 0.01f
        ToolMode.LASER, ToolMode.TAPE -> current.colorArgb == slot.colorArgb
        ToolMode.TEXT -> current.colorArgb == slot.colorArgb && kotlin.math.abs(current.size - slot.size) < 0.01f
        ToolMode.IMAGE, ToolMode.HAND -> true
    }
}

/** The slot with every empty setting taken from the tool-wide values it used to follow. */
fun QuickSlot.filledFrom(toolState: ToolState): QuickSlot = when (tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> copy(
        neon = neon ?: toolState.penNeon,
        neonStrength = neonStrength ?: toolState.penNeonStrength,
        stabilization = stabilization ?: toolState.penStabilization,
        scale = scale ?: toolState.penScale
    )
    ToolMode.HIGHLIGHTER -> copy(
        intensity = intensity ?: toolState.highlighterIntensity,
        straight = straight ?: toolState.highlighterStraight,
        inverse = inverse ?: toolState.highlighterInverse,
        zoomLock = zoomLock ?: toolState.highlighterZoomLock,
        stabilization = stabilization ?: toolState.highlighterStabilization
    )
    else -> this
}
