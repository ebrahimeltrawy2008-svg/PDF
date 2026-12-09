package com.studynotes.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.studynotes.app.ui.components.GlassAlertDialog
import com.studynotes.app.R
import com.studynotes.app.pdf.StudyPageTemplates

/**
 * The page shapes and covers, drawn by the same code that draws the real page, so what is picked here
 * is exactly what the page turns out to be. Used both for adding a page to a document and for the
 * first page of a new note.
 */
@Composable
fun TemplatePickerContent(
    landscape: Boolean,
    onLandscapeChange: (Boolean) -> Unit,
    selected: String?,
    onSelect: (String) -> Unit
) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrientationChip(R.string.page_portrait, !landscape) { onLandscapeChange(false) }
            OrientationChip(R.string.page_landscape, landscape) { onLandscapeChange(true) }
        }
        Spacer(Modifier.height(12.dp))
        SectionLabel(R.string.study_pages_section)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StudyPageTemplates.PAGES.forEach { style ->
                TemplateCard(style, landscape, selected == style, onSelect)
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionLabel(R.string.study_covers_section)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StudyPageTemplates.COVERS.forEach { style ->
                TemplateCard(style, landscape, selected == style, onSelect)
            }
        }
    }
}

/** Asks which page to add: one of the shapes, or a cover, and which way round it goes. */
@Composable
fun StudyPageDialog(
    onDismiss: () -> Unit,
    onPick: (String, Boolean) -> Unit,
    title: Int = R.string.study_page_title
) {
    var landscape by remember { mutableStateOf(false) }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TemplatePickerContent(
                    landscape = landscape,
                    onLandscapeChange = { landscape = it },
                    selected = null,
                    onSelect = { style -> onPick(style, landscape) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Asks for a name and a first page, then makes a note that has no PDF behind it. */
@Composable
fun NewNoteDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onCreate: (String, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(defaultName) }
    var landscape by remember { mutableStateOf(false) }
    var style by remember { mutableStateOf(StudyPageTemplates.RULED) }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_note_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.new_note_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                TemplatePickerContent(
                    landscape = landscape,
                    onLandscapeChange = { landscape = it },
                    selected = style,
                    onSelect = { style = it }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name.trim(), style, landscape) },
                enabled = name.isNotBlank()
            ) { Text(stringResource(R.string.new_note_create)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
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
private fun SectionLabel(label: Int) {
    Text(
        text = stringResource(label),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun TemplateCard(style: String, landscape: Boolean, selected: Boolean, onSelect: (String) -> Unit) {
    val preview = remember(style, landscape) { templatePreview(style, landscape) }
    Column(
        modifier = Modifier
            .width(78.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onSelect(style) }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            bitmap = preview.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .width(if (landscape) 74.dp else 52.dp)
                .height(if (landscape) 52.dp else 74.dp)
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
            text = stringResource(styleLabel(style)),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            textAlign = TextAlign.Center
        )
    }
}

/** The label the picker and the page menus show for a page style. */
fun styleLabel(style: String): Int = when (style) {
    StudyPageTemplates.RULED -> R.string.study_page_ruled
    StudyPageTemplates.WIDE -> R.string.study_page_wide
    StudyPageTemplates.GRID -> R.string.study_page_grid
    StudyPageTemplates.DOT -> R.string.study_page_dot
    StudyPageTemplates.CORNELL -> R.string.study_page_cornell
    StudyPageTemplates.TWO_COL -> R.string.study_page_twocol
    StudyPageTemplates.CHECKLIST -> R.string.study_page_checklist
    StudyPageTemplates.COVER_BAND -> R.string.study_cover_band
    StudyPageTemplates.COVER_FRAME -> R.string.study_cover_frame
    StudyPageTemplates.COVER_ARC -> R.string.study_cover_arc
    StudyPageTemplates.COVER_STRIPES -> R.string.study_cover_stripes
    StudyPageTemplates.COVER_DOTS -> R.string.study_cover_dots
    else -> R.string.study_page_blank
}

/** Draws one option with the real page drawing code, so the preview cannot drift from the page. */
private fun templatePreview(style: String, landscape: Boolean): Bitmap {
    val short = 150
    val long = 212
    val width = if (landscape) long else short
    val height = if (landscape) short else long
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(android.graphics.Color.WHITE)
    StudyPageTemplates.draw(android.graphics.Canvas(bitmap), width.toFloat(), height.toFloat(), style)
    return bitmap
}
