package com.studynotes.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.SizeF
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The pages of one open document, in the order the reader sees them.
 *
 * A document's pages are described by a [PageRef] list (see [PageLayouts]): each entry is a page of a
 * PDF file or a study page made inside the app. Rendering always goes through that list, so deleting,
 * moving or inserting pages never touches the PDF file and never disturbs the pages themselves.
 *
 * All renderer access is serialized by a mutex, page bitmaps are kept in an LRU cache bounded by
 * memory, and sharp zoomed regions are rendered on demand with [renderRegion].
 */
class PdfPageSource(
    context: Context,
    private val uri: Uri,
    private val layoutJson: String? = null
) {

    private class OpenFile(val descriptor: ParcelFileDescriptor, val renderer: PdfRenderer)

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val closeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Open files by source uri. The empty key is the document's own file. */
    private val files = HashMap<String, OpenFile>()

    @Volatile
    private var refs: List<PageRef> = emptyList()

    @Volatile
    private var sizes: List<SizeF> = emptyList()

    @Volatile
    private var closed = false

    /** Identifies the layout this source was opened with, so a changed layout is never served stale. */
    val layoutVersion: Int = (layoutJson ?: "").hashCode()

    val pageCount: Int get() = sizes.size

    private val cache = object : LruCache<String, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun open(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val own = openFile(null)
                if (own == null) {
                    releaseLocked()
                    return@withLock false
                }
                val list = PageLayouts.parse(layoutJson, own.renderer.pageCount)
                if (list.isEmpty()) {
                    releaseLocked()
                    return@withLock false
                }
                val measured = ArrayList<SizeF>(list.size)
                for (ref in list) {
                    measured.add(
                        if (ref.isTemplate) {
                            SizeF(
                                if (ref.widthPt > 1f) ref.widthPt else 595f,
                                if (ref.heightPt > 1f) ref.heightPt else 842f
                            )
                        } else {
                            val renderer = openFile(ref.source)?.renderer
                            if (renderer != null && ref.index in 0 until renderer.pageCount) {
                                renderer.openPage(ref.index).use { page ->
                                    SizeF(page.width.toFloat(), page.height.toFloat())
                                }
                            } else {
                                SizeF(595f, 842f)
                            }
                        }
                    )
                }
                refs = list
                sizes = measured
                if (closed) {
                    releaseLocked()
                    false
                } else {
                    true
                }
            } catch (e: Exception) {
                releaseLocked()
                false
            }
        }
    }

    /** Page size in PDF points. */
    fun pageSize(index: Int): SizeF = sizes.getOrNull(index) ?: SizeF(595f, 842f)

    fun cached(index: Int, widthPx: Int): Bitmap? {
        val ref = refs.getOrNull(index) ?: return null
        return cache.get(keyFor(ref, widthPx))
    }

    suspend fun renderBase(index: Int, widthPx: Int): Bitmap? {
        val ref = refs.getOrNull(index) ?: return null
        val key = keyFor(ref, widthPx)
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                cache.get(key) ?: renderLocked(ref, widthPx, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)?.also {
                    cache.put(key, it)
                }
            }
        }
    }

    /** A small page image for the page panel. Not kept in the page cache, so thumbnails never push out page bitmaps. */
    suspend fun renderThumb(index: Int, widthPx: Int): Bitmap? {
        val ref = refs.getOrNull(index) ?: return null
        return withContext(Dispatchers.IO) {
            mutex.withLock { renderLocked(ref, widthPx, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
        }
    }

    /** A page rendered for writing into an exported PDF. Not cached. */
    suspend fun renderForExport(index: Int, widthPx: Int): Bitmap? {
        val ref = refs.getOrNull(index) ?: return null
        return withContext(Dispatchers.IO) {
            mutex.withLock { renderLocked(ref, widthPx, PdfRenderer.Page.RENDER_MODE_FOR_PRINT) }
        }
    }

    /**
     * Renders a rectangular region of a page that is displayed [pageScreenWidth] pixels wide.
     * The region is given in pixels of that fully scaled page.
     */
    suspend fun renderRegion(
        index: Int,
        pageScreenWidth: Float,
        left: Int,
        top: Int,
        width: Int,
        height: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val ref = refs.getOrNull(index) ?: return@withLock null
            if (width <= 0 || height <= 0) return@withLock null
            if (ref.isTemplate) {
                return@withLock renderTemplateRegion(ref, pageScreenWidth, left, top, width, height)
            }
            val pdf = files[ref.source ?: ""]?.renderer ?: return@withLock null
            if (ref.index !in 0 until pdf.pageCount) return@withLock null
            try {
                pdf.openPage(ref.index).use { page ->
                    val scale = pageScreenWidth / page.width
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    val matrix = Matrix()
                    matrix.setScale(scale, scale)
                    matrix.postTranslate(-left.toFloat(), -top.toFloat())
                    page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            } catch (e: OutOfMemoryError) {
                cache.evictAll()
                null
            } catch (e: Exception) {
                null
            }
        }
    }

    fun close() {
        closed = true
        cache.evictAll()
        closeScope.launch {
            mutex.withLock { releaseLocked() }
        }
    }

    // ---------- Internals ----------

    private fun openFile(source: String?): OpenFile? {
        val key = source ?: ""
        files[key]?.let { return it }
        val target = if (key.isEmpty()) uri else Uri.parse(key)
        return try {
            val descriptor = appContext.contentResolver.openFileDescriptor(target, "r") ?: return null
            val renderer = try {
                PdfRenderer(descriptor)
            } catch (e: Exception) {
                descriptor.close()
                throw e
            }
            OpenFile(descriptor, renderer).also { files[key] = it }
        } catch (e: Exception) {
            null
        }
    }

    private fun renderLocked(ref: PageRef, widthPx: Int, mode: Int): Bitmap? {
        if (widthPx <= 0) return null
        if (ref.isTemplate) return renderTemplate(ref, widthPx)
        val pdf = files[ref.source ?: ""]?.renderer ?: return null
        if (ref.index !in 0 until pdf.pageCount) return null
        return try {
            pdf.openPage(ref.index).use { page ->
                val scale = widthPx.toFloat() / page.width
                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, mode)
                bitmap
            }
        } catch (e: OutOfMemoryError) {
            cache.evictAll()
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun renderTemplate(ref: PageRef, widthPx: Int): Bitmap? = try {
        val widthPt = if (ref.widthPt > 1f) ref.widthPt else 595f
        val heightPt = if (ref.heightPt > 1f) ref.heightPt else 842f
        val height = (widthPx * heightPt / widthPt).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        StudyPageTemplates.draw(Canvas(bitmap), widthPx.toFloat(), height.toFloat(), ref.template)
        bitmap
    } catch (e: OutOfMemoryError) {
        cache.evictAll()
        null
    } catch (e: Exception) {
        null
    }

    private fun renderTemplateRegion(
        ref: PageRef,
        pageScreenWidth: Float,
        left: Int,
        top: Int,
        width: Int,
        height: Int
    ): Bitmap? = try {
        val widthPt = if (ref.widthPt > 1f) ref.widthPt else 595f
        val heightPt = if (ref.heightPt > 1f) ref.heightPt else 842f
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val canvas = Canvas(bitmap)
        canvas.translate(-left.toFloat(), -top.toFloat())
        StudyPageTemplates.draw(canvas, pageScreenWidth, pageScreenWidth * heightPt / widthPt, ref.template)
        bitmap
    } catch (e: OutOfMemoryError) {
        cache.evictAll()
        null
    } catch (e: Exception) {
        null
    }

    private fun releaseLocked() {
        files.values.forEach { file ->
            runCatching { file.renderer.close() }
            runCatching { file.descriptor.close() }
        }
        files.clear()
    }

    private fun keyFor(ref: PageRef, widthPx: Int): String = if (ref.isTemplate) {
        "t:${ref.template}:${ref.widthPt}:${ref.heightPt}@$widthPx"
    } else {
        "p:${ref.source ?: ""}:${ref.index}@$widthPx"
    }

    private companion object {
        fun cacheBytes(): Int {
            val budget = Runtime.getRuntime().maxMemory() / 5L
            return budget.coerceIn(24L * 1024 * 1024, 160L * 1024 * 1024).toInt()
        }
    }
}
