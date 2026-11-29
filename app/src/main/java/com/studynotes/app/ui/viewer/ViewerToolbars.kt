package com.studynotes.app.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixNormal
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lens
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Texture
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.studynotes.app.R
import com.studynotes.app.data.model.EraserMode
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.data.model.ToolbarEdge
import com.studynotes.app.ui.components.GlassSurface
import com.studynotes.app.ui.theme.HighlightPalette
import com.studynotes.app.ui.theme.InkPalette
import com.studynotes.app.ui.theme.LaserCyan
import com.studynotes.app.ui.theme.LaserRed
import com.studynotes.app.ui.theme.TapePalette
import kotlin.math.abs
import kotlin.math.roundToInt

private val PEN_SIZES = listOf(2f, 4.5f, 9f)
private val HIGHLIGHT_SIZES = listOf(10f, 18f, 30f)
private val ERASER_SIZES = listOf(20f, 40f, 80f)
val TEXT_SIZES = listOf(16f, 24f, 36f)

/**
 * Full-width (or full-height) glass toolbar that can be docked to any screen border.
 * On the top/bottom edge it has two rows; on the left/right edge the same content is laid out as two columns.
 * Drag the grip handle to move it; the caller snaps it to the nearest border.
 */
@Composable
fun CompactToolbar(
    edge: ToolbarEdge,
    pageLabel: String,
    onPageClick: () -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    toolState: ToolState,
    highlightedTool: ToolMode,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToolSelected: (ToolMode) -> Unit,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    onToggleStudy: () -> Unit,
    onHideAllTapes: () -> Unit,
    onExport: () -> Unit,
    onClearPage: () -> Unit,
    onTogglePalm: () -> Unit,
    onHideToolbars: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (delta: Offset, rootPosition: Offset) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val vertical = edge == ToolbarEdge.LEFT || edge == ToolbarEdge.RIGHT
    GlassSurface(
        modifier = modifier,
        shape = RectangleShape,
        shadowElevation = 6.dp
    ) {
        if (vertical) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 2.dp, vertical = 4.dp)
            ) {
                Column(
                    modifier = Modifier
                        .width(44.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    DragHandle(onDragStart, onDrag, onDragEnd)
                    MiniIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), modifier = Modifier.size(20.dp))
                    }
                    PageChip(text = pageLabel.substringBefore(' '), onClick = onPageClick)
                    if (!toolState.studyMode) {
                        ToolButtons(toolState, highlightedTool, onToolSelected)
                    }
                    ActionButtons(toolState, onToolUpdate, onToggleStudy, onExport, onClearPage, onTogglePalm)
                }
                Box(
                    Modifier
                        .padding(horizontal = 2.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Column(
                    modifier = Modifier
                        .width(44.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HideButton(edge, onHideToolbars)
                    if (toolState.studyMode) {
                        MiniIconButton(onClick = onHideAllTapes) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = stringResource(R.string.hide_all_tapes), modifier = Modifier.size(20.dp))
                        }
                    } else {
                        MiniIconButton(onClick = onUndo, enabled = canUndo) {
                            Icon(Icons.Rounded.Undo, contentDescription = stringResource(R.string.undo), modifier = Modifier.size(20.dp))
                        }
                        MiniIconButton(onClick = onRedo, enabled = canRedo) {
                            Icon(Icons.Rounded.Redo, contentDescription = stringResource(R.string.redo), modifier = Modifier.size(20.dp))
                        }
                        Box(
                            Modifier
                                .width(20.dp)
                                .height(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                        ToolOptions(toolState, onToolUpdate, vertical = true)
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .then(if (edge == ToolbarEdge.TOP) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DragHandle(onDragStart, onDrag, onDragEnd)
                    MiniIconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), modifier = Modifier.size(20.dp))
                    }
                    PageChip(text = pageLabel, onClick = onPageClick)
                    if (toolState.studyMode) {
                        Text(
                            text = stringResource(R.string.study_mode),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ToolButtons(toolState, highlightedTool, onToolSelected)
                        }
                    }
                    ActionButtons(toolState, onToolUpdate, onToggleStudy, onExport, onClearPage, onTogglePalm)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (toolState.studyMode) {
                        Text(
                            text = stringResource(R.string.study_mode_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 10.dp)
                        )
                        FilledTonalButton(onClick = onHideAllTapes, modifier = Modifier.height(32.dp)) {
                            Text(stringResource(R.string.hide_all_tapes), style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.width(6.dp))
                    } else {
                        MiniIconButton(onClick = onUndo, enabled = canUndo) {
                            Icon(Icons.Rounded.Undo, contentDescription = stringResource(R.string.undo), modifier = Modifier.size(20.dp))
                        }
                        MiniIconButton(onClick = onRedo, enabled = canRedo) {
                            Icon(Icons.Rounded.Redo, contentDescription = stringResource(R.string.redo), modifier = Modifier.size(20.dp))
                        }
                        Box(
                            Modifier
                                .padding(horizontal = 6.dp)
                                .width(1.dp)
                                .height(20.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ToolOptions(toolState, onToolUpdate, vertical = false)
                        }
                    }
                    HideButton(edge, onHideToolbars)
                }
            }
        }
    }
}

@Composable
private fun DragHandle(
    onDragStart: () -> Unit,
    onDrag: (Offset, Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    val startState by rememberUpdatedState(onDragStart)
    val dragState by rememberUpdatedState(onDrag)
    val endState by rememberUpdatedState(onDragEnd)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier = Modifier
            .size(width = 32.dp, height = 36.dp)
            .onGloballyPositioned { coords = it }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { startState() },
                    onDragEnd = { endState() },
                    onDragCancel = { endState() },
                    onDrag = { change, amount ->
                        change.consume()
                        val root = coords?.localToRoot(change.position) ?: change.position
                        dragState(amount, root)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.DragHandle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun PageChip(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun ToolButtons(toolState: ToolState, highlightedTool: ToolMode, onToolSelected: (ToolMode) -> Unit) {
    ToolMode.entries.forEach { mode ->
        ToolIconButton(
            icon = toolIcon(mode),
            description = stringResource(toolLabel(mode)),
            selected = mode == highlightedTool,
            onClick = { onToolSelected(mode) }
        )
    }
}

@Composable
private fun ActionButtons(
    toolState: ToolState,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    onToggleStudy: () -> Unit,
    onExport: () -> Unit,
    onClearPage: () -> Unit,
    onTogglePalm: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    ToolIconButton(
        icon = if (toolState.zoomLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
        description = stringResource(R.string.zoom_lock),
        selected = toolState.zoomLocked,
        onClick = { onToolUpdate { it.copy(zoomLocked = !it.zoomLocked) } }
    )
    ToolIconButton(
        icon = Icons.Rounded.School,
        description = stringResource(R.string.study_mode),
        selected = toolState.studyMode,
        onClick = onToggleStudy
    )
    Box {
        MiniIconButton(onClick = { menuOpen = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options), modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.export_pdf)) },
                onClick = {
                    menuOpen = false
                    onExport()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.clear_page)) },
                onClick = {
                    menuOpen = false
                    onClearPage()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.palm_rejection)) },
                trailingIcon = {
                    if (toolState.palmRejection) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
                onClick = {
                    menuOpen = false
                    onTogglePalm()
                }
            )
        }
    }
}

@Composable
private fun HideButton(edge: ToolbarEdge, onClick: () -> Unit) {
    val icon = when (edge) {
        ToolbarEdge.TOP -> Icons.Rounded.KeyboardArrowUp
        ToolbarEdge.BOTTOM -> Icons.Rounded.KeyboardArrowDown
        ToolbarEdge.LEFT -> Icons.Rounded.ChevronLeft
        ToolbarEdge.RIGHT -> Icons.Rounded.ChevronRight
    }
    MiniIconButton(onClick = onClick) {
        Icon(icon, contentDescription = stringResource(R.string.hide_toolbars), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun MiniIconButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(36.dp)) { content() }
}

@Composable
private fun ToolIconButton(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = description, tint = tint, modifier = Modifier.size(20.dp))
    }
}

private fun toolIcon(mode: ToolMode): ImageVector = when (mode) {
    ToolMode.BALLPOINT -> Icons.Rounded.Edit
    ToolMode.FOUNTAIN -> Icons.Rounded.Brush
    ToolMode.HIGHLIGHTER -> Icons.Rounded.Highlight
    ToolMode.ERASER -> Icons.Rounded.AutoFixNormal
    ToolMode.LASER -> Icons.Rounded.RadioButtonChecked
    ToolMode.TAPE -> Icons.Rounded.CropSquare
    ToolMode.TEXT -> Icons.Rounded.TextFields
    ToolMode.HAND -> Icons.Rounded.PanTool
}

private fun toolLabel(mode: ToolMode): Int = when (mode) {
    ToolMode.BALLPOINT -> R.string.tool_ballpoint
    ToolMode.FOUNTAIN -> R.string.tool_fountain
    ToolMode.HIGHLIGHTER -> R.string.tool_highlighter
    ToolMode.ERASER -> R.string.tool_eraser
    ToolMode.LASER -> R.string.tool_laser
    ToolMode.TAPE -> R.string.tool_tape
    ToolMode.TEXT -> R.string.tool_text
    ToolMode.HAND -> R.string.tool_hand
}

@Composable
private fun ToolOptions(
    toolState: ToolState,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    vertical: Boolean
) {
    when (toolState.mode) {
        ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> {
            ColorDots(InkPalette, toolState.penColorArgb) { argb -> onToolUpdate { it.copy(penColorArgb = argb) } }
            SizeDots(PEN_SIZES, toolState.penWidth) { v -> onToolUpdate { it.copy(penWidth = v) } }
        }
        ToolMode.HIGHLIGHTER -> {
            ColorDots(HighlightPalette, toolState.highlighterColorArgb) { argb -> onToolUpdate { it.copy(highlighterColorArgb = argb) } }
            SizeDots(HIGHLIGHT_SIZES, toolState.highlighterWidth) { v -> onToolUpdate { it.copy(highlighterWidth = v) } }
        }
        ToolMode.ERASER -> {
            MiniToggle(
                icon = Icons.Rounded.Gesture,
                description = stringResource(R.string.eraser_stroke),
                selected = toolState.eraserMode == EraserMode.STROKE,
                onClick = { onToolUpdate { it.copy(eraserMode = EraserMode.STROKE) } }
            )
            MiniToggle(
                icon = Icons.Rounded.Lens,
                description = stringResource(R.string.eraser_area),
                selected = toolState.eraserMode == EraserMode.AREA,
                onClick = { onToolUpdate { it.copy(eraserMode = EraserMode.AREA) } }
            )
            SizeDots(ERASER_SIZES, toolState.eraserWidth) { v -> onToolUpdate { it.copy(eraserWidth = v) } }
        }
        ToolMode.LASER -> {
            ColorDots(listOf(LaserRed, LaserCyan), toolState.laserColorArgb) { argb -> onToolUpdate { it.copy(laserColorArgb = argb) } }
        }
        ToolMode.TAPE -> {
            ColorDots(TapePalette, toolState.tapeColorArgb) { argb -> onToolUpdate { it.copy(tapeColorArgb = argb) } }
            MiniToggle(
                icon = Icons.Rounded.Texture,
                description = stringResource(R.string.tape_striped),
                selected = toolState.tapeStriped,
                onClick = { onToolUpdate { it.copy(tapeStriped = !it.tapeStriped) } }
            )
        }
        ToolMode.TEXT -> {
            ColorDots(InkPalette, toolState.textColorArgb) { argb -> onToolUpdate { it.copy(textColorArgb = argb) } }
            SizeDots(TEXT_SIZES, toolState.textSize) { v -> onToolUpdate { it.copy(textSize = v) } }
        }
        ToolMode.HAND -> {
            if (!vertical) {
                Text(
                    text = stringResource(R.string.hand_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MiniToggle(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun ColorDots(colors: List<Color>, selectedArgb: Int, onSelect: (Int) -> Unit) {
    colors.forEach { color ->
        val argb = color.toArgb()
        val selected = argb == selectedArgb
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
                .clickable { onSelect(argb) }
        )
    }
}

@Composable
private fun SizeDots(presets: List<Float>, current: Float, onSelect: (Float) -> Unit) {
    val selectedIndex = presets.indices.minByOrNull { abs(presets[it] - current) } ?: 0
    val diameters = listOf(6.dp, 10.dp, 14.dp)
    presets.forEachIndexed { index, preset ->
        val selected = index == selectedIndex
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                .clickable { onSelect(preset) },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(diameters[index.coerceAtMost(diameters.lastIndex)])
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface)
            )
        }
    }
}

@Composable
fun GoToPageDialog(
    currentPage: Int,
    pageCount: Int,
    onDismiss: () -> Unit,
    onGo: (Int) -> Unit
) {
    var text by remember { mutableStateOf((currentPage + 1).toString()) }
    var sliderValue by remember { mutableFloatStateOf((currentPage + 1).toFloat()) }
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in 1..pageCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.go_to_page)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { input ->
                        val digits = input.filter { it.isDigit() }.take(5)
                        text = digits
                        digits.toIntOrNull()?.let { if (it in 1..pageCount) sliderValue = it.toFloat() }
                    },
                    label = { Text(stringResource(R.string.page_number)) },
                    suffix = { Text("/ $pageCount") },
                    singleLine = true,
                    isError = text.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (valid) onGo((parsed ?: 1) - 1) }),
                    modifier = Modifier.fillMaxWidth()
                )
                if (pageCount > 1) {
                    Slider(
                        value = sliderValue.coerceIn(1f, pageCount.toFloat()),
                        onValueChange = {
                            sliderValue = it
                            text = it.roundToInt().toString()
                        },
                        valueRange = 1f..pageCount.toFloat()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onGo((parsed ?: 1) - 1) }, enabled = valid) {
                Text(stringResource(R.string.go))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun TextEditDialog(
    initialText: String,
    initialColor: Int,
    initialSize: Float,
    isEditing: Boolean,
    onDismiss: () -> Unit,
    onSave: (text: String, colorArgb: Int, size: Float) -> Unit,
    onDelete: () -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    var color by remember { mutableIntStateOf(initialColor) }
    var size by remember { mutableFloatStateOf(initialSize) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.text_box_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.text_box_hint)) },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ColorDots(InkPalette, color) { color = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val labels = listOf(R.string.size_small, R.string.size_medium, R.string.size_large)
                    TEXT_SIZES.forEachIndexed { index, preset ->
                        FilterChip(
                            selected = abs(size - preset) < 0.5f,
                            onClick = { size = preset },
                            label = { Text(stringResource(labels[index])) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text.trim(), color, size) }, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            Row {
                if (isEditing) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
}
