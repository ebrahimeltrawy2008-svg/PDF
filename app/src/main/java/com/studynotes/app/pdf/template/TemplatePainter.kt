package com.studynotes.app.pdf.template

/**
 * Paints a laid-out template: millimetres become pixels at [scale], each colour is drawn inside its
 * own layer so crossings do not darken, and a picture is placed by its fit and position.
 */
object TemplatePainter {

    /**
     * Draws [out] onto [canvas]. [scale] is pixels per millimetre; [minLinePx] keeps a ruling visible
     * in a thumbnail; [region] is the part of the page being drawn, in millimetres, or null for all.
     */
    fun paint(
        canvas: TemplateCanvas,
        out: TemplateOutput,
        scale: Float,
        pictures: TemplatePictures,
        minLinePx: Float = 0f,
        region: RectM? = null
    ) {
        if (scale <= 0f) return
        for (layer in out.layers) {
            val visible = layer.prims.filter { inRegion(it, region) }
            if (visible.isEmpty()) continue
            var bounds: RectM? = null
            for (p in visible) {
                val b = boundsOf(p)
                bounds = bounds?.union(b) ?: b
            }
            val box = bounds ?: continue
            val translucent = layer.alpha < 255
            if (translucent) {
                canvas.alphaLayer(
                    (box.left * scale).toFloat(), (box.top * scale).toFloat(),
                    (box.right * scale).toFloat(), (box.bottom * scale).toFloat(),
                    layer.alpha / 255f
                )
            }
            for (p in visible) draw(canvas, p, layer.color, scale, minLinePx, pictures)
            if (translucent) canvas.restore()
        }
    }

    private fun inRegion(p: TPrim, region: RectM?): Boolean {
        if (region == null) return true
        val b = boundsOf(p)
        return b.right >= region.left && b.left <= region.right && b.bottom >= region.top && b.top <= region.bottom
    }

    private fun boundsOf(p: TPrim): RectM = when (p) {
        is TPrim.Line -> {
            val w = p.width / 2.0
            RectM(minOf(p.x1, p.x2) - w, minOf(p.y1, p.y2) - w, maxOf(p.x1, p.x2) + w, maxOf(p.y1, p.y2) + w)
        }
        is TPrim.Box -> p.rect
        is TPrim.Oval -> RectM(p.cx - p.rx, p.cy - p.ry, p.cx + p.rx, p.cy + p.ry)
        is TPrim.Poly -> {
            var l = Double.MAX_VALUE
            var t = Double.MAX_VALUE
            var r = -Double.MAX_VALUE
            var b = -Double.MAX_VALUE
            var i = 0
            while (i < p.points.size) {
                l = minOf(l, p.points[i]); r = maxOf(r, p.points[i])
                t = minOf(t, p.points[i + 1]); b = maxOf(b, p.points[i + 1])
                i += 2
            }
            RectM(l, t, r, b)
        }
        is TPrim.Text -> RectM(p.x - p.size * 4, p.y - p.size, p.x + p.size * 4, p.y + p.size)
        is TPrim.Picture -> p.rect
    }

    private fun draw(canvas: TemplateCanvas, p: TPrim, color: Int, s: Float, minLinePx: Float, pictures: TemplatePictures) {
        val clip = p.clip
        canvas.save()
        canvas.clip((clip.left * s).toFloat(), (clip.top * s).toFloat(), (clip.right * s).toFloat(), (clip.bottom * s).toFloat())
        when (p) {
            is TPrim.Line -> canvas.line(
                (p.x1 * s).toFloat(), (p.y1 * s).toFloat(), (p.x2 * s).toFloat(), (p.y2 * s).toFloat(),
                width(p.width, s, minLinePx), (p.dashOn * s).toFloat(), (p.dashOff * s).toFloat(), color
            )
            is TPrim.Box -> canvas.box(
                (p.rect.left * s).toFloat(), (p.rect.top * s).toFloat(), (p.rect.right * s).toFloat(), (p.rect.bottom * s).toFloat(),
                (p.rx * s).toFloat(), p.fill, width(p.width, s, minLinePx), (p.dashOn * s).toFloat(), (p.dashOff * s).toFloat(), color
            )
            is TPrim.Oval -> canvas.oval(
                (p.cx * s).toFloat(), (p.cy * s).toFloat(), (p.rx * s).toFloat(), (p.ry * s).toFloat(),
                p.fill, width(p.width, s, minLinePx), (p.dashOn * s).toFloat(), (p.dashOff * s).toFloat(), color
            )
            is TPrim.Poly -> {
                val pts = FloatArray(p.points.size) { (p.points[it] * s).toFloat() }
                canvas.poly(pts, p.closed, p.fill, width(p.width, s, minLinePx), (p.dashOn * s).toFloat(), (p.dashOff * s).toFloat(), color)
            }
            is TPrim.Text -> canvas.text(
                p.text, (p.x * s).toFloat(), (p.y * s).toFloat(), (p.size * s).toFloat(),
                p.font, p.bold, p.italic, p.align, p.baseline, p.rotate, color
            )
            is TPrim.Picture -> {
                val picture = pictures.load(p.src)
                if (picture != null) {
                    val dst = fit(p, picture)
                    canvas.picture(
                        picture,
                        (dst.left * s).toFloat(), (dst.top * s).toFloat(), (dst.right * s).toFloat(), (dst.bottom * s).toFloat()
                    )
                }
            }
        }
        canvas.restore()
    }

    /** Where a picture lands inside its box, by its fit and position. */
    private fun fit(p: TPrim.Picture, picture: TemplatePicture): RectM {
        val box = p.rect
        if (picture.width <= 0 || picture.height <= 0) return box
        val iw = picture.width.toDouble()
        val ih = picture.height.toDouble()
        return when (p.fit) {
            "stretch" -> box
            "cover" -> {
                val k = maxOf(box.w / iw, box.h / ih)
                val w = iw * k
                val h = ih * k
                place(box, w, h, p.position)
            }
            else -> {
                val k = minOf(box.w / iw, box.h / ih)
                val w = iw * k
                val h = ih * k
                place(box, w, h, p.position)
            }
        }
    }

    private fun place(box: RectM, w: Double, h: Double, position: String): RectM {
        val p = position.lowercase()
        val x = when {
            p.contains("left") -> box.left
            p.contains("right") -> box.right - w
            else -> box.left + (box.w - w) / 2.0
        }
        val y = when {
            p.contains("top") -> box.top
            p.contains("bottom") -> box.bottom - h
            else -> box.top + (box.h - h) / 2.0
        }
        return RectM(x, y, x + w, y + h)
    }

    private fun width(mm: Double, scale: Float, minLinePx: Float): Float {
        val px = (mm * scale).toFloat()
        return if (minLinePx > 0f) maxOf(px, minLinePx) else px
    }
}
