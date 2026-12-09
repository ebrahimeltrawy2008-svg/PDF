package com.studynotes.app.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studynotes.app.R
import com.studynotes.app.ui.components.FrostedPanel

/**
 * Everything a text box can be styled with. The bar edits the box on the page and the same values
 * are what the next new box starts with.
 */
data class TextBoxStyle(
    val font: Int = 0,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val align: Int = 0,
    val backgroundArgb: Int = 0,
    val borderArgb: Int = 0,
    val cornerRadius: Float = 0f
)

/** Which extra row is open under the bar. Only one at a time, so the bar never grows out of hand. */
private enum class BarRow { NONE, ARRANGE, MORE, FORMAT }

/** Colours offered for a text box's fill and frame, plus "none" as the first swatch. */
private val boxColors = listOf(
    0xFFFFFFFF.toInt(),
    0xFFFFF3B0.toInt(),
    0xFFD7F0D0.toInt(),
    0xFFD6E7FB.toInt(),
    0xFFFBD6E4.toInt(),
    0xFF1A1A1A.toInt()
)

/**
 * The bar that floats over the selected picture or text box. It is a frosted panel with a tail
 * pointing down at the selection, and it stays open while the page is touched.
 */
@Composable
fun SelectionBar(
    kind: Int,
    cropping: Boolean,
    cropped: Boolean,
    aboveInk: Boolean,
    canPaste: Boolean,
    style: TextBoxStyle,
    onCrop: () -> Unit,
    onCropDone: () -> Unit,
    onCropReset: () -> Unit,
    onCropCancel: () -> Unit,
    onDelete: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onDuplicate: () -> Unit,
    onPaste: () -> Unit,
    onArrange: (Int) -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onTurn90: () -> Unit,
    onLayer: (Boolean) -> Unit,
    onFullImage: () -> Unit,
    onStyle: (TextBoxStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    var row by remember { mutableStateOf(BarRow.NONE) }
    val image = kind == SelectionKind.IMAGE
    FrostedPanel(
        modifier = modifier,
        contentPadding = 8.dp,
        shadowElevation = 16.dp,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (cropping) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.crop_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                BarButton(Icons.Rounded.Restore, stringResource(R.string.crop_reset), onClick = onCropReset)
                BarButton(Icons.Rounded.Close, stringResource(R.string.crop_cancel), onClick = onCropCancel)
                BarButton(
                    Icons.Rounded.Check,
                    stringResource(R.string.crop_done),
                    tint = MaterialTheme.colorScheme.primary,
                    filled = true,
                    onClick = onCropDone
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
            if (image) {
                BarButton(Icons.Rounded.Crop, stringResource(R.string.sel_crop), onClick = onCrop)
            } else {
                BarButton(
                    Icons.Rounded.TextFields,
                    stringResource(R.string.sel_format),
                    active = row == BarRow.FORMAT,
                    onClick = { row = if (row == BarRow.FORMAT) BarRow.NONE else BarRow.FORMAT }
                )
            }
            BarButton(Icons.Rounded.Delete, stringResource(R.string.sel_delete), onClick = onDelete)
            BarButton(Icons.Rounded.ContentCut, stringResource(R.string.sel_cut), onClick = onCut)
            BarButton(Icons.Rounded.ContentCopy, stringResource(R.string.sel_copy), onClick = onCopy)
            BarButton(Icons.Rounded.FileCopy, stringResource(R.string.sel_duplicate), onClick = onDuplicate)
            BarButton(
                Icons.Rounded.Layers,
                stringResource(R.string.sel_arrange),
                active = row == BarRow.ARRANGE,
                onClick = { row = if (row == BarRow.ARRANGE) BarRow.NONE else BarRow.ARRANGE }
            )
            BarButton(
                Icons.Rounded.MoreHoriz,
                stringResource(R.string.sel_more),
                active = row == BarRow.MORE,
                onClick = { row = if (row == BarRow.MORE) BarRow.NONE else BarRow.MORE }
            )
            if (canPaste) {
                BarButton(Icons.Rounded.ContentPaste, stringResource(R.string.sel_paste), onClick = onPaste)
            }
        }
        when (row) {
            BarRow.ARRANGE -> {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(stringResource(R.string.sel_front)) { onArrange(0) }
                    Chip(stringResource(R.string.sel_forward)) { onArrange(1) }
                    Chip(stringResource(R.string.sel_backward)) { onArrange(2) }
                    Chip(stringResource(R.string.sel_send_back)) { onArrange(3) }
                }
            }
            BarRow.MORE -> {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (image) {
                        Chip(stringResource(R.string.sel_flip_h), onClick = onFlipH)
                        Chip(stringResource(R.string.sel_flip_v), onClick = onFlipV)
                        Chip(stringResource(R.string.sel_turn_90), onClick = onTurn90)
                        Chip(
                            stringResource(if (aboveInk) R.string.sel_below_ink else R.string.sel_above_ink),
                            active = aboveInk
                        ) { onLayer(!aboveInk) }
                        if (cropped) Chip(stringResource(R.string.sel_full_image), onClick = onFullImage)
                    } else {
                        Chip(stringResource(R.string.sel_cut), onClick = onCut)
                        Chip(stringResource(R.string.sel_copy), onClick = onCopy)
                        Chip(stringResource(R.string.sel_duplicate), onClick = onDuplicate)
                    }
                }
            }
            BarRow.FORMAT -> FormatRows(style, onStyle)
            BarRow.NONE -> Unit
        }
        }
    }
}

/** Font, weight, alignment, fill, frame and corners of a text box. */
@Composable
private fun FormatRows(style: TextBoxStyle, onStyle: (TextBoxStyle) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val families = listOf(
                R.string.text_font_sans to FontFamily.SansSerif,
                R.string.text_font_serif to FontFamily.Serif,
                R.string.text_font_mono to FontFamily.Monospace,
                R.string.text_font_hand to FontFamily.Cursive
            )
            families.forEachIndexed { index, (label, family) ->
                Chip(
                    text = stringResource(label),
                    active = style.font == index,
                    family = family
                ) { onStyle(style.copy(font = index)) }
            }
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BarButton(
                Icons.Rounded.FormatBold,
                stringResource(R.string.text_format_bold),
                active = style.bold,
                onClick = { onStyle(style.copy(bold = !style.bold)) }
            )
            BarButton(
                Icons.Rounded.FormatItalic,
                stringResource(R.string.text_format_italic),
                active = style.italic,
                onClick = { onStyle(style.copy(italic = !style.italic)) }
            )
            Spacer(Modifier.width(6.dp))
            BarButton(
                Icons.Rounded.FormatAlignLeft,
                stringResource(R.string.text_align_left),
                active = style.align == 0,
                onClick = { onStyle(style.copy(align = 0)) }
            )
            BarButton(
                Icons.Rounded.FormatAlignCenter,
                stringResource(R.string.text_align_center),
                active = style.align == 1,
                onClick = { onStyle(style.copy(align = 1)) }
            )
            BarButton(
                Icons.Rounded.FormatAlignRight,
                stringResource(R.string.text_align_right),
                active = style.align == 2,
                onClick = { onStyle(style.copy(align = 2)) }
            )
        }
        SwatchRow(stringResource(R.string.text_format_background), style.backgroundArgb) { picked ->
            onStyle(style.copy(backgroundArgb = picked))
        }
        SwatchRow(stringResource(R.string.text_format_border), style.borderArgb) { picked ->
            onStyle(style.copy(borderArgb = picked))
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.text_format_corners),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 6.dp)
            )
            Chip(stringResource(R.string.text_corner_none), active = style.cornerRadius <= 0f) {
                onStyle(style.copy(cornerRadius = 0f))
            }
            Spacer(Modifier.width(6.dp))
            Chip(stringResource(R.string.text_corner_soft), active = style.cornerRadius > 0f && style.cornerRadius < 20f) {
                onStyle(style.copy(cornerRadius = 14f))
            }
            Spacer(Modifier.width(6.dp))
            Chip(stringResource(R.string.text_corner_round), active = style.cornerRadius >= 20f) {
                onStyle(style.copy(cornerRadius = 28f))
            }
        }
    }
}

/** A row of colours for the fill or the frame, with "none" first. */
@Composable
private fun SwatchRow(label: String, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 6.dp)
        )
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = if (selected == 0) 2.5.dp else 1.dp,
                    color = if (selected == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
                .clickable { onPick(0) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.color_none),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
        }
        boxColors.forEach { argb ->
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (selected == argb) 2.5.dp else 1.dp,
                        color = if (selected == argb) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                    .clickable { onPick(argb) }
            )
        }
    }
}

/** One square icon button of the bar. [active] keeps its row's button lit while that row is open. */
@Composable
private fun BarButton(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    active: Boolean = false,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(
                when {
                    filled -> MaterialTheme.colorScheme.primaryContainer
                    active -> MaterialTheme.colorScheme.primaryContainer
                    else -> Color.Transparent
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active || filled) MaterialTheme.colorScheme.onPrimaryContainer else tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

/** A small text button used for the arrange, more and font rows. */
@Composable
private fun Chip(
    text: String,
    active: Boolean = false,
    family: FontFamily = FontFamily.Default,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
            )
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = family),
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            fontStyle = FontStyle.Normal,
            fontSize = 12.sp,
            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/** The little bar that keeps a cut or copied element within reach until it is pasted or cleared. */
@Composable
fun PasteChip(onPaste: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    FrostedPanel(
        modifier = modifier,
        contentPadding = 6.dp,
        shadowElevation = 12.dp,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BarButton(Icons.Rounded.ContentPaste, stringResource(R.string.sel_paste), onClick = onPaste)
            Text(
                text = stringResource(R.string.sel_paste),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.width(4.dp))
            BarButton(Icons.Rounded.Close, stringResource(R.string.sel_clear_clipboard), onClick = onClear)
        }
    }
}
