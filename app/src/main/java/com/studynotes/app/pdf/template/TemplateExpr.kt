package com.studynotes.app.pdf.template

/**
 * Reads the small arithmetic language templates are written in: numbers with units, the names in
 * scope, the four operators and a handful of functions. One expression is compiled once, then
 * evaluated for every cell it lands in.
 */
object TemplateExprParser {

    private val UNITS = setOf("mm", "cm", "in", "pt", "deg")

    fun parse(text: String): Expr {
        if (text.length > 1000) throw TemplateException("expression is longer than 1000 characters")
        val p = Parser(text)
        val node = p.expression()
        p.skipSpace()
        if (!p.done()) throw TemplateException("unexpected '${text[p.at]}' in \"$text\"")
        return Expr(node, text)
    }

    private class Parser(val s: String) {
        var at = 0

        fun done() = at >= s.length

        fun skipSpace() {
            while (at < s.length && s[at].isWhitespace()) at++
        }

        fun peek(): Char? {
            skipSpace()
            return if (at < s.length) s[at] else null
        }

        fun expression(): ExprNode {
            var left = product()
            while (true) {
                val c = peek() ?: return left
                if (c != '+' && c != '-') return left
                at++
                left = ExprNode.Binary(c, left, product())
            }
        }

        private fun product(): ExprNode {
            var left = unary()
            while (true) {
                val c = peek() ?: return left
                if (c != '*' && c != '/') return left
                at++
                left = ExprNode.Binary(c, left, unary())
            }
        }

        private fun unary(): ExprNode {
            val c = peek()
            if (c == '+' || c == '-') {
                at++
                return ExprNode.Unary(c == '-', unary())
            }
            return atom()
        }

        private fun atom(): ExprNode {
            val c = peek() ?: throw TemplateException("expression ends too early: \"$s\"")
            if (c == '(') {
                at++
                val inner = expression()
                if (peek() != ')') throw TemplateException("missing ')' in \"$s\"")
                at++
                return inner
            }
            if (c.isDigit() || c == '.') return number()
            if (c.isLetter() || c == '_') return name()
            throw TemplateException("unexpected '$c' in \"$s\"")
        }

        private fun number(): ExprNode {
            val start = at
            while (at < s.length && s[at].isDigit()) at++
            if (at < s.length && s[at] == '.') {
                at++
                while (at < s.length && s[at].isDigit()) at++
            }
            val v = s.substring(start, at).toDoubleOrNull() ?: throw TemplateException("bad number in \"$s\"")
            if (at < s.length && s[at] == '%') {
                at++
                return ExprNode.Scaled(v, "%")
            }
            val unitStart = at
            while (at < s.length && s[at].isLetter()) at++
            if (at > unitStart) {
                val unit = s.substring(unitStart, at)
                if (unit !in UNITS) throw TemplateException("unknown unit \"$unit\" in \"$s\"")
                return ExprNode.Scaled(v, unit)
            }
            return ExprNode.Num(v)
        }

        private fun name(): ExprNode {
            val start = at
            while (at < s.length && (s[at].isLetterOrDigit() || s[at] == '_')) at++
            val name = s.substring(start, at)
            if (peek() == '(') {
                at++
                val args = ArrayList<ExprNode>()
                if (peek() != ')') {
                    while (true) {
                        args += expression()
                        val c = peek()
                        if (c == ',') {
                            at++
                            continue
                        }
                        break
                    }
                }
                if (peek() != ')') throw TemplateException("missing ')' after $name in \"$s\"")
                at++
                return ExprNode.Call(name, args)
            }
            return ExprNode.Name(name)
        }
    }

    /** `{expr}` and `{expr:0N}` inside a text string: the value, or an integer zero-padded to N digits. */
    fun interpolate(text: String, ctx: EvalContext): String {
        if (text.indexOf('{') < 0) return text
        val out = StringBuilder(text.length + 8)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '{' && i + 1 < text.length && text[i + 1] == '{') {
                out.append('{')
                i += 2
                continue
            }
            if (c == '}' && i + 1 < text.length && text[i + 1] == '}') {
                out.append('}')
                i += 2
                continue
            }
            if (c != '{') {
                out.append(c)
                i++
                continue
            }
            val close = text.indexOf('}', i + 1)
            if (close < 0) {
                out.append(c)
                i++
                continue
            }
            val body = text.substring(i + 1, close)
            val colon = body.lastIndexOf(':')
            val exprText = if (colon >= 0) body.substring(0, colon) else body
            val pad = if (colon >= 0) {
                body.substring(colon + 1).trim().removePrefix("0").toIntOrNull()
            } else {
                null
            }
            val value = runCatching { parse(exprText).eval(ctx) }.getOrElse { throw TemplateException("bad text expression: $body") }
            out.append(if (pad != null) value.toLong().toString().padStart(pad, '0') else formatNumber(value))
            i = close + 1
        }
        return out.toString()
    }

    /** An integral value prints without decimals; anything else keeps up to three, no trailing zeros. */
    fun formatNumber(v: Double): String {
        val rounded = kotlin.math.round(v * 1000.0) / 1000.0
        if (rounded == kotlin.math.floor(rounded) && abs(rounded) < 1e15) return rounded.toLong().toString()
        return rounded.toString()
    }

    private fun abs(v: Double) = if (v < 0) -v else v
}
