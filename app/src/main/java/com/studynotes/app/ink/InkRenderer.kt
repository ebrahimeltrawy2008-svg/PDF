package com.studynotes.app.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.ColorUtils
import com.studynotes.app.data.model.ImageData
import com.studynotes.app.data.model.PenType
import com.studynotes.app.data.model.StrokeData
import com.studynotes.app.data.model.StrokePoint
import com.studynotes.app.data.model.TapeData
import com.studynotes.app.data.model.TextData
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Draws ink and study tapes. Used by the on-screen view and by the PDF exporter, so everything here
 * sticks to Canvas calls that PdfDocument canvases support (highlighters use a multiply layer).
 * Stroke coordinates are normalized; [pageW] x [pageH] is the drawing surface in canvas units.
 */
class InkRenderer {

    private class Built(val path: Path, val extra: Path?, val filled: Boolean)

    private val cache = HashMap<String, Built>()
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    /** Blur filters cost an allocation each; they are reused per blur radius. */
    private val blurFilters = HashMap<Int, android.graphics.BlurMaskFilter>()

    /** One stroke's halo, rendered once into a small bitmap and then drawn as a bitmap. */
    private class Halo(val bitmap: Bitmap, val bounds: RectF)

    private data class HaloKey(val id: String, val width: Int, val points: Int, val tail: Int)

    /**
     * Finished strokes keep their halo as a bitmap: drawing two blurred paths per stroke on every
     * frame is what a page full of neon cannot afford. Least recently used entries go first once the
     * budget is spent, and an entry whose zoom or geometry no longer matches is simply never asked for.
     */
    private val halos = object : LinkedHashMap<HaloKey, Halo>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<HaloKey, Halo>): Boolean {
            if (haloBytes <= HALO_BUDGET) return false
            haloBytes -= eldest.value.bitmap.byteCount
            return true
        }
    }
    private var haloBytes = 0
    /** Halos built in this frame; capped so a page full of neon never stalls a single frame. */
    private var haloBudget = HALO_BUILDS_PER_FRAME
    private val haloPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** Call once at the start of every frame: it hands out this frame's halo-building budget. */
    fun beginFrame() {
        haloBudget = HALO_BUILDS_PER_FRAME
    }
    private val rect = RectF()
    /**
     * Multiply blend: the highlight color darkens the page under it, so black text stays black.
     * PorterDuff MULTIPLY multiplies alpha too (Sa * Da), so a layer that is transparent outside the
     * strokes also erases the page there and the page turns black. Every highlight layer is filled
     * with opaque white first (multiplying by white leaves the page untouched), which keeps the layer
     * opaque so the page survives the blend.
     */
    private val layerPaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    }
    /** SCREEN layer for an inverse highlighter: it lightens what is under it. */
    private val screenLayerPaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    private val layoutCache = HashMap<String, StaticLayout>()
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val textOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun clearCache() {
        cache.clear()
        layoutCache.clear()
        halos.clear()
        haloBytes = 0
        blurFilters.clear()
    }

    /** Highlighters first, then tapes, then pen ink. Tapes are fully opaque. */
    fun drawAll(
        canvas: Canvas,
        strokes: List<StrokeData>,
        tapes: List<TapeData>,
        texts: List<TextData>,
        images: List<ImageData>,
        pageW: Float,
        pageH: Float,
        imageProvider: (ImageData, Int) -> Bitmap?
    ) {
        drawImages(canvas, images, pageW, pageH, imageProvider)
        drawHighlighters(canvas, strokes, pageW, pageH)
        drawTapes(canvas, tapes, pageW, pageH) { 1f }
        drawPens(canvas, strokes, pageW, pageH)
        drawTexts(canvas, texts, pageW, pageH)
    }

    fun imageBounds(img: ImageData, pageW: Float, pageH: Float, out: RectF) {
        val left = img.x * pageW
        val top = img.y * pageH
        val w = img.width * pageW
        out.set(left, top, left + w, top + w * img.aspect)
    }

    /** True when the page point ([px], [py], in page pixels) is inside the picture, turned as it is drawn, with [pad] to spare. */
    fun imageContains(img: ImageData, pageW: Float, pageH: Float, px: Float, py: Float, pad: Float): Boolean {
        imageBounds(img, pageW, pageH, rect)
        var x = px
        var y = py
        if (img.rotation != 0f) {
            val rad = Math.toRadians(-img.rotation.toDouble())
            val c = kotlin.math.cos(rad).toFloat()
            val s = kotlin.math.sin(rad).toFloat()
            val dx = px - rect.centerX()
            val dy = py - rect.centerY()
            x = rect.centerX() + dx * c - dy * s
            y = rect.centerY() + dx * s + dy * c
        }
        return x >= rect.left - pad && x <= rect.right + pad && y >= rect.top - pad && y <= rect.bottom + pad
    }

    /** [imageProvider] receives the image and the width in canvas units it will be drawn at. */
    fun drawImages(
        canvas: Canvas,
        images: List<ImageData>,
        pageW: Float,
        pageH: Float,
        imageProvider: (ImageData, Int) -> Bitmap?
    ) {
        for (img in images) {
            imageBounds(img, pageW, pageH, rect)
            val bitmap = imageProvider(img, max(1, (img.width * pageW).toInt())) ?: continue
            if (img.rotation != 0f) {
                canvas.save()
                canvas.rotate(img.rotation, rect.centerX(), rect.centerY())
                canvas.drawBitmap(bitmap, null, rect, imagePaint)
                canvas.restore()
            } else {
                canvas.drawBitmap(bitmap, null, rect, imagePaint)
            }
        }
    }

    fun drawTexts(canvas: Canvas, texts: List<TextData>, pageW: Float, pageH: Float) {
        for (t in texts) {
            if (t.text.isEmpty()) continue
            val layout = layoutFor(t, pageW)
            canvas.save()
            canvas.translate(t.x * pageW, t.y * pageH)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    /** Dashed frames that show where text boxes are while the text tool is active. */
    fun drawTextOutlines(canvas: Canvas, texts: List<TextData>, pageW: Float, pageH: Float) {
        val unit = pageW / 1000f
        textOutlinePaint.color = 0xFF2979FF.toInt()
        textOutlinePaint.alpha = 170
        textOutlinePaint.strokeWidth = max(1f, unit * 1.6f)
        textOutlinePaint.pathEffect = DashPathEffect(floatArrayOf(unit * 8f, unit * 6f), 0f)
        for (t in texts) {
            textBounds(t, pageW, pageH, rect)
            rect.inset(-unit * 3f, -unit * 3f)
            canvas.drawRect(rect, textOutlinePaint)
        }
        textOutlinePaint.pathEffect = null
    }

    fun textBounds(t: TextData, pageW: Float, pageH: Float, out: RectF) {
        val layout = layoutFor(t, pageW)
        val left = t.x * pageW
        val top = t.y * pageH
        out.set(left, top, left + t.width * pageW, top + layout.height)
    }

    private fun layoutFor(t: TextData, pageW: Float): StaticLayout {
        val widthPx = max(1, (t.width * pageW).toInt())
        val key = "${t.id}|${t.text.hashCode()}|${t.size}|$widthPx|${t.colorArgb}"
        layoutCache[key]?.let { return it }
        if (layoutCache.size > 400) layoutCache.clear()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = max(4f, t.size * pageW / 1000f)
        paint.color = if (Color.alpha(t.colorArgb) == 0) t.colorArgb or (0xFF shl 24) else t.colorArgb
        val text = t.text
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .build()
        layoutCache[key] = layout
        return layout
    }

    /**
     * Highlighter strokes of the same color are drawn opaque into one layer that is blended once, so
     * overlapping strokes never get darker, no matter how many times you go over the same spot.
     * [live] is the stroke being drawn right now (not cached).
     */
    fun drawHighlighters(
        canvas: Canvas,
        strokes: List<StrokeData>,
        pageW: Float,
        pageH: Float,
        live: StrokeData? = null
    ) {
        var any = live != null
        if (!any) for (s in strokes) if (s.tool == PenType.HIGHLIGHTER) { any = true; break }
        if (!any) return
        // The blend and the tint belong to the group: a normal highlight multiplies the page, an
        // inverse one screens it, so the two can never share one layer.
        val groups = LinkedHashMap<Long, ArrayList<StrokeData>>()
        fun key(s: StrokeData) = (s.colorArgb.toLong() shl 1) or (if (s.highlighterInverse) 1L else 0L)
        for (s in strokes) if (s.tool == PenType.HIGHLIGHTER) groups.getOrPut(key(s)) { ArrayList() }.add(s)
        if (live != null) groups.getOrPut(key(live)) { ArrayList() }.add(live)
        for ((k, group) in groups) {
            val inverse = (k and 1L) == 1L
            val color = group.first().colorArgb
            val saved = canvas.saveLayer(0f, 0f, pageW, pageH, if (inverse) screenLayerPaint else layerPaint)
            // An opaque backdrop the blend leaves alone: white under multiply, black under screen.
            canvas.drawColor(if (inverse) Color.BLACK else Color.WHITE)
            val tint = highlightTint(color, inverse)
            for (s in group) drawStroke(canvas, s, pageW, pageH, s !== live, tint)
            canvas.restoreToCount(saved)
        }
    }

    /**
     * The highlight color as an opaque tint. The highlight opacity is mixed into the color instead of
     * being applied to the layer, because a translucent layer would fade the page under the blend.
     * An inverse highlight blends from black, so a fainter strength lightens less.
     */
    private fun highlightTint(color: Int, inverse: Boolean = false): Int {
        val a = Color.alpha(color)
        val alpha = if (a >= 255) HIGHLIGHT_ALPHA else a.coerceAtLeast(16)
        val solid = color or (0xFF shl 24)
        return ColorUtils.blendARGB(if (inverse) Color.BLACK else Color.WHITE, solid, alpha / 255f)
    }

    fun drawPens(canvas: Canvas, strokes: List<StrokeData>, pageW: Float, pageH: Float) {
        for (s in strokes) if (s.tool != PenType.HIGHLIGHTER) drawStroke(canvas, s, pageW, pageH, true)
    }

    fun drawLive(canvas: Canvas, stroke: StrokeData, pageW: Float, pageH: Float) {
        drawStroke(canvas, stroke, pageW, pageH, false)
    }

    fun drawTapes(
        canvas: Canvas,
        tapes: List<TapeData>,
        pageW: Float,
        pageH: Float,
        alphaOf: (String) -> Float
    ) {
        if (tapes.isEmpty()) return
        val unit = pageW / 1000f
        for (tape in tapes) {
            val alpha = alphaOf(tape.id).coerceIn(0f, 1f)
            rect.set(tape.left * pageW, tape.top * pageH, tape.right * pageW, tape.bottom * pageH)
            val opaque = tape.colorArgb or (0xFF shl 24)
            if (alpha > 0.01f) {
                fillPaint.color = opaque
                fillPaint.alpha = (alpha * 255f).toInt()
                canvas.drawRect(rect, fillPaint)
                if (tape.striped) drawStripes(canvas, opaque, alpha, unit)
            }
            if (alpha < 0.99f) {
                outlinePaint.color = opaque
                outlinePaint.alpha = ((1f - alpha) * 210f).toInt()
                outlinePaint.strokeWidth = max(1f, unit * 2f)
                outlinePaint.pathEffect = DashPathEffect(floatArrayOf(unit * 10f, unit * 7f), 0f)
                canvas.drawRect(rect, outlinePaint)
                outlinePaint.pathEffect = null
            }
        }
    }

    private fun drawStripes(canvas: Canvas, baseColor: Int, alpha: Float, unit: Float) {
        canvas.save()
        canvas.clipRect(rect)
        stripePaint.color = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.4f)
        stripePaint.alpha = (alpha * 255f).toInt()
        stripePaint.strokeWidth = max(2f, unit * 7f)
        val gap = max(4f, unit * 18f)
        val h = rect.height()
        var x = rect.left - h
        var guard = 0
        while (x < rect.right && guard < 4000) {
            canvas.drawLine(x, rect.bottom, x + h, rect.top, stripePaint)
            x += gap
            guard++
        }
        canvas.restore()
    }

    private fun drawStroke(
        canvas: Canvas,
        s: StrokeData,
        pageW: Float,
        pageH: Float,
        useCache: Boolean,
        colorOverride: Int? = null
    ) {
        if (s.points.isEmpty()) return
        val built = if (useCache) {
            if (cache.size > MAX_CACHE) cache.clear()
            cache.getOrPut(s.id) { build(s, pageW, pageH) }
        } else {
            build(s, pageW, pageH)
        }
        val color = colorOverride ?: colorFor(s)
        val widthPx = max(0.5f, s.width * pageW / 1000f)
        // The neon look is a near-white core with the pen's own colour glowing around it, so the
        // ink stays readable on paper while the halo carries the colour.
        if (s.neon) {
            // A finished stroke reuses its rendered halo; the stroke being drawn right now, which
            // changes every frame, is the only one that blurs directly.
            if (useCache) drawCachedHalo(canvas, s, built, widthPx, color) else drawHaloPasses(canvas, neonPath(built), widthPx, color)
        }
        if (built.filled) {
            // A translucent fountain stroke is two shapes (body and round ends); blend them as one.
            val layered = colorOverride == null && built.extra != null && Color.alpha(color) < 255
            val saved = if (layered) canvas.saveLayerAlpha(0f, 0f, pageW, pageH, Color.alpha(color)) else -1
            fillPaint.color = if (layered) color or (0xFF shl 24) else color
            canvas.drawPath(built.path, fillPaint)
            built.extra?.let { canvas.drawPath(it, fillPaint) }
            if (layered) canvas.restoreToCount(saved)
        } else {
            strokePaint.color = color
            strokePaint.strokeWidth = widthPx
            strokePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(built.path, strokePaint)
        }
        // The white core: a thin bright line down the middle of the coloured tube, so the edges keep
        // the ink's own colour and the middle reads as a lit tube.
        if (s.neon) {
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = max(1f, widthPx * NEON_CORE_SCALE)
            strokePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(built.path, strokePaint)
            built.extra?.let { canvas.drawPath(it, strokePaint) }
        }
    }

    private fun neonPath(built: Built): Path {
        val path = Path(built.path)
        built.extra?.let { path.addPath(it) }
        return path
    }

    /**
     * The halo under a neon stroke: the pen's colour, twice, the outer pass wider and fainter so the
     * glow fades out instead of ending at the stroke's edge. Both the spread and the blur radius
     * follow the stroke width, so a thick pen glows wider than a thin one.
     */
    private fun drawHaloPasses(canvas: Canvas, path: Path, widthPx: Float, color: Int) {
        glowPaint.color = color
        glowPaint.strokeWidth = widthPx * NEON_HALO_OUTER
        glowPaint.alpha = NEON_OUTER_ALPHA
        glowPaint.maskFilter = blurFor(widthPx * NEON_BLUR * 2.1f)
        canvas.drawPath(path, glowPaint)
        glowPaint.strokeWidth = widthPx * NEON_HALO_INNER
        glowPaint.alpha = NEON_INNER_ALPHA
        glowPaint.maskFilter = blurFor(widthPx * NEON_BLUR)
        canvas.drawPath(path, glowPaint)
    }

    private fun drawCachedHalo(canvas: Canvas, s: StrokeData, built: Built, widthPx: Float, color: Int) {
        val tail = s.points.last().let { ((it.x * 4096f).toInt() shl 16) xor (it.y * 4096f).toInt() }
        val key = HaloKey(
            id = s.id,
            width = (widthPx * 4f).toInt(),
            points = s.points.size,
            tail = tail
        )
        var halo = halos[key]
        if (halo == null) {
            if (haloBudget <= 0) {
                // No budget left this frame: draw it the slow way rather than show a stroke with no
                // glow. Pages that fit the budget never take this path.
                drawHaloPasses(canvas, neonPath(built), widthPx, color)
                return
            }
            haloBudget--
            halo = buildHalo(built, widthPx, color)
            if (halo == null) {
                drawHaloPasses(canvas, neonPath(built), widthPx, color)
                return
            }
            halos[key] = halo
            haloBytes += halo.bitmap.byteCount
        }
        canvas.drawBitmap(halo.bitmap, null, halo.bounds, haloPaint)
    }

    private fun buildHalo(built: Built, widthPx: Float, color: Int): Halo? {
        val path = neonPath(built)
        val bounds = RectF()
        path.computeBounds(bounds, true)
        if (bounds.isEmpty) return null
        val pad = widthPx * (NEON_HALO_OUTER / 2f) + widthPx * NEON_BLUR * 6f
        bounds.inset(-pad, -pad)
        // Half a pixel per page unit: a glow is a soft gradient, so it is drawn back larger without
        // anyone seeing it, and two hundred of them fit in a few megabytes.
        // Capped on the long side only, so the bitmap keeps the stroke's own proportions.
        val k = minOf(HALO_SCALE, HALO_MAX_PX / max(bounds.width(), bounds.height()))
        val w = (bounds.width() * k).toInt().coerceIn(1, HALO_MAX_PX)
        val h = (bounds.height() * k).toInt().coerceIn(1, HALO_MAX_PX)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(w / bounds.width(), h / bounds.height())
        c.translate(-bounds.left, -bounds.top)
        drawHaloPasses(c, path, widthPx, color)
        return Halo(bitmap, bounds)
    }

    private fun blurFor(radiusPx: Float): android.graphics.BlurMaskFilter {
        val key = (radiusPx * 2f).toInt().coerceIn(4, 600)
        return blurFilters.getOrPut(key) {
            android.graphics.BlurMaskFilter(key / 2f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
    }

    /** Draws one sample stroke exactly as the page does, so a settings preview shows the real ink. */
    fun drawSampleStroke(canvas: Canvas, path: Path, widthPx: Float, color: Int, neon: Boolean) {
        if (neon) drawHaloPasses(canvas, path, widthPx, color)
        strokePaint.color = color
        strokePaint.strokeWidth = max(0.5f, widthPx)
        strokePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawPath(path, strokePaint)
        if (neon) {
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = max(1f, widthPx * NEON_CORE_SCALE)
            canvas.drawPath(path, strokePaint)
        }
    }

    /** Pen color including the opacity the user picked (fully transparent is treated as opaque). */
    private fun colorFor(s: StrokeData): Int =
        if (Color.alpha(s.colorArgb) == 0) s.colorArgb or (0xFF shl 24) else s.colorArgb

    private fun build(s: StrokeData, pageW: Float, pageH: Float): Built {
        val unit = pageW / 1000f
        val widthPx = s.width * unit
        val total = s.points.size
        val xs = FloatArray(total)
        val ys = FloatArray(total)
        val kept = ArrayList<StrokePoint>(total)
        var count = 0
        for (i in 0 until total) {
            val p = s.points[i]
            val x = p.x * pageW
            val y = p.y * pageH
            if (count > 0) {
                val d = hypot(x - xs[count - 1], y - ys[count - 1])
                val isLast = i == total - 1
                if (!isLast && d < MIN_DIST) continue
                if (isLast && d == 0f) continue
            }
            xs[count] = x
            ys[count] = y
            kept.add(p)
            count++
        }
        if (count == 0) return Built(Path(), null, false)
        if (count == 1) {
            val dot = Path()
            dot.addCircle(xs[0], ys[0], max(widthPx / 2f, 0.5f), Path.Direction.CW)
            return Built(dot, null, true)
        }
        return if (s.tool == PenType.FOUNTAIN) {
            buildFountain(kept, xs, ys, count, widthPx, unit)
        } else {
            buildLine(xs, ys, count)
        }
    }

    private fun buildLine(xs: FloatArray, ys: FloatArray, n: Int): Built {
        val path = Path()
        path.moveTo(xs[0], ys[0])
        if (n == 2) {
            path.lineTo(xs[1], ys[1])
        } else {
            for (i in 1 until n - 1) {
                val mx = (xs[i] + xs[i + 1]) / 2f
                val my = (ys[i] + ys[i + 1]) / 2f
                path.quadTo(xs[i], ys[i], mx, my)
            }
            path.lineTo(xs[n - 1], ys[n - 1])
        }
        return Built(path, null, false)
    }

    /** Pressure and velocity sensitive outline, smoothed with quadratic Beziers. */
    private fun buildFountain(
        kept: List<StrokePoint>,
        xs: FloatArray,
        ys: FloatArray,
        n: Int,
        baseW: Float,
        unit: Float
    ): Built {
        val w = FloatArray(n)
        var previous = baseW * 0.6f
        for (i in 0 until n) {
            val pressure = kept[i].pressure.coerceIn(0.05f, 1f)
            var speedFactor = 1f
            if (i > 0 && kept[i].time != kept[i - 1].time) {
                val dt = max(1L, kept[i].time - kept[i - 1].time).toFloat()
                val speedUnits = hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) / unit / dt
                speedFactor = 1f - 0.5f * min(1f, speedUnits / 1.2f)
            }
            val target = baseW * (0.4f + 0.9f * pressure) * speedFactor
            val taperIn = if (i < 3) 0.55f + 0.15f * i else 1f
            previous = previous * 0.65f + target * taperIn * 0.35f
            w[i] = max(0.4f, previous)
        }
        for (k in 0 until min(3, n)) {
            w[n - 1 - k] = w[n - 1 - k] * (0.6f + 0.13f * k)
        }

        val lx = FloatArray(n)
        val ly = FloatArray(n)
        val rx = FloatArray(n)
        val ry = FloatArray(n)
        var nx = 0f
        var ny = 1f
        for (i in 0 until n) {
            val a = max(0, i - 1)
            val b = min(n - 1, i + 1)
            val dx = xs[b] - xs[a]
            val dy = ys[b] - ys[a]
            val len = hypot(dx, dy)
            if (len > 1e-4f) {
                nx = -dy / len
                ny = dx / len
            }
            val half = w[i] / 2f
            lx[i] = xs[i] + nx * half
            ly[i] = ys[i] + ny * half
            rx[i] = xs[i] - nx * half
            ry[i] = ys[i] - ny * half
        }

        val path = Path()
        path.moveTo(lx[0], ly[0])
        for (i in 1 until n - 1) {
            path.quadTo(lx[i], ly[i], (lx[i] + lx[i + 1]) / 2f, (ly[i] + ly[i + 1]) / 2f)
        }
        path.lineTo(lx[n - 1], ly[n - 1])
        path.lineTo(rx[n - 1], ry[n - 1])
        for (i in n - 2 downTo 1) {
            path.quadTo(rx[i], ry[i], (rx[i] + rx[i - 1]) / 2f, (ry[i] + ry[i - 1]) / 2f)
        }
        path.lineTo(rx[0], ry[0])
        path.close()

        val caps = Path()
        caps.addCircle(xs[0], ys[0], w[0] / 2f, Path.Direction.CW)
        caps.addCircle(xs[n - 1], ys[n - 1], w[n - 1] / 2f, Path.Direction.CW)
        return Built(path, caps, true)
    }

    private companion object {
        const val MIN_DIST = 0.35f
        const val HIGHLIGHT_ALPHA = 0xB4

        /** Neon: the white core's width as a fraction of the stroke's own width. */
        private const val NEON_CORE_SCALE = 0.5f
        /** Neon halo: the stroke is redrawn this many times wider than the ink for each pass. */
        private const val NEON_HALO_OUTER = 3.4f
        private const val NEON_HALO_INNER = 2.1f
        /** Neon halo: blur radius as a fraction of the stroke width, so thick pens glow wider. */
        private const val NEON_BLUR = 1.1f
        private const val NEON_OUTER_ALPHA = 70
        private const val NEON_INNER_ALPHA = 120
        /** How much memory the cached halos may take, and how many may be built in one frame. */
        private const val HALO_BUDGET = 24 * 1024 * 1024
        private const val HALO_BUILDS_PER_FRAME = 8
        private const val HALO_MAX_PX = 1024
        private const val HALO_SCALE = 0.4f
        const val MAX_CACHE = 4000
    }
}
