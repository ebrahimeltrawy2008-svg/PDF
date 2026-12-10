package com.studynotes.app.pdf.template

/** A rectangle in millimetres on the page. */
class RectM(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val w: Double get() = right - left
    val h: Double get() = bottom - top
    val isEmpty: Boolean get() = right - left <= 0.0 || bottom - top <= 0.0

    fun intersect(o: RectM): RectM {
        val l = maxOf(left, o.left)
        val t = maxOf(top, o.top)
        val r = minOf(right, o.right)
        val b = minOf(bottom, o.bottom)
        return RectM(l, t, r, b)
    }

    fun union(o: RectM): RectM =
        RectM(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))

    fun contains(x: Double, y: Double): Boolean = x >= left && x <= right && y >= top && y <= bottom

    companion object {
        fun of(x: Double, y: Double, w: Double, h: Double) = RectM(x, y, x + w, y + h)
    }
}

/** One thing a template draws, already resolved to millimetres on the page. */
sealed class TPrim {
    abstract val clip: RectM

    class Line(
        val x1: Double, val y1: Double, val x2: Double, val y2: Double,
        val width: Double, val dashOn: Double, val dashOff: Double,
        override val clip: RectM
    ) : TPrim()

    class Box(
        val rect: RectM, val rx: Double,
        val fill: Boolean,
        val width: Double, val dashOn: Double, val dashOff: Double,
        override val clip: RectM
    ) : TPrim()

    class Oval(
        val cx: Double, val cy: Double, val rx: Double, val ry: Double,
        val fill: Boolean,
        val width: Double, val dashOn: Double, val dashOff: Double,
        override val clip: RectM
    ) : TPrim()

    class Poly(
        /** x0, y0, x1, y1, ... */
        val points: DoubleArray,
        val closed: Boolean,
        val fill: Boolean,
        val width: Double, val dashOn: Double, val dashOff: Double,
        override val clip: RectM
    ) : TPrim()

    class Text(
        val text: String, val x: Double, val y: Double,
        val size: Double, val font: String, val bold: Boolean, val italic: Boolean,
        val align: String, val baseline: String, val rotate: Int,
        override val clip: RectM
    ) : TPrim()

    class Picture(
        val src: String, val rect: RectM, val fit: String, val position: String,
        override val clip: RectM
    ) : TPrim()
}

/** One colour drawn as a single layer, so shapes of the same colour never darken where they cross. */
class TLayer(val color: Int, val alpha: Int) {
    val prims = ArrayList<TPrim>()
}

/** A picture a template draws, in the size it was stored at. [handle] is whatever the host draws. */
class TemplatePicture(val width: Int, val height: Int, val handle: Any?)

/** Finds the pictures a package holds, by the `src` a template names. */
interface TemplatePictures {
    fun load(src: String): TemplatePicture?

    companion object {
        val NONE = object : TemplatePictures {
            override fun load(src: String): TemplatePicture? = null
        }
    }
}

/** A template laid out for one page: its paper size in millimetres and the layers to paint, in order. */
class TemplateOutput(val pageW: Double, val pageH: Double, val layers: List<TLayer>)

/**
 * What a laid-out template is drawn on. Kept free of Android types so the same layout can be drawn
 * to a page, to a thumbnail, or to a preview image.
 */
interface TemplateCanvas {
    fun save()
    fun restore()
    fun clip(l: Float, t: Float, r: Float, b: Float)
    fun alphaLayer(l: Float, t: Float, r: Float, b: Float, alpha: Float)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, dashOn: Float, dashOff: Float, color: Int)
    fun box(l: Float, t: Float, r: Float, b: Float, rx: Float, fill: Boolean, width: Float, dashOn: Float, dashOff: Float, color: Int)
    fun oval(cx: Float, cy: Float, rx: Float, ry: Float, fill: Boolean, width: Float, dashOn: Float, dashOff: Float, color: Int)
    fun poly(points: FloatArray, closed: Boolean, fill: Boolean, width: Float, dashOn: Float, dashOff: Float, color: Int)
    fun text(
        text: String, x: Float, y: Float, size: Float,
        font: String, bold: Boolean, italic: Boolean,
        align: String, baseline: String, rotate: Int, color: Int
    )
    fun picture(picture: TemplatePicture, l: Float, t: Float, r: Float, b: Float)
}
