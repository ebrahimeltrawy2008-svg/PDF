package com.studynotes.app.ui.viewer

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.studynotes.app.R
import com.studynotes.app.pdf.PdfPageSource
import com.studynotes.app.pdf.StudyPageTemplates
import com.studynotes.app.ui.components.GlassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val THUMB_WIDTH_PX = 260

/** Small page images for the panel, kept apart from the page cache so browsing thumbnails never
 *  pushes the pages being read out of memory. */
private object PageThumbs {
    private val cache = object : LruCache<String, Bitmap>(14 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun key(cacheKey: String, index: Int, widthPx: Int) = "$cacheKey#$index@$widthPx"

    fun peek(cacheKey: String, index: Int, widthPx: Int): Bitmap? = cache.get(key(cacheKey, index, widthPx))

    suspend fun load(source: PdfPageSource, cacheKey: String, index: Int, widthPx: Int): Bitmap? {
        val k = key(cacheKey, index, widthPx)
        cache.get(k)?.let { return it }
        return withContext(Dispatchers.IO) {
            cache.get(k) ?: source.renderThumb(index, widthPx)?.also { cache.put(k, it) }
        }
    }
}

/**
 * The page panel: every page of the document as a numbered thumbnail, with the page actions at the
 * bottom. Tapping a page goes to it, long-pressing starts selecting, and a second tap adds or removes
 * a page from the selection. [expanded] makes the panel fill the screen.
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
    onExpandedChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onJump: (Int) -> Unit,
    onSelectionChange: (Set<Int>) -> Unit,
    onDelete: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onInsertPdf: () -> Unit,
    onInsertStudyPage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selecting = selected.isNotEmpty()
    val widthFraction by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.46f,
        label = "pagePanelWidth"
    )
    val gridState = rememberLazyGridState()
    LaunchedEffect(Unit) {
        if (currentPage in 0 until pageCount) gridState.scrollToItem(currentPage)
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
                    .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.pages_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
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
                if (selecting) {
                    IconButton(onClick = { onSelectionChange(emptySet()) }) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = stringResource(R.string.pages_clear_selection),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(count = pageCount, key = { it }) { index ->
                    PageCell(
                        source = source,
                        index = index,
                        cacheKey = cacheKey,
                        isCurrent = index == currentPage,
                        isSelected = index in selected,
                        selecting = selecting,
                        onClick = {
                            if (selecting) {
                                onSelectionChange(
                                    if (index in selected) selected - index else selected + index
                                )
                            } else {
                                onJump(index)
                            }
                        },
                        onLongClick = {
                            onSelectionChange(if (index in selected) selected - index else selected + index)
                        }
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
                    enabled = selecting,
                    destructive = true,
                    onClick = onDelete
                )
                PanelAction(
                    label = stringResource(R.string.page_cut),
                    enabled = selecting,
                    onClick = onCut
                )
                PanelAction(
                    label = stringResource(R.string.page_copy),
                    enabled = selecting,
                    onClick = onCopy
                )
                PanelAction(
                    label = stringResource(R.string.page_paste),
                    enabled = clipboardCount > 0,
                    onClick = onPaste
                )
                PanelAction(
                    label = stringResource(R.string.page_insert_pdf),
                    enabled = pageCount > 0,
                    onClick = onInsertPdf
                )
                PanelAction(
                    label = stringResource(R.string.page_add_study),
                    enabled = pageCount > 0,
                    onClick = onInsertStudyPage
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageCell(
    source: PdfPageSource?,
    index: Int,
    cacheKey: String,
    isCurrent: Boolean,
    isSelected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val size = source?.pageSize(index)
    val ratio = if (size != null && size.width > 1f && size.height > 1f) size.width / size.height else 0.707f
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    }
    var bitmap by remember(cacheKey, index) {
        mutableStateOf(PageThumbs.peek(cacheKey, index, THUMB_WIDTH_PX))
    }
    LaunchedEffect(cacheKey, index) {
        if (bitmap == null && source != null) bitmap = PageThumbs.load(source, cacheKey, index, THUMB_WIDTH_PX)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .border(
                    width = if (isSelected || isCurrent) 2.dp else 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(10.dp)
                )
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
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
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${index + 1}",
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

/** Asks which kind of study page to add after the chosen page. */
@Composable
fun StudyPageDialog(
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.study_page_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudyPageOption(StudyPageTemplates.RULED, R.string.study_page_ruled, onPick)
                StudyPageOption(StudyPageTemplates.GRID, R.string.study_page_grid, onPick)
                StudyPageOption(StudyPageTemplates.BLANK, R.string.study_page_blank, onPick)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun StudyPageOption(style: String, label: Int, onPick: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onPick(style) }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TemplatePreview(
            style = style,
            modifier = Modifier
                .width(44.dp)
                .height(62.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
        )
        Text(text = stringResource(label), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun TemplatePreview(style: String, modifier: Modifier) {
    val lineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    Canvas(modifier) {
        drawRect(Color.White)
        val step = size.height / 8f
        when (style) {
            StudyPageTemplates.RULED -> {
                var y = step
                while (y < size.height - 1f) {
                    drawLine(lineColor, Offset(size.width * 0.14f, y), Offset(size.width * 0.9f, y), strokeWidth = 1f)
                    y += step
                }
            }
            StudyPageTemplates.GRID -> {
                var y = step
                while (y < size.height - 1f) {
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
                var x = step
                while (x < size.width - 1f) {
                    drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
            }
            else -> Unit
        }
    }
}
