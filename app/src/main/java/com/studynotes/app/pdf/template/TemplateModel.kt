package com.studynotes.app.pdf.template

import kotlin.math.abs

/**
 * A page template read from an `.xtemplate` file: what is printed on a blank sheet, described as
 * data so one file draws the same design on a page of any size. The format is documented in the
 * spec that ships with the templates; this file holds the model the reader builds and the layout
 * evaluates.
 */
class Template(
    val name: String,
    /** "page" or "cover": where the host offers it. It never changes how it draws. */
    val kind: String,
    val items: List<TemplateNode>,
    val style: Style,
    val params: Map<String, TemplateParam>
) {
    val isCover: Boolean get() = kind == "cover"
}

/** A user-adjustable value a template declares: a length in mm, a number, an integer or a colour. */
class TemplateParam(
    val name: String,
    /** "length", "number", "integer" or "color". */
    val type: String,
    /** The default, already in the parameter's own units; for a colour, the ARGB value. */
    val defaultNumber: Double = 0.0,
    val defaultColor: Int = 0,
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    val label: String? = null,
    /** "spacing" marks the one length the host's main spacing control drives. */
    val role: String? = null
) {
    val isColor: Boolean get() = type == "color"
}

/** The values a page shows a template with: numbers by parameter name, and colours by parameter name. */
class TemplateValues(
    val numbers: Map<String, Double> = emptyMap(),
    val colours: Map<String, Int> = emptyMap()
)

/** Style properties, inherited by every node below the one that sets them. A null field inherits. */
class Style(
    val stroke: ColourSpec? = null,
    val strokeWidth: Expr? = null,
    val dashOn: Expr? = null,
    val dashOff: Expr? = null,
    val fill: ColourSpec? = null,
    val opacity: Double? = null,
    val font: String? = null,
    val size: Expr? = null,
    val weight: String? = null,
    val italic: Boolean? = null,
    val align: String? = null,
    val baseline: String? = null,
    val rotate: Int? = null
) {
    /** This style laid over [parent]: every field set here wins, the rest is inherited. */
    fun over(parent: Style): Style {
        val own = opacity
        val below = parent.opacity
        val alpha = if (own == null) below else if (below == null) own else own * below
        return Style(
        stroke = stroke ?: parent.stroke,
        strokeWidth = strokeWidth ?: parent.strokeWidth,
        dashOn = dashOn ?: parent.dashOn,
        dashOff = dashOff ?: parent.dashOff,
        fill = fill ?: parent.fill,
        opacity = alpha,
        font = font ?: parent.font,
        size = size ?: parent.size,
        weight = weight ?: parent.weight,
        italic = italic ?: parent.italic,
        align = align ?: parent.align,
        baseline = baseline ?: parent.baseline,
        rotate = rotate ?: parent.rotate
        )
    }

    companion object {
        val EMPTY = Style()

        /** What a template starts from when it sets nothing: a thin ink line, no fill, black text. */
        val ROOT = Style(
            stroke = ColourSpec.Ink,
            strokeWidth = Expr.of(0.25),
            fill = ColourSpec.None,
            opacity = 1.0,
            font = "sans",
            size = Expr.of(3.5),
            weight = "normal",
            italic = false,
            align = "start",
            baseline = "alphabetic",
            rotate = 0
        )
    }
}

/** A colour as written in a template: the host's two inks, a literal, or a colour parameter's name. */
sealed class ColourSpec {
    object Ink : ColourSpec()
    object Accent : ColourSpec()
    object None : ColourSpec()
    class Literal(val argb: Int) : ColourSpec()
    class Param(val name: String) : ColourSpec()
}

/** One node of a template: a box of children, a repetition, or a shape. */
sealed class TemplateNode {
    abstract val style: Style

    /** A box for its children, optionally clipping them to it. */
    class Group(
        val x: Expr?, val y: Expr?, val w: Expr?, val h: Expr?,
        /** Top, right, bottom, left, as CSS shorthand. */
        val inset: List<Expr>?,
        val clip: Boolean,
        override val style: Style,
        val children: List<TemplateNode>
    ) : TemplateNode()

    /** Draws its children once per cell along one axis, both, or in place. */
    class Repeat(
        /** "x", "y", "xy" or "none". */
        val axis: String,
        val period: Expr?, val periodY: Expr?,
        val count: Expr?, val countY: Expr?,
        /** "repeat", "space", "round" or "center". */
        val fit: String, val fitY: String,
        val stagger: Expr?,
        val extend: Boolean,
        val indexNames: List<String>,
        override val style: Style,
        val children: List<TemplateNode>
    ) : TemplateNode()

    /** One shape: line, hline, vline, hatch, rect, circle, ellipse, dot, polyline, polygon, text, image. */
    class Shape(
        val kind: String,
        val props: Map<String, Expr>,
        val points: List<Pair<Expr, Expr>>?,
        val text: List<String>?,
        val select: Expr?,
        val src: String?,
        /** An image's fit ("contain", "cover", "stretch") and where it sits in its box. */
        val fit: String? = null,
        val position: String? = null,
        override val style: Style
    ) : TemplateNode()
}

/** A length written as a number in mm, or as an expression string. */
class Expr(val node: ExprNode, val source: String) {
    fun eval(ctx: EvalContext): Double {
        val v = node.eval(ctx)
        if (v.isNaN() || v.isInfinite()) throw TemplateException("expression is not a number: $source")
        return v
    }

    companion object {
        fun of(v: Double) = Expr(ExprNode.Num(v), v.toString())
    }
}

class TemplateException(message: String) : Exception(message)

/** What an expression sees: the box it is measured in, the percent reference, and the names in scope. */
class EvalContext(
    /** Width and height of the current box, in mm. */
    val w: Double,
    val h: Double,
    /** What `%` means for the property being read. */
    val pct: Double,
    val vars: Map<String, Double> = emptyMap(),
    val params: Map<String, Double> = emptyMap()
) {
    fun varOf(name: String): Double? = when (name) {
        "W" -> w
        "H" -> h
        "pi" -> Math.PI
        else -> vars[name] ?: params[name]
    }
}

/** A compiled expression tree. */
sealed class ExprNode {
    class Num(val v: Double) : ExprNode() {
        override fun eval(ctx: EvalContext) = v
    }

    class Scaled(val v: Double, val unit: String) : ExprNode() {
        override fun eval(ctx: EvalContext) = when (unit) {
            "mm" -> v
            "cm" -> v * 10.0
            "in" -> v * 25.4
            "pt" -> v * 25.4 / 72.0
            "deg" -> v
            "%" -> v * ctx.pct / 100.0
            else -> v
        }
    }

    class Name(val name: String) : ExprNode() {
        override fun eval(ctx: EvalContext): Double =
            ctx.varOf(name) ?: throw TemplateException("unknown name: $name")
    }

    class Unary(val negate: Boolean, val inner: ExprNode) : ExprNode() {
        override fun eval(ctx: EvalContext): Double = inner.eval(ctx).let { if (negate) -it else it }
    }

    class Binary(val op: Char, val a: ExprNode, val b: ExprNode) : ExprNode() {
        override fun eval(ctx: EvalContext): Double {
            val x = a.eval(ctx)
            val y = b.eval(ctx)
            return when (op) {
                '+' -> x + y
                '-' -> x - y
                '*' -> x * y
                else -> {
                    if (abs(y) < 1e-12) throw TemplateException("division by zero")
                    x / y
                }
            }
        }
    }

    class Call(val name: String, val args: List<ExprNode>) : ExprNode() {
        override fun eval(ctx: EvalContext): Double {
            val v = DoubleArray(args.size) { args[it].eval(ctx) }
            fun one() = v[0]
            return when (name) {
                "min" -> v.min()
                "max" -> v.max()
                "abs" -> abs(one())
                "floor" -> kotlin.math.floor(one())
                "ceil" -> kotlin.math.ceil(one())
                "round" -> if (one() < 0) -kotlin.math.floor(-one() + 0.5) else kotlin.math.floor(one() + 0.5)
                "mod" -> {
                    val b = v[1]
                    if (abs(b) < 1e-12) throw TemplateException("division by zero")
                    one() - b * kotlin.math.floor(one() / b)
                }
                "sqrt" -> kotlin.math.sqrt(one())
                "pow" -> Math.pow(v[0], v[1])
                "sin" -> kotlin.math.sin(Math.toRadians(one()))
                "cos" -> kotlin.math.cos(Math.toRadians(one()))
                "tan" -> kotlin.math.tan(Math.toRadians(one()))
                "log10" -> {
                    if (one() <= 0) throw TemplateException("log10 of a non-positive number")
                    kotlin.math.log10(one())
                }
                else -> throw TemplateException("unknown function: $name")
            }
        }
    }

    abstract fun eval(ctx: EvalContext): Double
}
