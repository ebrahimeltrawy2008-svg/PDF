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
 * The page templates the app knows: the designs that ship inside it, and the ones the user imports.
 *
 * A template is one of two things. It is a design drawn from an `.xtemplate` file (a JSON document,
 * or a package with its pictures inside), which is what the app ships and what an older version let
 * the user import. Or, since templates are imported as pictures and PDFs, it is a picture file or one
 * page of a PDF: a picture is a single template page shaped like the picture, and a PDF gives one
 * template page per page of the PDF, each shaped like that page.
 *
 * A design that draws pictures is a package, kept as a file so the pictures never sit in the heap.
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
        val imported: Boolean,
        /** The page shape the template asks for, in points; 0 when the page it sits on decides. */
        val widthPt: Float = 0f,
        val heightPt: Float = 0f,
        /** The page of [file] this entry stands for, when the template is a page of a PDF; -1 otherwise. */
        val pdfPage: Int = -1
    ) {
        /** True when the template carries its own page shape, as an imported picture or PDF page does. */
        val hasOwnSize: Boolean get() = widthPt > 1f && heightPt > 1f

        /** True when the template draws a picture or a PDF page rather than an `.xtemplate` design. */
        val isPicture: Boolean get() =
            pdfPage >= 0 || (file != null && TemplateMedia.isImage(file.name))
    }

    private const val ASSET_DIR = "templates/examples"
    private const val EXT = ".xtemplate"
    private const val MAX_PICTURE_SIDE = 2048

    /** The names the user gave the imported templates, and the page of a PDF each one shows. */
    private const val INDEX = "index.json"

    /** What the user changed about one imported file: its name, and which page of a PDF it shows. */
    class ImportedFile(var name: String? = null, var page: Int = 0)

    /** What a picked file turned into: the template it made, and the pages a PDF offered to choose from. */
    class Imported(val file: File?, val entry: Entry?, val pages: List<Pair<Float, Float>>)

    @Volatile
    private var assets: android.content.res.AssetManager? = null

    @Volatile
    private var dir: File? = null

    @Volatile
    private var entries: List<Entry> = emptyList()

    private val templates = HashMap<String, Template?>()
    private val pictures = HashMap<String, TemplatePictures>()
    private val bundledFiles = HashMap<String, File>()

    /** Reads the template list. Cheap: a design is only read when it is drawn, and an imported PDF is
     * listed from the page sizes written beside it when it was imported. */
    fun init(context: Context) {
        val app = context.applicationContext
        assets = app.assets
        dir = File(app.filesDir, "templates").apply { mkdirs() }
        reload()
    }

    fun reload() {
        val found = ArrayList<Entry>()
        val savedNames = readIndex()
        val am = assets
        val assetNames = if (am == null) emptyArray() else runCatching { am.list(ASSET_DIR) }.getOrNull() ?: emptyArray()
        for (name in assetNames.sorted()) {
            if (!name.endsWith(EXT)) continue
            val file = runCatching { readTemplate(am!!, "$ASSET_DIR/$name") }.getOrNull() ?: continue
            found += Entry("x:$name", file.name, file.kind, "$ASSET_DIR/$name", null, false)
        }
        val importedDir = File(dir, "imported")
        importedDir.listFiles()?.sortedBy { it.name }?.forEach { f ->
            if (!f.isFile || f.length() == 0L || f.name == INDEX) return@forEach
            val saved = savedNames[f.name]
            val shown = saved?.name?.takeIf { it.isNotBlank() } ?: TemplateMedia.prettyName(f)
            when {
                f.name.endsWith(EXT) -> {
                    val t = runCatching { readFile(f) }.getOrNull() ?: return@forEach
                    found += Entry("i:${f.name}", saved?.name?.takeIf { it.isNotBlank() } ?: t.name, t.kind, null, f, true)
                }
                TemplateMedia.isImage(f.name) -> {
                    val size = TemplateMedia.imageSize(f) ?: return@forEach
                    found += Entry(
                        key = "i:${f.name}",
                        name = shown,
                        kind = "page",
                        asset = null,
                        file = f,
                        imported = true,
                        widthPt = size.first,
                        heightPt = size.second
                    )
                }
                TemplateMedia.isPdf(f.name) -> {
                    // One PDF is one template: the page the user chose when he imported it.
                    val sizes = TemplateMedia.readPageList(f)
                    val page = (saved?.page ?: 0).coerceIn(0, (sizes.size - 1).coerceAtLeast(0))
                    val size = sizes.getOrNull(page) ?: return@forEach
                    found += Entry(
                        key = "i:${f.name}#$page",
                        name = shown,
                        kind = "page",
                        asset = null,
                        file = f,
                        imported = true,
                        widthPt = size.first,
                        heightPt = size.second,
                        pdfPage = page
                    )
                }
                else -> Unit
            }
        }
        entries = found
    }

    /** Every template to offer, bundled first, then what the user imported. */
    fun entries(): List<Entry> = entries

    fun entry(key: String): Entry? = entries.firstOrNull { it.key == key }

    /** The page shape a template asks for, or null when the page it is put on decides. */
    fun ownSize(key: String): Pair<Float, Float>? {
        val e = entry(key) ?: return null
        return if (e.hasOwnSize) e.widthPt to e.heightPt else null
    }

    /** The shape a template's card shows: its own when it has one, the picker's page otherwise. */
    fun ownAspect(key: String): Float? = ownSize(key)?.let { it.first / it.second }

    fun template(key: String): Template? {
        if (templates.containsKey(key)) return templates[key]
        val e = entry(key) ?: return null
        if (e.isPicture) {
            templates[key] = null
            return null
        }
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
        val picture = pictureFor(key)
        if (picture != null) {
            TemplateMedia.draw(canvas, picture, widthPx, heightPx)
            return
        }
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

    /**
     * Copies a picked picture or PDF in as a template the user keeps: a picture becomes one template
     * page shaped like the picture, and a PDF becomes one template page per page of the PDF. Anything
     * else is refused, and so is a file that does not read.
     */
    fun import(context: Context, uri: Uri, name: String?): Imported? {
        val base = dir ?: return null
        val target = File(base, "imported").apply { mkdirs() }
        val type = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        val picked = (name ?: displayName(context, uri) ?: uri.lastPathSegment ?: "template")
            .substringAfterLast('/')
            .substringAfterLast(':')
        val extension = picked.substringAfterLast('.', "").lowercase()
        val imageExtension = when {
            TemplateMedia.IMAGE_TYPES.contains(extension) -> extension
            type == "image/png" -> "png"
            type == "image/jpeg" -> "jpg"
            type == "image/webp" -> "webp"
            else -> null
        }
        val asPdf = extension == "pdf" || type == "application/pdf"
        if (imageExtension == null && !asPdf) return null
        val suffix = imageExtension ?: "pdf"
        val stem = (if (extension.isNotEmpty()) picked.removeSuffix(".$extension") else picked)
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .trim()
            .ifBlank { "template" }
        val out = File(target, uniqueName(target, "$stem.$suffix"))
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { input.copyTo(it) }
                true
            } ?: false
        }.getOrDefault(false)
        if (!copied || out.length() == 0L) {
            out.delete()
            return null
        }
        templates.clear()
        if (asPdf) {
            val pages = TemplateMedia.writePageList(out)
            if (pages.isNullOrEmpty()) {
                out.delete()
                return null
            }
            reload()
            val first = entry("i:${out.name}#0")
            if (first == null) {
                out.delete()
                return null
            }
            return Imported(out, first, pages)
        }
        if (TemplateMedia.imageSize(out) == null) {
            out.delete()
            return null
        }
        reload()
        val added = entry("i:${out.name}") ?: run {
            out.delete()
            null
        }
        return added?.let { Imported(out, it, emptyList()) }
    }

    /** Makes [page] of an imported PDF the page its template shows. */
    fun choosePage(file: File, page: Int): Entry? {
        val index = readIndex()
        val saved = index.getOrPut(file.name) { ImportedFile() }
        saved.page = page.coerceAtLeast(0)
        writeIndex(index)
        templates.clear()
        reload()
        return entries.firstOrNull { it.file?.name == file.name }
    }

    /** Gives an imported template the name the user typed. The file and the pages that use it stay as they are. */
    fun rename(key: String, name: String): Entry? {
        val e = entry(key) ?: return null
        val file = e.file ?: return null
        if (!e.imported) return null
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return null
        val index = readIndex()
        val saved = index.getOrPut(file.name) { ImportedFile() }
        saved.name = clean
        writeIndex(index)
        templates.clear()
        reload()
        return entries.firstOrNull { it.file?.name == file.name }
    }

    fun remove(key: String): Boolean {
        val e = entry(key) ?: return false
        if (!e.imported) return false
        val file = e.file
        val gone = runCatching { file?.delete() ?: false }.getOrDefault(false)
        if (file != null && TemplateMedia.isPdf(file.name)) runCatching { TemplateMedia.pageListFile(file).delete() }
        if (file != null) {
            val index = readIndex()
            if (index.remove(file.name) != null) writeIndex(index)
        }
        templates.keys.filter { it.startsWith("i:${file?.name ?: ""}") }.forEach { templates.remove(it) }
        pictures.remove(key)
        reload()
        return gone
    }

    // ---- reading ----

    private fun indexFile(): File? = dir?.let { File(File(it, "imported"), INDEX) }

    /** The names and chosen pages saved for the imported files. */
    private fun readIndex(): MutableMap<String, ImportedFile> {
        val file = indexFile() ?: return HashMap()
        if (!file.isFile) return HashMap()
        return try {
            val type = object : com.google.gson.reflect.TypeToken<HashMap<String, ImportedFile>>() {}.type
            com.google.gson.Gson().fromJson<HashMap<String, ImportedFile>>(file.readText(), type) ?: HashMap()
        } catch (e: Exception) {
            HashMap()
        }
    }

    private fun writeIndex(index: Map<String, ImportedFile>) {
        val file = indexFile() ?: return
        runCatching { file.writeText(com.google.gson.Gson().toJson(index)) }
    }

    /** A picture the template is made of: an imported picture, or a page of an imported PDF. */
    private fun pictureFor(key: String): TemplateMedia.Source? {
        val pagePicture = TemplateMedia.pageImageFile(key)
        if (pagePicture != null) {
            return if (pagePicture.isFile) TemplateMedia.Source(pagePicture, 0, true) else null
        }
        val e = entry(key) ?: return null
        val file = e.file ?: return null
        return when {
            e.pdfPage >= 0 -> TemplateMedia.Source(file, e.pdfPage, false)
            TemplateMedia.isImage(file.name) -> TemplateMedia.Source(file, 0, true)
            else -> null
        }
    }

    /** The name a picked file carries, which is what tells a picture from a PDF when the type does not. */
    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver
            .query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

    private fun uniqueName(dir: File, name: String): String {
        val taken = { candidate: String ->
            File(dir, candidate).exists() || File(dir, candidate + ".pages").exists()
        }
        if (!taken(name)) return name
        val stem = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.', "")
        var n = 2
        while (taken("$stem ($n).$extension")) n++
        return "$stem ($n).$extension"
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
