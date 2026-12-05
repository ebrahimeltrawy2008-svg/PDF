package com.studynotes.app.pdf

import android.graphics.Canvas
import android.graphics.Paint
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlin.math.max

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
    val heightPt: Float = 0f
) {
    val isTemplate: Boolean get() = kind == TEMPLATE
    val isOwnFile: Boolean get() = source.isNullOrEmpty()

    companion object {
        const val PDF = "pdf"
        const val TEMPLATE = "template"

        fun of(index: Int) = PageRef(kind = PDF, source = null, index = index)

        fun studyPage(style: String, widthPt: Float, heightPt: Float) = PageRef(
            kind = TEMPLATE,
            template = style,
            widthPt = if (widthPt > 1f) widthPt else 595f,
            heightPt = if (heightPt > 1f) heightPt else 842f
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

/** Draws the study pages the app makes itself. */
object StudyPageTemplates {
    const val BLANK = "blank"
    const val RULED = "ruled"
    const val GRID = "grid"

    private val paper = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFC9C4B8.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.4f
    }

    fun draw(canvas: Canvas, width: Float, height: Float, style: String?) {
        canvas.drawRect(0f, 0f, width, height, paper)
        if (width <= 1f || height <= 1f || style == null) return
        rule.strokeWidth = max(1f, width / 500f)
        val step = height / 30f
        when (style) {
            RULED -> {
                val left = width * 0.07f
                val right = width * 0.95f
                var y = step
                while (y < height - 1f) {
                    canvas.drawLine(left, y, right, y, rule)
                    y += step
                }
            }
            GRID -> {
                var y = step
                while (y < height - 1f) {
                    canvas.drawLine(0f, y, width, y, rule)
                    y += step
                }
                var x = step
                while (x < width - 1f) {
                    canvas.drawLine(x, 0f, x, height, rule)
                    x += step
                }
            }
            else -> Unit
        }
    }
}
