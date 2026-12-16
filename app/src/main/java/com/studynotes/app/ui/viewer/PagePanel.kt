package com.studynotes.app.ui.viewer

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.studynotes.app.pdf.PageComposer
import com.studynotes.app.pdf.PageRef
import com.studynotes.app.data.model.PageAnnotations
import com.studynotes.app.R
import com.studynotes.app.pdf.PdfPageSource
import com.studynotes.app.pdf.StudyPageTemplates
import com.studynotes.app.ui.components.GlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val THUMB_WIDTH_PX = 260

/**
 * Small page images for the panel, kept apart from the page cache so browsing thumbnails never
 * pushes the pages being read out of memory.
 *
 * A thumbnail is drawn once and then kept: in a small memory cache for the session and in the app's
 * cache directory, so opening the panel shows the pages at once and nothing is rendered for a page
 * that has not changed. The directory is capped and pruned, and any file problem just falls back to
 * drawing the page again.
 */
/** A page's own identity: the same string for a page whatever place it holds in the document. */
private fun thumbKeyFor(documentKey: String, ref: PageRef?): String {
    if (ref == null) return "$documentKey|none"
    return buildString {
        append(documentKey).append('|')
        append(ref.kind).append('|')
        append(ref.source ?: "").append('|')
        append(ref.index).append('|')
        append(ref.template ?: "").append('|')
        append(ref.widthPt).append('x').append(ref.heightPt).append('|')
        append(ref.paper ?: "").append('|')
        append(ref.params?.hashCode() ?: 0).append('|')
        append(ref.colors?.hashCode() ?: 0)
    }
}

/**
 * One key per page in document order. A page is named by what it holds, so the grid keeps a page's
 * cell through a reorder; a page that was copied and pasted holds exactly what its original holds,
 * so the second one, and every later copy, gets a numbered suffix. Without that, two cells share a
 * key and Compose throws, which is what made the panel close the app after a paste and refuse to
 * open again for that document.
 */
private fun pageKeysFor(documentKey: String, refs: List<PageRef?>): List<String> {
    val seen = HashMap<String, Int>(refs.size)
    return refs.map { ref ->
        val base = thumbKeyFor(documentKey, ref)
        val n = (seen[base] ?: 0) + 1
        seen[base] = n
        if (n == 1) base else "$base#$n"
    }
}

private object PageThumbs {
    private const val DISK_BUDGET_BYTES = 24L * 1024 * 1024
    private const val DISK_MAX_FILES = 600

    private val cache = object : LruCache<String, Bitmap>(14 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    @Volatile
    private var dir: java.io.File? = null

    private fun key(cacheKey: String, index: Int, widthPx: Int) = "$cacheKey#$index@$widthPx"

    private fun fileName(cacheKey: String, index: Int, widthPx: Int) =
        "${cacheKey.hashCode().toUInt().toString(16)}-$index-$widthPx.jpg"

    private fun ensureDir(context: android.content.Context): java.io.File? {
        dir?.let { return it }
        val made = runCatching {
            java.io.File(context.cacheDir, "page-thumbs-v2").apply { if (!exists()) mkdirs() }
        }.getOrNull()
        if (made != null && made.isDirectory) dir = made
        return dir
    }

    fun peek(cacheKey: String, index: Int, widthPx: Int): Bitmap? = cache.get(key(cacheKey, index, widthPx))

    /** The stored picture of a page, from memory or from the cache folder. Never renders anything. */
    suspend fun cached(
        context: android.content.Context,
        cacheKey: String,
        index: Int,
        widthPx: Int
    ): Bitmap? {
        peek(cacheKey, index, widthPx)?.let { return it }
        return withContext(Dispatchers.IO) {
            peek(cacheKey, index, widthPx) ?: readDisk(context, fileName(cacheKey, index, widthPx))?.also {
                cache.put(key(cacheKey, index, widthPx), it)
            }
        }
    }

    suspend fun store(
        context: android.content.Context,
        cacheKey: String,
        index: Int,
        widthPx: Int,
        bitmap: Bitmap
    ) {
        cache.put(key(cacheKey, index, widthPx), bitmap)
        withContext(Dispatchers.IO) { writeDisk(context, fileName(cacheKey, index, widthPx), bitmap) }
    }

    private fun readDisk(context: android.content.Context, name: String): Bitmap? = runCatching {
        val folder = ensureDir(context) ?: return null
        val file = java.io.File(folder, name)
        if (!file.isFile) return null
        android.graphics.BitmapFactory.decodeFile(file.absolutePath)
    }.getOrNull()

    private fun writeDisk(context: android.content.Context, name: String, bitmap: Bitmap) {
        runCatching {
            val folder = ensureDir(context) ?: return
            val file = java.io.File(folder, name)
            file.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            prune(folder)
        }
    }

    /** Keeps the thumbnail folder under its budget: oldest files go first. */
    private fun prune(folder: java.io.File) {
        runCatching {
            val files = folder.listFiles() ?: return
            if (files.size <= DISK_MAX_FILES) return
            val ordered = files.sortedBy { it.lastModified() }
            var count = ordered.size
            var total = ordered.sumOf { it.length() }
            for (file in ordered) {
                if (count <= DISK_MAX_FILES / 2 && total <= DISK_BUDGET_BYTES) break
                total -= file.length()
                count--
                file.delete()
            }
        }
    }
}

/**
 * The page panel: every page of the document as a numbered thumbnail.
 *
 * Tapping a page goes to it. Long-pressing picks the page up: dragging it over another page swaps the
 * two, and the pages between slide to their new places. Each thumbnail has its own menu in the corner
 * for actions on that page, and the "select" switch at the top turns the bottom bar on for working on
 * several pages at once. [expanded] makes the panel fill the screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PagePanel(
    source: PdfPageSource?,
    pageCount: Int,
    currentPage: Int,
    selected: Set<Int>,
    expanded: Boolean,
    clipboardCount: Int,
    cacheKey: String,
    documentKey: String,
    layoutToken: Int,
    thumbDirty: Set<Int>,
    onPageAnnotations: suspend (Int) -> PageAnnotations?,
    onThumbDrawn: (Int) -> Unit,
    bookmarkColors: Map<Int, List<Int>>,
    onBookmarks: (Int) -> Unit,
    onShowBookmarks: () -> Unit,
    onExpandedChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onJump: (Int) -> Unit,
    onSelectionChange: (Set<Int>) -> Unit,
    onReorder: (List<Int>, Int) -> Unit,
    onDeletePages: (Set<Int>) -> Unit,
    onCutPages: (Set<Int>) -> Unit,
    onCopyPages: (Set<Int>) -> Unit,
    onPasteAfter: (Int) -> Unit,
    onInsertPdfAfter: (Int) -> Unit,
    onInsertStudyPageAfter: (Int) -> Unit,
    onInsertImageAfter: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var selecting by rememberSaveable(cacheKey) { mutableStateOf(false) }
    var order by remember(cacheKey, pageCount) { mutableStateOf((0 until pageCount).toList()) }
    // The order the current gesture works on. A reorder from the previous gesture lands as a new
    // cacheKey, which resets [order]; without this snapshot the page under the finger would be
    // rebound to another page halfway through the drag.
    var dragOrder by remember { mutableStateOf<List<Int>?>(null) }
    val shownOrder = dragOrder ?: order
    var draggingSlot by remember { mutableStateOf(-1) }
    var draggingPage by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var gridHeight by remember { mutableIntStateOf(0) }
    // The title's own room, measured so the word can be sized to fit instead of being clipped.
    var titleRoom by remember { mutableIntStateOf(0) }
    val titleMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val titleStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
    val titleText = stringResource(R.string.pages_title)
    val titleNeeded = remember(titleText, titleStyle, titleRoom) {
        if (titleRoom <= 0) 0f else titleMeasurer.measure(
            text = androidx.compose.ui.text.AnnotatedString(titleText),
            style = titleStyle,
            maxLines = 1,
            softWrap = false
        ).size.width.toFloat()
    }
    // One step, not a layout loop: the whole word at the largest size that still fits its column.
    val titleScale = if (titleNeeded > 0f && titleNeeded > titleRoom) {
        (titleRoom / titleNeeded).coerceAtLeast(0.6f)
    } else {
        1f
    }

    val widthFraction by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.46f,
        label = "pagePanelWidth"
    )
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (currentPage in 0 until pageCount) gridState.scrollToItem(currentPage)
    }

    // ---------- Thumbnails ----------
    //
    // Opening the panel renders nothing and reads no drawing: every cell shows the picture already
    // cached for its page, and the panel is on screen before any work starts. Each cell then asks for
    // its page, and a single worker draws the pages it was asked for one at a time, closest to the
    // page being read first. Only pages the grid has put on screen are ever asked for, so pages far
    // away wait until he scrolls to them, and a page that was not edited is never drawn again.

    val context = androidx.compose.ui.platform.LocalContext.current
    // Thumbnails are keyed by the page itself, not by the document's arrangement, so a move only
    // changes the order of the cells and never throws away a picture that is still correct.
    // The pages in the document's own order, so every cell can be keyed by the page itself rather
    // than by its place in the list: a move then only reorders cells, it never rebinds one.
    val refs = remember(source, layoutToken) { source?.pageOrder().orEmpty() }
    // One stable key per page index, so a duplicated page keeps its own cell and a drag still
    // carries the page it picked up.
    val pageKeys = remember(documentKey, refs) { pageKeysFor(documentKey, refs) }
    val thumbs = remember(documentKey) { androidx.compose.runtime.mutableStateMapOf<String, Bitmap>() }
    fun pageKeyOf(page: Int): String = thumbKeyFor(documentKey, refs.getOrNull(page))
    val pending = remember(cacheKey) { mutableSetOf<Int>() }
    val signal = remember(cacheKey) { Channel<Unit>(Channel.CONFLATED) }
    val dirtyNow by rememberUpdatedState(thumbDirty)
    val currentNow by rememberUpdatedState(currentPage)

    fun requestThumb(page: Int) {
        if (page !in 0 until pageCount) return
        val added = synchronized(pending) { pending.add(page) }
        if (added) signal.trySend(Unit)
    }

    LaunchedEffect(cacheKey, source) {
        val pageSource = source ?: return@LaunchedEffect
        requestThumb(currentNow)
        // A page asked for before the panel was closed again is still waiting; pick the queue up now.
        signal.trySend(Unit)
        for (unused in signal) {
            // While the grid is being dragged or flung, a page render must not queue behind a batch
            // of thumbnails. Waiting here keeps the page you are looking at responsive, and the
            // cells that are already on screen keep their pictures, so nothing goes blank.
            if (gridState.isScrollInProgress) {
                snapshotFlow { gridState.isScrollInProgress }.first { !it }
            }
            while (true) {
                val page = synchronized(pending) {
                    val next = pending.minByOrNull { kotlin.math.abs(it - currentNow) } ?: return@synchronized null
                    pending.remove(next)
                    next
                } ?: break
                val pageKey = thumbKeyFor(documentKey, pageSource.pageOrder().getOrNull(page))
                if (thumbs[pageKey] == null) {
                    // The picture already stored for this page, so something shows straight away.
                    PageThumbs.cached(context, pageKey, 0, THUMB_WIDTH_PX)?.let { thumbs[pageKey] = it }
                }
                val edited = page in dirtyNow
                if (!edited && thumbs[pageKey] != null) continue
                // The page order has to be the one on screen before anything is drawn, or the picture
                // stored for this page would be the page that used to be in its place.
                pageSource.awaitLayout(layoutToken)
                val drawing = runCatching { onPageAnnotations(page) }.getOrNull()
                val drawn = runCatching {
                    PageComposer.render(context, pageSource, page, THUMB_WIDTH_PX, drawing)
                }.getOrNull() ?: continue
                if (pageSource.layoutVersion != layoutToken) continue
                PageThumbs.store(context, pageKey, 0, THUMB_WIDTH_PX, drawn)
                thumbs[pageKey] = drawn
                if (edited) onThumbDrawn(page)
            }
        }
    }

    // Swaps the dragged page with whatever page sits under the finger.
    fun swapUnderPointer() {
        if (draggingSlot < 0) return
        val items = gridState.layoutInfo.visibleItemsInfo
        val target = items.firstOrNull { item ->
            pointer.x >= item.offset.x && pointer.x < item.offset.x + item.size.width &&
                pointer.y >= item.offset.y && pointer.y < item.offset.y + item.size.height
        }?.index ?: return
        if (target == draggingSlot) return
        val from = items.firstOrNull { it.index == draggingSlot } ?: return
        val to = items.firstOrNull { it.index == target } ?: return
        val shift = Offset((to.offset.x - from.offset.x).toFloat(), (to.offset.y - from.offset.y).toFloat())
        val list = (dragOrder ?: order).toMutableList()
        list.add(target, list.removeAt(draggingSlot))
        dragOrder = list
        draggingSlot = target
        dragOffset -= shift
    }

    fun scrollIfNearEdge() {
        val edge = 72f
        val step = 18f
        when {
            pointer.y < edge && gridState.canScrollBackward -> gridState.dispatchRawDelta(-step)
            gridHeight > 0 && pointer.y > gridHeight - edge && gridState.canScrollForward ->
                gridState.dispatchRawDelta(step)
        }
    }

    fun finishDrag() {
        val moved = draggingPage
        val finalOrder = dragOrder ?: order
        dragOrder = null
        draggingSlot = -1
        draggingPage = -1
        dragOffset = Offset.Zero
        // The document owns the order now, so the panel keeps none of its own: a leftover
        // permutation would be applied a second time on top of the document's, which shows as the
        // two pages swapping their pictures and numbers and as a tap opening the other page.
        order = (0 until pageCount).toList()
        if (moved >= 0 && finalOrder.indices.any { finalOrder[it] != it }) onReorder(finalOrder, moved)
    }

    GlassSurface(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth(widthFraction)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 10.dp
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Column(Modifier.weight(1f).onSizeChanged { titleRoom = it.width }) {
                    Text(
                        text = titleText,
                        style = titleStyle,
                        fontSize = titleStyle.fontSize * titleScale,
                        lineHeight = titleStyle.lineHeight * titleScale,
                        maxLines = 1
                    )
                    Text(
                        text = when {
                            selecting -> stringResource(R.string.pages_selected_count, selected.size)
                            pageCount > 0 -> stringResource(R.string.pages_count, pageCount)
                            else -> stringResource(R.string.pages_empty)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    onClick = {
                        selecting = !selecting
                        if (!selecting) onSelectionChange(emptySet())
                    },
                    shape = RoundedCornerShape(50),
                    colors = if (selecting) {
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.pages_select),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onShowBookmarks) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmarks,
                        contentDescription = stringResource(R.string.bookmarks_title),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onExpandedChange(!expanded) }) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                        contentDescription = stringResource(
                            if (expanded) R.string.pages_collapse else R.string.pages_expand
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.pages_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(if (expanded) 4 else 2),
                state = gridState,
                modifier = Modifier
                    .weight(1f)
                    .onSizeChanged { gridHeight = it.height },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(
                    count = shownOrder.size,
                    key = { slot -> pageKeys.getOrElse(shownOrder[slot]) { "p$slot" } }
                ) { slot ->
                    val page = shownOrder[slot]
                    val dragging = slot == draggingSlot
                    PageCell(
                        source = source,
                        page = page,
                        position = slot,
                        cacheKey = cacheKey,
                        isCurrent = page == currentPage,
                        isSelected = page in selected,
                        canPaste = clipboardCount > 0,
                        bitmap = thumbs[pageKeyOf(page)],
                        marks = bookmarkColors[page].orEmpty(),
                        onRequest = { requestThumb(page) },
                        onBookmarks = { onBookmarks(page) },
                        modifier = Modifier
                            .then(
                                if (dragging) Modifier.zIndex(1f)
                                else Modifier.animateItemPlacement(tween(220))
                            )
                            .graphicsLayer {
                                if (dragging) {
                                    translationX = dragOffset.x
                                    translationY = dragOffset.y
                                    scaleX = 1.04f
                                    scaleY = 1.04f
                                }
                            }
                            .pointerInput(page) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { local ->
                                        val slotNow = shownOrder.indexOf(page)
                                        if (slotNow < 0) return@detectDragGesturesAfterLongPress
                                        val item = gridState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.index == slotNow }
                                        pointer = Offset(
                                            (item?.offset?.x ?: 0) + local.x,
                                            (item?.offset?.y ?: 0) + local.y
                                        )
                                        draggingSlot = slotNow
                                        draggingPage = page
                                        dragOrder = order
                                        dragOffset = Offset.Zero
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        pointer += amount
                                        dragOffset += amount
                                        swapUnderPointer()
                                        scrollIfNearEdge()
                                    },
                                    onDragEnd = { finishDrag() },
                                    onDragCancel = { finishDrag() }
                                )
                            },
                        onClick = {
                            if (selecting) {
                                onSelectionChange(if (page in selected) selected - page else selected + page)
                            } else {
                                onJump(page)
                            }
                        },
                        onDelete = { onDeletePages(setOf(page)) },
                        onCut = { onCutPages(setOf(page)) },
                        onCopy = { onCopyPages(setOf(page)) },
                        onPaste = { onPasteAfter(page) },
                        onAddPdf = { onInsertPdfAfter(page) },
                        onAddImage = { onInsertImageAfter(page) },
                        onAddStudy = { onInsertStudyPageAfter(page) }
                    )
                }
            }

            if (pageCount > 0) {
                Text(
                    text = if (selecting) {
                        stringResource(R.string.pages_hint_selected)
                    } else {
                        stringResource(R.string.pages_hint)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            if (selecting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PanelAction(
                        label = stringResource(R.string.delete),
                        enabled = selected.isNotEmpty(),
                        destructive = true,
                        onClick = { onDeletePages(selected) }
                    )
                    PanelAction(
                        label = stringResource(R.string.page_cut),
                        enabled = selected.isNotEmpty(),
                        onClick = { onCutPages(selected) }
                    )
                    PanelAction(
                        label = stringResource(R.string.page_copy),
                        enabled = selected.isNotEmpty(),
                        onClick = { onCopyPages(selected) }
                    )
                }
            } else {
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun PageCell(
    source: PdfPageSource?,
    page: Int,
    position: Int,
    cacheKey: String,
    isCurrent: Boolean,
    isSelected: Boolean,
    canPaste: Boolean,
    bitmap: Bitmap?,
    marks: List<Int>,
    onRequest: () -> Unit,
    onBookmarks: () -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onAddPdf: () -> Unit,
    onAddImage: () -> Unit,
    onAddStudy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val size = source?.pageSize(page)
    val ratio = if (size != null && size.width > 1f && size.height > 1f) size.width / size.height else 0.707f
    // The page being read is marked with a solid frame and a second ring inside it, so it stands out
    // at a glance from the pages around it without the frame growing into the picture.
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isCurrent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    }
    val borderWidth = when {
        isSelected -> 2.dp
        isCurrent -> 2.dp
        else -> 1.dp
    }
    LaunchedEffect(cacheKey, page, source) {
        if (source != null) onRequest()
    }
    var menuOpen by remember { mutableStateOf(false) }

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .border(
                    width = borderWidth,
                    color = borderColor,
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable(onClick = onClick)
        ) {
            val image = bitmap
            if (image != null) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            if (marks.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    marks.take(4).forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(color))
                        )
                    }
                }
            }
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(7.dp)
                        )
                )
            }
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            // Pinned to the physical bottom-left corner in both layout directions.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.page_menu),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    PageMenuItem(R.string.page_menu_bookmarks, true) { menuOpen = false; onBookmarks() }
                    PageMenuItem(R.string.page_menu_delete, true) { menuOpen = false; onDelete() }
                    PageMenuItem(R.string.page_menu_cut, true) { menuOpen = false; onCut() }
                    PageMenuItem(R.string.page_menu_copy, true) { menuOpen = false; onCopy() }
                    PageMenuItem(R.string.page_menu_paste, canPaste) { menuOpen = false; onPaste() }
                    PageMenuItem(R.string.page_menu_add_pdf, true) { menuOpen = false; onAddPdf() }
                    PageMenuItem(R.string.page_menu_add_image, true) { menuOpen = false; onAddImage() }
                    PageMenuItem(R.string.page_menu_add_study, true) { menuOpen = false; onAddStudy() }
                }
            }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${position + 1}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isCurrent || isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isCurrent -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun PageMenuItem(label: Int, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label), style = MaterialTheme.typography.bodyMedium) },
        onClick = onClick,
        enabled = enabled
    )
}

@Composable
private fun PanelAction(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        colors = if (destructive) {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Asks whether the pages go before or after the first page, which is the only page with two sides. */
@Composable
fun InsertPositionDialog(
    title: Int,
    onDismiss: () -> Unit,
    onPick: (Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(R.string.insert_position_message)) },
        confirmButton = {
            TextButton(onClick = { onPick(true) }) { Text(stringResource(R.string.insert_before)) }
        },
        dismissButton = {
            TextButton(onClick = { onPick(false) }) { Text(stringResource(R.string.insert_after)) }
        }
    )
}

/** Asks which way round the page made from a picture should be. */
@Composable
fun ImagePageOrientationDialog(
    onDismiss: () -> Unit,
    onPick: (Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.image_page_title)) },
        text = { Text(stringResource(R.string.image_page_orientation)) },
        confirmButton = {
            TextButton(onClick = { onPick(false) }) { Text(stringResource(R.string.page_portrait)) }
        },
        dismissButton = {
            TextButton(onClick = { onPick(true) }) { Text(stringResource(R.string.page_landscape)) }
        }
    )
}
