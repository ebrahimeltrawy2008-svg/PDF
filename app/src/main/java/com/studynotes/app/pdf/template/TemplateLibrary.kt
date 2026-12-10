package com.studynotes.app.pdf.template

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/**
 * The page templates the app knows: the examples that ship inside it, and the ones the user imports.
 * A template that draws pictures is a package (a ZIP with `template.json` and its pictures inside),
 * kept as a file so the pictures never sit in the heap.
 */
object TemplateLibrary {

    /** One template: where it came from, and the file or asset that holds it. */
    class Entry(
        /** What a page stores to say it shows this template. */
        val key: String,
        val name: String,
        /** "page" or "cover". */
        val kind: String,
        val asset: String?,
        val file: File?,
        val imported: Boolean
    )

    private const val ASSET_DIR = "templates/examples"
    private const val EXT = ".xtemplate"
    private const val MAX_PICTURE_SIDE = 2048

    @Volatile
    private var assets: android.content.res.AssetManager? = null

    @Volatile
    private var dir: File? = null

    @Volatile
    private var entries: List<Entry> = emptyList()

    private val templates = HashMap<String, Template?>()
    private val pictures = HashMap<String, TemplatePictures>()
    private val bundledFiles = HashMap<String, File>()

    /** Reads the template list. Cheap: a package is only copied out of the APK the first time it is drawn. */
    fun init(context: Context) {
        val app = context.applicationContext
        assets = app.assets
        dir = File(app.filesDir, "templates").apply { mkdirs() }
        reload()
    }

    fun reload() {
        val am = assets ?: return
        val found = ArrayList<Entry>()
        val names = runCatching { am.list(ASSET_DIR) }.getOrNull() ?: emptyArray()
        for (name in names.sorted()) {
            if (!name.endsWith(EXT)) continue
            val key = "x:$name"
            val file = runCatching { readTemplate(am, "$ASSET_DIR/$name") }.getOrNull() ?: continue
            found += Entry(key, file.name, file.kind, "$ASSET_DIR/$name", null, false)
        }
        val importedDir = File(dir, "imported")
        importedDir.listFiles()?.sortedBy { it.name }?.forEach { f ->
            if (!f.isFile || !f.name.endsWith(EXT)) return@forEach
            val t = runCatching { readFile(f) }.getOrNull() ?: return@forEach
            found += Entry("i:${f.name}", t.name, t.kind, null, f, true)
        }
        entries = found
    }

    /** Every template to offer, bundled first, then what the user imported. */
    fun entries(): List<Entry> = entries

    fun entry(key: String): Entry? = entries.firstOrNull { it.key == key }

    fun template(key: String): Template? {
        if (templates.containsKey(key)) return templates[key]
        val e = entry(key) ?: return null
        val t = runCatching {
            if (e.file != null) readFile(e.file) else readTemplate(assets ?: return null, e.asset ?: return null)
        }.getOrNull()
        templates[key] = t
        return t
    }

    /** The values a template starts from when a page has not overridden any. */
    fun defaultValues(t: Template): TemplateValues = TemplateValues(
        numbers = t.params.filterValues { !it.isColor }.mapValues { it.value.defaultNumber },
        colours = t.params.filterValues { it.isColor }.mapValues { it.value.defaultColor }
    )

    /** Draws [key]'s template onto [canvas], which is [widthPx] wide for a page [pageWmm] across. */
    fun paint(
        canvas: Canvas,
        key: String,
        widthPx: Float,
        heightPx: Float,
        pageWmm: Double,
        pageHmm: Double,
        values: TemplateValues,
        ink: Int,
        accent: Int,
        minLinePx: Float = 0f
    ) {
        val t = template(key) ?: return
        val scale = (widthPx / pageWmm).toFloat()
        val out = TemplateLayout(t, values, ink, accent).layout(pageWmm, pageHmm)
        TemplatePainter.paint(AndroidTemplateCanvas(canvas), out, scale, pictures(key), minLinePx)
    }

    /** Lays [key]'s template out without drawing it, for a caller that paints it itself. */
    fun layout(key: String, pageWmm: Double, pageHmm: Double, values: TemplateValues, ink: Int, accent: Int): TemplateOutput? {
        val t = template(key) ?: return null
        return TemplateLayout(t, values, ink, accent).layout(pageWmm, pageHmm)
    }

    fun pictures(key: String): TemplatePictures = pictures.getOrPut(key) {
        val e = entry(key)
        val pkg = when {
            e?.file != null && isPackage(e.file) -> e.file
            e?.asset != null -> bundledPackageFile(e.asset)
            else -> null
        }
        if (pkg == null) TemplatePictures.NONE else PackagePictures(pkg)
    }

    /** Copies a picked file in as a template the user keeps; null when it does not read as one. */
    fun import(context: Context, uri: Uri, name: String?): Entry? {
        val base = dir ?: return null
        val target = File(base, "imported").apply { mkdirs() }
        val safe = (name ?: uri.lastPathSegment ?: "template").substringAfterLast('/').substringAfterLast(':')
        val fileName = (safe.ifBlank { "template" }.removeSuffix(EXT)) + EXT
        val out = File(target, uniqueName(target, fileName))
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { input.copyTo(it) }
                true
            } ?: false
        }.getOrDefault(false)
        if (!ok || out.length() == 0L) {
            out.delete()
            return null
        }
        val t = runCatching { readFile(out) }.getOrNull()
        if (t == null) {
            out.delete()
            return null
        }
        templates.clear()
        reload()
        return entry("i:${out.name}")
    }

    fun remove(key: String): Boolean {
        val e = entry(key) ?: return false
        if (!e.imported) return false
        val gone = runCatching { e.file?.delete() ?: false }.getOrDefault(false)
        templates.remove(key)
        pictures.remove(key)
        reload()
        return gone
    }

    // ---- reading ----

    private fun uniqueName(dir: File, name: String): String {
        if (!File(dir, name).exists()) return name
        val stem = name.removeSuffix(EXT)
        var n = 2
        while (File(dir, "$stem ($n)$EXT").exists()) n++
        return "$stem ($n)$EXT"
    }

    /** Reads one bundled template, taking only `template.json` out of a package so its pictures stay on disk. */
    private fun readTemplate(am: android.content.res.AssetManager, asset: String): Template {
        val zip = runCatching {
            am.open(asset).use { input ->
                val head = ByteArray(2)
                input.read(head) == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
            }
        }.getOrDefault(false)
        if (!zip) {
            val bytes = am.open(asset).use { it.readBytes() }
            if (bytes.size > TemplateReader.MAX_TEXT_BYTES) throw TemplateException("template is larger than 1 MiB")
            return TemplateReader.read(String(bytes, Charsets.UTF_8))
        }
        java.util.zip.ZipInputStream(am.open(asset)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "template.json") {
                    return TemplateReader.read(String(zis.readBytes(), Charsets.UTF_8))
                }
                entry = zis.nextEntry
            }
        }
        throw TemplateException("package has no template.json")
    }

    private fun readFile(file: File): Template {
        if (isPackage(file)) {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry("template.json") ?: throw TemplateException("package has no template.json")
                val text = zip.getInputStream(entry).use { String(it.readBytes(), Charsets.UTF_8) }
                return TemplateReader.read(text)
            }
        }
        if (file.length() > TemplateReader.MAX_TEXT_BYTES) throw TemplateException("template is larger than 1 MiB")
        return TemplateReader.read(file.readText(Charsets.UTF_8))
    }

    private fun isPackage(file: File?): Boolean {
        if (file == null || !file.exists()) return false
        return runCatching {
            file.inputStream().use { input ->
                val head = ByteArray(2)
                input.read(head) == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
            }
        }.getOrDefault(false)
    }

    /** A bundled package copied out of the APK once, so its pictures can be read like any other file. */
    private fun bundledPackageFile(asset: String): File? {
        bundledFiles[asset]?.let { if (it.exists()) return it }
        val target = dir ?: return null
        val out = File(target, "bundled-" + asset.substringAfterLast('/'))
        if (!out.exists() || out.length() == 0L) {
            val am = assets ?: return null
            val ok = runCatching {
                am.open(asset).use { input -> FileOutputStream(out).use { input.copyTo(it) } }
                true
            }.getOrDefault(false)
            if (!ok) {
                out.delete()
                return null
            }
        }
        bundledFiles[asset] = out
        return out
    }

    /** The pictures of one package, decoded at most [MAX_PICTURE_SIDE] across. */
    private class PackagePictures(private val pkg: File) : TemplatePictures {
        private val cache = HashMap<String, TemplatePicture?>()

        override fun load(src: String): TemplatePicture? {
            if (cache.containsKey(src)) return cache[src]
            val picture = runCatching {
                ZipFile(pkg).use { zip ->
                    val entry = zip.getEntry(src) ?: return@use null
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_PICTURE_SIDE) sample *= 2
                    val bitmap = BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample }
                    ) ?: return@use null
                    TemplatePicture(bitmap.width, bitmap.height, bitmap)
                }
            }.getOrNull()
            cache[src] = picture
            return picture
        }
    }
}
