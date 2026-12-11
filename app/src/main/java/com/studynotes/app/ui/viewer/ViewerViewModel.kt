package com.studynotes.app.ui.viewer

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.studynotes.app.StudyNotesApp
import com.studynotes.app.data.AppRepository
import com.studynotes.app.data.local.entity.BookmarkCategoryEntity
import com.studynotes.app.data.local.entity.DocumentEntity
import com.studynotes.app.data.model.ImageData
import com.studynotes.app.data.model.PageAnnotations
import com.studynotes.app.data.model.PageEditState
import com.studynotes.app.data.model.PageSnapshot
import com.studynotes.app.data.model.StrokeData
import com.studynotes.app.data.model.TapeData
import com.studynotes.app.data.model.TextData
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.pdf.PageLayouts
import com.studynotes.app.pdf.PageClipboard
import com.studynotes.app.pdf.PageRef
import com.studynotes.app.pdf.PdfExporter
import com.studynotes.app.pdf.PdfPageSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ViewerViewModel(
    private val repository: AppRepository,
    val documentId: Long,
    toolStateFlow: MutableStateFlow<ToolState>,
    private val appContext: Context
) : ViewModel() {

    val document: StateFlow<DocumentEntity?> = repository.observeDocument(documentId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _pages = MutableStateFlow<Map<Int, PageEditState>>(emptyMap())
    val pages: StateFlow<Map<Int, PageEditState>> = _pages.asStateFlow()

    /** The bookmark categories, in the order they are shown; the five the app starts with are rows too. */
    val bookmarkCategories: StateFlow<List<BookmarkCategoryEntity>> =
        repository.observeBookmarkCategories()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Which categories mark which page of this document. */
    val pageBookmarks: StateFlow<Map<Int, List<Long>>> =
        repository.observePageBookmarks(documentId)
            .map { list -> list.groupBy({ it.pageIndex }, { it.categoryId }) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _toolState = toolStateFlow
    val toolState: StateFlow<ToolState> = _toolState.asStateFlow()

    private val _revealedTapeIds = MutableStateFlow<Set<String>>(emptySet())
    val revealedTapeIds: StateFlow<Set<String>> = _revealedTapeIds.asStateFlow()

    /**
     * Pages whose panel thumbnail no longer matches their drawing: a stroke, tape, text or image
     * changed, or the pages were rearranged. The panel re-renders these and nothing else, so opening
     * it costs no rendering for pages he has not touched. Kept in preferences as well, because an
     * edit made just before the app was closed still has to be drawn into the thumbnail next time.
     */
    private val thumbPrefs = appContext.getSharedPreferences("page_thumbs", Context.MODE_PRIVATE)
    private val _thumbDirty = MutableStateFlow(readThumbDirty())
    val thumbDirty: StateFlow<Set<Int>> = _thumbDirty.asStateFlow()

    private val dirtyPages = mutableSetOf<Int>()
    private val loadingPages = mutableSetOf<Int>()
    private var pageLoadGeneration = 0
    private val saveJobs = mutableMapOf<Int, Job>()
    private var lastOpenedJob: Job? = null
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ---------- Loading ----------

    fun loadPage(pageIndex: Int) {
        if (_pages.value[pageIndex]?.loaded == true) return
        if (!loadingPages.add(pageIndex)) return
        val generation = pageLoadGeneration
        viewModelScope.launch {
            val data = try {
                repository.getPageAnnotations(documentId, pageIndex)
            } finally {
                if (generation == pageLoadGeneration) loadingPages.remove(pageIndex)
            }
            if (generation != pageLoadGeneration) return@launch
            _pages.update { map ->
                val current = map[pageIndex]
                if (current?.loaded == true) {
                    map
                } else {
                    map + (pageIndex to (current ?: PageEditState()).copy(
                        strokes = data.strokes,
                        tapes = data.tapes,
                        texts = data.texts,
                        images = data.images,
                        loaded = true
                    ))
                }
            }
        }
    }

    /**
     * The drawing on one page, taken from the reader's memory when it already holds that page and read
     * from the database otherwise. Used to draw a page's ink into its panel thumbnail.
     */
    suspend fun annotationsFor(pageIndex: Int): PageAnnotations {
        val state = _pages.value[pageIndex]
        if (state?.loaded == true) {
            return PageAnnotations(state.strokes, state.tapes, state.texts, state.images)
        }
        return repository.getPageAnnotations(documentId, pageIndex)
    }

    /** The page's thumbnail now matches its drawing; it is not rendered again until it changes. */
    fun clearThumbDirty(pageIndex: Int) {
        if (!_thumbDirty.value.contains(pageIndex)) return
        _thumbDirty.update { it - pageIndex }
        writeThumbDirty(_thumbDirty.value)
    }

    private fun thumbKey() = "dirty_$documentId"

    private fun readThumbDirty(): Set<Int> =
        thumbPrefs.getStringSet(thumbKey(), null)
            ?.mapNotNull { it.toIntOrNull() }
            ?.toSet()
            .orEmpty()

    private fun writeThumbDirty(pages: Set<Int>) {
        thumbPrefs.edit().putStringSet(thumbKey(), pages.map { it.toString() }.toSet()).apply()
    }

    private fun markThumbDirty(pageIndex: Int) {
        if (_thumbDirty.value.contains(pageIndex)) return
        _thumbDirty.update { it + pageIndex }
        writeThumbDirty(_thumbDirty.value)
    }

    // ---------- Bookmarks ----------

    fun toggleBookmark(pageIndex: Int, categoryId: Long) {
        val marked = pageBookmarks.value[pageIndex]?.contains(categoryId) == true
        viewModelScope.launch {
            if (marked) {
                repository.removePageBookmark(documentId, pageIndex, categoryId)
            } else {
                repository.addPageBookmark(documentId, pageIndex, categoryId)
            }
        }
    }

    fun addBookmarkCategory(name: String, color: Int) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.addBookmarkCategory(name, color) }
    }

    fun updateBookmarkCategory(id: Long, name: String, color: Int) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.updateBookmarkCategory(id, name, color) }
    }

    fun deleteBookmarkCategory(id: Long) {
        viewModelScope.launch { repository.deleteBookmarkCategory(id) }
    }

    fun onPageChanged(pageIndex: Int) {
        lastOpenedJob?.cancel()
        lastOpenedJob = viewModelScope.launch {
            delay(LAST_PAGE_DELAY_MS)
            repository.updateLastOpened(documentId, pageIndex)
        }
    }

    // ---------- Tools ----------

    fun updateTool(transform: (ToolState) -> ToolState) {
        _toolState.update(transform)
    }

    fun setToolMode(mode: ToolMode) {
        _toolState.update { it.copy(mode = mode) }
    }

    fun toggleTapeReveal(tapeId: String) {
        _revealedTapeIds.update { if (tapeId in it) it - tapeId else it + tapeId }
    }

    // ---------- Editing ----------

    fun addStroke(pageIndex: Int, stroke: StrokeData) {
        edit(pageIndex) { s -> s.copy(strokes = s.strokes + stroke) }
    }

    fun removeStrokes(pageIndex: Int, ids: Set<String>) {
        if (ids.isEmpty()) return
        edit(pageIndex) { s ->
            val remaining = s.strokes.filterNot { it.id in ids }
            if (remaining.size == s.strokes.size) null else s.copy(strokes = remaining)
        }
    }

    fun replaceStrokes(pageIndex: Int, removeIds: Set<String>, add: List<StrokeData>) {
        if (removeIds.isEmpty() && add.isEmpty()) return
        edit(pageIndex) { s -> s.copy(strokes = s.strokes.filterNot { it.id in removeIds } + add) }
    }

    fun addTape(pageIndex: Int, tape: TapeData) {
        edit(pageIndex) { s -> s.copy(tapes = s.tapes + tape) }
    }

    fun updateTape(pageIndex: Int, tape: TapeData) {
        edit(pageIndex) { s ->
            if (s.tapes.none { it.id == tape.id }) null
            else s.copy(tapes = s.tapes.map { if (it.id == tape.id) tape else it })
        }
    }

    fun removeTape(pageIndex: Int, tapeId: String) {
        edit(pageIndex) { s ->
            val remaining = s.tapes.filterNot { it.id == tapeId }
            if (remaining.size == s.tapes.size) null else s.copy(tapes = remaining)
        }
    }

    fun addText(pageIndex: Int, text: TextData) {
        edit(pageIndex) { s -> s.copy(texts = s.texts + text) }
    }

    fun updateText(pageIndex: Int, text: TextData) {
        edit(pageIndex) { s ->
            if (s.texts.none { it.id == text.id }) null
            else s.copy(texts = s.texts.map { if (it.id == text.id) text else it })
        }
    }

    fun removeText(pageIndex: Int, textId: String) {
        edit(pageIndex) { s ->
            val remaining = s.texts.filterNot { it.id == textId }
            if (remaining.size == s.texts.size) null else s.copy(texts = remaining)
        }
    }

    fun addImage(pageIndex: Int, image: ImageData) {
        edit(pageIndex) { s -> s.copy(images = s.images + image) }
    }

    fun updateImage(pageIndex: Int, image: ImageData) {
        edit(pageIndex) { s ->
            if (s.images.none { it.id == image.id }) null
            else s.copy(images = s.images.map { if (it.id == image.id) image else it })
        }
    }

    fun removeImage(pageIndex: Int, imageId: String) {
        edit(pageIndex) { s ->
            val remaining = s.images.filterNot { it.id == imageId }
            if (remaining.size == s.images.size) null else s.copy(images = remaining)
        }
    }

    /** Replaces the page's pictures as a whole; used by duplicate, arrange and the ink layer. */
    fun setImages(pageIndex: Int, images: List<ImageData>) {
        edit(pageIndex) { s -> if (s.images == images) null else s.copy(images = images) }
    }

    fun setTexts(pageIndex: Int, texts: List<TextData>) {
        edit(pageIndex) { s -> if (s.texts == texts) null else s.copy(texts = texts) }
    }

    /** One undo step for the eraser: removes strokes/tapes/texts and inserts the surviving stroke pieces. */
    fun eraseElements(
        pageIndex: Int,
        removeStrokeIds: Set<String>,
        removeTapeIds: Set<String>,
        removeTextIds: Set<String>,
        removeImageIds: Set<String>,
        addStrokes: List<StrokeData>
    ) {
        if (removeStrokeIds.isEmpty() && removeTapeIds.isEmpty() && removeTextIds.isEmpty() &&
            removeImageIds.isEmpty() && addStrokes.isEmpty()
        ) return
        edit(pageIndex) { s ->
            s.copy(
                strokes = s.strokes.filterNot { it.id in removeStrokeIds } + addStrokes,
                tapes = s.tapes.filterNot { it.id in removeTapeIds },
                texts = s.texts.filterNot { it.id in removeTextIds },
                images = s.images.filterNot { it.id in removeImageIds }
            )
        }
    }

    fun clearPage(pageIndex: Int) {
        edit(pageIndex) { s ->
            if (s.strokes.isEmpty() && s.tapes.isEmpty() && s.texts.isEmpty() && s.images.isEmpty()) null
            else PageSnapshot(emptyList(), emptyList(), emptyList(), emptyList())
        }
    }

    fun undo(pageIndex: Int) {
        var changed = false
        _pages.update { map ->
            changed = false
            val current = map[pageIndex] ?: return@update map
            val previous = current.undoStack.lastOrNull() ?: return@update map
            changed = true
            map + (pageIndex to current.copy(
                strokes = previous.strokes,
                tapes = previous.tapes,
                texts = previous.texts,
                images = previous.images,
                undoStack = current.undoStack.dropLast(1),
                redoStack = current.redoStack + PageSnapshot(current.strokes, current.tapes, current.texts, current.images)
            ))
        }
        if (changed) markDirty(pageIndex)
    }

    fun redo(pageIndex: Int) {
        var changed = false
        _pages.update { map ->
            changed = false
            val current = map[pageIndex] ?: return@update map
            val next = current.redoStack.lastOrNull() ?: return@update map
            changed = true
            map + (pageIndex to current.copy(
                strokes = next.strokes,
                tapes = next.tapes,
                texts = next.texts,
                images = next.images,
                undoStack = (current.undoStack + PageSnapshot(current.strokes, current.tapes, current.texts, current.images)).takeLast(MAX_UNDO),
                redoStack = current.redoStack.dropLast(1)
            ))
        }
        if (changed) markDirty(pageIndex)
    }

    private fun edit(pageIndex: Int, transform: (PageSnapshot) -> PageSnapshot?) {
        var changed = false
        _pages.update { map ->
            changed = false
            val current = map[pageIndex] ?: return@update map
            if (!current.loaded) return@update map
            val before = PageSnapshot(current.strokes, current.tapes, current.texts, current.images)
            val next = transform(before) ?: return@update map
            changed = true
            map + (pageIndex to current.copy(
                strokes = next.strokes,
                tapes = next.tapes,
                texts = next.texts,
                images = next.images,
                undoStack = (current.undoStack + before).takeLast(MAX_UNDO),
                redoStack = emptyList()
            ))
        }
        if (changed) markDirty(pageIndex)
    }

    // ---------- Pages ----------

    private val _pendingPage = MutableStateFlow<Int?>(null)

    /** Page to show after the page arrangement changed, so the reader lands where the change happened. */
    val pendingPage: StateFlow<Int?> = _pendingPage.asStateFlow()

    /** Pages copied in any document: the clipboard is shared by the whole app. */
    val clipboardCount: StateFlow<Int> = PageClipboard.count

    private val _canUndoPages = MutableStateFlow(false)
    val canUndoPages: StateFlow<Boolean> = _canUndoPages.asStateFlow()

    private var undoLayout: String? = null
    private var undoPageCount = 0
    private var undoLastPage = 0
    private var undoAnnotations: Map<Int, PageAnnotations>? = null

    fun clearPendingPage() {
        _pendingPage.value = null
    }

    /**
     * Drops the page data held in memory. Called when the page arrangement changed, so the reader
     * never sees one page's ink on another page: the next read comes from the database, which is
     * already in the new order.
     */
    fun resetPages() {
        saveJobs.values.forEach { it.cancel() }
        saveJobs.clear()
        dirtyPages.clear()
        pageLoadGeneration++
        loadingPages.clear()
        _pages.value = emptyMap()
    }

    private suspend fun currentLayout(): List<PageRef> {
        val doc = repository.getDocument(documentId) ?: return emptyList()
        return PageLayouts.parse(doc.pageLayout, doc.pageCount)
    }

    /** Removes the pages at [pages]; every other page keeps its ink, renumbered to its new place. */
    suspend fun deletePages(pages: Set<Int>): Boolean {
        val current = currentLayout()
        if (current.isEmpty() || pages.isEmpty()) return false
        val removed = pages.filter { it in current.indices }.toSet()
        if (removed.isEmpty() || removed.size >= current.size) return false
        val keep = current.indices.filter { it !in removed }
        val annotations = snapshotAllAnnotations()
        val moved = HashMap<Int, PageAnnotations>()
        keep.forEachIndexed { newIndex, oldIndex -> annotations[oldIndex]?.let { moved[newIndex] = it } }
        val firstRemoved = removed.minOrNull() ?: return false
        val target = current.indices.count { it < firstRemoved && it !in removed }
            .coerceIn(0, keep.size - 1)
        return applyStructure(keep.map { current[it] }, moved, target, annotations)
    }

    /** Copies the pages at [pages], with their ink, ready to be pasted somewhere else. */
    suspend fun copyPages(pages: Set<Int>): Boolean {
        val current = currentLayout()
        val ordered = pages.filter { it in current.indices }.sorted()
        if (ordered.isEmpty()) return false
        val annotations = snapshotAllAnnotations()
        val documentUri = repository.getDocument(documentId)?.uriString
        val copied = ArrayList<PageRef>(ordered.size)
        val copiedAnnotations = HashMap<Int, PageAnnotations>()
        ordered.forEachIndexed { position, index ->
            val ref = current[index]
            // A page taken from this document's own file names that file, so it still shows the right
            // page once it is pasted into a different document.
            copied.add(
                if (!ref.isTemplate && ref.isOwnFile && documentUri != null) ref.copy(source = documentUri) else ref
            )
            annotations[index]?.let { copiedAnnotations[position] = it }
        }
        PageClipboard.put(copied, copiedAnnotations)
        return true
    }

    suspend fun cutPages(pages: Set<Int>): Boolean {
        if (!copyPages(pages)) return false
        return deletePages(pages)
    }

    /** Puts the copied pages at [index] in the page order. */
    suspend fun pasteAt(index: Int): Boolean {
        val current = currentLayout()
        val (clipboardPages, clipboardAnnotations) = PageClipboard.snapshot()
        if (current.isEmpty() || clipboardPages.isEmpty()) return false
        val at = index.coerceIn(0, current.size)
        // Pages taken from this document itself go back to naming no file, so the stored layout stays lean.
        val ownUri = repository.getDocument(documentId)?.uriString
        val added = clipboardPages.map {
            if (!it.isTemplate && ownUri != null && it.source == ownUri) it.copy(source = null) else it
        }
        val pages = ArrayList<PageRef>(current.size + added.size)
        pages.addAll(current.subList(0, at))
        pages.addAll(added)
        pages.addAll(current.subList(at, current.size))
        val annotations = snapshotAllAnnotations()
        val moved = HashMap<Int, PageAnnotations>()
        for (index in 0 until at) annotations[index]?.let { moved[index] = it }
        clipboardAnnotations.forEach { (position, page) -> moved[at + position] = page }
        for (index in at until current.size) annotations[index]?.let { moved[index + added.size] = it }
        return applyStructure(pages, moved, at, annotations)
    }

    /** Inserts every page of another PDF at [index] in the page order. */
    suspend fun insertPdfAt(index: Int, sourceUri: String, pageCount: Int): Boolean {
        val current = currentLayout()
        if (current.isEmpty() || pageCount <= 0) return false
        val at = index.coerceIn(0, current.size)
        val added = List(pageCount) { PageRef(kind = PageRef.PDF, source = sourceUri, index = it) }
        val pages = ArrayList<PageRef>(current.size + added.size)
        pages.addAll(current.subList(0, at))
        pages.addAll(added)
        pages.addAll(current.subList(at, current.size))
        val annotations = snapshotAllAnnotations()
        val moved = HashMap<Int, PageAnnotations>()
        for (index in 0 until at) annotations[index]?.let { moved[index] = it }
        for (index in at until current.size) annotations[index]?.let { moved[index + added.size] = it }
        return applyStructure(pages, moved, at, annotations)
    }

    /** Inserts a study page (blank, ruled, squared) at [index] in the page order. */
    suspend fun insertStudyPageAt(
        index: Int,
        style: String,
        widthPt: Float,
        heightPt: Float,
        paper: String? = null,
        params: Map<String, Double>? = null,
        source: PdfPageSource? = null,
        renderWidth: Int = 0
    ): Boolean {
        val doc = repository.getDocument(documentId) ?: return false
        val current = PageLayouts.parse(doc.pageLayout, doc.pageCount)
        if (current.isEmpty()) return false
        val at = index.coerceIn(0, current.size)
        val pages = ArrayList<PageRef>(current.size + 1)
        pages.addAll(current.subList(0, at))
        val inserted = PageRef.studyPage(style, widthPt, heightPt, paper, params)
        pages.add(inserted)
        pages.addAll(current.subList(at, current.size))
        return kotlinx.coroutines.coroutineScope {
            // Warm one final-size bitmap while reading the saved ink; the reader then draws it
            // from cache on its first frame instead of enqueueing it behind unrelated PDF pages.
            val preview = launch { source?.warmStudyPage(inserted, renderWidth) }
            val annotations = snapshotAllAnnotations()
            preview.join()
            lastOpenedJob?.cancel()
            val scheduled = saveJobs.values.toList()
            scheduled.forEach { it.cancel() }
            scheduled.forEach { it.join() }
            // Reconcile cached edits before shifting the saved rows in the same transaction.
            val edits = dirtyPages.mapNotNull { old ->
                _pages.value[old]?.takeIf { it.loaded }?.let {
                    old to PageAnnotations(it.strokes, it.tapes, it.texts, it.images)
                }
            }.toMap()
            _pendingPage.value = at
            try {
                repository.insertStudyPageStructure(documentId, PageLayouts.toStored(pages), pages.size, at, edits)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _pendingPage.value = null
                edits.keys.forEach { markDirty(it) }
                return@coroutineScope false
            }
            saveJobs.clear()
            dirtyPages.clear()
            undoLayout = doc.pageLayout
            undoPageCount = doc.pageCount
            undoLastPage = doc.lastOpenedPage
            undoAnnotations = annotations + edits.filterValues { !it.isEmpty } - edits.filterValues { it.isEmpty }.keys
            _canUndoPages.value = true
            // The next revision already uses a fresh cache key. Keep the insertion operation O(1)
            // with respect to thumbnail invalidations, rather than rewriting prefs once per page.
            _thumbDirty.value = emptySet()
            writeThumbDirty(emptySet())
            true
        }
    }

    /**
     * Reorders the pages: [order] maps each new position to the position the page had before, and
     * [focus] is the page the reader was holding, which the view lands on afterwards.
     */
    suspend fun reorderPages(order: List<Int>, focus: Int): Boolean {
        val current = currentLayout()
        if (current.isEmpty() || order.size != current.size) return false
        if (order.indices.all { order[it] == it }) return false
        if (order.any { it !in current.indices } || order.distinct().size != order.size) return false
        val pages = order.map { current[it] }
        val annotations = snapshotAllAnnotations()
        val moved = HashMap<Int, PageAnnotations>()
        order.forEachIndexed { newPosition, oldPosition ->
            annotations[oldPosition]?.let { moved[newPosition] = it }
        }
        val landing = order.indexOf(focus).let { if (it >= 0) it else 0 }
        return applyStructure(pages, moved, landing, annotations)
    }

    /** Puts the document back the way it was before the last page change. */
    suspend fun undoPageChange(): Boolean {
        val annotations = undoAnnotations ?: return false
        undoAnnotations = null
        _canUndoPages.value = false
        _pendingPage.value = undoLastPage
        val target = PageLayouts.parse(undoLayout, undoPageCount)
        repository.applyPageStructure(
            documentId = documentId,
            layout = undoLayout,
            pageCount = undoPageCount,
            annotations = annotations,
            lastPage = undoLastPage,
            bookmarks = remappedBookmarks(currentLayout(), target)
        )
        return true
    }

    /**
     * Where each page went, matched by what the page is rather than by its number, so a bookmark stays
     * on the page it marks through a reorder, a delete, a paste or an insert.
     */
    private fun pageRemap(old: List<PageRef>, new: List<PageRef>): Map<Int, Int> {
        val unused = HashMap<PageRef, ArrayDeque<Int>>()
        old.forEachIndexed { index, ref ->
            unused.getOrPut(ref) { ArrayDeque() }.addLast(index)
        }
        val map = HashMap<Int, Int>()
        new.forEachIndexed { newIndex, ref ->
            val queue = unused[ref] ?: return@forEachIndexed
            val oldIndex = queue.removeFirstOrNull() ?: return@forEachIndexed
            map[oldIndex] = newIndex
        }
        return map
    }

    /** Bookmarks moved to the page numbers they end up on, for a change of page arrangement. */
    private fun remappedBookmarks(old: List<PageRef>, new: List<PageRef>): Map<Int, List<Long>> {
        val remap = pageRemap(old, new)
        return pageBookmarks.value.entries
            .mapNotNull { entry -> remap[entry.key]?.let { it to entry.value } }
            .toMap()
    }

    private suspend fun applyStructure(
        pages: List<PageRef>,
        annotations: Map<Int, PageAnnotations>,
        target: Int,
        previous: Map<Int, PageAnnotations>? = null
    ): Boolean {
        val doc = repository.getDocument(documentId) ?: return false
        val previousLayout = PageLayouts.parse(doc.pageLayout, doc.pageCount)
        undoLayout = doc.pageLayout
        undoPageCount = doc.pageCount
        undoLastPage = doc.lastOpenedPage
        // The caller already read the pages before the change; reading them a second time means loading
        // every page's drawing again, which on a large document is the slowest part of a page move.
        undoAnnotations = previous ?: snapshotAllAnnotations()
        _canUndoPages.value = true
        val landing = target.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        // Nothing may be saved against the old page numbers once the arrangement changes.
        saveJobs.values.forEach { it.cancel() }
        saveJobs.clear()
        dirtyPages.clear()
        _pendingPage.value = landing
        repository.applyPageStructure(
            documentId = documentId,
            layout = PageLayouts.toStored(pages),
            pageCount = pages.size,
            annotations = annotations,
            lastPage = landing,
            bookmarks = remappedBookmarks(previousLayout, pages)
        )
        // A new arrangement does not change any page's picture, so the panel keeps every thumbnail it
        // already has. Only the pages still waiting to be redrawn follow their page to its new place.
        val remap = pageRemap(previousLayout, pages)
        val carried = _thumbDirty.value.mapNotNull { old -> remap[old] }.toSet()
        _thumbDirty.value = carried
        writeThumbDirty(carried)
        return true
    }

    // ---------- Export ----------

    private val _exportState = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _exportState.asStateFlow()

    fun exportTo(context: Context, source: PdfPageSource, destination: Uri) {
        if (_exportState.value is ExportState.Running) return
        val appContext = context.applicationContext
        viewModelScope.launch {
            _exportState.value = ExportState.Running(0, source.pageCount)
            _exportState.value = try {
                val annotations = snapshotAllAnnotations()
                PdfExporter.export(appContext, source, annotations, destination) { done, total ->
                    _exportState.value = ExportState.Running(done, total)
                }
                ExportState.Done
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ExportState.Failed(e.message)
            }
        }
    }

    fun dismissExportState() {
        if (_exportState.value !is ExportState.Running) _exportState.value = ExportState.Idle
    }

    // ---------- Persistence ----------

    private fun markDirty(pageIndex: Int) {
        // The page is being edited now, so the snapshot taken before the last page change is stale.
        // Keeping it would let "undo" write the old drawing back over the new ink.
        undoAnnotations = null
        _canUndoPages.value = false
        dirtyPages.add(pageIndex)
        markThumbDirty(pageIndex)
        saveJobs[pageIndex]?.cancel()
        saveJobs[pageIndex] = viewModelScope.launch {
            delay(AUTOSAVE_DELAY_MS)
            persist(pageIndex)
        }
    }

    private suspend fun persist(pageIndex: Int) {
        val state = _pages.value[pageIndex] ?: return
        dirtyPages.remove(pageIndex)
        withContext(NonCancellable) {
            repository.savePageAnnotations(
                documentId,
                pageIndex,
                PageAnnotations(state.strokes, state.tapes, state.texts, state.images)
            )
        }
    }

    /** Writes every pending page immediately. Call from lifecycle ON_STOP. */
    fun flush() {
        val pending = dirtyPages.toList()
        dirtyPages.clear()
        saveJobs.values.forEach { it.cancel() }
        saveJobs.clear()
        pending.forEach { pageIndex ->
            val state = _pages.value[pageIndex] ?: return@forEach
            saveScope.launch {
                repository.savePageAnnotations(
                    documentId,
                    pageIndex,
                    PageAnnotations(state.strokes, state.tapes, state.texts, state.images)
                )
            }
        }
    }

    /** Annotations for every page, including edits that have not been written to the database yet. */
    suspend fun snapshotAllAnnotations(): Map<Int, PageAnnotations> {
        val result = repository.getAllPageAnnotations(documentId).toMutableMap()
        _pages.value.forEach { (index, state) ->
            if (state.loaded) result[index] = PageAnnotations(state.strokes, state.tapes, state.texts, state.images)
        }
        return result.filterValues { !it.isEmpty }
    }

    override fun onCleared() {
        flush()
        super.onCleared()
    }

    companion object {
        private const val MAX_UNDO = 100
        private const val AUTOSAVE_DELAY_MS = 400L
        private const val LAST_PAGE_DELAY_MS = 600L

        fun factory(documentId: Long) = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as StudyNotesApp
                ViewerViewModel(app.repository, documentId, app.toolStateFlow, app.applicationContext)
            }
        }
    }
}

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val done: Int, val total: Int) : ExportState
    data object Done : ExportState
    data class Failed(val message: String?) : ExportState
}
