package com.studynotes.app.pdf.template

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface

/** Draws a laid-out template onto an Android canvas. */
class AndroidTemplateCanvas(private val canvas: Canvas) : TemplateCanvas {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private var dashKey = -1L
    private var dashEffect: DashPathEffect? = null

    override fun save() {
        canvas.save()
    }

    override fun restore() {
        canvas.restore()
    }

    override fun clip(l: Float, t: Float, r: Float, b: Float) {
        canvas.clipRect(l, t, r, b)
    }

    override fun alphaLayer(l: Float, t: Float, r: Float, b: Float, alpha: Float) {
        canvas.saveLayerAlpha(l, t, r, b, (alpha * 255f).toInt().coerceIn(0, 255))
    }

    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, dashOn: Float, dashOff: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = width
        strokePaint.pathEffect = dash(dashOn, dashOff)
        canvas.drawLine(x1, y1, x2, y2, strokePaint)
    }

    override fun box(
        l: Float, t: Float, r: Float, b: Float, rx: Float,
        fill: Boolean, width: Float, dashOn: Float, dashOff: Float, color: Int
    ) {
        rect.set(l, t, r, b)
        if (fill) {
            fillPaint.color = color
            canvas.drawRoundRect(rect, rx, rx, fillPaint)
        } else {
            strokePaint.color = color
            strokePaint.strokeWidth = width
            strokePaint.pathEffect = dash(dashOn, dashOff)
            canvas.drawRoundRect(rect, rx, rx, strokePaint)
        }
    }

    override fun oval(cx: Float, cy: Float, rx: Float, ry: Float, fill: Boolean, width: Float, dashOn: Float, dashOff: Float, color: Int) {
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        if (fill) {
            fillPaint.color = color
            canvas.drawOval(rect, fillPaint)
        } else {
            strokePaint.color = color
            strokePaint.strokeWidth = width
            strokePaint.pathEffect = dash(dashOn, dashOff)
            canvas.drawOval(rect, strokePaint)
        }
    }

    override fun poly(points: FloatArray, closed: Boolean, fill: Boolean, width: Float, dashOn: Float, dashOff: Float, color: Int) {
        if (points.size < 4) return
        path.reset()
        path.moveTo(points[0], points[1])
        var i = 2
        while (i + 1 < points.size) {
            path.lineTo(points[i], points[i + 1])
            i += 2
        }
        if (closed) path.close()
        if (fill) {
            fillPaint.color = color
            canvas.drawPath(path, fillPaint)
        } else {
            strokePaint.color = color
            strokePaint.strokeWidth = width
            strokePaint.pathEffect = dash(dashOn, dashOff)
            canvas.drawPath(path, strokePaint)
        }
    }

    override fun text(
        text: String, x: Float, y: Float, size: Float,
        font: String, bold: Boolean, italic: Boolean,
        align: String, baseline: String, rotate: Int, color: Int
    ) {
        textPaint.color = color
        textPaint.textSize = size
        textPaint.typeface = typeface(font, bold, italic)
        textPaint.textAlign = when (align) {
            "middle" -> Paint.Align.CENTER
            "end" -> Paint.Align.RIGHT
            else -> Paint.Align.LEFT
        }
        val offset = when (baseline) {
            "middle" -> size * 0.35f
            "top" -> size * 0.7f
            else -> 0f
        }
        if (rotate == 0) {
            canvas.drawText(text, x, y + offset, textPaint)
        } else {
            canvas.save()
            canvas.rotate(rotate.toFloat(), x, y)
            canvas.drawText(text, x, y + offset, textPaint)
            canvas.restore()
        }
    }

    override fun picture(picture: TemplatePicture, l: Float, t: Float, r: Float, b: Float) {
        val bitmap = picture.handle as? Bitmap ?: return
        if (bitmap.isRecycled) return
        rect.set(l, t, r, b)
        canvas.drawBitmap(bitmap, null, rect, bitmapPaint)
    }

    private fun dash(on: Float, off: Float): DashPathEffect? {
        if (on <= 0f || off <= 0f) {
            dashKey = -1L
            dashEffect = null
            return null
        }
        val key = (on.toRawBits().toLong() shl 32) xor off.toRawBits().toLong()
        if (key != dashKey) {
            dashKey = key
            dashEffect = DashPathEffect(floatArrayOf(on, off), 0f)
        }
        return dashEffect
    }

    private fun typeface(font: String, bold: Boolean, italic: Boolean): Typeface {
        val base = when (font) {
            "serif" -> Typeface.SERIF
            "mono" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        val style = (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
        return Typeface.create(base, style)
    }
}
