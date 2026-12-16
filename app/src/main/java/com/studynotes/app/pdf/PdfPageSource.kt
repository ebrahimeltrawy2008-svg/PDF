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
import kotlinx.coroutines.delay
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
 * memory, and sharp zoomed regions are rendered on demand with [renderRegion]. A page that cannot be
 * rendered at the requested size is rendered smaller rather than left blank, and a source whose files
 * were released is opened again on the next page request, so the reader never sees a white page where
 * a page should be.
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
    private var sizes: MutableList<SizeF> = mutableListOf()

    /** Guards [closed] and [generation]; never held while rendering. */
    private val stateLock = Any()

    @Volatile
    private var closed = false

    /** Bumped every time the files are released, so a late release never closes freshly opened files. */
    private var generation = 0

    /** Identifies the layout this source was opened with, so a changed layout is never served stale. */
    @Volatile
    var layoutVersion: Int = (layoutJson ?: "").hashCode()
        private set

    /** The layout the pages are read in; a reorder, a delete or an insert replaces it in place. */
    @Volatile
    private var currentLayoutJson: String? = layoutJson

    /** Size assumed for a page that has not been measured yet. */
    @Volatile
    private var fallbackSize: SizeF = SizeF(595f, 842f)

    /** Page sizes already read from the file, by page identity, so a reorder keeps them. */
    private val measuredSizes = HashMap<String, SizeF>()

    /** Which pages share each size key, so one measured page updates only its own entries. */
    private var sizeIndex: Map<String, List<Int>> = emptyMap()

    /** Goes up when a page turns out to be a different size than assumed, so the view can re-lay out. */
    @Volatile
    var sizeToken: Int = 0
        private set

    val pageCount: Int get() = sizes.size

    /** The file this source reads, so the cache can tell a new arrangement from a different file. */
    val uriString: String get() = uri.toString()

    /** True while the files are released. The reader can still use this source: it reopens on demand. */
    val isClosed: Boolean get() = synchronized(stateLock) { closed }


    suspend fun open(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { openLocked() }
    }

    /**
     * Waits until the page order in use is [token]. A page drawn before the new order is in place would
     * be the page that used to sit at that position, which is what a thumbnail built at that moment
     * would show for good.
     */
    suspend fun awaitLayout(token: Int, timeoutMs: Long = 3000L) {
        if (layoutVersion == token) return
        val deadline = android.os.SystemClock.uptimeMillis() + timeoutMs
        while (layoutVersion != token && android.os.SystemClock.uptimeMillis() < deadline) delay(16L)
    }

    /**
     * Opens the files again when something released them. Without this a page whose source was closed
     * while it was on screen (cache eviction, a tab closed, a document migrated) would stay blank for
     * good while its ink kept drawing over the empty page.
     */
    private suspend fun ensureOpen() {
        if (!isClosed) return
        mutex.withLock {
            if (!isClosed) return
            synchronized(stateLock) {
                closed = false
                generation++
            }
            openLocked()
        }
    }

    private fun openLocked(): Boolean {
        return try {
            val own = openFile(null)
            if (own == null) {
                releaseLocked()
                return false
            }
            val list = PageLayouts.parse(currentLayoutJson, own.renderer.pageCount)
            if (list.isEmpty()) {
                releaseLocked()
                return false
            }
            refs = list
            // Only the first page is measured here, to have a size to lay the document out with.
            // Every other page is measured the first time it is drawn, which is where the size is
            // actually needed: measuring all of them up front opened every page of the file before
            // the reader could show the first one, and that is what made large files slow to open.
            list.firstOrNull { !it.isTemplate && it.isOwnFile }?.let { measureLocked(it, own.renderer, silent = true) }
            list.firstOrNull { !it.isTemplate }?.let { first ->
                measuredSizes[sizeKey(first)]?.let { fallbackSize = it }
            }
            rebuildSizesLocked()
            if (isClosed) {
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

    /** Page size in PDF points. */
    fun pageSize(index: Int): SizeF = sizes.getOrNull(index) ?: SizeF(595f, 842f)

    /** Export needs the actual dimensions before allocating its output page. */
    internal suspend fun measuredPageSize(index: Int): SizeF {
        ensureOpen()
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                val ref = refs.getOrNull(index) ?: return@withLock pageSize(index)
                if (!ref.isTemplate) rendererFor(ref)?.let { measureLocked(ref, it) }
                pageSize(index)
            }
        }
    }

    /** The colour [index] is papered in: a study page's own, white for a page of a PDF file. */
    fun pagePaper(index: Int): Int {
        val ref = refs.getOrNull(index) ?: return Color.WHITE
        return if (ref.isTemplate) paperInks(ref.paper).paper else Color.WHITE
    }

    // The reader keeps this immutable order until its next layout has been published. This way
    // even a frame between the source update and the Compose update draws the old order correctly.
    internal fun pageOrder(): List<PageRef> = refs

    internal fun cached(ref: PageRef, widthPx: Int): Bitmap? = PageBitmaps.get(keyFor(ref, widthPx))

    internal fun referencePaper(ref: PageRef): Int = if (ref.isTemplate) paperInks(ref.paper).paper else Color.WHITE

    fun cached(index: Int, widthPx: Int): Bitmap? {
        val ref = refs.getOrNull(index) ?: return null
        return PageBitmaps.get(keyFor(ref, widthPx))
    }

    suspend fun renderBase(index: Int, widthPx: Int): Bitmap? {
        ensureOpen()
        val ref = refs.getOrNull(index) ?: return null
        val key = keyFor(ref, widthPx)
        PageBitmaps.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                PageBitmaps.get(key) ?: renderLocked(ref, widthPx, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)?.also {
                    PageBitmaps.put(key, it)
                }
            }
        }
    }

    /** Render the actual inserted reference, even before it has a position in the open document. */
    internal suspend fun warmStudyPage(ref: PageRef, widthPx: Int) {
        if (!ref.isTemplate || widthPx <= 0) return
        val key = keyFor(ref, widthPx)
        if (PageBitmaps.get(key) != null) return
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (PageBitmaps.get(key) == null) renderTemplate(ref, widthPx)?.let { PageBitmaps.put(key, it) }
            }
        }
    }

    /** Homescreen previews render one known reference without opening or measuring the whole layout. */
    internal suspend fun renderPreview(ref: PageRef, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (ref.isTemplate) renderTemplate(ref, widthPx)
            else rendererFor(ref)?.let { renderer ->
                if (ref.index in 0 until renderer.pageCount) {
                    renderPage(renderer, ref.index, widthPx, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                } else null
            }
        }
    }

    /** A small page image for the page panel. Not kept in the page cache, so thumbnails never push out page bitmaps. */
    suspend fun renderThumb(index: Int, widthPx: Int): Bitmap? {
        ensureOpen()
        val ref = refs.getOrNull(index) ?: return null
        return withContext(Dispatchers.IO) {
            mutex.withLock { renderLocked(ref, widthPx, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
        }
    }

    /** A page rendered for writing into an exported PDF. Not cached. */
    suspend fun renderForExport(index: Int, widthPx: Int): Bitmap? {
        ensureOpen()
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
    ): Bitmap? {
        ensureOpen()
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                val ref = refs.getOrNull(index) ?: return@withLock null
                if (width <= 0 || height <= 0) return@withLock null
                if (ref.isTemplate) {
                    return@withLock renderTemplateRegion(ref, pageScreenWidth, left, top, width, height)
                }
                val pdf = rendererFor(ref) ?: return@withLock null
                measureLocked(ref, pdf)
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
                    PageBitmaps.evictAll()
                    null
                } catch (e: Exception) {
                    null
                }
            }
        }
    }

    fun close() {
        val gen: Int
        synchronized(stateLock) {
            if (closed) return
            closed = true
            gen = ++generation
        }
        closeScope.launch {
            mutex.withLock {
                val stale = synchronized(stateLock) { generation != gen }
                if (!stale) releaseLocked()
            }
        }
    }

    /**
     * Re-reads the page order without closing the file: what a reorder, a delete, a paste or an insert
     * needs. Nothing is reopened, so the change lands immediately instead of after the file is read again.
     */
    suspend fun applyLayout(newLayoutJson: String?): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val own = files[""]?.renderer ?: return@withLock false
            val list = try {
                PageLayouts.parse(newLayoutJson, own.pageCount)
            } catch (e: Exception) {
                return@withLock false
            }
            if (list.isEmpty()) return@withLock false
            currentLayoutJson = newLayoutJson
            refs = list
            rebuildSizesLocked()
            layoutVersion = (newLayoutJson ?: "").hashCode()
            true
        }
    }

    // ---------- Internals ----------

    private fun sizeKey(ref: PageRef): String = if (ref.isTemplate) {
        "t:${ref.template}:${ref.widthPt}:${ref.heightPt}:${PagePaper.of(ref.paper)}:${ref.params.hashCode()}:${ref.colors.hashCode()}"
    } else {
        "p:${ref.source ?: ""}:${ref.index}"
    }

    private fun templateSize(ref: PageRef) = SizeF(
        if (ref.widthPt > 1f) ref.widthPt else 595f,
        if (ref.heightPt > 1f) ref.heightPt else 842f
    )

    private fun rebuildSizesLocked() {
        sizes = refs.map { ref ->
            measuredSizes[sizeKey(ref)] ?: if (ref.isTemplate) templateSize(ref) else fallbackSize
        }.toMutableList()
        val index = HashMap<String, MutableList<Int>>(refs.size)
        refs.forEachIndexed { i, ref ->
            index.getOrPut(sizeKey(ref)) { ArrayList(1) }.add(i)
        }
        sizeIndex = index
    }

    /** Reads one page's real size. Cheap once, ruinous six hundred times in a row, so it is lazy. */
    private fun measureLocked(ref: PageRef, renderer: PdfRenderer, silent: Boolean = false) {
        val key = sizeKey(ref)
        if (measuredSizes.containsKey(key)) return
        if (ref.index !in 0 until renderer.pageCount) return
        val size = try {
            renderer.openPage(ref.index).use { page -> SizeF(page.width.toFloat(), page.height.toFloat()) }
        } catch (e: Exception) {
            return
        }
        measuredSizes[key] = size
        var changed = false
        // Only the entries that carry this size are touched, so measuring a page costs the same
        // whether the document has ten pages or a thousand.
        val targets = sizeIndex[key]
        if (targets != null) {
            for (i in targets) {
                if (i >= sizes.size) continue
                val old = sizes[i]
                sizes[i] = size
                if (kotlin.math.abs(old.width - size.width) > size.width * 0.015f ||
                    kotlin.math.abs(old.height - size.height) > size.height * 0.015f
                ) {
                    changed = true
                }
            }
        }
        if (changed && !silent) sizeToken++
    }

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

    // Caller holds mutex. A reference may point to a separate PDF that has not been opened yet.
    private fun rendererFor(ref: PageRef): PdfRenderer? = openFile(ref.source)?.renderer

    private fun renderLocked(ref: PageRef, widthPx: Int, mode: Int): Bitmap? {
        if (widthPx <= 0) return null
        if (ref.isTemplate) return renderTemplate(ref, widthPx)
        val pdf = rendererFor(ref) ?: return null
        measureLocked(ref, pdf)
        if (ref.index !in 0 until pdf.pageCount) return null
        return renderPage(pdf, ref.index, widthPx, mode)
    }

    /**
     * Renders one page. If the full size does not fit in memory the page is rendered at half size
     * instead: a softer page is always better than the white page a failed render would leave.
     */
    private fun renderPage(pdf: PdfRenderer, pageIndex: Int, widthPx: Int, mode: Int): Bitmap? {
        val full = drawPage(pdf, pageIndex, widthPx, mode)
        if (full != null) return full
        val smaller = (widthPx / 2).coerceAtLeast(256)
        return if (smaller < widthPx) drawPage(pdf, pageIndex, smaller, mode) else null
    }

    private fun drawPage(pdf: PdfRenderer, pageIndex: Int, widthPx: Int, mode: Int): Bitmap? = try {
        pdf.openPage(pageIndex).use { page ->
            val scale = widthPx.toFloat() / page.width
            val height = (page.height * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, mode)
            bitmap
        }
    } catch (e: OutOfMemoryError) {
        // Free what this document holds before trying again at a smaller size.
        PageBitmaps.evictAll()
        null
    } catch (e: Exception) {
        null
    }

    private fun renderTemplate(ref: PageRef, widthPx: Int): Bitmap? = try {
        val widthPt = if (ref.widthPt > 1f) ref.widthPt else 595f
        val heightPt = if (ref.heightPt > 1f) ref.heightPt else 842f
        val height = (widthPx * heightPt / widthPt).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(paperInks(ref.paper).paper)
        StudyPageTemplates.draw(
            Canvas(bitmap), widthPx.toFloat(), height.toFloat(), ref.template, ref.paper,
            widthPt, heightPt, ref.params, ref.colors
        )
        bitmap
    } catch (e: OutOfMemoryError) {
        PageBitmaps.evictAll()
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
        bitmap.eraseColor(paperInks(ref.paper).paper)
        val canvas = Canvas(bitmap)
        canvas.translate(-left.toFloat(), -top.toFloat())
        StudyPageTemplates.draw(
            canvas, pageScreenWidth, pageScreenWidth * heightPt / widthPt, ref.template, ref.paper,
            widthPt, heightPt, ref.params, ref.colors
        )
        bitmap
    } catch (e: OutOfMemoryError) {
        PageBitmaps.evictAll()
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
        "$uri|t:${ref.template}:${ref.widthPt}:${ref.heightPt}:${PagePaper.of(ref.paper)}:${ref.params.hashCode()}:${ref.colors.hashCode()}@$widthPx"
    } else {
        "$uri|p:${ref.source ?: ""}:${ref.index}@$widthPx"
    }

}

/**
 * Every open document's rendered pages, in one bounded cache.
 *
 * One shared budget instead of one per open file: the document being read gets all of it, so the pages
 * around the reader stay rendered and are never drawn twice, while a tablet with 3 GB of memory never
 * holds more than a fixed share of the heap. Entries are keyed by file, page and size, so a page that
 * did not change is reused after a reorder or a reopen.
 */
private object PageBitmaps {
    private val cache = object : LruCache<String, Bitmap>(budgetBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, value: Bitmap) {
        cache.put(key, value)
    }

    fun evictAll() = cache.evictAll()

    private fun budgetBytes(): Int {
        // Enough for the pages around the reader (a page is roughly 8-12 MB), still a fixed share of
        // the heap so a 3 GB tablet never runs out. Three pages were not enough: the view keeps the
        // page above, the page below and the two either side of the seam, and a smaller budget made
        // them push each other out, which is what re-rendered a page over and over.
        val budget = Runtime.getRuntime().maxMemory() / 4L
        return budget.coerceIn(32L * 1024 * 1024, 96L * 1024 * 1024).toInt()
    }
}
