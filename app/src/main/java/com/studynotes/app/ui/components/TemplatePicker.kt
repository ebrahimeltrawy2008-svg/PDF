package com.studynotes.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.studynotes.app.R
import com.studynotes.app.pdf.PagePaper
import com.studynotes.app.pdf.StudyPageTemplates
import com.studynotes.app.pdf.paperInks
import com.studynotes.app.pdf.template.TemplateLibrary
import com.studynotes.app.pdf.template.TemplateParam

/**
 * The page shapes and covers, drawn by the same code that draws the real page, so what is picked here
 * is exactly what the page turns out to be. Used both for adding a page to a document and for the
 * first page of a new note.
 */
@Composable
fun TemplatePickerContent(
    landscape: Boolean,
    onLandscapeChange: (Boolean) -> Unit,
    paper: String,
    onPaperChange: (String) -> Unit,
    selected: String?,
    onSelect: (String) -> Unit,
    params: Map<String, Double>,
    onParamsChange: (Map<String, Double>) -> Unit,
    entriesVersion: Int,
    onImport: () -> Unit,
    importFailed: Boolean = false,
    onLongPress: (String) -> Unit = {}
) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrientationChip(R.string.page_portrait, !landscape) { onLandscapeChange(false) }
            OrientationChip(R.string.page_landscape, landscape) { onLandscapeChange(true) }
        }
        Spacer(Modifier.height(12.dp))
        SectionLabel(R.string.study_background_section)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PagePaper.ALL.forEach { id ->
                PaperChip(id, PagePaper.of(paper) == id) { onPaperChange(id) }
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionLabel(R.string.study_pages_section)
        val templates = remember(entriesVersion) { TemplateLibrary.entries() }
        val pages = StudyPageTemplates.PAGES + templates.filter { !isCoverEntry(it.key) }.map { it.key }
        CardRows(pages, landscape, paper, selected, onSelect, params, onLongPress)
        Spacer(Modifier.height(12.dp))
        SectionLabel(R.string.study_covers_section)
        val covers = StudyPageTemplates.COVERS + templates.filter { isCoverEntry(it.key) }.map { it.key }
        CardRows(covers, landscape, paper, selected, onSelect, params, onLongPress)
        val chosen = selected?.let { key -> TemplateLibrary.template(key) }
        if (chosen != null && chosen.params.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            SectionLabel(R.string.template_settings_section)
            TemplateParamRows(chosen.params.values.toList(), params, onParamsChange)
        }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onImport) { Text(stringResource(R.string.template_import)) }
        if (importFailed) {
            Text(
                text = stringResource(R.string.template_import_failed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

private fun isCoverEntry(key: String): Boolean = TemplateLibrary.entry(key)?.kind == "cover"

@Composable
private fun CardRows(
    keys: List<String>,
    landscape: Boolean,
    paper: String,
    selected: String?,
    onSelect: (String) -> Unit,
    params: Map<String, Double>,
    onLongPress: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in keys.chunked(4)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (key in row) {
                    TemplateCard(
                        key = key,
                        landscape = landscape,
                        paper = paper,
                        params = if (selected == key) params else emptyMap(),
                        selected = selected == key,
                        onSelect = onSelect,
                        onLongPress = { onLongPress(key) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One slider per value a template declares, so its shape can be adjusted before the page is made. */
@Composable
internal fun TemplateParamRows(
    defs: List<TemplateParam>,
    params: Map<String, Double>,
    onParamsChange: (Map<String, Double>) -> Unit
) {
    for (def in defs) {
        if (def.isColor) continue
        val current = params[def.name] ?: def.defaultNumber
        val low = def.min ?: (def.defaultNumber * 0.25)
        val high = def.max ?: (def.defaultNumber * 2.5 + 1.0)
        if (high <= low) continue
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = def.label ?: def.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(112.dp)
            )
            Slider(
                value = current.toFloat().coerceIn(low.toFloat(), high.toFloat()),
                valueRange = low.toFloat()..high.toFloat(),
                onValueChange = { v ->
                    val rounded = if (def.type == "integer") v.toDouble().toInt().toDouble() else v.toDouble()
                    onParamsChange(params + (def.name to rounded))
                },
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (def.type == "integer") current.toInt().toString() else formatParam(current),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(48.dp),
                textAlign = TextAlign.End
            )
        }
    }
}

private fun formatParam(v: Double): String {
    val rounded = Math.round(v * 10.0) / 10.0
    return if (rounded == Math.floor(rounded)) rounded.toInt().toString() else rounded.toString()
}

@Composable
private fun OrientationChip(label: Int, selected: Boolean, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        colors = if (selected) {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(text = stringResource(label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
internal fun PaperChip(paper: String, selected: Boolean, onClick: () -> Unit) {
    val inks = remember(paper) { paperInks(paper) }
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        colors = if (selected) {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(11.dp)
                .clip(CircleShape)
                .background(Color(inks.paper))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(paperLabel(paper)),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1
        )
    }
}

/** The label the background chips show for a paper. */
fun paperLabel(paper: String): Int = when (PagePaper.of(paper)) {
    PagePaper.BLACK -> R.string.paper_black
    PagePaper.DARK -> R.string.paper_dark
    else -> R.string.paper_white
}

@Composable
private fun SectionLabel(label: Int) {
    Text(
        text = stringResource(label),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TemplateCard(
    key: String,
    landscape: Boolean,
    paper: String,
    params: Map<String, Double>,
    selected: Boolean,
    onSelect: (String) -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val preview = remember(key, landscape, paper, params) { templatePreview(key, landscape, paper, params) }
    val aspect = TemplateLibrary.ownAspect(key) ?: if (landscape) 842f / 595f else 595f / 842f
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = { onSelect(key) }, onLongClick = onLongPress)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            bitmap = preview.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .clip(RoundedCornerShape(6.dp))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = RoundedCornerShape(6.dp)
                )
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = templateLabel(key),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            textAlign = TextAlign.Center
        )
    }
}

/** The name a template goes by: its own for an imported one, the app's word for the shapes it makes. */
@Composable
fun templateLabel(key: String): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    val entry = TemplateLibrary.entry(key)
    if (entry == null) return stringResource(styleLabel(key))
    val slug = (entry.asset ?: entry.file?.absolutePath ?: "")
        .substringAfterLast('/')
        .removeSuffix(".xtemplate")
        .replace('-', '_')
    val id = remember(slug) {
        context.resources.getIdentifier("tpl_$slug", "string", context.packageName)
    }
    return if (id != 0) stringResource(id) else entry.name
}

/** The label the picker and the page menus show for a page style the app draws itself. */
fun styleLabel(style: String): Int = when (style) {
    StudyPageTemplates.RULED -> R.string.study_page_ruled
    StudyPageTemplates.WIDE -> R.string.study_page_wide
    StudyPageTemplates.GRID -> R.string.study_page_grid
    StudyPageTemplates.DOT -> R.string.study_page_dot
    StudyPageTemplates.CORNELL -> R.string.study_page_cornell
    StudyPageTemplates.TWO_COL -> R.string.study_page_twocol
    StudyPageTemplates.CHECKLIST -> R.string.study_page_checklist
    else -> R.string.study_page_blank
}

private fun legacyStyleName(key: String): String = when (key) {
    StudyPageTemplates.RULED -> "مسطّرة"
    StudyPageTemplates.WIDE -> "واسعة"
    StudyPageTemplates.GRID -> "مربعات"
    StudyPageTemplates.DOT -> "منقّطة"
    StudyPageTemplates.CORNELL -> "كورنيل"
    StudyPageTemplates.TWO_COL -> "عمودان"
    StudyPageTemplates.CHECKLIST -> "قائمة مهام"
    StudyPageTemplates.BLANK -> "فارغة"
    else -> key
}

/** Draws one option with the real page drawing code, so the preview cannot drift from the page. */
private fun templatePreview(key: String, landscape: Boolean, paper: String, params: Map<String, Double>): Bitmap {
    val own = TemplateLibrary.ownSize(key)
    val widthPt = own?.first ?: if (landscape) 842f else 595f
    val heightPt = own?.second ?: if (landscape) 595f else 842f
    return renderTemplatePreview(key, widthPt, heightPt, paper, params)
}

internal fun renderTemplatePreview(
    key: String, widthPt: Float, heightPt: Float, paper: String,
    params: Map<String, Double>, longSidePx: Int = 212
): Bitmap {
    val scale = longSidePx / maxOf(widthPt, heightPt)
    val width = (widthPt * scale).roundToInt().coerceAtLeast(1)
    val height = (heightPt * scale).roundToInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val cover = key in StudyPageTemplates.COVERS || isCoverEntry(key)
    bitmap.eraseColor(paperInks(if (cover) PagePaper.WHITE else paper).paper)
    StudyPageTemplates.draw(
        android.graphics.Canvas(bitmap), width.toFloat(), height.toFloat(), key, paper,
        widthPt, heightPt, params, null
    )
    return bitmap
}

/** The files a template is imported from: a picture, or a PDF. Nothing else is a template. */
val TEMPLATE_IMPORT_TYPES = arrayOf("image/png", "image/jpeg", "image/webp", "application/pdf")

/** Asks which page to add: one of the shapes or a cover, its background, and its own settings. */
@Composable
fun StudyPageDialog(
    onDismiss: () -> Unit,
    onPick: (String, Boolean, String, Map<String, Double>) -> Unit,
    title: Int = R.string.study_page_title
) {
    var landscape by remember { mutableStateOf(false) }
    var paper by remember { mutableStateOf(PagePaper.WHITE) }
    var selected by remember { mutableStateOf<String?>(null) }
    var params by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var version by remember { mutableStateOf(0) }
    var importFailed by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var choosingPage by remember { mutableStateOf<TemplateLibrary.Imported?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val imported = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.studynotes.app.pdf.template.TemplateLibrary.import(context, uri, null)
            }
            importFailed = imported == null
            if (imported != null) {
                // A PDF of several pages asks which page becomes the template; one page goes straight in.
                if (imported.pages.size > 1) {
                    choosingPage = imported
                } else {
                    version++
                    imported.entry?.let {
                        selected = it.key
                        params = emptyMap()
                    }
                }
            }
        }
    }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column {
                TemplatePickerContent(
                    landscape = landscape,
                    onLandscapeChange = { landscape = it },
                    paper = paper,
                    onPaperChange = { paper = it },
                    selected = selected,
                    onSelect = { key ->
                        selected = key
                        params = emptyMap()
                    },
                    params = params,
                    onParamsChange = { params = it },
                    entriesVersion = version,
                    onImport = { picker.launch(TEMPLATE_IMPORT_TYPES) },
                    importFailed = importFailed,
                    onLongPress = { key ->
                        // Only what he added himself can be renamed or deleted.
                        if (TemplateLibrary.entry(key)?.imported == true) actionsFor = key
                    }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selected?.let { onPick(it, landscape, paper, params) } },
                enabled = selected != null
            ) { Text(stringResource(R.string.study_page_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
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
            onRename = { name ->
                TemplateLibrary.rename(renameKey, name)
                renaming = null
                version++
            },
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
                if (selected == deleteKey) selected = null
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
            onPick = { page ->
                choosingPage = null
                val chosen = TemplateLibrary.choosePage(chooser.file, page)
                if (chosen == null) {
                    importFailed = true
                } else {
                    version++
                    selected = chosen.key
                    params = emptyMap()
                }
            },
            onDismiss = { choosingPage = null }
        )
    }
}
