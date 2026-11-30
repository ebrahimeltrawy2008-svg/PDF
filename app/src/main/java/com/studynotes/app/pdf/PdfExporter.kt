package com.studynotes.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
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

    private const val TARGET_WIDTH_PX = 1600f

    /**
     * Writes a new PDF where every page is the original page rendered at print quality with the
     * ink and tapes drawn on top. Pages become images, so the original text layer is not kept.
     */
    suspend fun export(
        context: Context,
        sourceUri: Uri,
        annotations: Map<Int, PageAnnotations>,
        destination: Uri,
        onProgress: (done: Int, total: Int) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val descriptor = resolver.openFileDescriptor(sourceUri, "r")
                ?: throw IOException("Unable to open the source PDF")
            descriptor.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val document = PdfDocument()
                    try {
                        val total = renderer.pageCount
                        val ink = InkRenderer()
                        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                        val imageCache = HashMap<String, Bitmap>()
                        val imageProvider: (ImageData, Int) -> Bitmap? = { img, widthUnits ->
                            imageCache[img.path] ?: ImageStore.decodeSampled(img.path, widthUnits * 3)?.also { imageCache[img.path] = it }
                        }
                        for (index in 0 until total) {
                            ensureActive()
                            renderer.openPage(index).use { page ->
                                val widthPt = page.width
                                val heightPt = page.height
                                val scale = (TARGET_WIDTH_PX / widthPt).coerceIn(1f, 3f)
                                val bitmapW = (widthPt * scale).roundToInt().coerceAtLeast(1)
                                val bitmapH = (heightPt * scale).roundToInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(bitmapW, bitmapH, Bitmap.Config.ARGB_8888)
                                bitmap.eraseColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                                val info = PdfDocument.PageInfo.Builder(widthPt, heightPt, index + 1).create()
                                val outPage = document.startPage(info)
                                val canvas = outPage.canvas
                                canvas.drawBitmap(
                                    bitmap,
                                    null,
                                    RectF(0f, 0f, widthPt.toFloat(), heightPt.toFloat()),
                                    bitmapPaint
                                )
                                bitmap.recycle()
                                annotations[index]?.let { ann ->
                                    ink.drawAll(canvas, ann.strokes, ann.tapes, ann.texts, ann.images, widthPt.toFloat(), heightPt.toFloat(), imageProvider)
                                    ink.clearCache()
                                    imageCache.values.forEach { it.recycle() }
                                    imageCache.clear()
                                }
                                document.finishPage(outPage)
                            }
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
    }
}
