package com.studynotes.app.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.util.LruCache
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import com.studynotes.app.data.model.EraserMode
import com.studynotes.app.data.ImageStore
import com.studynotes.app.data.model.ImageData
import com.studynotes.app.data.model.PageEditState
import com.studynotes.app.data.model.PenType
import com.studynotes.app.data.model.StrokeData
import com.studynotes.app.data.model.StrokePoint
import com.studynotes.app.data.model.TapeData
import com.studynotes.app.data.model.TextData
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.ink.EraserLogic
import com.studynotes.app.ink.InkRenderer
import com.studynotes.app.pdf.PageRef
import com.studynotes.app.pdf.PdfPageSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Continuous-scroll PDF canvas with pinch zoom, stylus/finger ink, eraser, laser pointer and study tape.
 * Everything touch related lives here because MotionEvent exposes tool type and contact size,
 * which palm rejection needs.
 */
class DocumentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onVisiblePageChanged(page: Int)
        fun onPageNeedsData(page: Int)
        fun onStrokeCommitted(page: Int, stroke: StrokeData)
        fun onTapeCommitted(page: Int, tape: TapeData)
        fun onTapeMoved(page: Int, tape: TapeData)
        fun onErased(
            page: Int,
            removedStrokeIds: Set<String>,
            removedTapeIds: Set<String>,
            removedTextIds: Set<String>,
            removedImageIds: Set<String>,
            addedStrokes: List<StrokeData>
        )
        fun onTextRequested(page: Int, existing: TextData?, x: Float, y: Float)
        fun onTextMoved(page: Int, text: TextData)
        fun onImagePlacementRequested(page: Int, x: Float, y: Float)
        fun onImageChanged(page: Int, image: ImageData)
        fun onSelectionChanged(page: Int, kind: Int, id: String?)

        /** The selection's box moved on screen (dragged, resized, turned or zoomed); the floating bar follows it. */
        fun onSelectionFrameChanged() {}
        fun onTapeTapped(tapeId: String)
        fun onTwoFingerTap()

        /** A colour picked from the page by the eyedropper. */
        fun onColorSampled(argb: Int) {}
        fun onTemporaryToolChanged(tool: ToolMode?)
    }

    var listener: Listener? = null

    // ---------- Internal types ----------

    private enum class Mode { NONE, DRAW, SCROLL, GESTURE, BUTTON, HANDLE, CROP }
    private enum class Kind { STYLUS, FINGER, PALM }

    private class DetailTile(
        val bitmap: Bitmap,
        val zoom: Float,
        val docLeft: Float,
        val docTop: Float,
        val docRight: Float,
        val docBottom: Float
    )

    private class LaserPoint(val x: Float, val y: Float, val t: Long)

    private class EraseSession(
        val page: Int,
        strokes: List<StrokeData>,
        tapes: List<TapeData>,
        texts: List<TextData>,
        images: List<ImageData>
    ) {
        val work = ArrayList(strokes)
        val tapeWork = ArrayList(tapes)
        val textWork = ArrayList(texts)
        val imageWork = ArrayList(images)
        val originalStrokeIds: Set<String> = strokes.mapTo(HashSet()) { it.id }
        val removedStrokeIds = HashSet<String>()
        val removedTapeIds = HashSet<String>()
        val removedTextIds = HashSet<String>()
        val removedImageIds = HashSet<String>()
        val created = LinkedHashMap<String, StrokeData>()
        var lastX = Float.NaN
        var lastY = Float.NaN

        fun markRemoved(id: String) {
            if (id in originalStrokeIds) removedStrokeIds.add(id) else created.remove(id)
        }
    }

    /** Keeps a just-committed edit on screen until the ViewModel state catches up. */
    private class Pending(
        val page: Int,
        val base: PageEditState?,
        val addStrokes: List<StrokeData>,
        val addTapes: List<TapeData>,
        val replaceStrokes: List<StrokeData>?,
        val replaceTapes: List<TapeData>?,
        val replaceTexts: List<TextData>? = null,
        val replaceImages: List<ImageData>? = null
    )

    private class Selected(val page: Int, val kind: Int, val id: String)

    // ---------- Metrics ----------

    private val density = resources.displayMetrics.density
    private val pagePad = 12f * density
    private val pageGap = 12f * density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val minFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity.toFloat()
    private val maxFling = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()
    private val palmThresholdPx = 0.7f * resources.displayMetrics.xdpi

    // ---------- Document state ----------

    private var scope = newScope()
    private var source: PdfPageSource? = null
    private var pageCount = 0
    private var displayedOrder: List<PageRef> = emptyList()
    private var pageW = 0f
    private var pageHeights = FloatArray(0)
    private var pageTops = FloatArray(0)
    private var docH = 0f
    private var baseWidthPx = 0
    internal val baseRenderWidth: Int get() = baseWidthPx
    private var pendingInitialPage = -1

    // Area of the view the document may use. The toolbar sits in the reserved margin.
    private var insetL = 0
    private var insetT = 0
    private var insetR = 0
    private var insetB = 0
    private val viewL: Float get() = insetL.toFloat()
    private val viewT: Float get() = insetT.toFloat()
    private val viewR: Float get() = max(insetL + 1, width - insetR).toFloat()
    private val viewB: Float get() = max(insetT + 1, height - insetB).toFloat()
    private val viewW: Float get() = viewR - viewL
    private val viewH: Float get() = viewB - viewT

    private var zoom = 1f
    /** Lowest zoom allowed. 1 = page locked to fit-width; lower when the reader setting allows zooming out. */
    private var minZoom = 1f
    private var tx = 0f
    private var ty = 0f

    private var pages: Map<Int, PageEditState> = emptyMap()
    private var toolState = ToolState()
    private var revealed: Set<String> = emptySet()
    private var pending: Pending? = null
    private var eraseSession: EraseSession? = null
    private val requestedData = HashSet<Int>()
    private var lastReportedPage = -1

    private val ink = InkRenderer()
    private val baseJobs = HashMap<Int, Job>()

    /**
     * The last page image drawn for each page near the viewport. Keeping it means a page that the
     * shared cache dropped is still drawn from memory instead of flashing white, and it is not
     * rendered a second time while it is on screen.
     */
    private val lastBase = HashMap<Int, Bitmap>()
    private val baseAttemptAt = HashMap<Int, Long>()

    /** Which page arrangement is on screen, and which page sizes the layout was built from. */
    private var lastLayoutToken = Int.MIN_VALUE
    private var lastSizeToken = -1
    private val detailJobs = HashMap<Int, Job>()
    private val details = HashMap<Int, DetailTile>()

    // ---------- Paints ----------

    private var backgroundColor = 0xFFE6DCC4.toInt()
    private val paperPaint = Paint()
    private var paperTint = 0xFFFFF9EC.toInt()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val laserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val dst = RectF()
    private val tile = RectF()
    private val textRect = RectF()
    private val buttonRadius = 12f * density
    private val buttonTouchRadius = 22f * density
    private val buttonFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val buttonStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val eyePath = Path()
    private val btnCenter = FloatArray(2)
    private var buttonTapeId: String? = null

    // Selected text box / picture with resize handles
    private var selected: Selected? = null
    private var pendingSelectPage = -1
    private var pendingSelectId: String? = null
    private var handledSelectNonce = 0
    private var liveImage: ImageData? = null
    private var dragOrigImage: ImageData? = null
    private var handleKind = 0
    private var handleOrigText: TextData? = null
    private var handleOrigImage: ImageData? = null
    private val handleRect = RectF()
    private val selRect = RectF()
    private val selCenters = FloatArray(12)
    private val selPath = Path()
    private val handleRadius = 7f * density
    private val handleTouch = 24f * density
    private val deleteRadius = 12f * density
    private val fullRect = RectF()
    private val cropScreen = RectF()
    private val cropBand = RectF()

    // Crop mode: the whole picture is on screen and the frame inside it is what stays.
    private var cropPage = -1
    private var cropId: String? = null
    private val cropValues = FloatArray(4)
    private val cropStart = FloatArray(4)
    private var cropGrip = 0
    private var cropTouchX = 0f
    private var cropTouchY = 0f
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val selectionFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val imageCache = object : LruCache<String, Bitmap>(IMAGE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val imageLoading = HashSet<String>()
    private val imageProvider: (ImageData, Int) -> Bitmap? = { img, widthUnits -> imageFor(img, (widthUnits * zoom).toInt()) }

    // ---------- Gesture state ----------

    private val scroller = OverScroller(context)
    private var flinging = false
    private var velocityTracker: VelocityTracker? = null
    private var mode = Mode.NONE
    private var activePointerId = -1
    private var drawingKind = Kind.FINGER
    private val rejected = HashSet<Int>()
    private var lastStylusTime = 0L
    private var scrollLastX = 0f
    private var scrollLastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var moved = false
    private var gCx = 0f
    private var gCy = 0f
    private var gSpan = 0f
    private var tmpCx = 0f
    private var tmpCy = 0f
    private var tmpSpan = 0f
    private var gsCx = 0f
    private var gsCy = 0f
    private var gsSpan = 0f
    private var gestureStartTime = 0L
    private var gestureMoved = false
    private var handledJumpNonce = 0

    // ---------- Drawing state ----------

    private var activeTool = ToolMode.BALLPOINT
    private var drawPage = -1
    private val livePoints = ArrayList<StrokePoint>()
    private var liveId = ""
    private var liveStartTime = 0L
    private var liveTape: TapeData? = null
    private var liveText: TextData? = null
    private var textDragOrig: TextData? = null
    private var textDownX = 0f
    private var textDownY = 0f
    private var textMoved = false
    private var textNormX = 0f
    private var textNormY = 0f
    private var drawMoved = false
    private var lastDrawX = 0f
    private var lastDrawY = 0f
    private var temporaryEraser = false
    private val longPressRunnable = Runnable { triggerTemporaryEraser() }
    private var dragTapeOrig: TapeData? = null
    private var hiddenTextId: String? = null
    private var notifiedTx = Float.NaN
    private var notifiedTy = Float.NaN
    private var notifiedZoom = Float.NaN

    /** Called after the page moved or zoomed, so an editor placed over a text box can follow it. */
    var viewportListener: (() -> Unit)? = null
    private var tapeStartX = 0f
    private var tapeStartY = 0f
    private val laserStrokes = ArrayList<ArrayList<LaserPoint>>()
    private var laserActive: ArrayList<LaserPoint>? = null
    private var laserStopTime = 0L
    private val laserPath = Path()
    private var cursorX = 0f
    private var cursorY = 0f
    private var cursorVisible = false

    // ---------- Study tape animation ----------

    private val tapeAlphas = HashMap<String, Float>()
    private var frameDt = 16L
    private var tapeAnimating = false
    private var lastFrameTime = 0L
    private val alphaOf: (String) -> Float = { id -> tapeAlpha(id) }

    private val clearPending = Runnable {
        pending = null
        invalidate()
    }
    private val detailRunnable = Runnable { refreshDetails() }

    // =====================================================================================
    // Public API
    // =====================================================================================

    fun setColors(background: Int, pageTint: Int) {
        backgroundColor = background
        paperTint = pageTint
        bitmapPaint.colorFilter = PorterDuffColorFilter(pageTint, PorterDuff.Mode.MULTIPLY)
        invalidate()
    }

    /** While true the next tap on a page picks that pixel's colour instead of drawing or scrolling. */
    var eyedropperMode = false
        set(value) {
            field = value
            invalidate()
        }

    /** The colour of the page pixel under a screen point, or null when the point is off any page. */
    fun colorAt(sx: Float, sy: Float): Int? {
        val page = pageIndexAtDocY(docY(sy))
        if (page < 0 || page >= pageCount) return null
        val (nx, ny) = toNormalized(sx, sy, page)
        if (nx < 0f || nx > 1f || ny < 0f || ny > 1f) return null
        val bitmap = lastBase[page] ?: return null
        val x = (nx * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val y = (ny * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        return bitmap.getPixel(x, y)
    }

    fun setAllowZoomOut(allow: Boolean) {
        val newMin = if (allow) ZOOMED_OUT_MIN else MIN_ZOOM
        if (newMin == minZoom) return
        minZoom = newMin
        clampTransform()
        invalidate()
        scheduleDetail()
    }

    /** True when the point is on the empty background beside or below/above the pages (only possible when zoomed out). */
    private fun isInEmptyMargin(x: Float, y: Float): Boolean {
        if (minZoom >= 1f || zoom >= 1f) return false
        val pageLeft = tx + pagePad * zoom
        val pageRight = tx + (pagePad + pageW) * zoom
        return x < pageLeft || x > pageRight || y < ty || y > ty + docH * zoom
    }

    fun setToolState(state: ToolState) {
        if (state == toolState) return
        toolState = state
        if (state.mode != ToolMode.TEXT && state.mode != ToolMode.IMAGE && selected != null) {
            post { clearSelection() }
        }
        // Cropping only makes sense while the picture tool is the one in hand.
        if (state.mode != ToolMode.IMAGE && cropPage >= 0) post { cancelCrop() }
        invalidate()
    }

    fun setRevealedTapes(ids: Set<String>) {
        if (ids == revealed) return
        revealed = ids
        invalidate()
    }

    fun setPages(map: Map<Int, PageEditState>) {
        pages = map
        val p = pending
        if (p != null && map[p.page] !== p.base) {
            pending = null
            removeCallbacks(clearPending)
        }
        resolvePendingSelection()
        invalidate()
    }

    /** Selects a freshly added text box or picture as soon as it shows up in the page data. */
    fun setSelectRequest(page: Int, id: String?, nonce: Int) {
        if (nonce == handledSelectNonce) return
        handledSelectNonce = nonce
        pendingSelectPage = page
        pendingSelectId = id
        resolvePendingSelection()
    }

    fun setSource(newSource: PdfPageSource?, initialPage: Int, layoutToken: Int) {
        val sameSource = newSource === source
        if (sameSource && layoutToken == lastLayoutToken) return
        if (sameSource) {
            // Same file, new page arrangement: the file stays open and only the order changes, so the
            // new order shows at once instead of after the document is read again.
            lastLayoutToken = layoutToken
            lastSizeToken = newSource?.sizeToken ?: -1
            cancelJobs()
            details.clear()
            requestedData.clear()
            lastBase.clear()
            baseAttemptAt.clear()
            displayedOrder = newSource?.pageOrder().orEmpty()
            pageCount = displayedOrder.size
            pendingInitialPage = initialPage
            lastReportedPage = -1
            relayout()
            invalidate()
            return
        }
        lastLayoutToken = layoutToken
        lastSizeToken = newSource?.sizeToken ?: -1
        cancelJobs()
        details.clear()
        requestedData.clear()
        tapeAlphas.clear()
        source = newSource
        displayedOrder = newSource?.pageOrder().orEmpty()
        pageCount = displayedOrder.size
        pendingInitialPage = initialPage
        zoom = 1f
        tx = 0f
        ty = 0f
        lastReportedPage = -1
        relayout()
        invalidate()
    }

    /** Reserves screen margins (in pixels) so pages start below/beside floating toolbars. */
    fun setContentInsets(left: Int, top: Int, right: Int, bottom: Int) {
        if (left == insetL && top == insetT && right == insetR && bottom == insetB) return
        // Remember which part of which page is at the top of the viewport and put it back afterwards.
        captureAnchor()
        insetL = max(0, left)
        insetT = max(0, top)
        insetR = max(0, right)
        insetB = max(0, bottom)
        if (width > 0 && height > 0) {
            relayout()
            restoreAnchor()
            scheduleDetail()
        }
        invalidate()
    }

    fun scrollToPage(page: Int) {
        if (pageCount == 0 || pageW <= 0f) {
            pendingInitialPage = page
            return
        }
        val p = page.coerceIn(0, pageCount - 1)
        scroller.forceFinished(true)
        flinging = false
        ty = viewT - (pageTops[p] - pagePad) * zoom
        clampTransform()
        invalidate()
        scheduleDetail()
    }

    fun setJumpRequest(page: Int, nonce: Int) {
        if (nonce == handledJumpNonce) return
        handledJumpNonce = nonce
        scrollToPage(page)
    }

    // =====================================================================================
    // Lifecycle
    // =====================================================================================

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!scope.isActive) scope = newScope()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelJobs()
        removeCallbacks(detailRunnable)
        removeCallbacks(clearPending)
        scope.cancel()
        super.onDetachedFromWindow()
    }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun cancelJobs() {
        baseJobs.values.forEach { it.cancel() }
        baseJobs.clear()
        lastBase.clear()
        baseAttemptAt.clear()
        detailJobs.values.forEach { it.cancel() }
        detailJobs.clear()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // A rotation or a resize rebuilds every page's height. The scroll position is kept in
        // pixels, so without this the pages would be re-placed under an old offset and the clamp
        // below would pin the reader to whichever end the arithmetic happened to land on.
        captureAnchor()
        relayout()
        restoreAnchor()
        invalidate()
    }

    /** The page under the top of the viewport and how far into it, so a layout change can keep it. */
    private var anchorPage = -1
    private var anchorFraction = 0f

    private fun captureAnchor() {
        anchorPage = -1
        if (pageCount == 0 || pageW <= 0f || pendingInitialPage >= 0) return
        if (pageTops.size < pageCount || pageHeights.size < pageCount) return
        val docYTop = (viewT - ty) / zoom
        val p = pageIndexAtDocY(docYTop)
        if (p < 0 || p >= pageCount) return
        anchorPage = p
        anchorFraction = ((docYTop - pageTops[p]) / pageHeights[p]).coerceIn(0f, 1f)
    }

    private fun restoreAnchor() {
        val p = anchorPage
        anchorPage = -1
        if (p < 0 || p >= pageCount || pageTops.size < pageCount || pageHeights.size < pageCount) return
        val docY = pageTops[p] + anchorFraction * pageHeights[p]
        ty = viewT - docY * zoom
        clampTransform()
    }

    // =====================================================================================
    // Layout and transform
    // =====================================================================================

    private fun relayout() {
        val src = source
        val w = width - insetL - insetR
        if (src == null || w <= 0 || pageCount == 0) {
            pageW = 0f
            pageHeights = FloatArray(0)
            pageTops = FloatArray(0)
            docH = 0f
            return
        }
        val newPageW = max(1f, w - 2f * pagePad)
        if (newPageW != pageW) {
            ink.clearCache()
            details.clear()
            cancelJobs()
        }
        pageW = newPageW
        pageHeights = FloatArray(pageCount) { i ->
            val size = src.pageSize(i)
            pageW * size.height / size.width
        }
        pageTops = FloatArray(pageCount)
        var y = pagePad
        for (i in 0 until pageCount) {
            pageTops[i] = y
            y += pageHeights[i] + pageGap
        }
        docH = y - pageGap + pagePad
        // Bucketed so a changing page width does not render a new set of bitmaps for every pixel of change.
        baseWidthPx = (((pageW * 1.25f) / 128f).roundToInt() * 128).coerceIn(256, 2048)
        if (pendingInitialPage >= 0) {
            val p = pendingInitialPage.coerceIn(0, pageCount - 1)
            pendingInitialPage = -1
            zoom = 1f
            tx = viewL
            ty = viewT - (pageTops[p] - pagePad)
        }
        clampTransform()
    }

    private fun clampTransform() {
        zoom = zoom.coerceIn(minZoom, MAX_ZOOM)
        val contentW = viewW * zoom
        val contentH = docH * zoom
        tx = when {
            // Zoomed out: the page can be dragged anywhere inside the view.
            contentW < viewW - 0.5f -> tx.coerceIn(viewL, viewR - contentW)
            contentW <= viewW -> viewL + (viewW - contentW) / 2f
            else -> tx.coerceIn(viewR - contentW, viewL)
        }
        ty = if (contentH <= viewH) viewT else ty.coerceIn(viewB - contentH, viewT)
    }

    private fun docX(sx: Float) = (sx - tx) / zoom
    private fun docY(sy: Float) = (sy - ty) / zoom

    private fun pageIndexAtDocY(y: Float): Int {
        if (pageCount == 0 || pageTops.size < pageCount || pageHeights.size < pageCount) return -1
        var lo = 0
        var hi = pageCount - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (pageTops[mid] - pageGap / 2f <= y) lo = mid else hi = mid - 1
        }
        return lo
    }

    // =====================================================================================
    // Drawing
    // =====================================================================================

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(backgroundColor)
        val src = source
        if (src == null || pageCount == 0 || pageW <= 0f) return
        val sourceMatches = src.layoutVersion == lastLayoutToken
        if (sourceMatches && src.sizeToken != lastSizeToken) {
            // A page turned out to be a different size than the one assumed when the file opened.
            lastSizeToken = src.sizeToken
            post {
                if (source === src && src.layoutVersion == lastLayoutToken) {
                    relayout()
                    invalidate()
                }
            }
        }
        ink.beginFrame()
        val now = SystemClock.uptimeMillis()
        frameDt = (now - lastFrameTime).coerceIn(0L, 64L)
        lastFrameTime = now
        tapeAnimating = false

        val first = max(0, pageIndexAtDocY((viewT - ty) / zoom))
        val last = max(first, pageIndexAtDocY((viewB - ty) / zoom))
        canvas.save()
        canvas.clipRect(viewL, viewT, viewR, viewB)
        for (i in first..last) drawPage(canvas, src, i)
        drawTapeButtons(canvas, first, last)
        drawSelection(canvas, first, last)
        drawCropOverlay(canvas, first, last)
        canvas.restore()
        if (sourceMatches) {
            manageBaseJobs(src, first, last)
            reportVisiblePage()
        }
        val laserShown = drawLaser(canvas, now)
        drawEraserCursor(canvas)
        if (tapeAnimating || laserShown) postInvalidateOnAnimation()
        if (tx != notifiedTx || ty != notifiedTy || zoom != notifiedZoom) {
            notifiedTx = tx
            notifiedTy = ty
            notifiedZoom = zoom
            post { viewportListener?.invoke() }
        }
    }

    /**
     * Where a text box sits on screen, in this view's pixels: left, top, width and font size.
     * Null until the page layout is known.
     */
    fun textScreenFrame(page: Int, nx: Float, ny: Float, nWidth: Float, size: Float): FloatArray? {
        if (page < 0 || page >= pageTops.size || pageW <= 0f) return null
        val sx = pagePad * zoom + tx
        val sy = pageTops[page] * zoom + ty
        return floatArrayOf(
            sx + nx * pageW * zoom,
            sy + ny * pageHeights[page] * zoom,
            nWidth * pageW * zoom,
            size * pageW / 1000f * zoom
        )
    }

    /** Hides one text box while the user types into it in an editor laid over it. */
    fun setHiddenText(id: String?) {
        if (hiddenTextId == id) return
        hiddenTextId = id
        invalidate()
    }

    private fun drawPage(canvas: Canvas, src: PdfPageSource, i: Int) {
        val ph = pageHeights[i]
        val sx = pagePad * zoom + tx
        val sy = pageTops[i] * zoom + ty
        val sw = pageW * zoom
        val sh = ph * zoom
        dst.set(sx, sy, sx + sw, sy + sh)
        val ref = displayedOrder.getOrNull(i) ?: return
        paperPaint.color = if (ref.isTemplate) src.referencePaper(ref) else paperTint
        canvas.drawRect(dst, paperPaint)

        val bitmap = src.cached(ref, baseWidthPx) ?: lastBase[i]
        if (bitmap != null) {
            lastBase[i] = bitmap
            canvas.drawBitmap(bitmap, null, dst, bitmapPaint)
        } else if (src.layoutVersion == lastLayoutToken) {
            requestBase(src, i)
        }

        details[i]?.let { t ->
            if (abs(t.zoom - zoom) <= t.zoom * 0.02f) {
                tile.set(t.docLeft * zoom + tx, t.docTop * zoom + ty, t.docRight * zoom + tx, t.docBottom * zoom + ty)
                canvas.drawBitmap(t.bitmap, null, tile, bitmapPaint)
            }
        }

        val state = pages[i]
        if ((state == null || !state.loaded) && src.layoutVersion == lastLayoutToken) requestData(i)
        val strokes = effectiveStrokes(i, state)
        val baseTapes = effectiveTapes(i, state)
        val movingTape = dragTapeOrig
        val tapes = if (movingTape != null && liveTape != null && mode == Mode.DRAW && drawPage == i) {
            baseTapes.filter { it.id != movingTape.id }
        } else {
            baseTapes
        }
        val texts = textsForDraw(i, state)
        val images = imagesForDraw(i, state)

        canvas.save()
        canvas.clipRect(dst)
        canvas.translate(sx, sy)
        canvas.scale(zoom, zoom)
        ink.drawImages(canvas, images, pageW, ph, imageProvider, aboveInk = false)
        val liveHighlight = if (mode == Mode.DRAW && drawPage == i && activeTool == ToolMode.HIGHLIGHTER && livePoints.isNotEmpty()) {
            liveStroke()
        } else {
            null
        }
        ink.drawHighlighters(canvas, strokes, pageW, ph, liveHighlight)
        ink.drawPens(canvas, strokes, pageW, ph)
        // Tapes are drawn over both kinds of ink, so a tape hides the pen strokes under it too,
        // not only the page underneath.
        ink.drawTapes(canvas, tapes, pageW, ph, alphaOf)
        // Pictures set to sit over the ink are drawn after it and before the text boxes.
        ink.drawImages(canvas, images, pageW, ph, imageProvider, aboveInk = true)
        ink.drawTexts(canvas, texts, pageW, ph)
        if (toolState.mode == ToolMode.TEXT) ink.drawTextOutlines(canvas, texts, pageW, ph)
        if (mode == Mode.DRAW && drawPage == i) {
            if (activeTool == ToolMode.BALLPOINT || activeTool == ToolMode.FOUNTAIN) {
                if (livePoints.isNotEmpty()) ink.drawLive(canvas, liveStroke(), pageW, ph)
            } else if (activeTool == ToolMode.TAPE) {
                liveTape?.let { ink.drawTapes(canvas, listOf(it), pageW, ph) { id -> if (dragTapeOrig != null) tapeAlpha(id) else 0.9f } }
            }
        }
        canvas.restore()
    }

    private fun effectiveStrokes(i: Int, state: PageEditState?): List<StrokeData> {
        val session = eraseSession
        if (session != null && session.page == i) return session.work
        val p = pending
        if (p != null && p.page == i) return p.replaceStrokes ?: (state?.strokes.orEmpty() + p.addStrokes)
        return state?.strokes ?: emptyList()
    }

    private fun effectiveTapes(i: Int, state: PageEditState?): List<TapeData> {
        val session = eraseSession
        if (session != null && session.page == i) return session.tapeWork
        val p = pending
        if (p != null && p.page == i) return p.replaceTapes ?: (state?.tapes.orEmpty() + p.addTapes)
        return state?.tapes ?: emptyList()
    }

    private fun effectiveTexts(i: Int, state: PageEditState?): List<TextData> {
        val session = eraseSession
        if (session != null && session.page == i) return session.textWork
        val p = pending
        if (p != null && p.page == i) return p.replaceTexts ?: (state?.texts ?: emptyList())
        return state?.texts ?: emptyList()
    }

    private fun effectiveImages(i: Int, state: PageEditState?): List<ImageData> {
        val session = eraseSession
        if (session != null && session.page == i) return session.imageWork
        val p = pending
        if (p != null && p.page == i) return p.replaceImages ?: (state?.images ?: emptyList())
        return state?.images ?: emptyList()
    }

    private fun imagesForDraw(i: Int, state: PageEditState?): List<ImageData> {
        val base = effectiveImages(i, state)
        val live = liveImage ?: return base
        val page = if (mode == Mode.HANDLE) selected?.page ?: -1 else drawPage
        if (page != i) return base
        return base.map { if (it.id == live.id) live else it }
    }

    private fun textsForDraw(i: Int, state: PageEditState?): List<TextData> {
        val hidden = hiddenTextId
        val base = if (hidden == null) effectiveTexts(i, state) else effectiveTexts(i, state).filter { it.id != hidden }
        val live = liveText
        if (live == null) return base
        val page = if (mode == Mode.HANDLE) selected?.page ?: -1 else drawPage
        if (page != i) return base
        return base.map { if (it.id == live.id) live else it }
    }

    private fun tapeAlpha(id: String): Float {
        val target = if (id in revealed) 0f else 1f
        val current = tapeAlphas[id] ?: target
        val step = frameDt / TAPE_ANIM_MS
        val next = when {
            current < target -> min(target, current + step)
            current > target -> max(target, current - step)
            else -> current
        }
        tapeAlphas[id] = next
        if (next != target) tapeAnimating = true
        return next * next * (3f - 2f * next)
    }

    private fun liveStroke(): StrokeData {
        val tool = when (activeTool) {
            ToolMode.FOUNTAIN -> PenType.FOUNTAIN
            ToolMode.HIGHLIGHTER -> PenType.HIGHLIGHTER
            else -> PenType.BALLPOINT
        }
        val highlighter = tool == PenType.HIGHLIGHTER
        return StrokeData(
            id = liveId,
            tool = tool,
            colorArgb = if (highlighter) highlighterInk() else toolState.penColorArgb,
            width = if (highlighter) highlighterBandWidth()
            else toolState.penWidth * toolState.penScale.coerceIn(0.4f, 3f),
            points = if (highlighter && toolState.highlighterStraight) straightPoints() else livePoints,
            highlighterInverse = highlighter && toolState.highlighterInverse,
            // The glow belongs to the pen. The highlighter is a band of colour on the page and never
            // glows, whatever the pen's own setting says.
            neon = !highlighter && toolState.penNeon,
            neonStrength = if (highlighter) 0f else toolState.penNeonStrength
        )
    }

    /**
     * The highlighter's colour with its intensity folded into the alpha, so every stroke keeps the
     * strength it was drawn at and changing the slider never restyles what is already on the page.
     */
    private fun highlighterInk(): Int {
        val a = (toolState.highlighterIntensity.coerceIn(0.1f, 1f) * 255f).roundToInt().coerceIn(16, 255)
        return (a shl 24) or (toolState.highlighterColorArgb and 0xFFFFFF)
    }

    /** The band's width in page units; with the zoom lock on it is divided by the zoom, so it keeps
     *  the same thickness on screen however far the page is zoomed in. */
    private fun highlighterBandWidth(): Float {
        val w = toolState.highlighterWidth
        return if (toolState.highlighterZoomLock) w / zoom.coerceAtLeast(0.1f) else w
    }

    /** First and last touch point only; nearly horizontal lines snap to perfectly horizontal. */
    private fun straightPoints(): List<StrokePoint> {
        if (livePoints.size < 2) return livePoints
        val a = livePoints.first()
        val b = livePoints.last()
        val ph = pageHeights.getOrNull(drawPage) ?: return listOf(a, b)
        val dx = abs(b.x - a.x) * pageW
        val dy = abs(b.y - a.y) * ph
        val endY = if (dx > 0f && dy < dx * 0.15f) a.y else b.y
        return listOf(a, b.copy(y = endY))
    }

    /**
     * The whole laser drawing stays on screen while you write. Once you stop (lift the finger) it holds for a
     * moment and then fades out together. Starting a new stroke brings everything back to full strength.
     */
    private fun drawLaser(canvas: Canvas, now: Long): Boolean {
        if (laserStrokes.isEmpty()) return false
        val writing = laserActive != null
        var alpha = 1f
        if (!writing) {
            val sinceStop = now - laserStopTime
            if (sinceStop > LASER_HOLD_MS) {
                val fade = 1f - (sinceStop - LASER_HOLD_MS).toFloat() / LASER_FADE_MS
                if (fade <= 0f) {
                    laserStrokes.clear()
                    return false
                }
                alpha = fade * fade * (3f - 2f * fade)
            }
        }
        val base = 6f * density
        val color = toolState.laserColorArgb
        for (stroke in laserStrokes) {
            if (stroke.isEmpty()) continue
            if (stroke.size == 1) {
                val p = stroke[0]
                laserPaint.style = Paint.Style.FILL
                laserPaint.color = color
                laserPaint.alpha = (alpha * 60f).toInt()
                canvas.drawCircle(p.x, p.y, base * 1.8f, laserPaint)
                laserPaint.alpha = (alpha * 200f).toInt()
                canvas.drawCircle(p.x, p.y, base * 0.9f, laserPaint)
                laserPaint.color = 0xFFFFFFFF.toInt()
                laserPaint.alpha = (alpha * 240f).toInt()
                canvas.drawCircle(p.x, p.y, base * 0.4f, laserPaint)
                continue
            }
            buildLaserPath(stroke)
            strokeLaserPath(canvas, base * 3.2f, color, 0.10f * alpha)
            strokeLaserPath(canvas, base * 2.0f, color, 0.22f * alpha)
            strokeLaserPath(canvas, base * 1.2f, color, 0.60f * alpha)
            strokeLaserPath(canvas, base * 0.5f, 0xFFFFFFFF.toInt(), 0.95f * alpha)
        }
        val head = laserActive?.lastOrNull()
        if (head != null) {
            laserPaint.style = Paint.Style.FILL
            laserPaint.color = color
            laserPaint.alpha = 40
            canvas.drawCircle(head.x, head.y, base * 2.2f, laserPaint)
            laserPaint.alpha = 140
            canvas.drawCircle(head.x, head.y, base * 1.1f, laserPaint)
            laserPaint.color = 0xFFFFFFFF.toInt()
            laserPaint.alpha = 235
            canvas.drawCircle(head.x, head.y, base * 0.45f, laserPaint)
        }
        laserPaint.style = Paint.Style.STROKE
        return true
    }

    /** One smooth path through the whole stroke (midpoint quadratic segments), like the pens. */
    private fun buildLaserPath(points: List<LaserPoint>) {
        val path = laserPath
        path.rewind()
        val n = points.size
        path.moveTo(points[0].x, points[0].y)
        if (n == 2) {
            path.lineTo(points[1].x, points[1].y)
            return
        }
        for (i in 1 until n - 1) {
            val a = points[i]
            val b = points[i + 1]
            path.quadTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
        }
        path.lineTo(points[n - 1].x, points[n - 1].y)
    }

    private fun strokeLaserPath(canvas: Canvas, width: Float, color: Int, alpha: Float) {
        laserPaint.style = Paint.Style.STROKE
        laserPaint.strokeCap = Paint.Cap.ROUND
        laserPaint.strokeJoin = Paint.Join.ROUND
        laserPaint.strokeWidth = width
        laserPaint.color = color
        laserPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawPath(laserPath, laserPaint)
    }

    private fun drawEraserCursor(canvas: Canvas) {
        if (!cursorVisible) return
        val radius = toolState.eraserWidth * (pageW / 1000f) / 2f * zoom
        cursorPaint.color = 0xCC000000.toInt()
        canvas.drawCircle(cursorX, cursorY, radius, cursorPaint)
        cursorPaint.color = 0xCCFFFFFF.toInt()
        canvas.drawCircle(cursorX, cursorY, radius - cursorPaint.strokeWidth, cursorPaint)
    }

    private fun reportVisiblePage() {
        val center = pageIndexAtDocY(((viewT + viewB) / 2f - ty) / zoom)
        if (center >= 0 && center != lastReportedPage) {
            lastReportedPage = center
            val token = lastLayoutToken
            post { if (token == lastLayoutToken && source?.layoutVersion == token) listener?.onVisiblePageChanged(center) }
        }
    }

    private fun requestData(page: Int) {
        if (requestedData.add(page)) {
            val token = lastLayoutToken
            post { if (token == lastLayoutToken && source?.layoutVersion == token) listener?.onPageNeedsData(page) }
        }
    }

    // =====================================================================================
    // Bitmap jobs
    // =====================================================================================

    private fun requestBase(src: PdfPageSource, i: Int) {
        if (baseJobs[i]?.isActive == true) return
        // A page that cannot be rendered is not retried on every frame: that loop is what made a page
        // flicker white over and over while the reader sat between two pages.
        val now = SystemClock.uptimeMillis()
        if (now - (baseAttemptAt[i] ?: 0L) < 250L) return
        baseAttemptAt[i] = now
        val width = baseWidthPx
        baseJobs[i] = scope.launch {
            src.renderBase(i, width)
            invalidate()
        }
    }

    private fun manageBaseJobs(src: PdfPageSource, first: Int, last: Int) {
        val iterator = baseJobs.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key < first - 2 || entry.key > last + 2) {
                entry.value.cancel()
                iterator.remove()
            } else if (!entry.value.isActive) {
                iterator.remove()
            }
        }
        // Pages far from the viewport are let go, so memory follows the reader.
        lastBase.keys.filter { it < first - 1 || it > last + 1 }.forEach { lastBase.remove(it) }
        baseAttemptAt.keys.filter { it < first - 3 || it > last + 3 }.forEach { baseAttemptAt.remove(it) }
        val lo = max(0, first - 1)
        val hi = min(pageCount - 1, last + 1)
        for (p in lo..hi) {
            // A page already on screen is not rendered again.
            if (lastBase[p] == null && src.cached(p, baseWidthPx) == null) requestBase(src, p)
        }
    }

    private fun scheduleDetail() {
        removeCallbacks(detailRunnable)
        postDelayed(detailRunnable, 140L)
    }

    private fun refreshDetails() {
        val src = source ?: return
        if (src.layoutVersion != lastLayoutToken) return
        if (pageW <= 0f || pageCount == 0) return
        if (zoom < DETAIL_MIN_ZOOM) {
            details.clear()
            detailJobs.values.forEach { it.cancel() }
            detailJobs.clear()
            invalidate()
            return
        }
        val first = max(0, pageIndexAtDocY((viewT - ty) / zoom))
        val last = max(first, pageIndexAtDocY((viewB - ty) / zoom))
        val tileIter = details.keys.iterator()
        while (tileIter.hasNext()) {
            val key = tileIter.next()
            if (key < first - 1 || key > last + 1) tileIter.remove()
        }
        for (i in first..last) {
            val sx = pagePad * zoom + tx
            val sy = pageTops[i] * zoom + ty
            val sw = pageW * zoom
            val sh = pageHeights[i] * zoom
            val visL = max(0f, viewL - sx)
            val visT = max(0f, viewT - sy)
            val visR = min(sw, viewR - sx)
            val visB = min(sh, viewB - sy)
            if (visR - visL < 8f || visB - visT < 8f) continue

            val existing = details[i]
            if (existing != null && abs(existing.zoom - zoom) <= existing.zoom * 0.02f) {
                val tl = (existing.docLeft - pagePad) * zoom
                val tt = (existing.docTop - pageTops[i]) * zoom
                val tr = (existing.docRight - pagePad) * zoom
                val tb = (existing.docBottom - pageTops[i]) * zoom
                if (tl <= visL + 1f && tt <= visT + 1f && tr >= visR - 1f && tb >= visB - 1f) continue
            }

            val margin = 0.12f * max(width, height)
            var l = max(0f, visL - margin).toInt()
            var t = max(0f, visT - margin).toInt()
            var r = min(sw, visR + margin).toInt()
            var b = min(sh, visB + margin).toInt()
            if ((r - l).toLong() * (b - t) > MAX_TILE_PIXELS) {
                l = visL.toInt()
                t = visT.toInt()
                r = ceil(visR).toInt()
                b = ceil(visB).toInt()
            }
            if (r - l < 2 || b - t < 2) continue

            val zoomAt = zoom
            val pageScreenW = sw
            val left = l
            val top = t
            val right = r
            val bottom = b
            val pageTop = pageTops[i]
            detailJobs[i]?.cancel()
            detailJobs[i] = scope.launch {
                val bmp = src.renderRegion(i, pageScreenW, left, top, right - left, bottom - top) ?: return@launch
                if (source !== src || abs(zoom - zoomAt) > zoomAt * 0.02f) return@launch
                details[i] = DetailTile(
                    bitmap = bmp,
                    zoom = zoomAt,
                    docLeft = pagePad + left / zoomAt,
                    docTop = pageTop + top / zoomAt,
                    docRight = pagePad + right / zoomAt,
                    docBottom = pageTop + bottom / zoomAt
                )
                invalidate()
            }
        }
    }

    // =====================================================================================
    // Touch handling
    // =====================================================================================

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onFirstPointerDown(event)
            }
            MotionEvent.ACTION_POINTER_DOWN -> onExtraPointerDown(event)
            MotionEvent.ACTION_MOVE -> onMove(event)
            MotionEvent.ACTION_POINTER_UP -> onExtraPointerUp(event)
            MotionEvent.ACTION_UP -> onUp(event, false)
            MotionEvent.ACTION_CANCEL -> onUp(event, true)
        }
        return true
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        val type = event.getToolType(0)
        if (type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER) {
            lastStylusTime = SystemClock.uptimeMillis()
        }
        return super.onHoverEvent(event)
    }

    private fun classify(event: MotionEvent, index: Int): Kind {
        return when (event.getToolType(index)) {
            MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER, MotionEvent.TOOL_TYPE_MOUSE -> {
                lastStylusTime = SystemClock.uptimeMillis()
                Kind.STYLUS
            }
            else -> if (toolState.palmRejection && event.getTouchMajor(index) > palmThresholdPx) Kind.PALM else Kind.FINGER
        }
    }

    private fun canDraw(kind: Kind): Boolean {
        if (toolState.mode == ToolMode.HAND) return false
        return when (kind) {
            Kind.STYLUS -> true
            Kind.PALM -> false
            Kind.FINGER -> !toolState.palmRejection || SystemClock.uptimeMillis() - lastStylusTime > STYLUS_GRACE_MS
        }
    }

    private fun fingerIndices(event: MotionEvent): List<Int> {
        val out = ArrayList<Int>(event.pointerCount)
        for (i in 0 until event.pointerCount) {
            if (event.getPointerId(i) !in rejected && event.getToolType(i) == MotionEvent.TOOL_TYPE_FINGER) out.add(i)
        }
        return out
    }

    private fun onFirstPointerDown(event: MotionEvent) {
        if (mode == Mode.DRAW) cancelDrawing()
        scroller.forceFinished(true)
        flinging = false
        removeCallbacks(detailRunnable)
        rejected.clear()
        velocityTracker?.recycle()
        velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
        mode = Mode.NONE
        val id = event.getPointerId(0)
        val kind = classify(event, 0)
        if (kind == Kind.PALM) {
            rejected.add(id)
            return
        }
        if (cropPage >= 0 && beginCropTouch(event)) return
        if (eyedropperMode) {
            val sampled = colorAt(event.getX(0), event.getY(0))
            eyedropperMode = false
            if (sampled != null) listener?.onColorSampled(sampled)
            return
        }
        val handle = selectionHandleAt(event.getX(0), event.getY(0))
        if (handle != 0) {
            beginHandle(handle, event)
            return
        }
        val buttonId = tapeButtonAt(event.getX(0), event.getY(0))
        if (buttonId != null) {
            mode = Mode.BUTTON
            buttonTapeId = buttonId
            activePointerId = id
            downX = event.getX(0)
            downY = event.getY(0)
            moved = false
            return
        }
        // Empty space beside a zoomed-out page: one finger always moves the page, whatever tool is active.
        if (isInEmptyMargin(event.getX(0), event.getY(0))) {
            startScroll(event, 0)
            return
        }
        if (canDraw(kind)) startDrawing(event, 0, kind) else startScroll(event, 0)
    }

    private fun onExtraPointerDown(event: MotionEvent) {
        val idx = event.actionIndex
        val id = event.getPointerId(idx)
        val kind = classify(event, idx)
        if (kind == Kind.PALM) {
            rejected.add(id)
            return
        }
        when (mode) {
            Mode.DRAW -> when {
                kind == Kind.STYLUS && drawingKind != Kind.STYLUS -> {
                    cancelDrawing()
                    if (canDraw(kind)) startDrawing(event, idx, kind) else startScroll(event, idx)
                }
                kind == Kind.FINGER && drawingKind != Kind.STYLUS -> {
                    cancelDrawing()
                    startGesture(event)
                }
                else -> rejected.add(id)
            }
            Mode.NONE -> when {
                kind == Kind.STYLUS -> if (canDraw(kind)) startDrawing(event, idx, kind) else startScroll(event, idx)
                fingerIndices(event).size >= 2 -> startGesture(event)
                canDraw(kind) -> startDrawing(event, idx, kind)
                else -> startScroll(event, idx)
            }
            Mode.SCROLL -> if (kind == Kind.FINGER && fingerIndices(event).size >= 2) startGesture(event) else rejected.add(id)
            Mode.GESTURE -> if (kind == Kind.FINGER) computeGesture(event, -1).also { if (it) setGestureBaseline() } else rejected.add(id)
            Mode.BUTTON -> rejected.add(id)
            Mode.HANDLE -> rejected.add(id)
            Mode.CROP -> rejected.add(id)
        }
    }

    private fun onMove(event: MotionEvent) {
        when (mode) {
            Mode.DRAW -> {
                val idx = event.findPointerIndex(activePointerId)
                if (idx < 0) return
                for (h in 0 until event.historySize) {
                    handleDrawSample(
                        event.getHistoricalX(idx, h),
                        event.getHistoricalY(idx, h),
                        event.getHistoricalPressure(idx, h),
                        event.getHistoricalEventTime(h)
                    )
                }
                handleDrawSample(event.getX(idx), event.getY(idx), event.getPressure(idx), event.eventTime)
                invalidate()
            }
            Mode.SCROLL -> {
                velocityTracker?.addMovement(event)
                val idx = event.findPointerIndex(activePointerId)
                if (idx < 0) return
                val x = event.getX(idx)
                val y = event.getY(idx)
                if (!moved && hypot(x - downX, y - downY) > touchSlop) moved = true
                if (moved) {
                    tx += x - scrollLastX
                    ty += y - scrollLastY
                    clampTransform()
                    invalidate()
                }
                scrollLastX = x
                scrollLastY = y
            }
            Mode.GESTURE -> updateGesture(event)
            Mode.BUTTON -> {
                val idx = event.findPointerIndex(activePointerId)
                if (idx >= 0 && hypot(event.getX(idx) - downX, event.getY(idx) - downY) > touchSlop) moved = true
            }
            Mode.HANDLE -> onHandleMove(event)
            Mode.CROP -> onCropMove(event)
            Mode.NONE -> Unit
        }
    }

    private fun onExtraPointerUp(event: MotionEvent) {
        val idx = event.actionIndex
        val id = event.getPointerId(idx)
        if (rejected.remove(id)) return
        when (mode) {
            Mode.DRAW -> if (id == activePointerId) finishDrawing(true)
            Mode.GESTURE -> {
                val remaining = fingerIndices(event).filter { it != idx }
                if (remaining.size < 2 && !gestureMoved &&
                    event.eventTime - gestureStartTime < TWO_FINGER_TAP_MS &&
                    SystemClock.uptimeMillis() - lastStylusTime < STYLUS_SESSION_MS
                ) {
                    gestureMoved = true
                    listener?.onTwoFingerTap()
                }
                when {
                    remaining.size >= 2 -> if (computeGesture(event, idx)) setGestureBaseline()
                    remaining.size == 1 -> switchToScroll(event, remaining[0])
                    else -> mode = Mode.NONE
                }
            }
            Mode.SCROLL -> if (id == activePointerId) {
                val remaining = fingerIndices(event).filter { it != idx }
                if (remaining.isNotEmpty()) switchToScroll(event, remaining[0]) else mode = Mode.NONE
            }
            Mode.BUTTON -> if (id == activePointerId) mode = Mode.NONE
            Mode.HANDLE -> if (id == activePointerId) finishHandle(false)
            Mode.CROP -> if (id == activePointerId) mode = Mode.NONE
            Mode.NONE -> Unit
        }
    }

    private fun onUp(event: MotionEvent, cancelled: Boolean) {
        when (mode) {
            Mode.DRAW -> finishDrawing(!cancelled)
            Mode.HANDLE -> finishHandle(!cancelled)
            Mode.CROP -> {
                cropGrip = 0
                listener?.onSelectionFrameChanged()
            }
            Mode.BUTTON -> {
                val id = buttonTapeId
                if (!cancelled && !moved && id != null) listener?.onTapeTapped(id)
            }
            Mode.SCROLL -> if (!cancelled) {
                velocityTracker?.addMovement(event)
                if (!moved && event.eventTime - downTime < TAP_TIMEOUT_MS) {
                    // A tap does nothing by itself; the tape buttons handle their own presses.
                } else {
                    velocityTracker?.computeCurrentVelocity(1000, maxFling)
                    fling(velocityTracker?.xVelocity ?: 0f, velocityTracker?.yVelocity ?: 0f)
                }
            }
            else -> Unit
        }
        mode = Mode.NONE
        activePointerId = -1
        rejected.clear()
        velocityTracker?.recycle()
        velocityTracker = null
        if (!flinging) scheduleDetail()
    }

    // ---------- Scroll / fling / zoom ----------

    private fun startScroll(event: MotionEvent, idx: Int) {
        mode = Mode.SCROLL
        activePointerId = event.getPointerId(idx)
        scrollLastX = event.getX(idx)
        scrollLastY = event.getY(idx)
        downX = scrollLastX
        downY = scrollLastY
        downTime = event.eventTime
        moved = false
    }

    private fun switchToScroll(event: MotionEvent, idx: Int) {
        mode = Mode.SCROLL
        activePointerId = event.getPointerId(idx)
        scrollLastX = event.getX(idx)
        scrollLastY = event.getY(idx)
        moved = true
    }

    private fun startGesture(event: MotionEvent) {
        scroller.forceFinished(true)
        flinging = false
        if (computeGesture(event, -1)) {
            mode = Mode.GESTURE
            setGestureBaseline()
            gsCx = tmpCx
            gsCy = tmpCy
            gsSpan = tmpSpan
            gestureStartTime = event.eventTime
            gestureMoved = false
        } else {
            startScroll(event, event.actionIndex)
        }
    }

    private fun computeGesture(event: MotionEvent, exclude: Int): Boolean {
        val indices = fingerIndices(event).filter { it != exclude }
        if (indices.size < 2) return false
        var sx = 0f
        var sy = 0f
        for (i in indices) {
            sx += event.getX(i)
            sy += event.getY(i)
        }
        val cx = sx / indices.size
        val cy = sy / indices.size
        var d = 0f
        for (i in indices) d += hypot(event.getX(i) - cx, event.getY(i) - cy)
        tmpCx = cx
        tmpCy = cy
        tmpSpan = d / indices.size
        return true
    }

    private fun setGestureBaseline() {
        gCx = tmpCx
        gCy = tmpCy
        gSpan = tmpSpan
    }

    private fun updateGesture(event: MotionEvent) {
        if (!computeGesture(event, -1)) return
        if (hypot(tmpCx - gsCx, tmpCy - gsCy) > touchSlop * 1.5f || abs(tmpSpan - gsSpan) > touchSlop * 1.5f) {
            gestureMoved = true
        }
        if (gSpan > 1f && !toolState.zoomLocked) {
            val docXAtFocus = (gCx - tx) / zoom
            val docYAtFocus = (gCy - ty) / zoom
            zoom = (zoom * tmpSpan / gSpan).coerceIn(minZoom, MAX_ZOOM)
            tx = tmpCx - docXAtFocus * zoom
            ty = tmpCy - docYAtFocus * zoom
        } else {
            tx += tmpCx - gCx
            ty += tmpCy - gCy
        }
        clampTransform()
        setGestureBaseline()
        invalidate()
    }

    private fun fling(vx: Float, vy: Float) {
        if (hypot(vx, vy) < minFling) return
        val contentW = viewW * zoom
        val contentH = docH * zoom
        val minX = if (contentW <= viewW) viewL.roundToInt() else (viewR - contentW).roundToInt()
        val maxX = if (contentW <= viewW) (viewR - contentW).roundToInt() else viewL.roundToInt()
        val minY = if (contentH <= viewH) viewT.roundToInt() else (viewB - contentH).roundToInt()
        val maxY = viewT.roundToInt()
        scroller.fling(tx.roundToInt(), ty.roundToInt(), vx.roundToInt(), vy.roundToInt(), minX, maxX, minY, maxY)
        flinging = true
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            tx = scroller.currX.toFloat()
            ty = scroller.currY.toFloat()
            clampTransform()
            postInvalidateOnAnimation()
        } else if (flinging) {
            flinging = false
            scheduleDetail()
        }
    }

    // ---------- Drawing gestures ----------

    private fun startDrawing(event: MotionEvent, idx: Int, kind: Kind) {
        val x = event.getX(idx)
        val y = event.getY(idx)
        val tool = if (event.getToolType(idx) == MotionEvent.TOOL_TYPE_ERASER) ToolMode.ERASER else toolState.mode
        if (x < viewL || x > viewR || y < viewT || y > viewB) return
        scroller.forceFinished(true)
        flinging = false

        if (tool == ToolMode.LASER) {
            activeTool = tool
            drawingKind = kind
            activePointerId = event.getPointerId(idx)
            mode = Mode.DRAW
            drawPage = -1
            beginLaserStroke(x, y)
            invalidate()
            return
        }

        val page = pageIndexAtDocY(docY(y))
        val state = if (page >= 0) pages[page] else null
        if (page < 0 || state == null || !state.loaded) {
            if (page >= 0) requestData(page)
            startScroll(event, idx)
            return
        }

        activeTool = tool
        drawingKind = kind
        activePointerId = event.getPointerId(idx)
        drawPage = page
        mode = Mode.DRAW
        downX = x
        downY = y
        lastDrawX = x
        lastDrawY = y
        drawMoved = false
        temporaryEraser = false
        removeCallbacks(longPressRunnable)
        if (kind == Kind.FINGER && (tool == ToolMode.BALLPOINT || tool == ToolMode.FOUNTAIN ||
                tool == ToolMode.HIGHLIGHTER || tool == ToolMode.TAPE)
        ) {
            postDelayed(longPressRunnable, LONG_PRESS_MS)
        }

        when (tool) {
            ToolMode.BALLPOINT, ToolMode.FOUNTAIN, ToolMode.HIGHLIGHTER -> {
                livePoints.clear()
                liveId = UUID.randomUUID().toString()
                liveStartTime = event.eventTime
                addPenPoint(x, y, event.getPressure(idx), event.eventTime)
            }
            ToolMode.ERASER -> {
                eraseSession = EraseSession(page, state.strokes, state.tapes, state.texts, state.images)
                cursorVisible = true
                cursorX = x
                cursorY = y
                eraseTo(x, y)
            }
            ToolMode.TAPE -> {
                val n = toNormalized(x, y, page)
                tapeStartX = n.first
                tapeStartY = n.second
                liveTape = null
                // Pressing on a tape that is already there moves it instead of drawing a new one.
                dragTapeOrig = effectiveTapes(page, state).lastOrNull {
                    n.first >= it.left && n.first <= it.right && n.second >= it.top && n.second <= it.bottom
                }
            }
            ToolMode.TEXT, ToolMode.IMAGE -> {
                val n = toNormalized(x, y, page)
                textDownX = x
                textDownY = y
                textMoved = false
                textNormX = n.first
                textNormY = n.second
                liveText = null
                liveImage = null
                textDragOrig = null
                dragOrigImage = null
                if (tool == ToolMode.TEXT) {
                    textDragOrig = effectiveTexts(page, state).lastOrNull { hitText(it, n.first, n.second, page) }
                } else {
                    dragOrigImage = effectiveImages(page, state).lastOrNull { hitImage(it, n.first, n.second, page) }
                }
            }
            ToolMode.LASER, ToolMode.HAND -> Unit
        }
        invalidate()
    }

    private fun handleDrawSample(x: Float, y: Float, pressure: Float, time: Long) {
        lastDrawX = x
        lastDrawY = y
        if (!drawMoved && hypot(x - downX, y - downY) > touchSlop * 1.5f) {
            drawMoved = true
            removeCallbacks(longPressRunnable)
        }
        when (activeTool) {
            ToolMode.LASER -> addLaserPoint(x, y, time)
            ToolMode.ERASER -> {
                cursorX = x
                cursorY = y
                eraseTo(x, y)
            }
            ToolMode.TAPE -> if (dragTapeOrig != null) moveLiveTape(x, y) else updateLiveTape(x, y)
            ToolMode.TEXT, ToolMode.IMAGE -> updateElementDrag(x, y)
            else -> addPenPoint(x, y, pressure, time)
        }
    }

    private fun toNormalized(sx: Float, sy: Float, page: Int): Pair<Float, Float> {
        val px = docX(sx) - pagePad
        val py = docY(sy) - pageTops[page]
        return Pair(px / pageW, py / pageHeights[page])
    }

    private fun addPenPoint(x: Float, y: Float, pressure: Float, time: Long) {
        val page = drawPage
        if (page < 0) return
        val px = docX(x) - pagePad
        val py = docY(y) - pageTops[page]
        val ph = pageHeights[page]
        val last = livePoints.lastOrNull()
        if (last != null) {
            val d = hypot(px - last.x * pageW, py - last.y * ph)
            if (d < MIN_POINT_DIST / zoom) return
        }
        // Every point carries the same weight: the stroke's thickness comes from the width setting
        // alone, so the same setting lays the same line whatever the hand does.
        val p = 1f
        // Stabilisation pulls the new point toward the previous one, so a shaky hand draws smoother.
        var nx = px / pageW
        var ny = py / ph
        // A quadratic response: a quarter of the slider already steadies the line noticeably, and the
        // top of the range is heavy. The floor keeps the nib from lagging so far behind it feels broken.
        val smoothing = (if (toolState.mode == ToolMode.HIGHLIGHTER) {
            toolState.highlighterStabilization
        } else {
            toolState.penStabilization
        }).coerceIn(0f, 0.95f)
        val follow = max(0.05f, (1f - smoothing) * (1f - smoothing))
        if (last != null && smoothing > 0f) {
            nx = last.x + (nx - last.x) * follow
            ny = last.y + (ny - last.y) * follow
        }
        livePoints.add(StrokePoint(nx, ny, p, max(0L, time - liveStartTime)))
    }

    /** Every touch is its own stroke, so separate letters are never joined by a line. */
    private fun beginLaserStroke(x: Float, y: Float) {
        val stroke = ArrayList<LaserPoint>()
        stroke.add(LaserPoint(x, y, 0L))
        laserStrokes.add(stroke)
        laserActive = stroke
    }

    private fun addLaserPoint(x: Float, y: Float, time: Long) {
        val stroke = laserActive ?: return
        val last = stroke.lastOrNull()
        if (last != null && hypot(x - last.x, y - last.y) < 1.5f) return
        stroke.add(LaserPoint(x, y, time))
        if (stroke.size > LASER_MAX_POINTS) stroke.removeAt(0)
    }


    private fun moveLiveTape(x: Float, y: Float) {
        val page = drawPage
        val orig = dragTapeOrig ?: return
        if (page < 0 || !drawMoved) return
        val n = toNormalized(x, y, page)
        val w = orig.right - orig.left
        val h = orig.bottom - orig.top
        val left = (orig.left + n.first - tapeStartX).coerceIn(0f, max(0f, 1f - w))
        val top = (orig.top + n.second - tapeStartY).coerceIn(0f, max(0f, 1f - h))
        liveTape = orig.copy(left = left, right = left + w, top = top, bottom = top + h)
    }

    private fun updateLiveTape(x: Float, y: Float) {
        val page = drawPage
        if (page < 0) return
        val n = toNormalized(x, y, page)
        val cx = n.first.coerceIn(0f, 1f)
        val cy = n.second.coerceIn(0f, 1f)
        val sx = tapeStartX.coerceIn(0f, 1f)
        val sy = tapeStartY.coerceIn(0f, 1f)
        liveTape = TapeData(
            id = liveTape?.id ?: UUID.randomUUID().toString(),
            left = min(sx, cx),
            top = min(sy, cy),
            right = max(sx, cx),
            bottom = max(sy, cy),
            colorArgb = toolState.tapeColorArgb,
            striped = toolState.tapeStriped
        )
    }

    private fun eraseTo(x: Float, y: Float) {
        val session = eraseSession ?: return
        val px = docX(x) - pagePad
        val py = docY(y) - pageTops[session.page]
        val radius = toolState.eraserWidth * (pageW / 1000f) / 2f
        if (session.lastX.isNaN()) {
            applyEraser(session, px, py, radius)
        } else {
            val dist = hypot(px - session.lastX, py - session.lastY)
            val step = max(radius * 0.5f, 2f)
            val steps = max(1, ceil(dist / step).toInt())
            for (k in 1..steps) {
                val t = k.toFloat() / steps
                applyEraser(
                    session,
                    session.lastX + (px - session.lastX) * t,
                    session.lastY + (py - session.lastY) * t,
                    radius
                )
            }
        }
        session.lastX = px
        session.lastY = py
    }

    private fun applyEraser(session: EraseSession, px: Float, py: Float, radius: Float) {
        val ph = pageHeights[session.page]
        val unit = pageW / 1000f
        if (toolState.eraserMode == EraserMode.STROKE) {
            val iterator = session.work.listIterator()
            while (iterator.hasNext()) {
                val stroke = iterator.next()
                if (EraserLogic.strokeHit(stroke, px, py, radius, pageW, ph, unit)) {
                    iterator.remove()
                    session.markRemoved(stroke.id)
                }
            }
        } else {
            var i = 0
            while (i < session.work.size) {
                val stroke = session.work[i]
                val pieces = EraserLogic.erase(stroke, px, py, radius, pageW, ph, unit)
                if (pieces == null) {
                    i++
                } else {
                    session.work.removeAt(i)
                    session.work.addAll(i, pieces)
                    session.markRemoved(stroke.id)
                    pieces.forEach { session.created[it.id] = it }
                    i += pieces.size
                }
            }
        }
        val nx = px / pageW
        val ny = py / ph
        // Tapes are ink you can cover text with, so the eraser lifts them too. Pictures and text
        // boxes are left alone: they are removed from the selection bar, never by the eraser.
        val tapeIterator = session.tapeWork.listIterator()
        while (tapeIterator.hasNext()) {
            val tape = tapeIterator.next()
            if (nx in tape.left..tape.right && ny in tape.top..tape.bottom) {
                tapeIterator.remove()
                session.removedTapeIds.add(tape.id)
            }
        }
    }

    private fun finishDrawing(commit: Boolean) {
        removeCallbacks(longPressRunnable)
        if (activeTool == ToolMode.LASER && laserActive != null) {
            laserActive = null
            laserStopTime = SystemClock.uptimeMillis()
        }
        val page = drawPage
        when (activeTool) {
            ToolMode.BALLPOINT, ToolMode.FOUNTAIN, ToolMode.HIGHLIGHTER -> {
                if (commit && page >= 0 && livePoints.isNotEmpty()) {
                    val stroke = liveStroke().let { it.copy(points = ArrayList(it.points)) }
                    setPending(Pending(page, pages[page], listOf(stroke), emptyList(), null, null))
                    listener?.onStrokeCommitted(page, stroke)
                }
                livePoints.clear()
            }
            ToolMode.ERASER -> {
                val session = eraseSession
                if (commit && session != null &&
                    (session.removedStrokeIds.isNotEmpty() || session.removedTapeIds.isNotEmpty() ||
                        session.removedTextIds.isNotEmpty() || session.removedImageIds.isNotEmpty() || session.created.isNotEmpty())
                ) {
                    setPending(
                        Pending(
                            session.page, pages[session.page], emptyList(), emptyList(),
                            ArrayList(session.work), ArrayList(session.tapeWork), ArrayList(session.textWork), ArrayList(session.imageWork)
                        )
                    )
                    listener?.onErased(
                        session.page,
                        HashSet(session.removedStrokeIds),
                        HashSet(session.removedTapeIds),
                        HashSet(session.removedTextIds),
                        HashSet(session.removedImageIds),
                        session.created.values.toList()
                    )
                }
                eraseSession = null
                cursorVisible = false
            }
            ToolMode.TAPE -> {
                val tape = liveTape
                val moving = dragTapeOrig
                if (moving != null) {
                    if (commit && page >= 0 && drawMoved && tape != null) {
                        val state = pages[page]
                        val list = (state?.tapes ?: emptyList()).map { if (it.id == tape.id) tape else it }
                        setPending(Pending(page, state, emptyList(), emptyList(), null, list))
                        listener?.onTapeMoved(page, tape)
                    }
                } else if (commit && page >= 0 && tape != null &&
                    (tape.right - tape.left) * pageW >= MIN_TAPE_PX && (tape.bottom - tape.top) * pageHeights[page] >= MIN_TAPE_PX
                ) {
                    setPending(Pending(page, pages[page], emptyList(), listOf(tape), null, null))
                    listener?.onTapeCommitted(page, tape)
                }
                liveTape = null
                dragTapeOrig = null
            }
            ToolMode.TEXT, ToolMode.IMAGE -> {
                val originalText = textDragOrig
                val originalImage = dragOrigImage
                val movedText = liveText
                val movedImage = liveImage
                if (commit && page >= 0) {
                    val state = pages[page]
                    when {
                        originalText != null && textMoved && movedText != null -> {
                            val list = (state?.texts ?: emptyList()).map { if (it.id == movedText.id) movedText else it }
                            setPending(Pending(page, state, emptyList(), emptyList(), null, null, list))
                            listener?.onTextMoved(page, movedText)
                            select(page, SelectionKind.TEXT, originalText.id)
                        }
                        originalImage != null && textMoved && movedImage != null -> {
                            val list = (state?.images ?: emptyList()).map { if (it.id == movedImage.id) movedImage else it }
                            setPending(Pending(page, state, emptyList(), emptyList(), null, null, null, list))
                            listener?.onImageChanged(page, movedImage)
                            select(page, SelectionKind.IMAGE, originalImage.id)
                        }
                        !textMoved -> handleElementTap(page, originalText, originalImage)
                    }
                }
                liveText = null
                liveImage = null
                textDragOrig = null
                dragOrigImage = null
                textMoved = false
            }
            ToolMode.LASER, ToolMode.HAND -> Unit
        }
        mode = Mode.NONE
        activePointerId = -1
        drawPage = -1
        if (temporaryEraser) {
            temporaryEraser = false
            listener?.onTemporaryToolChanged(null)
        }
        invalidate()
    }

    private fun cancelDrawing() {
        finishDrawing(false)
    }

    /**
     * Holding a finger still turns the current tool into the eraser for this touch only.
     * The selected tool is never changed, so lifting the finger simply returns to it.
     */
    private fun triggerTemporaryEraser() {
        if (mode != Mode.DRAW || drawMoved) return
        val page = drawPage
        if (page < 0) return
        val state = pages[page] ?: return
        if (!state.loaded) return
        when (activeTool) {
            ToolMode.BALLPOINT, ToolMode.FOUNTAIN, ToolMode.HIGHLIGHTER, ToolMode.TAPE -> Unit
            else -> return
        }
        livePoints.clear()
        liveTape = null
        dragTapeOrig = null
        activeTool = ToolMode.ERASER
        temporaryEraser = true
        eraseSession = EraseSession(page, state.strokes, state.tapes, state.texts, state.images)
        cursorVisible = true
        cursorX = lastDrawX
        cursorY = lastDrawY
        eraseTo(lastDrawX, lastDrawY)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        listener?.onTemporaryToolChanged(ToolMode.ERASER)
        invalidate()
    }

    // =====================================================================================
    // Images and selection
    // =====================================================================================

    private fun imageFor(img: ImageData, targetWidth: Int): Bitmap? {
        val bucket = (((max(1, targetWidth) + 127) / 128) * 128).coerceIn(128, 2048)
        val key = img.path + "@" + bucket
        imageCache.get(key)?.let { return it }
        if (imageLoading.add(key)) {
            scope.launch {
                val bitmap = withContext(Dispatchers.IO) { ImageStore.decodeSampled(img.path, bucket) }
                imageLoading.remove(key)
                if (bitmap != null) {
                    imageCache.put(key, bitmap)
                    imageCache.put(img.path + "@any", bitmap)
                    invalidate()
                }
            }
        }
        return imageCache.get(img.path + "@any")
    }

    private fun hitImage(img: ImageData, nx: Float, ny: Float, page: Int): Boolean {
        val ph = pageHeights[page]
        return ink.imageContains(img, pageW, ph, nx * pageW, ny * ph, 8f * density / zoom)
    }

    private fun select(page: Int, kind: Int, id: String) {
        if (cropPage >= 0 && (cropPage != page || cropId != id)) {
            cropPage = -1
            cropId = null
            cropGrip = 0
            liveImage = null
        }
        selected = Selected(page, kind, id)
        listener?.onSelectionChanged(page, kind, id)
        listener?.onSelectionFrameChanged()
        invalidate()
    }

    private fun clearSelection() {
        if (selected == null) return
        selected = null
        listener?.onSelectionChanged(-1, SelectionKind.NONE, null)
        listener?.onSelectionFrameChanged()
        invalidate()
    }

    private fun resolvePendingSelection() {
        val id = pendingSelectId ?: return
        val page = pendingSelectPage
        val state = pages[page] ?: return
        val kind = when {
            state.texts.any { it.id == id } -> SelectionKind.TEXT
            state.images.any { it.id == id } -> SelectionKind.IMAGE
            else -> return
        }
        pendingSelectId = null
        post { select(page, kind, id) }
    }

    /** Tap with the text/image tool: select, edit, deselect, or ask for something new to be placed. */
    private fun handleElementTap(page: Int, text: TextData?, image: ImageData?) {
        val current = selected
        when {
            text != null -> {
                if (current != null && current.kind == SelectionKind.TEXT && current.id == text.id) {
                    listener?.onTextRequested(page, text, 0f, 0f)
                } else {
                    select(page, SelectionKind.TEXT, text.id)
                }
            }
            image != null -> select(page, SelectionKind.IMAGE, image.id)
            current != null -> clearSelection()
            activeTool == ToolMode.TEXT -> listener?.onTextRequested(page, null, textNormX, textNormY)
            activeTool == ToolMode.IMAGE -> listener?.onImagePlacementRequested(page, textNormX, textNormY)
        }
    }

    private fun selectionRect(sel: Selected, out: RectF): Boolean {
        val ph = pageHeights.getOrNull(sel.page) ?: return false
        val state = pages[sel.page]
        when (sel.kind) {
            SelectionKind.TEXT -> {
                val t = textsForDraw(sel.page, state).firstOrNull { it.id == sel.id } ?: return false
                ink.textBounds(t, pageW, ph, out)
                return true
            }
            SelectionKind.IMAGE -> {
                val img = imagesForDraw(sel.page, state).firstOrNull { it.id == sel.id } ?: return false
                ink.imageBounds(img, pageW, ph, out)
                return true
            }
        }
        return false
    }

    /** Fills [selCenters] with TL, TR, BL, BR handle centers and the delete button, in screen pixels. */
    private fun computeSelectionCenters(sel: Selected): Boolean {
        if (sel.page < 0 || sel.page >= pageTops.size || !selectionRect(sel, selRect)) return false
        val sx = pagePad * zoom + tx
        val sy = pageTops[sel.page] * zoom + ty
        val l = sx + selRect.left * zoom
        val t = sy + selRect.top * zoom
        val r = sx + selRect.right * zoom
        val b = sy + selRect.bottom * zoom
        val rotation = rotationOf(sel)
        if (rotation == 0f) {
            selCenters[0] = l
            selCenters[1] = t
            selCenters[2] = r
            selCenters[3] = t
            selCenters[4] = l
            selCenters[5] = b
            selCenters[6] = r
            selCenters[7] = b
            var dy = t - 26f * density
            if (dy < viewT + deleteRadius) dy = b + 26f * density
            selCenters[8] = (l + r) / 2f
            selCenters[9] = dy
            selCenters[10] = r + 26f * density
            selCenters[11] = (t + b) / 2f
            return true
        }
        // A turned picture: every handle turns with it around the center.
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val rad = Math.toRadians(rotation.toDouble())
        val cs = kotlin.math.cos(rad).toFloat()
        val sn = kotlin.math.sin(rad).toFloat()
        fun put(index: Int, x: Float, y: Float) {
            val dx = x - cx
            val dy = y - cy
            selCenters[index * 2] = cx + dx * cs - dy * sn
            selCenters[index * 2 + 1] = cy + dx * sn + dy * cs
        }
        put(0, l, t)
        put(1, r, t)
        put(2, l, b)
        put(3, r, b)
        put(4, cx, t - 26f * density)
        put(5, r + 26f * density, cy)
        return true
    }

    /** How far the selected element is turned, in degrees. */
    private fun rotationOf(sel: Selected): Float {
        val state = pages[sel.page]
        return when (sel.kind) {
            SelectionKind.TEXT -> textsForDraw(sel.page, state).firstOrNull { it.id == sel.id }?.rotation ?: 0f
            SelectionKind.IMAGE -> imagesForDraw(sel.page, state).firstOrNull { it.id == sel.id }?.rotation ?: 0f
            else -> 0f
        }
    }

    private fun selectionHandleAt(x: Float, y: Float): Int {
        val sel = selected ?: return 0
        if (cropPage >= 0) return 0
        if (toolState.mode != ToolMode.TEXT && toolState.mode != ToolMode.IMAGE) return 0
        if (sel.id == hiddenTextId) return 0
        if (pageW <= 0f || !computeSelectionCenters(sel)) return 0
        var best = 0
        var bestDistance = handleTouch
        val count = 6
        for (k in 0 until count) {
            val d = hypot(x - selCenters[k * 2], y - selCenters[k * 2 + 1])
            if (d <= bestDistance) {
                bestDistance = d
                best = k + 1
            }
        }
        return best
    }

    private fun drawSelection(canvas: Canvas, first: Int, last: Int) {
        val sel = selected ?: return
        if (cropPage >= 0) return
        if (sel.page < first || sel.page > last) return
        if (toolState.mode != ToolMode.TEXT && toolState.mode != ToolMode.IMAGE) return
        if (sel.id == hiddenTextId) return
        if (!computeSelectionCenters(sel)) return
        val blue = 0xFF2979FF.toInt()

        selectionPaint.color = blue
        selectionPaint.strokeWidth = 1.6f * density
        selectionPaint.pathEffect = DashPathEffect(floatArrayOf(8f * density, 5f * density), 0f)
        selPath.reset()
        selPath.moveTo(selCenters[0], selCenters[1])
        selPath.lineTo(selCenters[2], selCenters[3])
        selPath.lineTo(selCenters[6], selCenters[7])
        selPath.lineTo(selCenters[4], selCenters[5])
        selPath.close()
        canvas.drawPath(selPath, selectionPaint)
        selectionPaint.pathEffect = null

        selectionPaint.strokeWidth = 2f * density
        for (k in 0 until 4) {
            val cx = selCenters[k * 2]
            val cy = selCenters[k * 2 + 1]
            selectionFill.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(cx, cy, handleRadius, selectionFill)
            canvas.drawCircle(cx, cy, handleRadius, selectionPaint)
        }

        val dx = selCenters[8]
        val dy = selCenters[9]
        selectionFill.color = 0xFFE53935.toInt()
        canvas.drawCircle(dx, dy, deleteRadius, selectionFill)
        selectionPaint.color = 0xFFFFFFFF.toInt()
        val c = deleteRadius * 0.38f
        canvas.drawLine(dx - c, dy - c, dx + c, dy + c, selectionPaint)
        canvas.drawLine(dx - c, dy + c, dx + c, dy - c, selectionPaint)
        selectionPaint.color = blue

        // Turn handle: drag it around the element, or tap it for a quarter turn.
        if (sel.kind == SelectionKind.IMAGE || sel.kind == SelectionKind.TEXT) {
            val rx = selCenters[10]
            val ry = selCenters[11]
            selectionFill.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(rx, ry, deleteRadius, selectionFill)
            selectionPaint.strokeWidth = 2f * density
            canvas.drawCircle(rx, ry, deleteRadius, selectionPaint)
            val arc = deleteRadius * 0.5f
            canvas.drawArc(rx - arc, ry - arc, rx + arc, ry + arc, -40f, 270f, false, selectionPaint)
        }
    }

    private fun beginHandle(kind: Int, event: MotionEvent) {
        val sel = selected ?: return
        mode = Mode.HANDLE
        handleKind = kind
        activePointerId = event.getPointerId(0)
        downX = event.getX(0)
        downY = event.getY(0)
        moved = false
        liveText = null
        liveImage = null
        handleOrigText = null
        handleOrigImage = null
        selectionRect(sel, handleRect)
        val state = pages[sel.page]
        when (sel.kind) {
            SelectionKind.TEXT -> handleOrigText = textsForDraw(sel.page, state).firstOrNull { it.id == sel.id }
            SelectionKind.IMAGE -> handleOrigImage = imagesForDraw(sel.page, state).firstOrNull { it.id == sel.id }
        }
        invalidate()
    }

    private fun onHandleMove(event: MotionEvent) {
        val sel = selected ?: return
        val idx = event.findPointerIndex(activePointerId)
        if (idx < 0) return
        val x = event.getX(idx)
        val y = event.getY(idx)
        if (!moved && hypot(x - downX, y - downY) > touchSlop) moved = true
        if (!moved || handleKind == HANDLE_DELETE) return
        if (sel.page < 0 || sel.page >= pageTops.size) return
        val px = docX(x) - pagePad
        val py = docY(y) - pageTops[sel.page]
        if (handleKind == HANDLE_ROTATE) applyHandleRotate(px, py) else applyHandleResize(sel, px, py)
        invalidate()
    }

    /** Drag the turn handle: the element turns with the finger, snapping to the nearest 15°. */
    private fun applyHandleRotate(px: Float, py: Float) {
        val r = handleRect
        // The handle sits to the right of the element, so pointing right means no turn.
        var angle = Math.toDegrees(kotlin.math.atan2((py - r.centerY()).toDouble(), (px - r.centerX()).toDouble())).toFloat()
        // Close to a round angle it snaps, so a box or a picture is easy to set straight.
        val nearest = (angle / 15f).roundToInt() * 15f
        if (abs(angle - nearest) < 3f) angle = nearest
        val turned = normalizeDegrees(angle)
        val text0 = handleOrigText
        if (text0 != null) {
            liveText = text0.copy(rotation = turned)
            return
        }
        val image0 = handleOrigImage ?: return
        liveImage = image0.copy(rotation = turned)
    }

    private fun normalizeDegrees(value: Float): Float {
        var v = value % 360f
        if (v < 0f) v += 360f
        return v
    }

    /** Corner drag = uniform scale around the opposite corner (text also scales its font size). */
    private fun applyHandleResize(sel: Selected, px: Float, py: Float) {
        val r = handleRect
        val ph = pageHeights[sel.page]
        val anchorOnRight = handleKind == 1 || handleKind == 3
        val anchorOnBottom = handleKind == 1 || handleKind == 2
        val anchorX = if (anchorOnRight) r.right else r.left
        val anchorY = if (anchorOnBottom) r.bottom else r.top
        val rotation = handleOrigText?.rotation ?: handleOrigImage?.rotation ?: 0f
        // A turned element is resized along its own edges: the finger is brought into the element's
        // own frame first, so the opposite corner stays put instead of sliding away.
        var lx = px
        var ly = py
        if (rotation != 0f) {
            val rad = Math.toRadians(-rotation.toDouble())
            val cs = kotlin.math.cos(rad).toFloat()
            val sn = kotlin.math.sin(rad).toFloat()
            val dx = px - r.centerX()
            val dy = py - r.centerY()
            lx = r.centerX() + dx * cs - dy * sn
            ly = r.centerY() + dx * sn + dy * cs
        }
        val rawScale = abs(lx - anchorX) / max(1f, r.width())

        val text0 = handleOrigText
        val image0 = handleOrigImage
        if (sel.kind == SelectionKind.TEXT && text0 != null) {
            var scale = rawScale.coerceIn(0.1f, 8f)
            scale = scale.coerceIn(0.05f / text0.width, 1f / text0.width)
            scale = scale.coerceIn(6f / text0.size, 300f / text0.size)
            val newW = r.width() * scale
            val newH = r.height() * scale
            val left = if (anchorOnRight) anchorX - newW else anchorX
            val top = if (anchorOnBottom) anchorY - newH else anchorY
            liveText = text0.copy(
                x = left / pageW,
                y = top / ph,
                width = newW / pageW,
                size = text0.size * scale
            )
        } else if (sel.kind == SelectionKind.IMAGE && image0 != null) {
            // The box in the model is always the whole picture, so the scale is worked out on the
            // part that is on screen and then applied to the whole box. That keeps a cropped
            // picture resizing evenly instead of jumping.
            ink.imageFullRect(image0, pageW, ph, fullRect)
            val fx = if (fullRect.width() > 0f) (anchorX - fullRect.left) / fullRect.width() else 0f
            val fy = if (fullRect.height() > 0f) (anchorY - fullRect.top) / fullRect.height() else 0f
            val handleCornerX = if (anchorOnRight) r.left else r.right
            val handleCornerY = if (anchorOnBottom) r.top else r.bottom
            val raw = hypot(lx - anchorX, ly - anchorY) /
                max(1f, hypot(handleCornerX - anchorX, handleCornerY - anchorY))
            var scale = raw.coerceIn(0.05f, 10f)
            scale = scale.coerceIn(0.04f / image0.width, 2f / image0.width)
            val fw = fullRect.width() * scale
            val fh = fullRect.height() * scale
            liveImage = image0.copy(
                x = (anchorX - fx * fw) / pageW,
                y = (anchorY - fy * fh) / ph,
                width = fw / pageW
            )
        }
    }

    private fun finishHandle(commit: Boolean) {
        val sel = selected
        if (commit && sel != null && handleKind == HANDLE_ROTATE && !moved) {
            // A tap on the turn handle is a quarter turn.
            val image0 = handleOrigImage
            val text0 = handleOrigText
            if (image0 != null) {
                liveImage = image0.copy(rotation = normalizeDegrees(image0.rotation + 90f))
            } else if (text0 != null) {
                liveText = text0.copy(rotation = normalizeDegrees(text0.rotation + 90f))
            }
        }
        if (commit && sel != null) {
            val state = pages[sel.page]
            if (handleKind == HANDLE_DELETE) {
                if (!moved) deleteSelected(sel)
            } else {
                val text = liveText
                val image = liveImage
                if (sel.kind == SelectionKind.TEXT && text != null) {
                    val list = (state?.texts ?: emptyList()).map { if (it.id == text.id) text else it }
                    setPending(Pending(sel.page, state, emptyList(), emptyList(), null, null, list))
                    listener?.onTextMoved(sel.page, text)
                } else if (sel.kind == SelectionKind.IMAGE && image != null) {
                    val list = (state?.images ?: emptyList()).map { if (it.id == image.id) image else it }
                    setPending(Pending(sel.page, state, emptyList(), emptyList(), null, null, null, list))
                    listener?.onImageChanged(sel.page, image)
                }
            }
        }
        liveText = null
        liveImage = null
        handleOrigText = null
        handleOrigImage = null
        handleKind = 0
        mode = Mode.NONE
        activePointerId = -1
        invalidate()
        listener?.onSelectionFrameChanged()
    }

    private fun deleteSelected(sel: Selected) {
        val state = pages[sel.page]
        val textIds: Set<String> = if (sel.kind == SelectionKind.TEXT) setOf(sel.id) else emptySet()
        val imageIds: Set<String> = if (sel.kind == SelectionKind.IMAGE) setOf(sel.id) else emptySet()
        val texts = (state?.texts ?: emptyList()).filterNot { it.id in textIds }
        val images = (state?.images ?: emptyList()).filterNot { it.id in imageIds }
        setPending(Pending(sel.page, state, emptyList(), emptyList(), null, null, texts, images))
        listener?.onErased(sel.page, emptySet(), emptySet(), textIds, imageIds, emptyList())
        clearSelection()
    }

    // ---------- Selection box for the floating bar, and non-destructive crop ----------

    /**
     * The selection's box on screen, in this view's pixels: left, top, right and bottom. A turned
     * element reports the upright box that covers it, which is what the floating bar hangs from.
     * Null when nothing is selected, while the element is being dragged or resized, and while
     * cropping (the crop bar has its own frame to sit over).
     */
    fun selectionFrame(): FloatArray? {
        if (pageW <= 0f) return null
        if (mode == Mode.HANDLE) return null
        val page = cropPage
        if (page >= 0) {
            val id = cropId ?: return null
            val ph = pageHeights.getOrNull(page) ?: return null
            val img = liveImage ?: imagesForDraw(page, pages[page]).firstOrNull { it.id == id } ?: return null
            ink.imageFullRect(img, pageW, ph, selRect)
            return screenBox(page, selRect, img.rotation)
        }
        val sel = selected ?: return null
        if (toolState.mode != ToolMode.TEXT && toolState.mode != ToolMode.IMAGE) return null
        if (sel.id == hiddenTextId) return null
        if (mode == Mode.DRAW && drawPage == sel.page && (activeTool == ToolMode.TEXT || activeTool == ToolMode.IMAGE)) return null
        if (!selectionRect(sel, selRect)) return null
        return screenBox(sel.page, selRect, rotationOf(sel))
    }

    /** A page-space box turned into this view's pixels, widened to the box that covers the turn. */
    private fun screenBox(page: Int, r: RectF, rotation: Float): FloatArray? {
        if (page < 0 || page >= pageTops.size) return null
        val sx = pagePad * zoom + tx
        val sy = pageTops[page] * zoom + ty
        var l = sx + r.left * zoom
        var t = sy + r.top * zoom
        var rr = sx + r.right * zoom
        var b = sy + r.bottom * zoom
        if (rotation != 0f) {
            val cx = (l + rr) / 2f
            val cy = (t + b) / 2f
            val rad = Math.toRadians(rotation.toDouble())
            val cs = kotlin.math.cos(rad).toFloat()
            val sn = kotlin.math.sin(rad).toFloat()
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (k in 0 until 4) {
                val px = if (k == 0 || k == 2) l else rr
                val py = if (k < 2) t else b
                val dx = px - cx
                val dy = py - cy
                val x = cx + dx * cs - dy * sn
                val y = cy + dx * sn + dy * cs
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
            l = minX
            t = minY
            rr = maxX
            b = maxY
        }
        return floatArrayOf(l, t, rr, b)
    }

    fun cropActive(): Boolean = cropPage >= 0

    /** Lets go of whatever is selected, so the floating bar and its handles go away. */
    fun deselect() {
        if (cropPage >= 0) cancelCrop()
        clearSelection()
    }

    /**
     * Starts cropping: the whole picture is put on screen, including what was trimmed before, and a
     * frame over it marks what stays. The file is never rewritten, only the fractions are kept.
     */
    fun beginCrop(page: Int, id: String) {
        val state = pages[page] ?: return
        val img = imagesForDraw(page, state).firstOrNull { it.id == id } ?: return
        cropPage = page
        cropId = id
        cropValues[0] = img.cropLeft
        cropValues[1] = img.cropTop
        cropValues[2] = img.cropRight
        cropValues[3] = img.cropBottom
        liveImage = img.copy(cropLeft = 0f, cropTop = 0f, cropRight = 0f, cropBottom = 0f)
        cropGrip = 0
        mode = Mode.NONE
        invalidate()
        listener?.onSelectionFrameChanged()
    }

    /** Back to the whole picture, still inside the crop bar so the change can be checked first. */
    fun resetCrop() {
        if (cropPage < 0) return
        cropValues[0] = 0f
        cropValues[1] = 0f
        cropValues[2] = 0f
        cropValues[3] = 0f
        invalidate()
    }

    fun cancelCrop() {
        if (cropPage < 0) return
        cropPage = -1
        cropId = null
        cropGrip = 0
        liveImage = null
        invalidate()
        listener?.onSelectionFrameChanged()
    }

    fun applyCrop() {
        val page = cropPage
        val id = cropId
        val base = liveImage
        cropPage = -1
        cropId = null
        cropGrip = 0
        liveImage = null
        if (page >= 0 && id != null && base != null) {
            val img = base.copy(
                cropLeft = cropValues[0],
                cropTop = cropValues[1],
                cropRight = cropValues[2],
                cropBottom = cropValues[3]
            )
            val state = pages[page]
            val list = (state?.images ?: emptyList()).map { if (it.id == id) img else it }
            setPending(Pending(page, state, emptyList(), emptyList(), null, null, null, list))
            listener?.onImageChanged(page, img)
            select(page, SelectionKind.IMAGE, id)
        }
        invalidate()
        listener?.onSelectionFrameChanged()
    }

    /** True when the touch landed on the crop frame; false lets the page scroll as usual. */
    private fun beginCropTouch(event: MotionEvent): Boolean {
        val page = cropPage
        val img = liveImage
        if (page < 0 || img == null) return false
        val ph = pageHeights.getOrNull(page) ?: return false
        val px = docX(event.getX(0)) - pagePad
        val py = docY(event.getY(0)) - pageTops[page]
        val lp = cropLocal(img, page, px, py)
        val lx = lp[0]
        val ly = lp[1]
        ink.imageFullRect(img, pageW, ph, fullRect)
        val w = fullRect.width()
        val h = fullRect.height()
        val l = fullRect.left + w * cropValues[0]
        val t = fullRect.top + h * cropValues[1]
        val r = fullRect.right - w * cropValues[2]
        val b = fullRect.bottom - h * cropValues[3]
        val tol = 26f * density / zoom
        cropGrip = when {
            hypot(lx - l, ly - t) <= tol -> 1
            hypot(lx - r, ly - t) <= tol -> 2
            hypot(lx - l, ly - b) <= tol -> 3
            hypot(lx - r, ly - b) <= tol -> 4
            lx >= l && lx <= r && ly >= t && ly <= b -> 5
            else -> 0
        }
        if (cropGrip == 0) return false
        mode = Mode.CROP
        activePointerId = event.getPointerId(0)
        cropTouchX = lx
        cropTouchY = ly
        System.arraycopy(cropValues, 0, cropStart, 0, 4)
        invalidate()
        return true
    }

    /** A page point brought into the picture's own upright frame, so a turned picture crops evenly. */
    private fun cropLocal(img: ImageData, page: Int, px: Float, py: Float): FloatArray {
        if (img.rotation == 0f) return floatArrayOf(px, py)
        val ph = pageHeights[page]
        ink.imageFullRect(img, pageW, ph, fullRect)
        val rad = Math.toRadians(-img.rotation.toDouble())
        val cs = kotlin.math.cos(rad).toFloat()
        val sn = kotlin.math.sin(rad).toFloat()
        val dx = px - fullRect.centerX()
        val dy = py - fullRect.centerY()
        return floatArrayOf(fullRect.centerX() + dx * cs - dy * sn, fullRect.centerY() + dx * sn + dy * cs)
    }

    private fun onCropMove(event: MotionEvent) {
        val idx = event.findPointerIndex(activePointerId)
        if (idx < 0) return
        val page = cropPage
        val img = liveImage
        if (page < 0 || img == null) return
        val ph = pageHeights.getOrNull(page) ?: return
        ink.imageFullRect(img, pageW, ph, fullRect)
        val w = max(1f, fullRect.width())
        val h = max(1f, fullRect.height())
        val lp = cropLocal(img, page, docX(event.getX(idx)) - pagePad, docY(event.getY(idx)) - pageTops[page])
        val minFrac = 0.06f
        if (cropGrip == 5) {
            val dx = (lp[0] - cropTouchX) / w
            val dy = (lp[1] - cropTouchY) / h
            cropValues[0] = (cropStart[0] + dx).coerceIn(0f, max(0f, 1f - minFrac - cropStart[2]))
            cropValues[1] = (cropStart[1] + dy).coerceIn(0f, max(0f, 1f - minFrac - cropStart[3]))
            cropValues[2] = cropStart[2]
            cropValues[3] = cropStart[3]
        } else {
            val fx = ((lp[0] - fullRect.left) / w).coerceIn(0f, 1f)
            val fy = ((lp[1] - fullRect.top) / h).coerceIn(0f, 1f)
            when (cropGrip) {
                1 -> {
                    cropValues[0] = fx.coerceIn(0f, max(0f, 1f - cropValues[2] - minFrac))
                    cropValues[1] = fy.coerceIn(0f, max(0f, 1f - cropValues[3] - minFrac))
                }
                2 -> {
                    cropValues[2] = (1f - fx).coerceIn(0f, max(0f, 1f - cropValues[0] - minFrac))
                    cropValues[1] = fy.coerceIn(0f, max(0f, 1f - cropValues[3] - minFrac))
                }
                3 -> {
                    cropValues[0] = fx.coerceIn(0f, max(0f, 1f - cropValues[2] - minFrac))
                    cropValues[3] = (1f - fy).coerceIn(0f, max(0f, 1f - cropValues[1] - minFrac))
                }
                4 -> {
                    cropValues[2] = (1f - fx).coerceIn(0f, max(0f, 1f - cropValues[0] - minFrac))
                    cropValues[3] = (1f - fy).coerceIn(0f, max(0f, 1f - cropValues[1] - minFrac))
                }
            }
        }
        invalidate()
    }

    /** The whole picture, dimmed outside the frame, with grips on the four corners. */
    private fun drawCropOverlay(canvas: Canvas, first: Int, last: Int) {
        val page = cropPage
        if (page < first || page > last) return
        val img = liveImage ?: return
        val ph = pageHeights.getOrNull(page) ?: return
        val sx = pagePad * zoom + tx
        val sy = pageTops[page] * zoom + ty
        ink.imageFullRect(img, pageW, ph, fullRect)
        val full = RectF(
            sx + fullRect.left * zoom,
            sy + fullRect.top * zoom,
            sx + fullRect.right * zoom,
            sy + fullRect.bottom * zoom
        )
        val w = full.width()
        val h = full.height()
        val l = full.left + w * cropValues[0]
        val t = full.top + h * cropValues[1]
        val r = full.right - w * cropValues[2]
        val b = full.bottom - h * cropValues[3]
        canvas.save()
        if (img.rotation != 0f) canvas.rotate(img.rotation, full.centerX(), full.centerY())
        selectionFill.color = 0x66000000
        cropBand.set(full.left, full.top, full.right, t)
        canvas.drawRect(cropBand, selectionFill)
        cropBand.set(full.left, b, full.right, full.bottom)
        canvas.drawRect(cropBand, selectionFill)
        cropBand.set(full.left, t, l, b)
        canvas.drawRect(cropBand, selectionFill)
        cropBand.set(r, t, full.right, b)
        canvas.drawRect(cropBand, selectionFill)

        selectionPaint.color = 0xFFFFFFFF.toInt()
        selectionPaint.strokeWidth = 2f * density
        selectionPaint.pathEffect = null
        cropScreen.set(l, t, r, b)
        canvas.drawRect(cropScreen, selectionPaint)
        selectionPaint.strokeWidth = 1f * density
        selectionPaint.color = 0x99FFFFFF.toInt()
        for (k in 1..2) {
            val x = l + (r - l) * k / 3f
            val y = t + (b - t) * k / 3f
            canvas.drawLine(x, t, x, b, selectionPaint)
            canvas.drawLine(l, y, r, y, selectionPaint)
        }
        selectionPaint.color = 0xFFFFFFFF.toInt()
        selectionPaint.strokeWidth = 2f * density
        selectionFill.color = 0xFFFFFFFF.toInt()
        for (corner in 0 until 4) {
            val cx = if (corner == 0 || corner == 2) l else r
            val cy = if (corner < 2) t else b
            canvas.drawCircle(cx, cy, handleRadius, selectionFill)
            canvas.drawCircle(cx, cy, handleRadius, selectionPaint)
        }
        canvas.restore()
    }

    private fun hitText(t: TextData, nx: Float, ny: Float, page: Int): Boolean {        val ph = pageHeights[page]
        ink.textBounds(t, pageW, ph, textRect)
        val pad = 8f * density / zoom
        val px = nx * pageW
        val py = ny * ph
        return px >= textRect.left - pad && px <= textRect.right + pad &&
            py >= textRect.top - pad && py <= textRect.bottom + pad
    }

    private fun updateElementDrag(x: Float, y: Float) {
        val page = drawPage
        if (page < 0) return
        if (!textMoved && hypot(x - textDownX, y - textDownY) > touchSlop) textMoved = true
        if (!textMoved) return
        val dx = (x - textDownX) / zoom / pageW
        val dy = (y - textDownY) / zoom / pageHeights[page]
        val text0 = textDragOrig
        if (text0 != null) {
            liveText = text0.copy(
                x = (text0.x + dx).coerceIn(0f, max(0f, 1f - text0.width)),
                y = (text0.y + dy).coerceIn(0f, 1f)
            )
            return
        }
        val image0 = dragOrigImage
        if (image0 != null) {
            liveImage = image0.copy(
                x = (image0.x + dx).coerceIn(-image0.width * 0.5f, 1f - image0.width * 0.5f),
                y = (image0.y + dy).coerceIn(-0.2f, 1f)
            )
        }
    }

    private fun tapeButtonCenter(page: Int, tape: TapeData) {
        val sx = pagePad * zoom + tx
        val sy = pageTops[page] * zoom + ty
        val left = sx + tape.left * pageW * zoom
        val right = sx + tape.right * pageW * zoom
        val top = sy + tape.top * pageHeights[page] * zoom
        val bottom = sy + tape.bottom * pageHeights[page] * zoom
        val inset = buttonRadius + 3f * density
        var cx = right - inset
        var cy = top + inset
        if (cx < left + buttonRadius) cx = (left + right) / 2f
        if (cy > bottom - buttonRadius) cy = (top + bottom) / 2f
        btnCenter[0] = cx
        btnCenter[1] = cy
    }

    private fun tapeButtonAt(x: Float, y: Float): String? {
        if (pageCount == 0 || pageW <= 0f) return null
        val first = max(0, pageIndexAtDocY((viewT - ty) / zoom))
        val last = max(first, pageIndexAtDocY((viewB - ty) / zoom))
        var found: String? = null
        var best = buttonTouchRadius
        for (i in first..last) {
            for (tape in effectiveTapes(i, pages[i])) {
                tapeButtonCenter(i, tape)
                val d = hypot(x - btnCenter[0], y - btnCenter[1])
                if (d <= best) {
                    best = d
                    found = tape.id
                }
            }
        }
        return found
    }

    /** Small eye button in the top-right corner of every tape: tap to reveal or cover the text underneath. */
    private fun drawTapeButtons(canvas: Canvas, first: Int, last: Int) {
        for (i in first..last) {
            for (tape in effectiveTapes(i, pages[i])) {
                tapeButtonCenter(i, tape)
                val cx = btnCenter[0]
                val cy = btnCenter[1]
                if (cx < viewL - buttonRadius || cx > viewR + buttonRadius || cy < viewT - buttonRadius || cy > viewB + buttonRadius) continue
                buttonFill.color = 0xEBFFFFFF.toInt()
                canvas.drawCircle(cx, cy, buttonRadius, buttonFill)
                buttonStroke.color = 0x66000000
                canvas.drawCircle(cx, cy, buttonRadius, buttonStroke)

                val w = buttonRadius * 0.58f
                val h = buttonRadius * 0.34f
                eyePath.rewind()
                eyePath.moveTo(cx - w, cy)
                eyePath.quadTo(cx, cy - h * 2f, cx + w, cy)
                eyePath.quadTo(cx, cy + h * 2f, cx - w, cy)
                eyePath.close()
                iconPaint.color = 0xFF3A3A3A.toInt()
                iconPaint.style = Paint.Style.STROKE
                iconPaint.strokeWidth = 1.6f * density
                canvas.drawPath(eyePath, iconPaint)
                iconPaint.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, buttonRadius * 0.2f, iconPaint)
                if (tape.id in revealed) {
                    iconPaint.style = Paint.Style.STROKE
                    iconPaint.strokeWidth = 2f * density
                    canvas.drawLine(cx - w, cy + h * 1.6f, cx + w, cy - h * 1.6f, iconPaint)
                }
            }
        }
    }

    private fun setPending(p: Pending) {
        pending = p
        removeCallbacks(clearPending)
        postDelayed(clearPending, 500L)
    }

    private companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 6f
        const val ZOOMED_OUT_MIN = 0.4f
        const val STYLUS_GRACE_MS = 1200L
        const val LASER_FADE_MS = 1500L
        const val TAPE_ANIM_MS = 220f
        const val TAP_TIMEOUT_MS = 300L
        const val DETAIL_MIN_ZOOM = 1.2f
        const val MAX_TILE_PIXELS = 4_500_000L
        const val MIN_POINT_DIST = 0.5f
        const val MIN_TAPE_PX = 5f
        const val LONG_PRESS_MS = 500L
        const val IMAGE_CACHE_BYTES = 32 * 1024 * 1024
        const val HANDLE_DELETE = 5
        const val HANDLE_ROTATE = 6
        const val LASER_MAX_POINTS = 1500
        const val LASER_HOLD_MS = 500L
        const val TWO_FINGER_TAP_MS = 260L
        const val STYLUS_SESSION_MS = 60_000L
    }
}

/** What the user currently has selected on a page. */
object SelectionKind {
    const val NONE = 0
    const val TEXT = 1
    const val IMAGE = 2
}
