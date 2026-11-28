package com.studynotes.app.data.model

import java.util.UUID

enum class PenType { BALLPOINT, FOUNTAIN, HIGHLIGHTER }

enum class ViewMode { GRID, LIST }

enum class EraserMode { STROKE, AREA }

enum class ToolMode { BALLPOINT, FOUNTAIN, HIGHLIGHTER, ERASER, LASER, TAPE }

/** Coordinates are normalized to the page: x and y are in 0..1 (fraction of page width/height). */
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
    val time: Long = 0L
)

/** [width] is expressed in page units where the full page width equals 1000 units. */
data class StrokeData(
    val id: String = UUID.randomUUID().toString(),
    val tool: PenType,
    val colorArgb: Int,
    val width: Float,
    val points: List<StrokePoint>
)

/** Rectangle coordinates are normalized to the page (0..1). */
data class TapeData(
    val id: String = UUID.randomUUID().toString(),
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val colorArgb: Int,
    val striped: Boolean = false
)

data class PageAnnotations(
    val strokes: List<StrokeData> = emptyList(),
    val tapes: List<TapeData> = emptyList()
) {
    val isEmpty: Boolean get() = strokes.isEmpty() && tapes.isEmpty()
}

data class PageSnapshot(
    val strokes: List<StrokeData>,
    val tapes: List<TapeData>
)

data class PageEditState(
    val strokes: List<StrokeData> = emptyList(),
    val tapes: List<TapeData> = emptyList(),
    val undoStack: List<PageSnapshot> = emptyList(),
    val redoStack: List<PageSnapshot> = emptyList(),
    val loaded: Boolean = false
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
}

data class ToolState(
    val mode: ToolMode = ToolMode.BALLPOINT,
    val penColorArgb: Int = 0xFF1A1A1A.toInt(),
    val penWidth: Float = 3f,
    val highlighterColorArgb: Int = 0xFFFFEB3B.toInt(),
    val highlighterWidth: Float = 18f,
    val eraserMode: EraserMode = EraserMode.STROKE,
    val eraserWidth: Float = 12f,
    val laserColorArgb: Int = 0xFFFF1744.toInt(),
    val tapeColorArgb: Int = 0xFFE53935.toInt(),
    val tapeStriped: Boolean = false,
    val palmRejection: Boolean = true,
    val studyMode: Boolean = false
)
