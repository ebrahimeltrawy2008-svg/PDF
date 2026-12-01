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
import com.studynotes.app.pdf.PdfExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
    toolStateFlow: MutableStateFlow<ToolState>
) : ViewModel() {

    val document: StateFlow<DocumentEntity?> = repository.observeDocument(documentId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _pages = MutableStateFlow<Map<Int, PageEditState>>(emptyMap())
    val pages: StateFlow<Map<Int, PageEditState>> = _pages.asStateFlow()

    private val _toolState = toolStateFlow
    val toolState: StateFlow<ToolState> = _toolState.asStateFlow()

    init {
        // Study mode is per reading session; everything else carries over from the previous file.
        _toolState.update { it.copy(studyMode = false) }
    }

    private val _revealedTapeIds = MutableStateFlow<Set<String>>(emptySet())
    val revealedTapeIds: StateFlow<Set<String>> = _revealedTapeIds.asStateFlow()

    private val dirtyPages = mutableSetOf<Int>()
    private val loadingPages = mutableSetOf<Int>()
    private val saveJobs = mutableMapOf<Int, Job>()
    private var lastOpenedJob: Job? = null
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ---------- Loading ----------

    suspend fun resolveInitialPage(): Int = repository.getDocument(documentId)?.lastOpenedPage ?: 0

    fun loadPage(pageIndex: Int) {
        if (_pages.value[pageIndex]?.loaded == true) return
        if (!loadingPages.add(pageIndex)) return
        viewModelScope.launch {
            val data = repository.getPageAnnotations(documentId, pageIndex)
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
            loadingPages.remove(pageIndex)
        }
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

    /** Entering study mode hides every tape so the student can test themselves. */
    fun setStudyMode(enabled: Boolean) {
        _toolState.update { it.copy(studyMode = enabled) }
        if (enabled) _revealedTapeIds.value = emptySet()
    }

    fun toggleTapeReveal(tapeId: String) {
        _revealedTapeIds.update { if (tapeId in it) it - tapeId else it + tapeId }
    }

    fun hideAllTapes() {
        _revealedTapeIds.value = emptySet()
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

    // ---------- Export ----------

    private val _exportState = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _exportState.asStateFlow()

    fun exportTo(context: Context, destination: Uri) {
        if (_exportState.value is ExportState.Running) return
        val doc = document.value ?: return
        val appContext = context.applicationContext
        viewModelScope.launch {
            _exportState.value = ExportState.Running(0, doc.pageCount)
            _exportState.value = try {
                val annotations = snapshotAllAnnotations()
                PdfExporter.export(appContext, Uri.parse(doc.uriString), annotations, destination) { done, total ->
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
        dirtyPages.add(pageIndex)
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
                ViewerViewModel(app.repository, documentId, app.toolStateFlow)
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
