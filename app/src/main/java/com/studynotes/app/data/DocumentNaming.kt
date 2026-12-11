package com.studynotes.app.data

import android.content.Intent
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * Works out the name a PDF should carry in the library.
 *
 * A file handed over by another app often arrives with a generated name: the provider's
 * DISPLAY_NAME can be a bare number, and a provider that answers no query at all leaves only the
 * uri's last segment. The real name, when the sending app knows it, sits in one of a few places
 * beside the file. They are tried in order, and the first that reads like a real name wins. A name
 * that already reads like a real name is never replaced.
 */
object DocumentNaming {

    /** What the sending app put beside the file, in the order it is worth trying. */
    data class Hints(
        val title: String? = null,
        val clipLabel: String? = null,
        val subject: String? = null,
        val text: String? = null
    ) {
        companion object {
            /** The hints an incoming share or "open with" intent carries. */
            fun from(intent: Intent?): Hints {
                if (intent == null) return Hints()
                return Hints(
                    title = intent.getStringExtra(Intent.EXTRA_TITLE),
                    clipLabel = intent.clipData?.description?.label?.toString(),
                    subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
                    text = intent.getStringExtra(Intent.EXTRA_TEXT)
                )
            }
        }
    }

    /**
     * The title to store for [uri]. [providerName] is what the provider's DISPLAY_NAME answered,
     * [localCopy] the file the PDF was copied to, read for the document's own Title when nothing
     * the sending app offered names it.
     */
    fun resolve(
        uri: Uri,
        providerName: String?,
        hints: Hints?,
        localCopy: File?
    ): String = resolveName(
        providerName = providerName,
        lastPathSegment = uri.lastPathSegment,
        hints = hints,
        embeddedTitle = localCopy?.let { pdfTitle(it) },
        fallback = "Untitled"
    )

    /**
     * The same order for any file the app takes in: the provider's display name, the uri's last
     * segment, what the sending app put beside the file, then the title the file carries itself.
     * A PDF has that title in its info dictionary; an audio file has it in its tags. [fallback] is
     * used only when nothing at all named the file.
     */
    fun resolveName(
        providerName: String?,
        lastPathSegment: String?,
        hints: Hints?,
        embeddedTitle: String?,
        fallback: String
    ): String {
        val offered = ArrayList<String?>(8)
        offered.add(providerName)
        offered.add(lastPathSegment)
        hints?.let {
            offered.add(it.title)
            offered.add(it.clipLabel)
            offered.add(it.subject)
            offered.add(firstLine(it.text))
        }
        offered.firstOrNull { it != null && isRealName(it) }?.let { return clean(it) }

        if (embeddedTitle != null && isRealName(embeddedTitle)) return clean(embeddedTitle)

        // Nothing here named the file, so keep what the provider said even when it is only a number.
        val keep = offered.firstOrNull { !it.isNullOrBlank() } ?: fallback
        return clean(keep)
    }

    /** True when [raw] reads like a name a person would recognise, not a number a provider made up. */
    fun isRealName(raw: String?): Boolean {
        val stem = stemOf(raw)
        if (stem.isBlank()) return false
        if (stem.none { it.isLetter() }) return false
        // A hash or a uuid carries letters too, but only the hex ones, and it is still generated.
        val hexOnly = stem.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == '-' }
        if (hexOnly && stem.count { it.isDigit() } >= 8) return false
        return true
    }

    /** A title ready to store: no file extension, no control characters, one line, bounded length. */
    fun clean(raw: String): String {
        val flat = raw
            .map { if (it.isISOControl()) ' ' else it }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
        val stem = stemOf(flat).ifBlank { flat }
        return stem.take(120).trim().ifBlank { "Untitled" }
    }

    private fun stemOf(raw: String?): String {
        if (raw == null) return ""
        val name = raw.substringAfterLast('/').substringAfterLast('\\')
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    /** EXTRA_TEXT is often a whole message, so only a short single line can be a file name. */
    private fun firstLine(text: String?): String? {
        val line = text?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: return null
        if (line.length > 120) return null
        // A shared link is a message, not a name.
        if (line.contains("://") || line.startsWith("www.")) return null
        return line
    }

    // ---------- The PDF's own Title ----------

    /**
     * The document Title from the PDF's own info dictionary, when it is stored in plain sight.
     * A Title kept inside a compressed object stream is not found here; the caller falls back.
     */
    private fun pdfTitle(file: File): String? {
        val length = file.length()
        if (length < 32L) return null
        val window = minOf(length, 512L * 1024L).toInt()
        val bytes = ByteArray(window)
        try {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(length - window)
                raf.readFully(bytes)
            }
        } catch (e: Exception) {
            return null
        }
        val text = String(bytes, StandardCharsets.ISO_8859_1)
        var from = text.indexOf("/Title")
        while (from >= 0) {
            readValue(text, from + 6)?.let { value ->
                if (value.isNotBlank()) return value
            }
            from = text.indexOf("/Title", from + 6)
        }
        return null
    }

    private fun readValue(text: String, start: Int): String? {
        var i = start
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length) return null
        return when (text[i]) {
            '(' -> readLiteral(text, i)
            '<' -> if (i + 1 < text.length && text[i + 1] == '<') null else readHex(text, i)
            else -> null
        }
    }

    private fun readLiteral(text: String, open: Int): String? {
        val out = ByteArrayOutputStream()
        var depth = 0
        var i = open + 1
        while (i < text.length) {
            val c = text[i]
            if (c == '\\') {
                i++
                if (i >= text.length) return null
                val esc = text[i]
                if (esc in '0'..'7') {
                    var value = 0
                    var digits = 0
                    while (digits < 3 && i < text.length && text[i] in '0'..'7') {
                        value = value * 8 + (text[i] - '0')
                        i++
                        digits++
                    }
                    out.write(value and 0xFF)
                    continue
                }
                when (esc) {
                    'n' -> out.write('\n'.code)
                    'r' -> out.write('\r'.code)
                    't' -> out.write('\t'.code)
                    'b' -> out.write(8)
                    'f' -> out.write(12)
                    '\r', '\n' -> Unit
                    else -> out.write(esc.code)
                }
            } else if (c == '(') {
                depth++
                out.write(c.code)
            } else if (c == ')') {
                if (depth == 0) return decode(out.toByteArray())
                depth--
                out.write(c.code)
            } else {
                out.write(c.code)
            }
            i++
        }
        return null
    }

    private fun readHex(text: String, open: Int): String? {
        val digits = StringBuilder()
        var i = open + 1
        while (i < text.length && text[i] != '>') {
            val c = text[i]
            if (c.isDigit() || c in 'a'..'f' || c in 'A'..'F') digits.append(c)
            i++
        }
        if (i >= text.length) return null
        if (digits.length % 2 != 0) digits.append('0')
        val bytes = ByteArray(digits.length / 2) { index ->
            digits.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
        return decode(bytes)
    }

    private fun decode(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        return when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
            else -> String(bytes, StandardCharsets.ISO_8859_1)
        }?.replace("\u0000", "")
    }
}
