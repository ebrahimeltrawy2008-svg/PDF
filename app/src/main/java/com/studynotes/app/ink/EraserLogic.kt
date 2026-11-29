package com.studynotes.app.ink

import com.studynotes.app.data.model.StrokeData
import com.studynotes.app.data.model.StrokePoint
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

object EraserLogic {

    fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** True when the eraser circle touches the stroke, including half of its thickness. */
    fun strokeHit(
        stroke: StrokeData,
        cx: Float,
        cy: Float,
        radius: Float,
        pageW: Float,
        pageH: Float,
        unit: Float
    ): Boolean {
        val pts = stroke.points
        if (pts.isEmpty()) return false
        val reach = radius + stroke.width * unit / 2f
        if (pts.size == 1) return hypot(pts[0].x * pageW - cx, pts[0].y * pageH - cy) <= reach
        for (i in 1 until pts.size) {
            val d = distToSegment(
                cx, cy,
                pts[i - 1].x * pageW, pts[i - 1].y * pageH,
                pts[i].x * pageW, pts[i].y * pageH
            )
            if (d <= reach) return true
        }
        return false
    }

    /**
     * Partial eraser. Returns null when nothing was removed, otherwise the surviving pieces
     * (possibly empty when the whole stroke was inside the eraser).
     */
    fun erase(
        stroke: StrokeData,
        cx: Float,
        cy: Float,
        radius: Float,
        pageW: Float,
        pageH: Float,
        unit: Float
    ): List<StrokeData>? {
        if (!strokeHit(stroke, cx, cy, radius, pageW, pageH, unit)) return null
        val dense = densify(stroke.points, max(2f, radius * 0.5f), pageW, pageH)
        var removedAny = false
        val pieces = ArrayList<StrokeData>()
        var run = ArrayList<StrokePoint>()
        for (p in dense) {
            val inside = hypot(p.x * pageW - cx, p.y * pageH - cy) < radius
            if (inside) {
                removedAny = true
                if (run.size >= 2) pieces.add(stroke.copy(id = UUID.randomUUID().toString(), points = run))
                run = ArrayList()
            } else {
                run.add(p)
            }
        }
        if (!removedAny) return null
        if (run.size >= 2) pieces.add(stroke.copy(id = UUID.randomUUID().toString(), points = run))
        return pieces
    }

    private fun densify(points: List<StrokePoint>, step: Float, pageW: Float, pageH: Float): List<StrokePoint> {
        if (points.size < 2) return points
        val out = ArrayList<StrokePoint>(points.size * 2)
        out.add(points[0])
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val len = hypot((b.x - a.x) * pageW, (b.y - a.y) * pageH)
            if (len > step) {
                val k = ceil(len / step).toInt()
                for (j in 1 until k) {
                    val t = j.toFloat() / k
                    out.add(
                        StrokePoint(
                            x = a.x + (b.x - a.x) * t,
                            y = a.y + (b.y - a.y) * t,
                            pressure = a.pressure + (b.pressure - a.pressure) * t,
                            time = a.time + ((b.time - a.time) * t).toLong()
                        )
                    )
                }
            }
            out.add(b)
        }
        return out
    }
}
