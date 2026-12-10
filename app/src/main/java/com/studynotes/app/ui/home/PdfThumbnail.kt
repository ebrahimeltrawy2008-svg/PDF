package com.studynotes.app.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studynotes.app.StudyNotesApp
import com.studynotes.app.data.local.entity.DocumentEntity
import com.studynotes.app.data.model.PageAnnotations
import com.studynotes.app.pdf.PageComposer
import com.studynotes.app.pdf.PageLayouts
import com.studynotes.app.pdf.PageRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private object ThumbnailCache {
    private const val CACHE_BYTES = 16 * 1024 * 1024

    data class Key(val id: Long, val uri: String, val page: PageRef, val width: Int, val editedAt: Long?, val inkHash: Int)
    private val cache = object : LruCache<Key, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: Key, value: Bitmap): Int = value.byteCount
    }
    private val semaphore = Semaphore(2)

    suspend fun load(context: Context, key: Key, ink: PageAnnotations?): Bitmap? {
        cache.get(key)?.let { return it }
        return semaphore.withPermit {
            withContext(Dispatchers.IO) {
                cache.get(key) ?: PageComposer.renderPreview(context, Uri.parse(key.uri), key.page, key.width, ink)
                    ?.also { cache.put(key, it) }
            }
        }
    }
}

@Composable
fun PdfThumbnail(
    document: DocumentEntity,
    modifier: Modifier = Modifier,
    targetWidthPx: Int = 360
) {
    val context = LocalContext.current
    val repository = (context.applicationContext as StudyNotesApp).repository
    val changes = remember(document.id, repository) {
        repository.observeFirstPagePreview(document.id).distinctUntilChanged()
    }
    // The first page and its ink come from a single Room query, so a deletion or insertion
    // cannot render the new page with ink from the old ordering.
    val saved by changes.collectAsStateWithLifecycle(initialValue = null)
    var bitmap by remember(document.id) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(document.id) { mutableStateOf(false) }
    LaunchedEffect(document.id, targetWidthPx, saved) {
        val state = saved ?: return@LaunchedEffect
        val first = PageLayouts.parse(state.pageLayout, state.pageCount).firstOrNull() ?: PageRef.of(0)
        val row = state.ink
        val ink = row?.let { PageAnnotations(it.strokes, it.tapes, it.texts, it.images) }
        val key = ThumbnailCache.Key(document.id, state.uriString, first, targetWidthPx, row?.updatedAt, ink.hashCode())
        val loaded = ThumbnailCache.load(context, key, ink)
        bitmap = loaded
        failed = loaded == null
    }

    Box(
        modifier = modifier.background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(targetState = bitmap, label = "thumbnail") { current ->
            if (current != null) {
                Image(
                    bitmap = current.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (failed) {
                Icon(
                    imageVector = Icons.Rounded.PictureAsPdf,
                    contentDescription = null,
                    tint = Color(0xFFB0A68F),
                    modifier = Modifier.size(36.dp)
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = Color(0xFFB0A68F)
                )
            }
        }
    }
}
