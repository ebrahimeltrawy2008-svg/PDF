package com.studynotes.app.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.studynotes.app.StudyNotesApp
import com.studynotes.app.data.AppRepository
import com.studynotes.app.data.SettingsRepository
import com.studynotes.app.data.local.entity.DocumentEntity
import com.studynotes.app.data.local.entity.FolderEntity
import com.studynotes.app.data.model.ViewMode
import com.studynotes.app.ui.theme.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val currentFolderId: Long? = null,
    val breadcrumbs: List<FolderEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val documents: List<DocumentEntity> = emptyList(),
    val query: String = "",
    val viewMode: ViewMode = ViewMode.GRID,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isImporting: Boolean = false
) {
    val isSearching: Boolean get() = query.isNotBlank()
    val isEmpty: Boolean get() = folders.isEmpty() && documents.isEmpty()
    val currentFolder: FolderEntity? get() = breadcrumbs.lastOrNull()
}

sealed interface HomeEvent {
    data class Imported(val title: String) : HomeEvent
    data class NoteCreated(val title: String) : HomeEvent
    data object NoteCreateFailed : HomeEvent
    data class ImportFailed(val reason: String?) : HomeEvent
    data object InvalidMove : HomeEvent
    data object NameRequired : HomeEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repository: AppRepository,
    private val settings: SettingsRepository
) : ViewModel() {

    private val currentFolderId = MutableStateFlow<Long?>(null)
    private val query = MutableStateFlow("")
    private val importing = MutableStateFlow(false)
    private val eventChannel = Channel<HomeEvent>(Channel.BUFFERED)

    val events: Flow<HomeEvent> = eventChannel.receiveAsFlow()

    val allFolders: StateFlow<List<FolderEntity>> = repository.observeAllFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val content: Flow<Pair<List<FolderEntity>, List<DocumentEntity>>> =
        combine(currentFolderId, query) { folderId, q -> folderId to q.trim() }
            .flatMapLatest { (folderId, q) ->
                val folders = if (q.isEmpty()) repository.observeFolders(folderId) else repository.searchFolders(q)
                val documents = if (q.isEmpty()) repository.observeDocuments(folderId) else repository.searchDocuments(q)
                combine(folders, documents) { f, d -> f to d }
            }

    private val breadcrumbs: Flow<List<FolderEntity>> =
        combine(repository.observeAllFolders(), currentFolderId) { all, id -> buildPath(all, id) }

    private data class Core(
        val folderId: Long?,
        val query: String,
        val folders: List<FolderEntity>,
        val documents: List<DocumentEntity>,
        val crumbs: List<FolderEntity>
    )

    private val core: Flow<Core> = combine(currentFolderId, query, content, breadcrumbs) { id, q, c, crumbs ->
        Core(id, q, c.first, c.second, crumbs)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        core,
        settings.viewMode,
        settings.themeMode,
        importing
    ) { c, view, theme, isImporting ->
        HomeUiState(
            currentFolderId = c.folderId,
            breadcrumbs = c.crumbs,
            folders = c.folders,
            documents = c.documents,
            query = c.query,
            viewMode = view,
            themeMode = theme,
            isImporting = isImporting
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        viewModelScope.launch {
            repository.observeAllFolders().collect { all ->
                val id = currentFolderId.value
                if (id != null && all.none { it.id == id }) currentFolderId.value = null
            }
        }
    }

    fun openFolder(folderId: Long?) {
        query.value = ""
        currentFolderId.value = folderId
    }

    /** Returns true if the back press was consumed. */
    fun onBack(): Boolean {
        if (query.value.isNotEmpty()) {
            query.value = ""
            return true
        }
        if (currentFolderId.value != null) {
            currentFolderId.value = uiState.value.breadcrumbs.dropLast(1).lastOrNull()?.id
            return true
        }
        return false
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun setViewMode(mode: ViewMode) {
        viewModelScope.launch { settings.setViewMode(mode) }
    }

    fun toggleViewMode() {
        setViewMode(if (uiState.value.viewMode == ViewMode.GRID) ViewMode.LIST else ViewMode.GRID)
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun createFolder(name: String, colorArgb: Int) {
        if (name.isBlank()) {
            eventChannel.trySend(HomeEvent.NameRequired)
            return
        }
        viewModelScope.launch {
            repository.createFolder(name, currentFolderId.value, colorArgb)
        }
    }

    fun renameFolder(id: Long, name: String) {
        if (name.isBlank()) {
            eventChannel.trySend(HomeEvent.NameRequired)
            return
        }
        viewModelScope.launch { repository.renameFolder(id, name) }
    }

    fun setFolderColor(id: Long, colorArgb: Int) {
        viewModelScope.launch { repository.setFolderColor(id, colorArgb) }
    }

    fun moveFolder(id: Long, newParentId: Long?) {
        viewModelScope.launch {
            if (!repository.moveFolder(id, newParentId)) eventChannel.trySend(HomeEvent.InvalidMove)
        }
    }

    fun deleteFolder(id: Long, deleteContents: Boolean = false) {
        viewModelScope.launch { repository.deleteFolder(id, deleteContents) }
    }

    fun importPdfs(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val target = currentFolderId.value
        viewModelScope.launch {
            importing.value = true
            // Read the storage preference once for the whole batch.
            val copy = settings.copyFilesOnImport.first()
            try {
                uris.forEach { uri ->
                    repository.importPdf(uri, target, copy)
                        .onSuccess { eventChannel.trySend(HomeEvent.Imported(it.title)) }
                        .onFailure { eventChannel.trySend(HomeEvent.ImportFailed(it.message)) }
                }
            } finally {
                importing.value = false
            }
        }
    }

    fun importPdf(uri: Uri) = importPdfs(listOf(uri))

    /** Makes a note that starts as an empty study page or cover, with no PDF to import. */
    fun createNote(title: String, template: String, landscape: Boolean, paper: String? = null, params: Map<String, Double>? = null) {
        val target = currentFolderId.value
        viewModelScope.launch {
            repository.createNote(title, target, template, landscape, paper, params)
                .onSuccess { eventChannel.trySend(HomeEvent.NoteCreated(it.title)) }
                .onFailure { eventChannel.trySend(HomeEvent.NoteCreateFailed) }
        }
    }

    fun renameDocument(id: Long, title: String) {
        if (title.isBlank()) {
            eventChannel.trySend(HomeEvent.NameRequired)
            return
        }
        viewModelScope.launch { repository.renameDocument(id, title) }
    }

    fun moveDocument(id: Long, folderId: Long?) {
        viewModelScope.launch {
            if (!repository.moveDocument(id, folderId)) eventChannel.trySend(HomeEvent.InvalidMove)
        }
    }

    fun moveDocuments(ids: List<Long>, folderId: Long?) {
        viewModelScope.launch {
            var failed = false
            ids.forEach { if (!repository.moveDocument(it, folderId)) failed = true }
            if (failed) eventChannel.trySend(HomeEvent.InvalidMove)
        }
    }

    fun deleteDocument(id: Long) {
        viewModelScope.launch { repository.deleteDocument(id) }
    }

    private fun buildPath(all: List<FolderEntity>, id: Long?): List<FolderEntity> {
        if (id == null) return emptyList()
        val byId = all.associateBy { it.id }
        val path = ArrayList<FolderEntity>()
        var cursor: Long? = id
        var guard = 0
        while (cursor != null && guard < 256) {
            val folder = byId[cursor] ?: break
            path.add(folder)
            cursor = folder.parentId
            guard++
        }
        path.reverse()
        return path
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as StudyNotesApp
                HomeViewModel(app.repository, app.settings)
            }
        }
    }
}
