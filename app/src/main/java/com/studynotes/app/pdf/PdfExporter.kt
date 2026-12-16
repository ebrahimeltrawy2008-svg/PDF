package com.studynotes.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.studynotes.app.data.ImageStore
import com.studynotes.app.data.model.ImageData
import com.studynotes.app.data.model.PageAnnotations
import com.studynotes.app.ink.InkRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt

object PdfExporter {

    /**
     * How finely each page is drawn. 300 dpi is the resolution printed pages and most scans carry,
     * so an exported page matches the original instead of looking soft next to it.
     */
    private const val TARGET_DPI = 300f

    /** The most pixels one page may take: a 3 GB tablet has to hold the page while it is drawn. */
    private const val MAX_LONG_SIDE_PX = 3200

    /**
     * Writes a new PDF with one page per page the reader sees, in the same order, with the ink and tapes
     * drawn on top. Each page is drawn at [TARGET_DPI], so the export keeps the sharpness of the
     * original; the ink, the text and the tapes stay vector on top of it. Pages that were deleted
     * from the document are not written; study pages and inserted PDFs are written where they sit.
     */
    suspend fun export(
        context: Context,
        source: PdfPageSource,
        annotations: Map<Int, PageAnnotations>,
        destination: Uri,
        onProgress: (done: Int, total: Int) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val document = PdfDocument()
            try {
                val total = source.pageCount
                if (total <= 0) throw IOException("This document has no pages")
                val ink = InkRenderer()
                val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                val white = Paint().apply { color = Color.WHITE }
                val imageCache = HashMap<String, Bitmap>()
                val imageProvider: (ImageData, Int) -> Bitmap? = { img, widthUnits ->
                    imageCache[img.path] ?: ImageStore.decodeSampled(img.path, widthUnits * 3)?.also { imageCache[img.path] = it }
                }
                for (index in 0 until total) {
                    ensureActive()
                    val size = source.measuredPageSize(index)
                    val widthPt = if (size.width > 1f) size.width else 595f
                    val heightPt = if (size.height > 1f) size.height else 842f
                    val scale = (TARGET_DPI / 72f).coerceAtLeast(1f)
                    val wantedWidth = (widthPt * scale).roundToInt().coerceAtLeast(1)
                    val wantedHeight = (heightPt * scale).roundToInt().coerceAtLeast(1)
                    val longSide = maxOf(wantedWidth, wantedHeight)
                    val bitmapWidth = if (longSide > MAX_LONG_SIDE_PX) {
                        (wantedWidth.toLong() * MAX_LONG_SIDE_PX / longSide).toInt().coerceAtLeast(1)
                    } else {
                        wantedWidth
                    }
                    val bitmap = source.renderForExport(index, bitmapWidth)

                    val info = PdfDocument.PageInfo.Builder(
                        widthPt.roundToInt().coerceAtLeast(1),
                        heightPt.roundToInt().coerceAtLeast(1),
                        index + 1
                    ).create()
                    val outPage = document.startPage(info)
                    val canvas = outPage.canvas
                    // A study page's own paper under its image, so a dark page exports dark to its edges.
                    white.color = source.pagePaper(index)
                    canvas.drawRect(0f, 0f, widthPt, heightPt, white)
                    if (bitmap != null) {
                        canvas.drawBitmap(bitmap, null, RectF(0f, 0f, widthPt, heightPt), bitmapPaint)
                        bitmap.recycle()
                    }
                    annotations[index]?.let { ann ->
                        ink.drawAll(canvas, ann.strokes, ann.tapes, ann.texts, ann.images, widthPt, heightPt, imageProvider)
                        ink.clearCache()
                        imageCache.values.forEach { it.recycle() }
                        imageCache.clear()
                    }
                    document.finishPage(outPage)
                    onProgress(index + 1, total)
                }
                val output = resolver.openOutputStream(destination, "w")
                    ?: throw IOException("Unable to write the destination file")
                output.use { document.writeTo(it) }
            } finally {
                document.close()
            }
        }
    }
}
