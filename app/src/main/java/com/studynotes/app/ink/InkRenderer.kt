package com.studynotes.app.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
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
import kotlin.math.roundToInt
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

    private data class HaloKey(val id: String, val width: Int, val points: Int, val tail: Int, val strength: Int)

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
    private val typefaces = HashMap<Int, Typeface>()
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val textOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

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
        drawImages(canvas, images, pageW, pageH, imageProvider, aboveInk = false)
        drawHighlighters(canvas, strokes, pageW, pageH)
        drawTapes(canvas, tapes, pageW, pageH) { 1f }
        drawPens(canvas, strokes, pageW, pageH)
        drawImages(canvas, images, pageW, pageH, imageProvider, aboveInk = true)
        drawTexts(canvas, texts, pageW, pageH)
    }

    /** The whole picture's box on the page, crop ignored. */
    fun imageFullRect(img: ImageData, pageW: Float, pageH: Float, out: RectF) {
        val left = img.x * pageW
        val top = img.y * pageH
        val w = img.width * pageW
        out.set(left, top, left + w, top + w * img.aspect)
    }

    /** What of the picture is actually shown: the whole box, less the trimmed edges. */
    fun imageVisibleRect(img: ImageData, pageW: Float, pageH: Float, out: RectF) {
        imageFullRect(img, pageW, pageH, out)
        val w = out.width()
        val h = out.height()
        val l = out.left + w * img.cropLeft.coerceIn(0f, 0.9f)
        val t = out.top + h * img.cropTop.coerceIn(0f, 0.9f)
        val r = out.right - w * img.cropRight.coerceIn(0f, 0.9f)
        val b = out.bottom - h * img.cropBottom.coerceIn(0f, 0.9f)
        out.set(min(l, r - 1f), min(t, b - 1f), max(r, l + 1f), max(b, t + 1f))
    }

    fun imageBounds(img: ImageData, pageW: Float, pageH: Float, out: RectF) {
        imageVisibleRect(img, pageW, pageH, out)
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
        imageProvider: (ImageData, Int) -> Bitmap?,
        aboveInk: Boolean = false
    ) {
        for (img in images) {
            if (img.aboveInk != aboveInk) continue
            imageVisibleRect(img, pageW, pageH, rect)
            val bitmap = imageProvider(img, max(1, rect.width().toInt())) ?: continue
            // The crop is read straight from the file, so the original is never rewritten.
            val src = Rect(
                (bitmap.width * img.cropLeft.coerceIn(0f, 0.9f)).toInt(),
                (bitmap.height * img.cropTop.coerceIn(0f, 0.9f)).toInt(),
                (bitmap.width * (1f - img.cropRight.coerceIn(0f, 0.9f))).toInt(),
                (bitmap.height * (1f - img.cropBottom.coerceIn(0f, 0.9f))).toInt()
            )
            if (src.width() < 1) src.right = src.left + 1
            if (src.height() < 1) src.bottom = src.top + 1
            canvas.save()
            if (img.rotation != 0f) canvas.rotate(img.rotation, rect.centerX(), rect.centerY())
            if (img.flipH || img.flipV) {
                canvas.scale(
                    if (img.flipH) -1f else 1f,
                    if (img.flipV) -1f else 1f,
                    rect.centerX(),
                    rect.centerY()
                )
            }
            canvas.drawBitmap(bitmap, src, rect, imagePaint)
            canvas.restore()
        }
    }

    fun drawTexts(canvas: Canvas, texts: List<TextData>, pageW: Float, pageH: Float) {
        for (t in texts) {
            if (t.text.isEmpty()) continue
            val layout = layoutFor(t, pageW)
            textBounds(t, pageW, pageH, rect)
            canvas.save()
            if (t.rotation != 0f) canvas.rotate(t.rotation, rect.centerX(), rect.centerY())
            val unit = pageW / 1000f
            if (t.backgroundArgb != 0 || t.borderArgb != 0) {
                val r = (t.cornerRadius * unit).coerceIn(0f, min(rect.width(), rect.height()) / 2f)
                if (t.backgroundArgb != 0) {
                    textFillPaint.color = t.backgroundArgb
                    canvas.drawRoundRect(rect, r, r, textFillPaint)
                }
                if (t.borderArgb != 0) {
                    textBorderPaint.color = t.borderArgb
                    textBorderPaint.strokeWidth = max(unit, t.size * unit * 0.06f)
                    canvas.drawRoundRect(rect, r, r, textBorderPaint)
                }
            }
            canvas.translate(rect.left, rect.top)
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
            if (t.rotation == 0f) {
                canvas.drawRect(rect, textOutlinePaint)
            } else {
                canvas.save()
                canvas.rotate(t.rotation, rect.centerX(), rect.centerY())
                canvas.drawRect(rect, textOutlinePaint)
                canvas.restore()
            }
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
        val key = "${t.id}|${t.text.hashCode()}|${t.size}|$widthPx|${t.colorArgb}|${t.font}|${t.bold}|${t.italic}|${t.align}"
        layoutCache[key]?.let { return it }
        if (layoutCache.size > 400) layoutCache.clear()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = max(4f, t.size * pageW / 1000f)
        paint.color = if (Color.alpha(t.colorArgb) == 0) t.colorArgb or (0xFF shl 24) else t.colorArgb
        paint.typeface = typefaceFor(t)
        val text = t.text
        val alignment = when (t.align) {
            1 -> Layout.Alignment.ALIGN_CENTER
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx)
            .setAlignment(alignment)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .build()
        layoutCache[key] = layout
        return layout
    }

    /** The four families the box can use, each in its four weights, made once and reused. */
    private fun typefaceFor(t: TextData): Typeface {
        val family = when (t.font) {
            1 -> "serif"
            2 -> "monospace"
            3 -> "cursive"
            else -> "sans-serif"
        }
        val style = when {
            t.bold && t.italic -> Typeface.BOLD_ITALIC
            t.bold -> Typeface.BOLD
            t.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val key = family.hashCode() * 4 + style
        typefaces[key]?.let { return it }
        val face = Typeface.create(family, style)
        typefaces[key] = face
        return face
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
        // Only the pen glows. The highlighter is a flat band and is excluded here as well as where
        // the stroke is created, so an old stroke can never pick a halo up.
        val neonOn = s.neon && s.tool != PenType.HIGHLIGHTER
        val strength = s.neonStrength.coerceIn(0f, 1f)
        if (neonOn) {
            // A finished stroke reuses its rendered halo; the stroke being drawn right now, which
            // changes every frame, is the only one that blurs directly.
            if (useCache) drawCachedHalo(canvas, s, built, widthPx, color, strength)
            else drawHaloPasses(canvas, neonPath(built), widthPx, color, strength)
        }
        if (built.filled) {
            // A translucent fountain stroke is two shapes (body and round ends); blend them as one.
            val layered = colorOverride == null && built.extra != null && Color.alpha(color) < 255
            val saved = if (layered) canvas.saveLayerAlpha(0f, 0f, pageW, pageH, Color.alpha(color)) else -1
            // The body is the ink lifted a little toward white, so the tube reads as lit.
            val body = if (neonOn) lighten(color, NEON_BODY_LIGHTEN) else color
            fillPaint.color = if (layered) body or (0xFF shl 24) else body
            canvas.drawPath(built.path, fillPaint)
            built.extra?.let { canvas.drawPath(it, fillPaint) }
            if (layered) canvas.restoreToCount(saved)
        } else {
            strokePaint.color = if (neonOn) lighten(color, NEON_BODY_LIGHTEN) else color
            strokePaint.strokeWidth = widthPx
            strokePaint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(built.path, strokePaint)
        }
        // The white core: a thin bright line down the middle of the coloured tube, so the edges keep
        // the ink's own colour and the middle reads as a lit tube.
        if (neonOn) {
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
    private fun drawHaloPasses(canvas: Canvas, path: Path, widthPx: Float, color: Int, strength: Float) {
        val s = strength.coerceIn(0f, 1f)
        val wideRadius = (widthPx * (NEON_BLOOM_WIDE_FACTOR_MIN + NEON_BLOOM_WIDE_FACTOR_SPAN * s))
            .coerceAtLeast(NEON_BLOOM_WIDE_MIN)
        val tightRadius = (widthPx * (NEON_BLOOM_TIGHT_FACTOR_MIN + NEON_BLOOM_TIGHT_FACTOR_SPAN * s))
            .coerceAtLeast(NEON_BLOOM_TIGHT_MIN)
        glowPaint.color = color
        glowPaint.strokeWidth = widthPx
        // 1) the wide, faint bloom
        glowPaint.alpha = (255f * NEON_BLOOM_WIDE_ALPHA_SPAN * s).roundToInt().coerceIn(0, 255)
        glowPaint.maskFilter = blurFor(wideRadius)
        canvas.drawPath(path, glowPaint)
        // 2) the tighter, brighter bloom that keeps the colour saturated at the line
        glowPaint.alpha = (255f * NEON_BLOOM_TIGHT_ALPHA_SPAN * s).roundToInt().coerceIn(0, 255)
        glowPaint.maskFilter = blurFor(tightRadius)
        canvas.drawPath(path, glowPaint)
    }

    /** [c] lerped a fraction [t] toward white, keeping its alpha. */
    private fun lighten(c: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val r = (Color.red(c) + (255 - Color.red(c)) * f).toInt()
        val g = (Color.green(c) + (255 - Color.green(c)) * f).toInt()
        val b = (Color.blue(c) + (255 - Color.blue(c)) * f).toInt()
        return (Color.alpha(c) shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun drawCachedHalo(canvas: Canvas, s: StrokeData, built: Built, widthPx: Float, color: Int, strength: Float) {
        val tail = s.points.last().let { ((it.x * 4096f).toInt() shl 16) xor (it.y * 4096f).toInt() }
        val key = HaloKey(
            id = s.id,
            width = (widthPx * 4f).toInt(),
            points = s.points.size,
            tail = tail,
            strength = (strength * 100f).toInt()
        )
        var halo = halos[key]
        if (halo == null) {
            if (haloBudget <= 0) {
                // No budget left this frame: draw it the slow way rather than show a stroke with no
                // glow. Pages that fit the budget never take this path.
                drawHaloPasses(canvas, neonPath(built), widthPx, color, strength)
                return
            }
            haloBudget--
            halo = buildHalo(built, widthPx, color, strength)
            if (halo == null) {
                drawHaloPasses(canvas, neonPath(built), widthPx, color, strength)
                return
            }
            halos[key] = halo
            haloBytes += halo.bitmap.byteCount
        }
        canvas.drawBitmap(halo.bitmap, null, halo.bounds, haloPaint)
    }

    private fun buildHalo(built: Built, widthPx: Float, color: Int, strength: Float): Halo? {
        val path = neonPath(built)
        val bounds = RectF()
        path.computeBounds(bounds, true)
        if (bounds.isEmpty) return null
        val s = strength.coerceIn(0f, 1f)
        val widest = (widthPx * (NEON_BLOOM_WIDE_FACTOR_MIN + NEON_BLOOM_WIDE_FACTOR_SPAN * s))
            .coerceAtLeast(NEON_BLOOM_WIDE_MIN)
        val pad = widthPx / 2f + widest * 3f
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
        drawHaloPasses(c, path, widthPx, color, strength)
        return Halo(bitmap, bounds)
    }

    private fun blurFor(radiusPx: Float): android.graphics.BlurMaskFilter {
        val key = (radiusPx * 2f).toInt().coerceIn(4, 600)
        return blurFilters.getOrPut(key) {
            android.graphics.BlurMaskFilter(key / 2f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
    }

    /** Draws one sample stroke exactly as the page does, so a settings preview shows the real ink. */
    fun drawSampleStroke(canvas: Canvas, path: Path, widthPx: Float, color: Int, neon: Boolean, strength: Float = 0.6f) {
        if (neon) drawHaloPasses(canvas, path, widthPx, color, strength)
        strokePaint.color = if (neon) lighten(color, NEON_BODY_LIGHTEN) else color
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
        return when {
            // The fountain nib lightens as the hand moves faster and lifts at the ends. Its width is
            // the width setting; the press never changes it.
            s.tool == PenType.FOUNTAIN -> buildRibbon(
                kept, xs, ys, count, widthPx, unit, speedAware = true, taperEnds = true
            )
            else -> buildLine(xs, ys, count)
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

    /**
     * A width-varying outline, smoothed with quadratic Beziers: the fountain pen's line, lighter
     * where the hand moves faster and tapered at both ends.
     */
    private fun buildRibbon(
        kept: List<StrokePoint>,
        xs: FloatArray,
        ys: FloatArray,
        n: Int,
        baseW: Float,
        unit: Float,
        speedAware: Boolean,
        taperEnds: Boolean
    ): Built {
        val w = FloatArray(n)
        var previous = baseW * 0.6f
        for (i in 0 until n) {
            var speedFactor = 1f
            if (speedAware && i > 0 && kept[i].time != kept[i - 1].time) {
                val dt = max(1L, kept[i].time - kept[i - 1].time).toFloat()
                val speedUnits = hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) / unit / dt
                speedFactor = 1f - 0.5f * min(1f, speedUnits / 1.2f)
            }
            val target = baseW * speedFactor
            val taperIn = if (i < 3) 0.55f + 0.15f * i else 1f
            previous = previous * 0.65f + target * taperIn * 0.35f
            w[i] = max(0.4f, previous)
        }
        if (taperEnds) {
            for (k in 0 until min(3, n)) {
                w[n - 1 - k] = w[n - 1 - k] * (0.6f + 0.13f * k)
            }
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

        /** Neon: the white-hot core's width as a fraction of the stroke's own width. */
        private const val NEON_CORE_SCALE = 0.3f
        /** Neon: how far the body is lifted toward white, so the tube reads as lit. */
        private const val NEON_BODY_LIGHTEN = 0.10f
        /** Neon bloom, the numbers xnotes uses: radius = width × (MIN + SPAN × strength). */
        private const val NEON_BLOOM_WIDE_FACTOR_MIN = 1.8f
        private const val NEON_BLOOM_WIDE_FACTOR_SPAN = 5.0f
        private const val NEON_BLOOM_WIDE_MIN = 6f
        private const val NEON_BLOOM_WIDE_ALPHA_SPAN = 0.42f
        private const val NEON_BLOOM_TIGHT_FACTOR_MIN = 0.7f
        private const val NEON_BLOOM_TIGHT_FACTOR_SPAN = 1.8f
        private const val NEON_BLOOM_TIGHT_MIN = 2.5f
        private const val NEON_BLOOM_TIGHT_ALPHA_SPAN = 0.85f
        /** How much memory the cached halos may take, and how many may be built in one frame. */
        private const val HALO_BUDGET = 24 * 1024 * 1024
        private const val HALO_BUILDS_PER_FRAME = 8
        private const val HALO_MAX_PX = 1024
        private const val HALO_SCALE = 0.4f
        const val MAX_CACHE = 4000
    }
}
