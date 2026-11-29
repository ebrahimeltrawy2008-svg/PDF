package com.studynotes.app.pdf

import android.content.Context
import android.graphics.Bitmap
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
 * Wraps a single [PdfRenderer]. All renderer access is serialized by a mutex, page bitmaps are kept in an
 * LRU cache bounded by memory, and sharp zoomed regions are rendered on demand with [renderRegion].
 */
class PdfPageSource(context: Context, private val uri: Uri) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val closeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    @Volatile
    private var sizes: List<SizeF> = emptyList()

    @Volatile
    private var closed = false

    val pageCount: Int get() = sizes.size

    private val cache = object : LruCache<String, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun open(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val fd = appContext.contentResolver.openFileDescriptor(uri, "r") ?: return@withLock false
                val pdf = try {
                    PdfRenderer(fd)
                } catch (e: Exception) {
                    fd.close()
                    throw e
                }
                descriptor = fd
                renderer = pdf
                val list = ArrayList<SizeF>(pdf.pageCount)
                for (i in 0 until pdf.pageCount) {
                    pdf.openPage(i).use { page -> list.add(SizeF(page.width.toFloat(), page.height.toFloat())) }
                }
                sizes = list
                if (closed) {
                    releaseLocked()
                    false
                } else {
                    list.isNotEmpty()
                }
            } catch (e: Exception) {
                releaseLocked()
                false
            }
        }
    }

    /** Page size in PDF points. */
    fun pageSize(index: Int): SizeF = sizes.getOrNull(index) ?: SizeF(595f, 842f)

    fun cached(index: Int, widthPx: Int): Bitmap? = cache.get(key(index, widthPx))

    suspend fun renderBase(index: Int, widthPx: Int): Bitmap? {
        val key = key(index, widthPx)
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                cache.get(key) ?: renderLocked(index, widthPx)?.also { cache.put(key, it) }
            }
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
            val pdf = renderer ?: return@withLock null
            if (index !in 0 until pdf.pageCount || width <= 0 || height <= 0) return@withLock null
            try {
                pdf.openPage(index).use { page ->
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

    private fun renderLocked(index: Int, widthPx: Int): Bitmap? {
        val pdf = renderer ?: return null
        if (index !in 0 until pdf.pageCount) return null
        return try {
            pdf.openPage(index).use { page ->
                val scale = widthPx.toFloat() / page.width
                val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        } catch (e: OutOfMemoryError) {
            cache.evictAll()
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun releaseLocked() {
        runCatching { renderer?.close() }
        runCatching { descriptor?.close() }
        renderer = null
        descriptor = null
    }

    private fun key(index: Int, widthPx: Int) = "$index@$widthPx"

    private companion object {
        fun cacheBytes(): Int {
            val budget = Runtime.getRuntime().maxMemory() / 5L
            return budget.coerceIn(24L * 1024 * 1024, 160L * 1024 * 1024).toInt()
        }
    }
}
