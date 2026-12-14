package com.studynotes.app.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.studynotes.app.R
import com.studynotes.app.pdf.PagePaper
import com.studynotes.app.pdf.PageRef
import com.studynotes.app.pdf.StudyPageTemplates
import com.studynotes.app.pdf.template.TemplateLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class NotePaperSize(val label: String, val shortMm: Float, val longMm: Float) {
    A4("A4", 210f, 297f), A5("A5", 148f, 210f),
    Letter("Letter", 215.9f, 279.4f), Legal("Legal", 215.9f, 355.6f),
    Slide16("16:9", 190.5f, 338.7f), Slide4("4:3", 190.5f, 254f);

    fun dimensions(landscape: Boolean): Pair<Float, Float> {
        val short = shortMm * 72f / 25.4f
        val long = longMm * 72f / 25.4f
        return if (landscape) long to short else short to long
    }
}

private enum class NoteTemplateFilter(val label: Int) {
    All(R.string.note_filter_all), Included(R.string.note_filter_included), Imported(R.string.note_filter_imported)
}

/** A note starts with one page template and an optional independent cover. */
@Composable
fun NewNoteDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onCreate: (String, List<PageRef>) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(defaultName) }
    var landscape by rememberSaveable { mutableStateOf(false) }
    var size by rememberSaveable { mutableStateOf(NotePaperSize.A4) }
    var paper by rememberSaveable { mutableStateOf(PagePaper.WHITE) }
    var page by rememberSaveable { mutableStateOf(StudyPageTemplates.RULED) }
    var cover by rememberSaveable { mutableStateOf<String?>(null) }
    var params by rememberSaveable { mutableStateOf(hashMapOf<String, Double>()) }
    var showCovers by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(NoteTemplateFilter.All) }
    var version by remember { mutableIntStateOf(0) }
    var customizing by rememberSaveable { mutableStateOf(false) }
    var importFailed by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var choosingPage by remember { mutableStateOf<TemplateLibrary.Imported?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (widthPt, heightPt) = size.dimensions(landscape)
    // A template made from a picture or a PDF page keeps its own shape, whatever size the note is.
    val pageSize = remember(page) { TemplateLibrary.ownSize(page) }
    val pageWidthPt = pageSize?.first ?: widthPt
    val pageHeightPt = pageSize?.second ?: heightPt
    val entries = remember(version) { TemplateLibrary.entries() }
    val shownEntries = entries.filter { entry ->
        (entry.kind == "cover") == showCovers && when (filter) {
            NoteTemplateFilter.All -> true
            NoteTemplateFilter.Included -> !entry.imported
            NoteTemplateFilter.Imported -> entry.imported
        }
    }
    val legacy = if (showCovers) StudyPageTemplates.COVERS else StudyPageTemplates.PAGES
    val keys = (if (filter == NoteTemplateFilter.Imported) emptyList() else legacy) + shownEntries.map { it.key }
    val defs = remember(page, version) {
        TemplateLibrary.template(page)?.params?.values.orEmpty().filter { !it.isColor }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importing = true
            try {
                val imported = withContext(Dispatchers.IO) { TemplateLibrary.import(context, uri, null) }
                if (imported == null) importFailed = true
                else if (imported.pages.size > 1) {
                    // A PDF of several pages asks which page becomes the template.
                    choosingPage = imported
                } else imported.entry?.let { entry ->
                    version++
                    filter = NoteTemplateFilter.All
                    showCovers = entry.kind == "cover"
                    if (showCovers) cover = entry.key else {
                        page = entry.key
                        params = hashMapOf()
                    }
                }
            } finally {
                importing = false
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = LocalFocusManager.current
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalIconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                    TextField(
                        value = name, onValueChange = { name = it }, modifier = Modifier.weight(1f),
                        placeholder = { Text(stringResource(R.string.new_note_name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true, shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
                    )
                    Button(enabled = name.isNotBlank() && !importing, onClick = {
                        val pages = buildList {
                            cover?.let { add(PageRef.studyPage(it, widthPt, heightPt)) }
                            add(PageRef.studyPage(page, pageWidthPt, pageHeightPt, paper, params.toMap()))
                        }
                        onCreate(name.trim(), pages)
                    }) {
                        Icon(Icons.Default.Check, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(stringResource(R.string.new_note_create), maxLines = 1)
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "note-preview") {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)) {
                                NoteTile(cover, stringResource(if (cover == null) R.string.note_add_cover else R.string.note_cover),
                                    showCovers, widthPt, heightPt, PagePaper.WHITE, Modifier.width(100.dp),
                                    longSidePx = 320, onClick = { showCovers = true; focus.clearFocus() })
                                NoteTile(page, stringResource(R.string.study_pages_section), !showCovers, pageWidthPt, pageHeightPt, paper,
                                    Modifier.width(100.dp), params, stack = true, longSidePx = 320,
                                    onClick = { showCovers = false; focus.clearFocus() })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                NoteMenu(size.label + "  " + stringResource(R.string.note_mm, formatSize(size.shortMm), formatSize(size.longMm)),
                                    NotePaperSize.entries, { it.label + "  " + stringResource(R.string.note_mm, formatSize(it.shortMm), formatSize(it.longMm)) },
                                    onChoose = { size = it })
                                OrientationChoice(false, !landscape) { landscape = false }
                                OrientationChoice(true, landscape) { landscape = true }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                            ) {
                                PagePaper.ALL.forEach { id -> PaperChip(id, paper == id) { paper = id } }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    if (showCovers) cover?.let { templateLabel(it) } ?: stringResource(R.string.note_no_cover) else templateLabel(page),
                                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                if (!showCovers && defs.isNotEmpty()) FilledTonalButton(onClick = { customizing = true }) {
                                    Text(stringResource(R.string.note_customize))
                                }
                            }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }, key = "note-tabs") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                NoteTab(stringResource(R.string.study_pages_section), !showCovers) { showCovers = false; focus.clearFocus() }
                                NoteTab(stringResource(R.string.note_cover), showCovers) { showCovers = true; focus.clearFocus() }
                            }
                            Spacer(Modifier.weight(1f))
                            NoteMenu(stringResource(filter.label), NoteTemplateFilter.entries, { stringResource(it.label) }, onChoose = { filter = it })
                            FilledTonalIconButton(onClick = { focus.clearFocus(); picker.launch(TEMPLATE_IMPORT_TYPES) }, enabled = !importing) {
                                Icon(Icons.Default.Add, stringResource(R.string.template_import))
                            }
                        }
                    }
                    if (showCovers) item(key = "note-no-cover") {
                        NoteTile(null, stringResource(R.string.note_no_cover), cover == null, widthPt, heightPt, PagePaper.WHITE,
                            Modifier.fillMaxWidth(), onClick = { cover = null })
                    }
                    items(keys, key = { it }) { key ->
                        val own = remember(key) { TemplateLibrary.ownSize(key) }
                        val imported = remember(key, version) { TemplateLibrary.entry(key)?.imported == true }
                        NoteTile(key, templateLabel(key), if (showCovers) key == cover else key == page,
                            own?.first ?: widthPt, own?.second ?: heightPt, if (showCovers) PagePaper.WHITE else paper, Modifier.fillMaxWidth(),
                            onLongClick = if (imported) ({ actionsFor = key }) else null,
                            onClick = {
                                focus.clearFocus()
                                if (showCovers) cover = key else if (page != key) { page = key; params = hashMapOf() }
                            })
                    }
                    if (keys.isEmpty() && !showCovers) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(stringResource(R.string.note_no_imports), modifier = Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center)
                    }
                }
            }
        }
        if (customizing && defs.isNotEmpty()) GlassAlertDialog(
            onDismissRequest = { customizing = false }, title = { Text(stringResource(R.string.note_customize)) },
            text = { TemplateParamRows(defs, params) { params = HashMap(it) } },
            confirmButton = { TextButton(onClick = { customizing = false }) { Text(stringResource(R.string.done)) } }
        )
        if (importFailed) AlertDialog(
            onDismissRequest = { importFailed = false }, text = { Text(stringResource(R.string.note_import_failed)) },
            confirmButton = { TextButton(onClick = { importFailed = false }) { Text(stringResource(R.string.done)) } }
        )

        val actionKey = actionsFor
        val actionEntry = actionKey?.let { TemplateLibrary.entry(it) }
        if (actionKey != null && actionEntry != null) {
            TemplateActionsDialog(
                entry = actionEntry,
                onRename = { actionsFor = null; renaming = actionKey },
                onDelete = { actionsFor = null; deleting = actionKey },
                onDismiss = { actionsFor = null }
            )
        }
        val renameKey = renaming
        val renameEntry = renameKey?.let { TemplateLibrary.entry(it) }
        if (renameKey != null && renameEntry != null) {
            TemplateRenameDialog(
                current = renameEntry.name,
                onRename = { name -> TemplateLibrary.rename(renameKey, name); renaming = null; version++ },
                onDismiss = { renaming = null }
            )
        }
        val deleteKey = deleting
        val deleteEntry = deleteKey?.let { TemplateLibrary.entry(it) }
        if (deleteKey != null && deleteEntry != null) {
            TemplateDeleteDialog(
                entry = deleteEntry,
                onDelete = {
                    TemplateLibrary.remove(deleteKey)
                    if (cover == deleteKey) cover = null
                    if (page == deleteKey) page = StudyPageTemplates.RULED
                    deleting = null
                    version++
                },
                onDismiss = { deleting = null }
            )
        }
        val chooser = choosingPage
        if (chooser != null && chooser.file != null) {
            TemplatePagePickerDialog(
                file = chooser.file,
                pages = chooser.pages,
                onPick = { chosenPage ->
                    choosingPage = null
                    val chosen = TemplateLibrary.choosePage(chooser.file, chosenPage)
                    if (chosen == null) {
                        importFailed = true
                    } else {
                        version++
                        filter = NoteTemplateFilter.All
                        showCovers = false
                        page = chosen.key
                        params = hashMapOf()
                    }
                },
                onDismiss = { choosingPage = null }
            )
        }
    }
}

@Composable
private fun NoteTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Text(label, Modifier.clip(shape).background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
        .selectable(selected, role = Role.Tab, onClick = onClick).padding(horizontal = 9.dp, vertical = 11.dp),
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium, maxLines = 1)
}

@Composable
private fun OrientationChoice(landscape: Boolean, selected: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (landscape) R.string.page_landscape else R.string.page_portrait)
    val ink = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(width = if (landscape) 16.dp else 11.dp, height = if (landscape) 11.dp else 16.dp)) {
            drawRoundRect(ink, cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(1.7.dp.toPx()))
        }
    }
}

@Composable
private fun <T> NoteMenu(label: String, options: List<T>, optionLabel: @Composable (T) -> String, onChoose: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, contentPadding = PaddingValues(horizontal = 7.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp))
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            for (option in options) DropdownMenuItem(text = { Text(optionLabel(option)) }, onClick = { onChoose(option); expanded = false })
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NoteTile(
    key: String?, label: String, selected: Boolean, widthPt: Float, heightPt: Float,
    paper: String, modifier: Modifier, params: Map<String, Double> = emptyMap(), stack: Boolean = false,
    longSidePx: Int = 180, onLongClick: (() -> Unit)? = null, onClick: () -> Unit
) {
    val shape = RoundedCornerShape(5.dp)
    val primary = MaterialTheme.colorScheme.primary
    val neutral = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    val bitmap = remember(key, widthPt, heightPt, paper, params, longSidePx) {
        key?.let { renderTemplatePreview(it, widthPt, heightPt, paper, params, longSidePx).asImageBitmap() }
    }
    val tap = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
    }
    Column(modifier.clip(shape).then(tap).padding(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(widthPt / heightPt), contentAlignment = Alignment.Center) {
            if (stack) Box(Modifier.matchParentSize().padding(start = 5.dp, top = 5.dp).border(1.dp, neutral, shape))
            Box(Modifier.matchParentSize().padding(end = if (stack) 5.dp else 0.dp, bottom = if (stack) 5.dp else 0.dp)
                .clip(shape).background(surface)
                .then(if (bitmap != null) Modifier.border(if (selected) 2.dp else 1.dp, if (selected) primary else neutral, shape) else Modifier),
                contentAlignment = Alignment.Center) {
                if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize().padding(2.dp))
                else {
                    Canvas(Modifier.matchParentSize().padding(1.dp)) {
                        drawRoundRect(if (selected) primary else neutral, cornerRadius = CornerRadius(4.dp.toPx()),
                            style = Stroke(1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()))))
                    }
                    Icon(Icons.Default.Add, null, tint = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(label, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
}

private fun formatSize(mm: Float): String = if (mm == mm.toInt().toFloat()) mm.toInt().toString() else mm.toString()
