package com.studynotes.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import com.studynotes.app.data.ImageStore
import com.studynotes.app.data.model.ImageData
import com.studynotes.app.data.model.PageAnnotations
import com.studynotes.app.ink.InkRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One page as the reader sees it, at thumbnail size: the page of the file with the ink, tapes, text and
 * pictures drawn on it, in the same order and with the same renderer the viewer and the export use.
 *
 * The page image is drawn first and the drawing goes on top of that same bitmap, so a thumbnail is one
 * small picture and never a stack of layers. Pictures are decoded at thumbnail scale, not full size.
 */
object PageComposer {

    suspend fun render(
        context: Context,
        source: PdfPageSource,
        index: Int,
        widthPx: Int,
        annotations: PageAnnotations?
    ): Bitmap? {
        val page = source.renderThumb(index, widthPx) ?: return null
        return overlay(page, annotations)
    }

    internal suspend fun renderPreview(
        context: Context, uri: android.net.Uri, ref: PageRef, widthPx: Int, annotations: PageAnnotations?
    ): Bitmap? {
        val source = PdfPageSource(context, uri)
        val page = try {
            source.renderPreview(ref, widthPx)
        } finally {
            source.close()
        } ?: return null
        return overlay(page, annotations)
    }

    private suspend fun overlay(page: Bitmap, annotations: PageAnnotations?): Bitmap {
        if (annotations == null || annotations.isEmpty) return page
        return withContext(Dispatchers.Default) {
            val target = if (page.isMutable) page else page.copy(Bitmap.Config.ARGB_8888, true) ?: return@withContext page
            val decoded = HashMap<String, Bitmap>()
            try {
                val canvas = Canvas(target)
                val ink = InkRenderer()
                val imageProvider: (ImageData, Int) -> Bitmap? = { image, widthUnits ->
                    decoded[image.path] ?: ImageStore
                        .decodeSampled(image.path, (widthUnits * 3).coerceIn(48, 1024))
                        ?.also { decoded[image.path] = it }
                }
                ink.drawAll(
                    canvas,
                    annotations.strokes,
                    annotations.tapes,
                    annotations.texts,
                    annotations.images,
                    target.width.toFloat(),
                    target.height.toFloat(),
                    imageProvider
                )
                ink.clearCache()
                target
            } catch (e: Exception) {
                page
            } finally {
                decoded.values.forEach { runCatching { it.recycle() } }
            }
        }
    }
}
