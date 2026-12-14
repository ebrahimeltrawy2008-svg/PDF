package com.studynotes.app.pdf.template

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A template that is a picture, or a page of a PDF, instead of a design drawn from an `.xtemplate`
 * file. This reads such a file's shape when it is imported and draws it onto a page: the picture
 * fills the page it was made for, and sits in the middle of a page of another shape.
 *
 * The last two drawn pages are kept, so scrolling, zooming into a page or drawing a thumbnail again
 * does not decode or render the same picture over and over.
 */
object TemplateMedia {

    /** Marks the picture a page was made from. Such a page stores this in place of a template key. */
    const val PAGE_PREFIX = "img:"

    /** The picture formats a template or a page can be made of. */
    val IMAGE_TYPES = listOf("png", "jpg", "jpeg", "webp")

    /** Written beside an imported PDF: one "width,height" in points per page, so it is never opened to list it. */
    private const val PAGE_LIST = ".pages"

    /** A picture or a PDF page keeps its shape in a page as tall as A4, so the size stays a usual one. */
    private const val LONG_SIDE_PT = 842f

    private const val MAX_SIDE_PX = 2048
    private const val KEPT_PAGES = 2

    /** What to draw: a picture file, or one page of a PDF file. */
    class Source(val file: File, val page: Int, val isImage: Boolean)

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val lock = Any()
    private val cache = HashMap<String, Bitmap>()
    private val order = ArrayDeque<String>()

    fun isImage(name: String): Boolean = IMAGE_TYPES.any { name.endsWith(".$it", ignoreCase = true) }

    fun isPdf(name: String): Boolean = name.endsWith(".pdf", ignoreCase = true)

    /** True for the page list written beside an imported PDF, which is not a template itself. */
    fun isPageList(name: String): Boolean = name.endsWith(PAGE_LIST, ignoreCase = true)

    fun pageListFile(pdf: File): File = File(pdf.parentFile, pdf.name + PAGE_LIST)

    /** The key a page stores for the picture it was made from. */
    fun pageImageKey(path: String): String = PAGE_PREFIX + path

    /** The picture file a page's key names, or null when the key names a template. */
    fun pageImageFile(key: String): File? =
        if (key.startsWith(PAGE_PREFIX)) File(key.substring(PAGE_PREFIX.length)) else null

    /** The name a file goes by in the picker: its own, without the extension, with its separators opened up. */
    fun prettyName(file: File): String = file.name.substringBeforeLast('.')
        .replace('-', ' ')
        .replace('_', ' ')
        .trim()
        .ifBlank { file.name }

    /** A picture's own page shape in points: its own proportions at A4's long side. */
    fun imageSize(file: File): Pair<Float, Float>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val scale = LONG_SIDE_PT / max(bounds.outWidth, bounds.outHeight).toFloat()
        return (bounds.outWidth * scale) to (bounds.outHeight * scale)
    }

    /** Reads a PDF's page sizes in points and writes them beside it; null when the file is not a PDF. */
    fun writePageList(pdf: File): List<Pair<Float, Float>>? {
        val sizes = try {
            ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    (0 until renderer.pageCount).map { index ->
                        renderer.openPage(index).use { page -> page.width.toFloat() to page.height.toFloat() }
                    }
                }
            }
        } catch (e: Exception) {
            return null
        } catch (e: OutOfMemoryError) {
            return null
        }
        if (sizes.isEmpty()) return null
        return try {
            pageListFile(pdf).writeText(sizes.joinToString("\n") { "${it.first},${it.second}" })
            sizes
        } catch (e: Exception) {
            null
        }
    }

    /** The page sizes written beside an imported PDF, or an empty list when they were not kept. */
    fun readPageList(pdf: File): List<Pair<Float, Float>> {
        val list = pageListFile(pdf)
        if (!list.isFile) return emptyList()
        return try {
            list.readLines().mapNotNull { line ->
                val width = line.substringBefore(',').trim().toFloatOrNull()
                val height = line.substringAfter(',', "").trim().toFloatOrNull()
                if (width != null && height != null && width > 1f && height > 1f) width to height else null
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Draws [source] on a page [widthPx] by [heightPx], keeping its shape and centring it on the page. */    fun draw(canvas: Canvas, source: Source, widthPx: Float, heightPx: Float) {
        if (widthPx < 2f || heightPx < 2f) return
        val target = widthPx.roundToInt().coerceAtLeast(1)
        val key = source.file.absolutePath + "#" + source.page + "@" + target
        synchronized(lock) {
            val bitmap = cache[key] ?: render(source, target)?.also { keep(key, it) } ?: return
            if (bitmap.width <= 0 || bitmap.height <= 0) return
            val scale = min(widthPx / bitmap.width, heightPx / bitmap.height)
            val drawnWidth = bitmap.width * scale
            val drawnHeight = bitmap.height * scale
            val left = (widthPx - drawnWidth) / 2f
            val top = (heightPx - drawnHeight) / 2f
            canvas.drawBitmap(bitmap, null, RectF(left, top, left + drawnWidth, top + drawnHeight), paint)
        }
    }

    /** One page of a PDF rendered small, for the chooser that asks which page becomes the template. */
    suspend fun pdfPage(file: File, page: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        renderPdfPage(file, page, widthPx)
    }

    private fun keep(key: String, bitmap: Bitmap) {
        cache[key] = bitmap
        order.addLast(key)
        while (order.size > KEPT_PAGES) cache.remove(order.removeFirst())
    }

    private fun render(source: Source, widthPx: Int): Bitmap? = try {
        if (source.isImage) decode(source.file, widthPx) else renderPdfPage(source.file, source.page, widthPx)
    } catch (e: OutOfMemoryError) {
        null
    } catch (e: Exception) {
        null
    }

    private fun decode(file: File, widthPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= widthPx && sample < 16) sample *= 2
        var bitmap = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null
        val longest = max(bitmap.width, bitmap.height)
        if (longest > MAX_SIDE_PX) {
            val ratio = MAX_SIDE_PX.toFloat() / longest
            val smaller = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
                (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
                true
            )
            if (smaller !== bitmap) {
                bitmap.recycle()
                bitmap = smaller
            }
        }
        return bitmap
    }

    private fun renderPdfPage(file: File, index: Int, widthPx: Int): Bitmap? {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (index !in 0 until renderer.pageCount) return null
                renderer.openPage(index).use { page ->
                    val scale = widthPx.toFloat() / page.width
                    val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmap
                }
            }
        }
    }
}
