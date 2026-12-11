package com.studynotes.app.data.model

import java.util.UUID

enum class PenType { BALLPOINT, FOUNTAIN, HIGHLIGHTER }

enum class ViewMode { GRID, LIST }

enum class EraserMode { STROKE, AREA }

enum class ToolMode { BALLPOINT, FOUNTAIN, HIGHLIGHTER, ERASER, LASER, TAPE, TEXT, IMAGE, HAND }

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
    val points: List<StrokePoint>,
    /** Highlighter only: composite with SCREEN instead of MULTIPLY, so it lightens a dark page.
     *  Kept per stroke, like the colour, so re-tuning the tool never restyles old highlights. */
    val highlighterInverse: Boolean = false,
    /** Neon: this stroke glows. Kept per stroke, so switching neon on or off never restyles the
     *  strokes already on the page, and the glow reaches the exported PDF too. */
    val neon: Boolean = false,
    /** Neon strength 0..1: how far the halo reaches and how bright it is. Stored per stroke with
     *  [neon], so a later change of the slider never restyles what is already drawn. */
    val neonStrength: Float = 0.6f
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

/**
 * A text box. [x], [y] and [width] are normalized to the page; [size] is the font size in page units
 * where the full page width equals 1000 units.
 *
 * Every field added after the first release is a plain number or flag that reads as its default when
 * an older saved box is loaded, so boxes drawn before a field existed keep their look.
 */
data class TextData(
    val id: String = UUID.randomUUID().toString(),
    val x: Float,
    val y: Float,
    val width: Float,
    val text: String,
    val colorArgb: Int,
    val size: Float,
    /** Clockwise turn in degrees around the box's center. Older saved boxes read as 0. */
    val rotation: Float = 0f,
    /** Fill behind the text; 0 means the page shows through. */
    val backgroundArgb: Int = 0,
    /** Frame colour; 0 means no frame. */
    val borderArgb: Int = 0,
    /** Corner radius in page units (the page width is 1000). 0 is a square box. */
    val cornerRadius: Float = 0f,
    /** 0 = left, 1 = center, 2 = right. */
    val align: Int = 0,
    /** 0 = sans, 1 = serif, 2 = mono, 3 = hand. */
    val font: Int = 0,
    val bold: Boolean = false,
    val italic: Boolean = false
)

/**
 * A picture placed on a page. [path] is a private copy inside the app's storage. [x], [y] and [width] are
 * normalized to the page; [aspect] is image height divided by image width.
 *
 * [x], [y] and [width] always describe the whole picture, never the cropped part, and [aspect] is the
 * whole picture's shape. The crop is a set of fractions trimmed off each edge, so the file on disk is
 * never touched and the full picture can always be brought back.
 */
data class ImageData(
    val id: String = UUID.randomUUID().toString(),
    val path: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val aspect: Float,
    /** Clockwise turn in degrees around the picture's center. Older saved pictures read as 0. */
    val rotation: Float = 0f,
    /** Fractions of the whole picture trimmed off each edge, 0..1. 0 everywhere is the full picture. */
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 0f,
    val cropBottom: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    /** True draws the picture over the ink instead of under it. */
    val aboveInk: Boolean = false
) {
    val cropped: Boolean get() = cropLeft > 0f || cropTop > 0f || cropRight > 0f || cropBottom > 0f
}

data class PageAnnotations(
    val strokes: List<StrokeData> = emptyList(),
    val tapes: List<TapeData> = emptyList(),
    val texts: List<TextData> = emptyList(),
    val images: List<ImageData> = emptyList()
) {
    val isEmpty: Boolean get() = strokes.isEmpty() && tapes.isEmpty() && texts.isEmpty() && images.isEmpty()
}

data class PageSnapshot(
    val strokes: List<StrokeData>,
    val tapes: List<TapeData>,
    val texts: List<TextData>,
    val images: List<ImageData>
)

data class PageEditState(
    val strokes: List<StrokeData> = emptyList(),
    val tapes: List<TapeData> = emptyList(),
    val texts: List<TextData> = emptyList(),
    val images: List<ImageData> = emptyList(),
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
    val penWidth: Float = 4.5f,
    val highlighterColorArgb: Int = 0xFFFFFF00.toInt(),
    val highlighterWidth: Float = 18f,
    val highlighterStraight: Boolean = false,
    val eraserMode: EraserMode = EraserMode.STROKE,
    val eraserWidth: Float = 40f,
    val laserColorArgb: Int = 0xFFFF1744.toInt(),
    val tapeColorArgb: Int = 0xFFE53935.toInt(),
    val tapeStriped: Boolean = false,
    val textColorArgb: Int = 0xFF1A1A1A.toInt(),
    val textSize: Float = 24f,
    val palmRejection: Boolean = true,
    val zoomLocked: Boolean = false,
    val quickBarVisible: Boolean = true,
    val tabsVisible: Boolean = true,
    /** Retired: the pen no longer follows the press. Nothing sets, saves or draws with these two;
     *  they stay in the state only so its shape does not change under code that never reads them. */
    val penPressure: Boolean = true,
    val penSensitivity: Float = 0.65f,
    /** How much the stroke is smoothed while drawing, 0 = raw, 0.95 = very smooth. */
    val penStabilization: Float = 0.25f,
    /** A soft glow around the stroke. */
    val penNeon: Boolean = false,
    /** Multiplies the pen width, so the same slider covers fine and heavy writing. */
    val penScale: Float = 1f,
    /** Highlighter strength, 0.1 = a faint wash, 1 = the full marker. Folded into each new
     *  stroke's colour, so changing it never restyles highlights already on the page. */
    val highlighterIntensity: Float = 1f,
    /** Highlighter: keep the band the same thickness on screen at any zoom instead of letting it
     *  grow with the page. */
    val highlighterZoomLock: Boolean = false,
    /** Highlighter: lighten a dark page (SCREEN blend) instead of darkening a light one. */
    val highlighterInverse: Boolean = false,
    /** Highlighter: how much the band is smoothed while drawing, 0 = raw, 0.9 = very smooth.
     *  Kept apart from [penStabilization] so steadying the marker never steadies the pen. */
    val highlighterStabilization: Float = 0.25f,
    /** How far a neon stroke's halo reaches and how bright it is, 0..1. */
    val penNeonStrength: Float = 0.6f,
    /** Style every new text box starts with; the text panel edits it too. */
    val textFont: Int = 0,
    val textBold: Boolean = false,
    val textItalic: Boolean = false,
    val textAlign: Int = 0,
    val textBackgroundArgb: Int = 0,
    val textBorderArgb: Int = 0,
    val textCornerRadius: Float = 0f
)
