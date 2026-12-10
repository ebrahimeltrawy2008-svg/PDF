package com.studynotes.app.pdf.template

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Reads an `.xtemplate` file's JSON into a [Template]. Unknown properties and unknown node types are
 * ignored, as the format asks, so a newer file still draws everything this reader knows.
 */
object TemplateReader {

    const val MAX_TEXT_BYTES = 1 shl 20
    private const val MAX_NODES = 10000

    fun read(text: String): Template {
        if (text.length > MAX_TEXT_BYTES) throw TemplateException("template is larger than 1 MiB")
        val root = try {
            JsonParser.parseString(text)
        } catch (e: Exception) {
            throw TemplateException("template is not JSON")
        }
        if (!root.isJsonObject) throw TemplateException("template is not a JSON object")
        val o = root.asJsonObject
        val version = o.int("xtemplate") ?: throw TemplateException("template has no version")
        if (version < 1) throw TemplateException("template version $version is not readable")
        val params = readParams(o.getAsJsonObject("params"))
        val colourParams = params.values.filter { it.isColor }.map { it.name }.toSet()
        val rootStyle = readStyle(o, colourParams) ?: Style.EMPTY
        var count = 0
        val items = readNodes(o.getAsJsonArray("items"), colourParams, params.keys) { ++count > MAX_NODES }
        return Template(
            name = o.string("name") ?: "Template",
            kind = o.string("kind") ?: "page",
            items = items,
            style = rootStyle,
            params = params
        )
    }

    // ---- parameters ----

    private fun readParams(o: JsonObject?): Map<String, TemplateParam> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, TemplateParam>()
        for ((name, value) in o.entrySet()) {
            if (!value.isJsonObject) continue
            if (!isPlainName(name)) continue
            val p = value.asJsonObject
            val type = p.string("type") ?: continue
            val label = p.string("label")
            val min = p.number("min")
            val max = p.number("max")
            val step = p.number("step")
            val role = p.string("role")
            when (type) {
                "color" -> {
                    val spec = p.string("default") ?: continue
                    val argb = colourLiteral(spec) ?: continue
                    out[name] = TemplateParam(name, type, defaultColor = argb, label = label, role = role)
                }
                "length", "number", "integer" -> {
                    val def = p.get("default") ?: continue
                    val v = runCatching { lengthValue(def).eval(EvalContext(0.0, 0.0, 0.0)) }.getOrNull() ?: continue
                    out[name] = TemplateParam(name, type, defaultNumber = v, min = min, max = max, step = step, label = label, role = role)
                }
                else -> continue
            }
        }
        return out
    }

    private fun isPlainName(name: String): Boolean {
        if (name.isEmpty()) return false
        if (!(name[0].isLetter() || name[0] == '_')) return false
        if (!name.all { it.isLetterOrDigit() || it == '_' }) return false
        return name !in setOf("W", "H", "i", "j", "pi")
    }

    private fun colourLiteral(text: String): Int? {
        val t = text.trim()
        if (t.equals("ink", true) || t.equals("accent", true) || t.equals("none", true)) return null
        return TemplateColours.byHex(t) ?: TemplateColours.byName(t)
    }

    // ---- style ----

    private fun readStyle(o: JsonObject, colourParams: Set<String>): Style? {
        val stroke = o.string("stroke")?.let { colourSpec(it, colourParams) }
        val fill = o.string("fill")?.let { colourSpec(it, colourParams) }
        val width = o.get("strokeWidth")?.let { runCatching { lengthValue(it) }.getOrNull() }
        val dash = o.get("dash")?.let { d ->
            if (!d.isJsonArray) null else {
                val a = d.asJsonArray
                if (a.size() < 2) null else runCatching { lengthValue(a[0]) to lengthValue(a[1]) }.getOrNull()
            }
        }
        val opacity = o.number("opacity")
        val size = o.get("size")?.let { runCatching { lengthValue(it) }.getOrNull() }
        val rotate = o.number("rotate")?.let { ((it / 90.0).toInt() % 4 + 4) % 4 * 90 }
        val s = Style(
            stroke = stroke,
            strokeWidth = width,
            dashOn = dash?.first,
            dashOff = dash?.second,
            fill = fill,
            opacity = opacity,
            font = o.string("font"),
            size = size,
            weight = o.string("weight"),
            italic = o.boolean("italic"),
            align = o.string("align"),
            baseline = o.string("baseline"),
            rotate = rotate
        )
        return s
    }

    private fun colourSpec(text: String, colourParams: Set<String>): ColourSpec {
        val t = text.trim()
        if (t.equals("ink", true)) return ColourSpec.Ink
        if (t.equals("accent", true)) return ColourSpec.Accent
        if (t.equals("none", true)) return ColourSpec.None
        if (t in colourParams) return ColourSpec.Param(t)
        TemplateColours.byHex(t)?.let { return ColourSpec.Literal(it) }
        TemplateColours.byName(t)?.let { return ColourSpec.Literal(it) }
        return ColourSpec.Ink
    }

    // ---- nodes ----

    private fun readNodes(array: JsonArray?, colourParams: Set<String>, paramNames: Set<String>, tooMany: () -> Boolean): List<TemplateNode> {
        if (array == null) return emptyList()
        val out = ArrayList<TemplateNode>(array.size())
        for (element in array) {
            if (tooMany()) break
            if (!element.isJsonObject) continue
            readNode(element.asJsonObject, colourParams, paramNames)?.let { out += it }
        }
        return out
    }

    private fun readNode(o: JsonObject, colourParams: Set<String>, paramNames: Set<String>): TemplateNode? {
        val type = o.string("type") ?: return null
        val style = readStyle(o, colourParams) ?: Style.EMPTY
        return when (type) {
            "group" -> TemplateNode.Group(
                x = o.expr("x", paramNames), y = o.expr("y", paramNames),
                w = o.expr("w", paramNames), h = o.expr("h", paramNames),
                inset = readInset(o.get("inset"), paramNames),
                clip = o.boolean("clip") ?: false,
                style = style,
                children = readNodes(o.getAsJsonArray("children"), colourParams, paramNames) { false }
            )
            "repeat" -> {
                val axis = o.string("axis") ?: "y"
                if (axis !in setOf("x", "y", "xy", "none")) return null
                val period = o.get("period")
                val count = o.get("count")
                val fit = o.get("fit")
                val stagger = o.expr("stagger", paramNames)
                val names = ArrayList<String>()
                when (val index = o.get("index")) {
                    null -> Unit
                    is JsonArray -> for (e in index) if (e.isJsonPrimitive) names += e.asString
                    else -> if (index.isJsonPrimitive) names += index.asString
                }
                TemplateNode.Repeat(
                    axis = axis,
                    period = pairOrOne(period, 0, paramNames),
                    periodY = pairOrOne(period, 1, paramNames),
                    count = pairOrOne(count, 0, paramNames),
                    countY = pairOrOne(count, 1, paramNames),
                    fit = fitOrOne(fit, 0),
                    fitY = fitOrOne(fit, 1),
                    stagger = stagger,
                    extend = o.boolean("extend") ?: false,
                    indexNames = names,
                    style = style,
                    children = readNodes(o.getAsJsonArray("children"), colourParams, paramNames) { false }
                )
            }
            "path" -> null
            else -> readShape(type, o, style, paramNames)
        }
    }

    private fun readShape(type: String, o: JsonObject, style: Style, paramNames: Set<String>): TemplateNode? {
        val props = HashMap<String, Expr>()
        for (name in LENGTH_PROPS) o.expr(name, paramNames)?.let { props[name] = it }
        val points = readPoints(o.get("points"), paramNames)
        val text: List<String>? = when (val t = o.get("text")) {
            null -> null
            is JsonArray -> t.mapNotNull { if (it.isJsonPrimitive) it.asString else null }
            else -> if (t.isJsonPrimitive) listOf(t.asString) else null
        }
        return TemplateNode.Shape(
            kind = type,
            props = props,
            points = points,
            text = text,
            select = o.expr("select", paramNames),
            src = o.string("src"),
            fit = o.string("fit"),
            position = o.string("position"),
            style = style
        )
    }

    private fun readPoints(e: JsonElement?, paramNames: Set<String>): List<Pair<Expr, Expr>>? {
        if (e == null) return null
        if (e.isJsonPrimitive) {
            val parts = e.asString.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
            if (parts.size < 4 || parts.size % 2 != 0) return null
            return (0 until parts.size step 2).map { parseExpr(parts[it]) to parseExpr(parts[it + 1]) }
        }
        if (!e.isJsonArray) return null
        val out = ArrayList<Pair<Expr, Expr>>()
        for (p in e.asJsonArray) {
            if (!p.isJsonArray) continue
            val pair = p.asJsonArray
            if (pair.size() < 2) continue
            out += lengthValue(pair[0]) to lengthValue(pair[1])
        }
        return out
    }

    private fun readInset(e: JsonElement?, paramNames: Set<String>): List<Expr>? {
        if (e == null) return null
        val list: List<Expr> = if (e.isJsonArray) e.asJsonArray.map { lengthValue(it) } else listOf(lengthValue(e))
        return when (list.size) {
            1 -> listOf(list[0], list[0], list[0], list[0])
            2 -> listOf(list[0], list[1], list[0], list[1])
            3 -> listOf(list[0], list[1], list[2], list[1])
            4 -> list
            else -> null
        }
    }

    private fun pairOrOne(e: JsonElement?, index: Int, paramNames: Set<String>): Expr? {
        if (e == null) return null
        if (!e.isJsonArray) return lengthValue(e)
        val a = e.asJsonArray
        val pick = if (a.size() == 1) a[0] else (if (index < a.size()) a[index] else return null)
        return lengthValue(pick)
    }

    private fun fitOrOne(e: JsonElement?, index: Int): String {
        val fallback = "repeat"
        if (e == null) return fallback
        if (!e.isJsonArray) return if (e.isJsonPrimitive) e.asString else fallback
        val a = e.asJsonArray
        val pick = if (a.size() == 1) a[0] else (if (index < a.size()) a[index] else return fallback)
        return if (pick.isJsonPrimitive) pick.asString else fallback
    }

    /** A property read as an expression: a JSON number is millimetres, a string is parsed. */
    fun lengthValue(e: JsonElement): Expr {
        if (e.isJsonPrimitive) {
            val p = e.asJsonPrimitive
            if (p.isNumber) return Expr.of(p.asDouble)
            return parseExpr(p.asString)
        }
        throw TemplateException("a length must be a number or an expression")
    }

    private fun parseExpr(text: String): Expr = TemplateExprParser.parse(text.trim())

    private fun JsonObject.expr(name: String, paramNames: Set<String>): Expr? {
        val e = get(name) ?: return null
        return runCatching { lengthValue(e) }.getOrNull()
    }

    private fun JsonObject.string(name: String): String? {
        val e = get(name) ?: return null
        return if (e.isJsonPrimitive) e.asString else null
    }

    private fun JsonObject.number(name: String): Double? {
        val e = get(name) ?: return null
        return if (e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asDouble else null
    }

    private fun JsonObject.int(name: String): Int? = number(name)?.toInt()

    private fun JsonObject.boolean(name: String): Boolean? {
        val e = get(name) ?: return null
        return if (e.isJsonPrimitive && e.asJsonPrimitive.isBoolean) e.asBoolean else null
    }

    /** Every property a shape may carry that is read as a length, with the axis it is measured on. */
    private val LENGTH_PROPS = listOf(
        "x", "y", "w", "h", "x1", "y1", "x2", "y2", "cx", "cy", "r", "rx", "ry",
        "angle", "period", "offset"
    )
}
