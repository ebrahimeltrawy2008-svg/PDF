package com.studynotes.app.pdf.template

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lays a [Template] out on one page: every node measured in millimetres against the box it sits in,
 * every repeat filled to the page, and the result collected into one layer per colour so shapes of
 * the same colour never darken where they cross.
 */
class TemplateLayout(
    private val template: Template,
    private val values: TemplateValues,
    private val ink: Int,
    private val accent: Int
) {

    private class Box(val x: Double, val y: Double, val w: Double, val h: Double) {
        val right: Double get() = x + w
        val bottom: Double get() = y + h
        val rect: RectM get() = RectM(x, y, right, bottom)
    }

    private val layers = ArrayList<TLayer>()
    private val byColour = HashMap<Long, TLayer>()

    fun layout(pageW: Double, pageH: Double): TemplateOutput {
        val paper = RectM(0.0, 0.0, pageW, pageH)
        val rootStyle = template.style.over(Style.ROOT)
        walk(template.items, Box(0.0, 0.0, pageW, pageH), rootStyle, paper, emptyMap(), paper)
        return TemplateOutput(pageW, pageH, layers)
    }

    // ---- walking ----

    private fun walk(
        nodes: List<TemplateNode>,
        box: Box,
        style: Style,
        clip: RectM,
        vars: Map<String, Double>,
        paper: RectM
    ) {
        for (node in nodes) {
            try {
                when (node) {
                    is TemplateNode.Group -> group(node, box, style, clip, vars, paper)
                    is TemplateNode.Repeat -> repeat(node, box, style, clip, vars, paper)
                    is TemplateNode.Shape -> shape(node, box, style, clip, vars, paper)
                }
            } catch (e: TemplateException) {
                // An invalid node is skipped with its children; the rest of the template still draws.
            }
        }
    }

    private fun group(
        node: TemplateNode.Group,
        box: Box,
        style: Style,
        clip: RectM,
        vars: Map<String, Double>,
        paper: RectM
    ) {
        val st = node.style.over(style)
        val x = node.x?.eval(ctx(box, box.w, vars)) ?: 0.0
        val y = node.y?.eval(ctx(box, box.h, vars)) ?: 0.0
        var w = node.w?.eval(ctx(box, box.w, vars)) ?: box.w
        var h = node.h?.eval(ctx(box, box.h, vars)) ?: box.h
        var left = x
        var top = y
        node.inset?.let { ins ->
            val t = ins[0].eval(ctx(box, box.h, vars))
            val r = ins[1].eval(ctx(box, box.w, vars))
            val b = ins[2].eval(ctx(box, box.h, vars))
            val l = ins[3].eval(ctx(box, box.w, vars))
            left += l
            top += t
            w -= l + r
            h -= t + b
        }
        if (w <= 0.0 || h <= 0.0) return
        val inner = Box(box.x + left, box.y + top, w, h)
        val innerClip = if (node.clip) clip.intersect(inner.rect) else clip
        if (innerClip.isEmpty) return
        walk(node.children, inner, st, innerClip, vars, paper)
    }

    private fun repeat(
        node: TemplateNode.Repeat,
        box: Box,
        style: Style,
        clip: RectM,
        vars: Map<String, Double>,
        paper: RectM
    ) {
        val st = node.style.over(style)
        when (node.axis) {
            "none" -> {
                val count = node.count?.eval(ctx(box, 1.0, vars))?.toInt() ?: return
                if (count <= 0) return
                for (i in 0 until min(count, MAX_COUNT)) {
                    walk(node.children, box, st, clip, vars + ("i" to i.toDouble()) + ("j" to 0.0), paper)
                }
            }
            "y" -> {
                val cells = axisCells(box.h, node.period?.eval(ctx(box, box.h, vars)), node.count?.eval(ctx(box, 1.0, vars)), node.fit, node.extend)
                // A row that repeats across the whole paper carries its children the paper's width, not the box's.
                val span = if (node.extend && node.period != null && node.fit == "repeat") paper.left to paper.right else box.x to box.right
                for (cell in cells) {
                    val cellBox = Box(span.first, box.y + cell.start, span.second - span.first, cell.size)
                    if (cellBox.h <= 0.0) continue
                    val cellClip = if (node.extend) paper.intersect(cellBox.rect) else clip.intersect(cellBox.rect)
                    if (cellClip.isEmpty) continue
                    walk(node.children, cellBox, st, cellClip, withIndex(vars, node, cell.index.toDouble(), 0.0), paper)
                }
            }
            "x" -> {
                val cells = axisCells(box.w, node.period?.eval(ctx(box, box.w, vars)), node.count?.eval(ctx(box, 1.0, vars)), node.fit, node.extend)
                val span = if (node.extend && node.period != null && node.fit == "repeat") paper.top to paper.bottom else box.y to box.bottom
                for (cell in cells) {
                    val cellBox = Box(box.x + cell.start, span.first, cell.size, span.second - span.first)
                    if (cellBox.w <= 0.0) continue
                    val cellClip = if (node.extend) paper.intersect(cellBox.rect) else clip.intersect(cellBox.rect)
                    if (cellClip.isEmpty) continue
                    walk(node.children, cellBox, st, cellClip, withIndex(vars, node, cell.index.toDouble(), 0.0), paper)
                }
            }
            else -> {
                val px = node.period?.eval(ctx(box, box.w, vars))
                val py = node.periodY?.eval(ctx(box, box.h, vars)) ?: px
                val nx = node.count?.eval(ctx(box, 1.0, vars))
                val ny = node.countY?.eval(ctx(box, 1.0, vars)) ?: nx
                val stagger = node.stagger?.eval(ctx(box, box.w, vars)) ?: 0.0
                val cols = axisCells(box.w, px, nx, node.fit, node.extend)
                val rows = axisCells(box.h, py, ny, node.fitY, node.extend)
                for (row in rows) {
                    for (col in cols) {
                        val shift = if (row.index % 2 != 0) stagger else 0.0
                        val cellBox = Box(box.x + col.start + shift, box.y + row.start, col.size, row.size)
                        if (cellBox.w <= 0.0 || cellBox.h <= 0.0) continue
                        val cellClip = if (node.extend) paper.intersect(cellBox.rect) else clip.intersect(cellBox.rect)
                        if (cellClip.isEmpty) continue
                        walk(node.children, cellBox, st, cellClip, withIndex(vars, node, col.index.toDouble(), row.index.toDouble()), paper)
                    }
                }
            }
        }
    }

    private fun withIndex(vars: Map<String, Double>, node: TemplateNode.Repeat, i: Double, j: Double): Map<String, Double> {
        val out = HashMap(vars)
        out["i"] = i
        out["j"] = j
        if (node.indexNames.isNotEmpty()) out[node.indexNames[0]] = i
        if (node.indexNames.size > 1) out[node.indexNames[1]] = j
        return out
    }

    private class Cell(val start: Double, val size: Double, val index: Int)

    /** The cells one axis fills, following the format's rules for count, period and fit. */
    private fun axisCells(span: Double, period: Double?, count: Double?, fit: String, extend: Boolean): List<Cell> {
        if (span <= 0.0) return emptyList()
        if (period == null || period <= 0.0) {
            val n = count?.toInt() ?: return emptyList()
            if (n <= 0) return emptyList()
            val size = span / n
            return (0 until min(n, MAX_COUNT)).map { Cell(it * size, size, it) }
        }
        val p = period
        return when (fit) {
            "space" -> {
                var n = floor(span / p).toInt()
                if (count != null) n = min(n, count.toInt())
                if (n <= 0) return emptyList()
                n = min(n, MAX_COUNT)
                if (n == 1) {
                    listOf(Cell((span - p) / 2.0, p, 0))
                } else {
                    val gap = (span - n * p) / (n - 1)
                    (0 until n).map { Cell(it * (p + gap), p, it) }
                }
            }
            "round" -> {
                var n = max(1, (span / p).roundToInt())
                if (count != null) n = max(1, count.toInt())
                n = min(n, MAX_COUNT)
                val size = span / n
                (0 until n).map { Cell(it * size, size, it) }
            }
            "center" -> {
                var n = floor(span / p).toInt()
                if (count != null) n = min(n, count.toInt())
                if (n <= 0) return emptyList()
                n = min(n, MAX_COUNT)
                val start = (span - n * p) / 2.0
                (0 until n).map { Cell(start + it * p, p, it) }
            }
            else -> {
                // repeat: whole periods from the box start, outward when extended, clipped at the ends.
                val from = if (extend) -ceil(span / p).toInt() - 1 else 0
                val to = if (extend) ceil(span / p).toInt() + 1 else ceil(span / p).toInt() + 1
                var n = 0
                val out = ArrayList<Cell>()
                var k = from
                while (k < to && n < MAX_COUNT) {
                    if (count != null && (k < 0 || k >= count.toInt())) {
                        k++
                        continue
                    }
                    val start = k * p
                    if (start >= span) break
                    if (start + p > 0.0) {
                        out += Cell(start, p, k)
                        n++
                    }
                    k++
                }
                out
            }
        }
    }

    // ---- shapes ----

    private fun shape(
        node: TemplateNode.Shape,
        box: Box,
        style: Style,
        clip: RectM,
        vars: Map<String, Double>,
        paper: RectM
    ) {
        val st = node.style.over(style)
        val alpha = ((st.opacity ?: 1.0) * 255.0).roundToInt().coerceIn(0, 255)
        if (alpha == 0) return
        val strokeColor = colour(st.stroke, st)
        val fillColor = colour(st.fill, st)
        val width = (st.strokeWidth?.eval(ctx(box, min(box.w, box.h), vars)) ?: 0.25)
        val dashOn = st.dashOn?.eval(ctx(box, min(box.w, box.h), vars)) ?: 0.0
        val dashOff = st.dashOff?.eval(ctx(box, min(box.w, box.h), vars)) ?: 0.0
        when (node.kind) {
            "line" -> {
                val inkColor = strokeColor ?: return
                val x1 = len(node, "x1", box, box.w, vars, 0.0)
                val y1 = len(node, "y1", box, box.h, vars, 0.0)
                val x2 = len(node, "x2", box, box.w, vars, 0.0)
                val y2 = len(node, "y2", box, box.h, vars, 0.0)
                addLine(box.x + x1, box.y + y1, box.x + x2, box.y + y2, width, dashOn, dashOff, inkColor, clip, alpha, paper)
            }
            "hline" -> {
                val inkColor = strokeColor ?: return
                val y = len(node, "y", box, box.h, vars, 0.0)
                val x1 = len(node, "x1", box, box.w, vars, 0.0)
                val x2 = len(node, "x2", box, box.w, vars, box.w)
                addLine(box.x + x1, box.y + y, box.x + x2, box.y + y, width, dashOn, dashOff, inkColor, clip, alpha, paper)
            }
            "vline" -> {
                val inkColor = strokeColor ?: return
                val x = len(node, "x", box, box.w, vars, 0.0)
                val y1 = len(node, "y1", box, box.h, vars, 0.0)
                val y2 = len(node, "y2", box, box.h, vars, box.h)
                addLine(box.x + x, box.y + y1, box.x + x, box.y + y2, width, dashOn, dashOff, inkColor, clip, alpha, paper)
            }
            "rect" -> {
                val x = len(node, "x", box, box.w, vars, 0.0)
                val y = len(node, "y", box, box.h, vars, 0.0)
                val w = len(node, "w", box, box.w, vars, box.w)
                val h = len(node, "h", box, box.h, vars, box.h)
                val rx = len(node, "rx", box, min(box.w, box.h), vars, 0.0)
                val rect = RectM.of(box.x + x, box.y + y, w, h).intersect(clip)
                if (rect.isEmpty) return
                if (fillColor != null) addPrim(fillColor, alpha) { c -> c.prims += TPrim.Box(rect, rx, true, 0.0, 0.0, 0.0, clip) }
                if (strokeColor != null) addPrim(strokeColor, alpha) { c -> c.prims += TPrim.Box(rect, rx, false, width, dashOn, dashOff, clip) }
            }
            "circle", "ellipse" -> {
                val cx = box.x + len(node, "cx", box, box.w, vars, 0.0)
                val cy = box.y + len(node, "cy", box, box.h, vars, 0.0)
                val rx = if (node.kind == "circle") {
                    len(node, "r", box, min(box.w, box.h), vars, 0.0)
                } else {
                    len(node, "rx", box, min(box.w, box.h), vars, 0.0)
                }
                val ry = if (node.kind == "circle") rx else len(node, "ry", box, min(box.w, box.h), vars, rx)
                if (rx <= 0.0 || ry <= 0.0) return
                // A circle or ellipse is drawn whole when its centre is inside, and not at all otherwise.
                if (!clip.contains(cx, cy)) return
                if (fillColor != null) addPrim(fillColor, alpha) { c -> c.prims += TPrim.Oval(cx, cy, rx, ry, true, 0.0, 0.0, 0.0, clip) }
                if (strokeColor != null) addPrim(strokeColor, alpha) { c -> c.prims += TPrim.Oval(cx, cy, rx, ry, false, width, dashOn, dashOff, clip) }
            }
            "dot" -> {
                val cx = box.x + len(node, "cx", box, box.w, vars, 0.0)
                val cy = box.y + len(node, "cy", box, box.h, vars, 0.0)
                val r = len(node, "r", box, min(box.w, box.h), vars, 0.35)
                if (r <= 0.0 || !clip.contains(cx, cy)) return
                val c = fillColor ?: strokeColor ?: return
                addPrim(c, alpha) { l -> l.prims += TPrim.Oval(cx, cy, r, r, true, 0.0, 0.0, 0.0, clip) }
            }
            "polyline", "polygon" -> {
                val pts = node.points ?: return
                val flat = DoubleArray(pts.size * 2)
                for (i in pts.indices) {
                    flat[i * 2] = box.x + pts[i].first.eval(ctx(box, box.w, vars))
                    flat[i * 2 + 1] = box.y + pts[i].second.eval(ctx(box, box.h, vars))
                }
                if (flat.size < 4) return
                val closed = node.kind == "polygon"
                if (closed && fillColor != null) addPrim(fillColor, alpha) { l -> l.prims += TPrim.Poly(flat, true, true, 0.0, 0.0, 0.0, clip) }
                if (strokeColor != null) addPrim(strokeColor, alpha) { l -> l.prims += TPrim.Poly(flat, closed, false, width, dashOn, dashOff, clip) }
            }
            "hatch" -> {
                val inkColor = strokeColor ?: return
                val period = len(node, "period", box, min(box.w, box.h), vars, 0.0)
                if (period <= 0.0) return
                val angle = len(node, "angle", box, 1.0, vars, 0.0)
                val offset = len(node, "offset", box, min(box.w, box.h), vars, 0.0)
                hatch(box, angle, period, offset, width, dashOn, dashOff, inkColor, clip, alpha, paper)
            }
            "text" -> {
                val list = node.text ?: return
                val x = box.x + len(node, "x", box, box.w, vars, 0.0)
                val y = box.y + len(node, "y", box, box.h, vars, 0.0)
                if (!clip.contains(x, y)) return
                val raw = if (list.size == 1) list[0] else {
                    val select = node.select?.eval(ctx(box, 1.0, vars)) ?: (vars["i"] ?: 0.0)
                    val index = ((floor(select).toInt() % list.size) + list.size) % list.size
                    list[index]
                }
                val text = TemplateExprParser.interpolate(raw, ctx(box, min(box.w, box.h), vars))
                if (text.isEmpty()) return
                val size = st.size?.eval(ctx(box, min(box.w, box.h), vars)) ?: 3.5
                val c = fillColor ?: strokeColor ?: return
                val bold = st.weight == "bold"
                val italic = st.italic == true
                val align = st.align ?: "start"
                val baseline = st.baseline ?: "alphabetic"
                val rotate = st.rotate ?: 0
                val font = st.font ?: "sans"
                addPrim(c, alpha) { l ->
                    l.prims += TPrim.Text(text, x, y, size, font, bold, italic, align, baseline, rotate, clip)
                }
            }
            "image" -> {
                val src = node.src ?: return
                val x = box.x + len(node, "x", box, box.w, vars, 0.0)
                val y = box.y + len(node, "y", box, box.h, vars, 0.0)
                val w = len(node, "w", box, box.w, vars, box.w)
                val h = len(node, "h", box, box.h, vars, box.h)
                val rect = RectM.of(x, y, w, h).intersect(clip)
                if (rect.isEmpty) return
                addImage(alpha) { l ->
                    l.prims += TPrim.Picture(src, rect, node.fit ?: "contain", node.position ?: "center", clip)
                }
            }
        }
    }

    private fun hatch(
        box: Box, angleDeg: Double, period: Double, offset: Double,
        width: Double, dashOn: Double, dashOff: Double,
        color: Int, clip: RectM, alpha: Int, paper: RectM
    ) {
        val rad = Math.toRadians(angleDeg)
        val ux = cos(rad)
        val uy = -sin(rad)
        // The perpendicular the lines step along.
        val px = -uy
        val py = ux
        val corners = arrayOf(
            doubleArrayOf(box.x, box.y), doubleArrayOf(box.right, box.y),
            doubleArrayOf(box.right, box.bottom), doubleArrayOf(box.x, box.bottom)
        )
        var minD = Double.MAX_VALUE
        var maxD = -Double.MAX_VALUE
        for (c in corners) {
            val d = (c[0] - box.x) * px + (c[1] - box.y) * py
            if (d < minD) minD = d
            if (d > maxD) maxD = d
        }
        val start = floor((minD - offset) / period) * period + offset
        var d = start
        var guard = 0
        val span = 2.0 * (box.w + box.h)
        while (d <= maxD && guard < MAX_COUNT) {
            val ox = box.x + px * d
            val oy = box.y + py * d
            addLine(ox - ux * span, oy - uy * span, ox + ux * span, oy + uy * span, width, dashOn, dashOff, color, clip, alpha, paper)
            d += period
            guard++
        }
    }

    // ---- emitting ----

    private fun len(node: TemplateNode.Shape, name: String, box: Box, pct: Double, vars: Map<String, Double>, fallback: Double): Double =
        node.props[name]?.eval(ctx(box, pct, vars)) ?: fallback

    private fun ctx(box: Box, pct: Double, vars: Map<String, Double>) =
        EvalContext(box.w, box.h, pct, vars, parameterNumbers())

    private fun parameterNumbers(): Map<String, Double> {
        if (template.params.isEmpty()) return emptyMap()
        val out = HashMap<String, Double>(template.params.size)
        for ((name, p) in template.params) {
            if (p.isColor) continue
            var v = values.numbers[name] ?: p.defaultNumber
            p.min?.let { if (v < it) v = it }
            p.max?.let { if (v > it) v = it }
            if (p.type == "integer") v = kotlin.math.round(v)
            out[name] = v
        }
        return out
    }

    private fun colour(spec: ColourSpec?, style: Style): Int? = when (spec) {
        null, ColourSpec.None -> null
        ColourSpec.Ink -> ink
        ColourSpec.Accent -> accent
        is ColourSpec.Literal -> spec.argb
        is ColourSpec.Param -> values.colours[spec.name] ?: template.params[spec.name]?.defaultColor ?: ink
    }

    /** Every picture is a layer of its own, so it composites at its own alpha where it is drawn. */
    private fun addImage(alpha: Int, add: (TLayer) -> Unit) {
        val layer = TLayer(0, alpha)
        layers += layer
        add(layer)
    }

    private fun addPrim(color: Int, alpha: Int, add: (TLayer) -> Unit) {
        val key = (color.toLong() shl 8) or alpha.toLong()
        val layer = byColour.getOrPut(key) {
            val l = TLayer(color, alpha)
            layers += l
            l
        }
        add(layer)
    }

    private fun addLine(
        x1: Double, y1: Double, x2: Double, y2: Double,
        width: Double, dashOn: Double, dashOff: Double,
        color: Int, clip: RectM, alpha: Int, paper: RectM
    ) {
        val cut = clipLine(x1, y1, x2, y2, clip) ?: return
        // A line lying exactly on the paper's edge is dropped, so a ruling never sits half-visible there.
        if (onPaperEdge(cut[0], cut[1], cut[2], cut[3], paper)) return
        addPrim(color, alpha) { l -> l.prims += TPrim.Line(cut[0], cut[1], cut[2], cut[3], width, dashOn, dashOff, clip) }
    }

    private fun onPaperEdge(x1: Double, y1: Double, x2: Double, y2: Double, paper: RectM): Boolean {
        val e = 0.01
        if (abs(y1 - y2) < e) {
            val y = y1
            if (abs(y - paper.top) < e || abs(y - paper.bottom) < e) return true
        }
        if (abs(x1 - x2) < e) {
            val x = x1
            if (abs(x - paper.left) < e || abs(x - paper.right) < e) return true
        }
        return false
    }

    /** Liang–Barsky: the part of the segment inside [r], or null when none of it is. */
    private fun clipLine(x1: Double, y1: Double, x2: Double, y2: Double, r: RectM): DoubleArray? {
        var t0 = 0.0
        var t1 = 1.0
        val dx = x2 - x1
        val dy = y2 - y1
        val p = doubleArrayOf(-dx, dx, -dy, dy)
        val q = doubleArrayOf(x1 - r.left, r.right - x1, y1 - r.top, r.bottom - y1)
        for (i in 0 until 4) {
            if (abs(p[i]) < 1e-12) {
                if (q[i] < 0.0) return null
                continue
            }
            val t = q[i] / p[i]
            if (p[i] < 0.0) {
                if (t > t1) return null
                if (t > t0) t0 = t
            } else {
                if (t < t0) return null
                if (t < t1) t1 = t
            }
        }
        if (t1 - t0 < 1e-9) return null
        return doubleArrayOf(x1 + t0 * dx, y1 + t0 * dy, x1 + t1 * dx, y1 + t1 * dy)
    }

    companion object {
        private const val MAX_COUNT = 2000
    }
}
