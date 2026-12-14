package com.studynotes.app.pdf

import android.graphics.Canvas
import android.graphics.Paint
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlin.math.max
import kotlin.math.min

/**
 * One page of a document as the viewer shows it: either a page of a PDF file, or a study page made
 * inside the app (blank, ruled, squared). A document's layout is the ordered list of these, stored as
 * JSON on the document row. The PDF file itself is never rewritten: the layout only says which page
 * appears where, so annotations stay with the page they were drawn on.
 */
data class PageRef(
    val kind: String? = PDF,
    /** File this page comes from, or null when it comes from the document's own file. */
    val source: String? = null,
    /** Page number inside [source]. */
    val index: Int = 0,
    /** Study page style (see [StudyPageTemplates]) when this is a study page. */
    val template: String? = null,
    /** Study page size in PDF points. */
    val widthPt: Float = 0f,
    val heightPt: Float = 0f,
    /** The colour this study page's paper is drawn in, one of [PagePaper]; null is the white it has always had. */
    val paper: String? = null,
    /** The template's own values by parameter name, when the page has changed any of its defaults. */
    val params: Map<String, Double>? = null,
    /** A template's colour parameters by name. */
    val colors: Map<String, Int>? = null
) {
    val isTemplate: Boolean get() = kind == TEMPLATE
    val isOwnFile: Boolean get() = source.isNullOrEmpty()

    companion object {
        const val PDF = "pdf"
        const val TEMPLATE = "template"

        fun of(index: Int) = PageRef(kind = PDF, source = null, index = index)

        fun studyPage(
            style: String,
            widthPt: Float,
            heightPt: Float,
            paper: String? = null,
            params: Map<String, Double>? = null,
            colors: Map<String, Int>? = null
        ) = PageRef(
            kind = TEMPLATE,
            template = style,
            widthPt = if (widthPt > 1f) widthPt else 595f,
            heightPt = if (heightPt > 1f) heightPt else 842f,
            paper = if (paper == null || paper == PagePaper.WHITE) null else PagePaper.of(paper),
            params = params?.takeIf { it.isNotEmpty() },
            colors = colors?.takeIf { it.isNotEmpty() }
        )
    }
}

/** Reading and writing a document's page layout. */
object PageLayouts {
    private val gson = Gson()
    private val listType = object : TypeToken<List<PageRef>>() {}.type

    /** The file's own pages, in order: what a document without a stored layout looks like. */
    fun identity(pageCount: Int): List<PageRef> = List(pageCount.coerceAtLeast(0)) { PageRef.of(it) }

    /** Reads a stored layout; anything unreadable falls back to the file's own page order. */
    fun parse(json: String?, pageCount: Int): List<PageRef> {
        if (json.isNullOrBlank()) return identity(pageCount)
        val list = try {
            gson.fromJson<List<PageRef>>(json, listType)
        } catch (e: Exception) {
            null
        }
        if (list.isNullOrEmpty()) return identity(pageCount)
        val usable = list.filter { it.isTemplate || it.index >= 0 }
        return if (usable.isEmpty()) identity(pageCount) else usable
    }

    fun toJson(pages: List<PageRef>): String = gson.toJson(pages, listType)

    /** What to store for [pages]: null means "the file's own pages, in order". */
    fun toStored(pages: List<PageRef>): String? = if (isIdentity(pages)) null else toJson(pages)

    fun isIdentity(pages: List<PageRef>): Boolean = pages.withIndex().all { entry ->
        val ref = entry.value
        !ref.isTemplate && ref.isOwnFile && ref.index == entry.index
    }

    /** Files other than the document's own that the layout pulls pages from. */
    fun sources(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        val list = try {
            gson.fromJson<List<PageRef>>(json, listType)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        return list.mapNotNull { it.source }.filter { it.isNotEmpty() }.distinct()
    }
}

/**
 * The colour a study page's paper is drawn in, picked when the page is added: the white it has always
 * been, and two dark ones so a page can sit beside the app's dark chrome. The ruling and the accent
 * change with the paper, so the shape stays readable on each of them.
 */
object PagePaper {
    const val WHITE = "white"
    const val DARK = "dark"
    const val BLACK = "black"

    /** The papers the picker offers, light first. */
    val ALL = listOf(WHITE, DARK, BLACK)

    /** [id] when it names a paper, and white for null or anything older. */
    fun of(id: String?): String = if (id != null && ALL.contains(id)) id else WHITE
}

/** The colours one study page is drawn with: its paper, and the four inks that stay readable on it. */
class PaperInks(
    val paper: Int,
    val rule: Int,
    val softRule: Int,
    val dot: Int,
    val accent: Int
)

/** The colours for paper [id]. Dark papers carry a lighter ruling, so the shape reads without glare. */
fun paperInks(id: String?): PaperInks = when (PagePaper.of(id)) {
    PagePaper.BLACK -> PaperInks(
        paper = 0xFF0B0B0C.toInt(),
        rule = 0xFF5E5E66.toInt(),
        softRule = 0xFF37373C.toInt(),
        dot = 0xFF82828A.toInt(),
        accent = 0xFFE0A870.toInt()
    )
    PagePaper.DARK -> PaperInks(
        paper = 0xFF232326.toInt(),
        rule = 0xFF74747C.toInt(),
        softRule = 0xFF48484E.toInt(),
        dot = 0xFF92929A.toInt(),
        accent = 0xFFD9A06A.toInt()
    )
    else -> PaperInks(
        paper = 0xFFFFFFFF.toInt(),
        rule = 0xFFC9C4B8.toInt(),
        softRule = 0xFFDED8CA.toInt(),
        dot = 0xFFB9B2A0.toInt(),
        accent = 0xFF8C5A2B.toInt()
    )
}

/** Draws the study pages the app makes itself: the shaped pages a note is written on. */
object StudyPageTemplates {
    const val BLANK = "blank"
    const val RULED = "ruled"
    const val WIDE = "wide"
    const val GRID = "grid"
    const val DOT = "dot"
    const val CORNELL = "cornell"
    const val TWO_COL = "twocol"
    const val CHECKLIST = "checklist"

    /** Page shapes, in the order the picker shows them. */
    val PAGES = listOf(RULED, WIDE, GRID, DOT, CORNELL, TWO_COL, CHECKLIST, BLANK)

    /**
     * Covers the app draws itself. There are none: the covers are the designs imported from the
     * template files, and this stays for the callers that ask which keys are covers.
     */
    val COVERS: List<String> = emptyList()

    fun isCover(style: String?): Boolean = style != null && COVERS.contains(style)

    private val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFC9C4B8.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
    }
    private val softRule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFDED8CA.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.1f
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB9B2A0.toInt()
        style = Paint.Style.FILL
    }

    @Synchronized // Legacy shapes reuse mutable Paint objects across reader and thumbnail renders.
    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        style: String?,
        paper: String? = null,
        widthPt: Float = 595f,
        heightPt: Float = 842f,
        params: Map<String, Double>? = null,
        colors: Map<String, Int>? = null
    ) {
        // A cover carries its own artwork and colours, so it is always drawn on the white it was made on.
        val inks = paperInks(if (isCover(style)) PagePaper.WHITE else paper)
        paperPaint.color = inks.paper
        rule.color = inks.rule
        softRule.color = inks.softRule
        dotPaint.color = inks.dot
        canvas.drawRect(0f, 0f, width, height, paperPaint)
        if (width <= 1f || height <= 1f || style == null) return
        // A template the app imported or ships as a file is drawn by the template engine; the shapes
        // the app has always made are drawn by the code below, so pages made with them never change.
        if (style !in PAGES && style !in COVERS && style != BLANK) {
            com.studynotes.app.pdf.template.TemplateLibrary.paint(
                canvas = canvas,
                key = style,
                widthPx = width,
                heightPx = height,
                pageWmm = widthPt * 25.4 / 72.0,
                pageHmm = heightPt * 25.4 / 72.0,
                values = com.studynotes.app.pdf.template.TemplateValues(params.orEmpty(), colors.orEmpty()),
                ink = inks.rule,
                accent = inks.accent,
                minLinePx = max(0.7f, min(width, height) / 600f)
            )
            return
        }
        val unit = min(width, height)
        rule.strokeWidth = max(1f, unit / 420f)
        softRule.strokeWidth = max(0.8f, unit / 620f)
        val step = height / 30f
        when (style) {
            RULED -> {
                var y = step
                while (y < height - 1f) {
                    canvas.drawLine(width * 0.07f, y, width * 0.95f, y, rule)
                    y += step
                }
            }
            WIDE -> {
                val wideStep = height / 20f
                var y = wideStep
                while (y < height - 1f) {
                    canvas.drawLine(width * 0.07f, y, width * 0.95f, y, softRule)
                    y += wideStep
                }
            }
            GRID -> {
                var y = step
                while (y < height - 1f) {
                    canvas.drawLine(0f, y, width, y, softRule)
                    y += step
                }
                var x = step
                while (x < width - 1f) {
                    canvas.drawLine(x, 0f, x, height, softRule)
                    x += step
                }
            }
            DOT -> {
                val radius = max(0.7f, unit / 560f)
                var y = step
                while (y < height - 1f) {
                    var x = step
                    while (x < width - 1f) {
                        canvas.drawCircle(x, y, radius, dotPaint)
                        x += step
                    }
                    y += step
                }
            }
            CORNELL -> {
                val top = height * 0.22f
                val left = width * 0.26f
                canvas.drawLine(0f, top, width, top, rule)
                canvas.drawLine(left, top, left, height, rule)
                var y = top + step
                while (y < height - 1f) {
                    canvas.drawLine(left, y, width * 0.95f, y, softRule)
                    y += step
                }
            }
            TWO_COL -> {
                val mid = width * 0.5f
                canvas.drawLine(mid, 0f, mid, height, rule)
                var y = step
                while (y < height - 1f) {
                    canvas.drawLine(width * 0.05f, y, mid - width * 0.04f, y, softRule)
                    canvas.drawLine(mid + width * 0.04f, y, width * 0.95f, y, softRule)
                    y += step
                }
            }
            CHECKLIST -> {
                val box = unit * 0.034f
                var y = step
                while (y < height - 1f) {
                    canvas.drawRect(width * 0.07f, y - box / 2f, width * 0.07f + box, y + box / 2f, rule)
                    canvas.drawLine(width * 0.07f + box * 1.9f, y, width * 0.93f, y, softRule)
                    y += step
                }
            }
            else -> Unit
        }
    }
}
