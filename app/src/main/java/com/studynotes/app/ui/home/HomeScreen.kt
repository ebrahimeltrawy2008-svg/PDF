package com.studynotes.app.ui.home

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studynotes.app.R
import com.studynotes.app.data.local.entity.DefaultFolderColor
import com.studynotes.app.data.local.entity.DocumentEntity
import com.studynotes.app.data.local.entity.FolderEntity
import com.studynotes.app.data.model.ViewMode
import com.studynotes.app.ui.components.GlassSurface
import com.studynotes.app.ui.components.NewNoteDialog
import com.studynotes.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch

private sealed interface HomeDialog {
    data object None : HomeDialog
    data object NewNote : HomeDialog
    data object CreateFolder : HomeDialog
    data class EditFolder(val folder: FolderEntity) : HomeDialog
    data class RenameDocument(val document: DocumentEntity) : HomeDialog
    data class MoveFolder(val folder: FolderEntity) : HomeDialog
    data class MoveDocument(val document: DocumentEntity) : HomeDialog
    data object MoveSelected : HomeDialog
    data class DeleteFolder(val folder: FolderEntity) : HomeDialog
    data class DeleteDocument(val document: DocumentEntity) : HomeDialog
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onOpenDocument: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val allFolders by viewModel.allFolders.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val gridState = rememberLazyGridState()
    var dialog by remember { mutableStateOf<HomeDialog>(HomeDialog.None) }
    // The three create actions live behind one round button, so the corner holds one control.
    var actionsOpen by remember { mutableStateOf(false) }
    val selection = remember { LibrarySelection() }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> viewModel.importPdfs(uris) }

    BackHandler(enabled = state.isSearching || state.currentFolderId != null) {
        viewModel.onBack()
    }

    BackHandler(enabled = selection.selected.isNotEmpty() && !selection.carrying) {
        selection.clear()
    }

    LaunchedEffect(state.isSearching) {
        if (state.isSearching) selection.clear()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is HomeEvent.Imported -> context.getString(R.string.import_success, event.title)
                is HomeEvent.ImportFailed -> context.getString(R.string.import_failed)
                HomeEvent.InvalidMove -> context.getString(R.string.invalid_move)
                HomeEvent.NameRequired -> context.getString(R.string.name_required)
                is HomeEvent.NoteCreated -> context.getString(R.string.note_created, event.title)
                HomeEvent.NoteCreateFailed -> context.getString(R.string.note_create_failed)
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            scope.launch { snackbarHostState.showSnackbar(message) }
        }
    }

    val labelEdit = stringResource(R.string.edit)
    val labelRename = stringResource(R.string.rename)
    val labelMove = stringResource(R.string.move)
    val labelDelete = stringResource(R.string.delete)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.currentFolder?.name ?: stringResource(R.string.home_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                navigationIcon = {
                    if (state.currentFolderId != null) {
                        IconButton(onClick = { viewModel.onBack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.toggleViewMode() }) {
                        if (state.viewMode == ViewMode.GRID) {
                            Icon(Icons.Rounded.ViewList, contentDescription = stringResource(R.string.switch_to_list))
                        } else {
                            Icon(Icons.Rounded.GridView, contentDescription = stringResource(R.string.switch_to_grid))
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings))
                    }
                    ThemeMenu(current = state.themeMode, onSelect = viewModel::setThemeMode)
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AnimatedVisibility(
                    visible = actionsOpen,
                    enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
                    exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom)
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CreateAction(
                            label = stringResource(R.string.new_note_title),
                            icon = Icons.Rounded.NoteAdd
                        ) {
                            actionsOpen = false
                            dialog = HomeDialog.NewNote
                        }
                        CreateAction(
                            label = stringResource(R.string.new_folder),
                            icon = Icons.Rounded.CreateNewFolder
                        ) {
                            actionsOpen = false
                            dialog = HomeDialog.CreateFolder
                        }
                        CreateAction(
                            label = stringResource(R.string.import_pdf),
                            icon = Icons.Rounded.UploadFile
                        ) {
                            actionsOpen = false
                            importLauncher.launch(arrayOf("application/pdf"))
                        }
                    }
                }
                FloatingActionButton(
                    onClick = { actionsOpen = !actionsOpen },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(
                        imageVector = if (actionsOpen) Icons.Rounded.Close else Icons.Rounded.Add,
                        contentDescription = stringResource(
                            if (actionsOpen) R.string.create_actions_close else R.string.create_actions
                        )
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            SearchField(
                query = state.query,
                onQueryChange = viewModel::setQuery,
                onSearch = { focusManager.clearFocus() }
            )

            AnimatedVisibility(visible = !state.isSearching && state.breadcrumbs.isNotEmpty()) {
                BreadcrumbBar(
                    crumbs = state.breadcrumbs,
                    onOpen = viewModel::openFolder
                )
            }

            AnimatedVisibility(visible = selection.selected.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selection.clear() }) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear_selection))
                    }
                    Text(
                        text = stringResource(R.string.selection_count, selection.selected.size),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { dialog = HomeDialog.MoveSelected }) {
                        Icon(Icons.Rounded.DriveFileMove, contentDescription = labelMove)
                    }
                }
            }

            if (state.isImporting) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            AnimatedVisibility(
                visible = selection.selected.isNotEmpty() && state.currentFolderId != null && !state.isSearching
            ) {
                val parent = state.breadcrumbs.dropLast(1).lastOrNull()
                val hot = selection.carrying && selection.hoverFolderId == UpTargetId
                Surface(
                    onClick = {
                        viewModel.moveDocuments(selection.selected.toList(), parent?.id)
                        selection.clear()
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (hot) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                        Text(
                            text = parent?.name ?: stringResource(R.string.breadcrumb_home),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }

            if (state.isEmpty) {
                EmptyState(isSearch = state.isSearching, modifier = Modifier.weight(1f))
            } else {
              Box(Modifier.weight(1f)) {
                LazyVerticalGrid(
                    columns = if (state.viewMode == ViewMode.GRID) GridCells.Adaptive(168.dp) else GridCells.Fixed(1),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .let { base ->
                            if (state.isSearching) base else base.librarySelectionGestures(
                                gridState = gridState,
                                selection = selection,
                                parentEnabled = state.currentFolderId != null,
                                onOpenParent = {
                                    viewModel.openFolder(state.breadcrumbs.dropLast(1).lastOrNull()?.id)
                                },
                                onDropParent = {
                                    viewModel.moveDocuments(
                                        selection.selected.toList(),
                                        state.breadcrumbs.dropLast(1).lastOrNull()?.id
                                    )
                                    selection.clear()
                                },
                                onOpenFolder = { viewModel.openFolder(it) },
                                onDrop = { folderId, overFolder ->
                                    val dest = if (overFolder) folderId else state.currentFolderId
                                    viewModel.moveDocuments(selection.selected.toList(), dest)
                                    selection.clear()
                                }
                            )
                        },
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 168.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.folders.isNotEmpty()) {
                        item(key = "header-folders", span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(stringResource(R.string.folders_section))
                        }
                        items(state.folders, key = { "f${it.id}" }) { folder ->
                            val actions = listOf(
                                MenuAction(labelEdit, Icons.Rounded.Edit) { dialog = HomeDialog.EditFolder(folder) },
                                MenuAction(labelMove, Icons.Rounded.DriveFileMove) { dialog = HomeDialog.MoveFolder(folder) },
                                MenuAction(labelDelete, Icons.Rounded.Delete, isDestructive = true) {
                                    dialog = HomeDialog.DeleteFolder(folder)
                                }
                            )
                            val folderOverlay = (if (AnimateLibraryItems) Modifier.animateItemPlacement() else Modifier).selectionOverlay(
                                selected = false,
                                hovered = selection.carrying && selection.hoverFolderId == folder.id,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (state.viewMode == ViewMode.GRID) {
                                FolderGridCard(
                                    folder = folder,
                                    actions = actions,
                                    onClick = { viewModel.openFolder(folder.id) },
                                    modifier = folderOverlay
                                )
                            } else {
                                FolderListRow(
                                    folder = folder,
                                    actions = actions,
                                    onClick = { viewModel.openFolder(folder.id) },
                                    modifier = folderOverlay
                                )
                            }
                        }
                    }
                    if (state.documents.isNotEmpty()) {
                        item(key = "header-documents", span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(stringResource(R.string.documents_section))
                        }
                        items(state.documents, key = { "d${it.id}" }) { document ->
                            val actions = listOf(
                                MenuAction(labelRename, Icons.Rounded.Edit) { dialog = HomeDialog.RenameDocument(document) },
                                MenuAction(labelMove, Icons.Rounded.DriveFileMove) { dialog = HomeDialog.MoveDocument(document) },
                                MenuAction(labelDelete, Icons.Rounded.Delete, isDestructive = true) {
                                    dialog = HomeDialog.DeleteDocument(document)
                                }
                            )
                            val docOverlay = (if (AnimateLibraryItems) Modifier.animateItemPlacement() else Modifier).selectionOverlay(
                                selected = document.id in selection.selected,
                                hovered = false,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (state.viewMode == ViewMode.GRID) {
                                DocumentGridCard(
                                    document = document,
                                    actions = actions,
                                    onClick = {
                                        if (selection.selected.isNotEmpty()) selection.toggle(document.id)
                                        else onOpenDocument(document.id)
                                    },
                                    modifier = docOverlay
                                )
                            } else {
                                DocumentListRow(
                                    document = document,
                                    actions = actions,
                                    onClick = {
                                        if (selection.selected.isNotEmpty()) selection.toggle(document.id)
                                        else onOpenDocument(document.id)
                                    },
                                    modifier = docOverlay
                                )
                            }
                        }
                    }
                }
                if (selection.carrying) {
                  // The chip sits in a container that fills the whole box, so the parent's
                  // right-to-left alignment cannot move it, and is placed at the exact pointer
                  // position with place() (physical, left-origin coordinates, unaffected by
                  // layout direction), clamped so it stays on screen near the edges.
                  Layout(
                        content = {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shadowElevation = 8.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.DriveFileMove, contentDescription = null)
                                    Text(
                                        text = " ${selection.selected.size}",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                            }
                        }
                    ) { measurables, constraints ->
                        val chip = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
                        val width = constraints.maxWidth
                        val height = constraints.maxHeight
                        val xOffset = 40.dp.roundToPx()
                        val yOffset = 90.dp.roundToPx()
                        layout(width, height) {
                            val maxX = (width - chip.width).coerceAtLeast(0)
                            val maxY = (height - chip.height).coerceAtLeast(0)
                            val x = (selection.pointer.x - xOffset).roundToInt().coerceIn(0, maxX)
                            val y = (selection.pointer.y - yOffset).roundToInt().coerceIn(0, maxY)
                            chip.place(x, y)
                        }
                    }
                }
              }
            }
        }
    }

    when (val current = dialog) {
        HomeDialog.None -> Unit
        HomeDialog.NewNote -> NewNoteDialog(
            defaultName = "",
            onDismiss = { dialog = HomeDialog.None },
            onCreate = { name, pages ->
                viewModel.createNote(name, pages)
                dialog = HomeDialog.None
            }
        )
        HomeDialog.CreateFolder -> FolderEditDialog(
            title = stringResource(R.string.create_folder_title),
            initialName = "",
            initialColor = DefaultFolderColor,
            confirmLabel = stringResource(R.string.create),
            onDismiss = { dialog = HomeDialog.None },
            onConfirm = { name, color ->
                viewModel.createFolder(name, color)
                dialog = HomeDialog.None
            }
        )
        is HomeDialog.EditFolder -> FolderEditDialog(
            title = stringResource(R.string.edit_folder),
            initialName = current.folder.name,
            initialColor = current.folder.colorArgb,
            confirmLabel = stringResource(R.string.save),
            onDismiss = { dialog = HomeDialog.None },
            onConfirm = { name, color ->
                if (name != current.folder.name) viewModel.renameFolder(current.folder.id, name)
                if (color != current.folder.colorArgb) viewModel.setFolderColor(current.folder.id, color)
                dialog = HomeDialog.None
            }
        )
        is HomeDialog.RenameDocument -> RenameDialog(
            title = stringResource(R.string.rename_document),
            label = stringResource(R.string.document_name),
            initialValue = current.document.title,
            onDismiss = { dialog = HomeDialog.None },
            onConfirm = { title ->
                viewModel.renameDocument(current.document.id, title)
                dialog = HomeDialog.None
            }
        )
        is HomeDialog.MoveFolder -> MoveDialog(
            folders = allFolders,
            disabledIds = folderAndDescendants(allFolders, current.folder.id),
            currentParentId = current.folder.parentId,
            onDismiss = { dialog = HomeDialog.None },
            onSelect = { target ->
                viewModel.moveFolder(current.folder.id, target)
                dialog = HomeDialog.None
            }
        )
        is HomeDialog.MoveDocument -> MoveDialog(
            folders = allFolders,
            disabledIds = emptySet(),
            currentParentId = current.document.folderId,
            onDismiss = { dialog = HomeDialog.None },
            onSelect = { target ->
                viewModel.moveDocument(current.document.id, target)
                dialog = HomeDialog.None
            }
        )
        HomeDialog.MoveSelected -> MoveDialog(
            folders = allFolders,
            disabledIds = emptySet(),
            currentParentId = state.currentFolderId,
            onDismiss = { dialog = HomeDialog.None },
            onSelect = { target ->
                viewModel.moveDocuments(selection.selected.toList(), target)
                selection.clear()
                dialog = HomeDialog.None
            }
        )
        is HomeDialog.DeleteFolder -> ConfirmDeleteFolderDialog(
            folderName = current.folder.name,
            onDismiss = { dialog = HomeDialog.None },
            onConfirm = { deleteContents ->
                viewModel.deleteFolder(current.folder.id, deleteContents)
                dialog = HomeDialog.None
            }
        )
        is HomeDialog.DeleteDocument -> ConfirmDeleteDialog(
            title = stringResource(R.string.delete_document_title),
            message = stringResource(R.string.delete_document_message, current.document.title),
            onDismiss = { dialog = HomeDialog.None },
            onConfirm = {
                viewModel.deleteDocument(current.document.id)
                dialog = HomeDialog.None
            }
        )
    }
}

@Composable
private fun ThemeMenu(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.BrightnessMedium, contentDescription = stringResource(R.string.theme))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ThemeMode.entries.forEach { mode ->
                val label = when (mode) {
                    ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                    ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                    ThemeMode.DARK -> stringResource(R.string.theme_dark)
                    ThemeMode.OLED -> stringResource(R.string.theme_oled)
                }
                DropdownMenuItem(
                    text = { Text(label) },
                    trailingIcon = {
                        if (mode == current) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(mode)
                    }
                )
            }
        }
    }
}

/** One of the create actions behind the round button: the same pill, icon and text for all three. */
@Composable
private fun CreateAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        text = { Text(label) },
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    )
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 2.dp
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.clear_search))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent
            )
        )
    }
}

@Composable
private fun BreadcrumbBar(
    crumbs: List<FolderEntity>,
    onOpen: (Long?) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item(key = "crumb-root") {
            FilterChip(
                selected = false,
                onClick = { onOpen(null) },
                label = { Text(stringResource(R.string.breadcrumb_home)) }
            )
        }
        items(crumbs, key = { "crumb-${it.id}" }) { crumb ->
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            FilterChip(
                selected = crumb.id == crumbs.last().id,
                onClick = { onOpen(crumb.id) },
                label = {
                    Text(
                        text = crumb.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun EmptyState(isSearch: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                imageVector = if (isSearch) Icons.Rounded.SearchOff else Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(72.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(if (isSearch) R.string.search_empty_title else R.string.empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(if (isSearch) R.string.search_empty_subtitle else R.string.empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
