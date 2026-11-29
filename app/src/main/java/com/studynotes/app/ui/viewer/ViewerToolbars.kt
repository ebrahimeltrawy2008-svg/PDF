package com.studynotes.app.ui.viewer

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixNormal
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import kotlin.math.roundToInt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.studynotes.app.R
import com.studynotes.app.data.model.EraserMode
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.ui.components.GlassSurface
import com.studynotes.app.ui.theme.HighlightPalette
import com.studynotes.app.ui.theme.InkPalette
import com.studynotes.app.ui.theme.LaserCyan
import com.studynotes.app.ui.theme.LaserRed
import com.studynotes.app.ui.theme.TapePalette

@Composable
fun ViewerTopBar(
    title: String,
    pageLabel: String,
    onPageClick: () -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    studyMode: Boolean,
    palmRejection: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleStudy: () -> Unit,
    onExport: () -> Unit,
    onClearPage: () -> Unit,
    onTogglePalm: () -> Unit,
    onHideToolbars: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onPageClick)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = pageLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(Icons.Rounded.Undo, contentDescription = stringResource(R.string.undo))
            }
            IconButton(onClick = onRedo, enabled = canRedo) {
                Icon(Icons.Rounded.Redo, contentDescription = stringResource(R.string.redo))
            }
            FilledTonalIconToggleButton(checked = studyMode, onCheckedChange = { onToggleStudy() }) {
                Icon(Icons.Rounded.School, contentDescription = stringResource(R.string.study_mode))
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.more_options))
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
                            if (palmRejection) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        onClick = {
                            menuOpen = false
                            onTogglePalm()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.hide_toolbars)) },
                        onClick = {
                            menuOpen = false
                            onHideToolbars()
                        }
                    )
                }
            }
        }
    }
}

private enum class DockMode { STUDY, FULL, COMPACT }

@Composable
fun ToolDock(
    toolState: ToolState,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onToolSelected: (ToolMode) -> Unit,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    onHideAllTapes: () -> Unit,
    onExitStudy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockMode = when {
        toolState.studyMode -> DockMode.STUDY
        expanded -> DockMode.FULL
        else -> DockMode.COMPACT
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedContent(targetState = dockMode, label = "dock") { current ->
            when (current) {
                DockMode.STUDY -> StudyPanel(onHideAllTapes = onHideAllTapes, onExit = onExitStudy)
                DockMode.COMPACT -> GlassSurface(shape = CircleShape) {
                    IconButton(
                        onClick = { onExpandedChange(true) },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = toolIcon(toolState.mode),
                            contentDescription = stringResource(R.string.expand_tools),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                DockMode.FULL -> FullDock(
                    toolState = toolState,
                    onCollapse = { onExpandedChange(false) },
                    onToolSelected = onToolSelected,
                    onToolUpdate = onToolUpdate
                )
            }
        }
    }
}

@Composable
private fun StudyPanel(onHideAllTapes: () -> Unit, onExit: () -> Unit) {
    GlassSurface {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    text = stringResource(R.string.study_mode),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.study_mode_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onHideAllTapes) { Text(stringResource(R.string.hide_all_tapes)) }
            FilledTonalButton(onClick = onExit) { Text(stringResource(R.string.exit_study)) }
        }
    }
}

@Composable
private fun FullDock(
    toolState: ToolState,
    onCollapse: () -> Unit,
    onToolSelected: (ToolMode) -> Unit,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit
) {
    GlassSurface {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ToolMode.entries.forEach { mode ->
                        ToolButton(mode = mode, selected = mode == toolState.mode) { onToolSelected(mode) }
                    }
                }
                IconButton(onClick = onCollapse) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.collapse_tools))
                }
            }
            Spacer(Modifier.height(6.dp))
            ToolOptions(toolState = toolState, onToolUpdate = onToolUpdate)
        }
    }
}

@Composable
private fun ToolButton(mode: ToolMode, selected: Boolean, onClick: () -> Unit) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(imageVector = toolIcon(mode), contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
        Text(
            text = stringResource(toolLabel(mode)),
            style = MaterialTheme.typography.labelSmall,
            color = content,
            maxLines = 1
        )
    }
}

private fun toolIcon(mode: ToolMode): ImageVector = when (mode) {
    ToolMode.BALLPOINT -> Icons.Rounded.Edit
    ToolMode.FOUNTAIN -> Icons.Rounded.Brush
    ToolMode.HIGHLIGHTER -> Icons.Rounded.Highlight
    ToolMode.ERASER -> Icons.Rounded.AutoFixNormal
    ToolMode.LASER -> Icons.Rounded.RadioButtonChecked
    ToolMode.TAPE -> Icons.Rounded.CropSquare
}

private fun toolLabel(mode: ToolMode): Int = when (mode) {
    ToolMode.BALLPOINT -> R.string.tool_ballpoint
    ToolMode.FOUNTAIN -> R.string.tool_fountain
    ToolMode.HIGHLIGHTER -> R.string.tool_highlighter
    ToolMode.ERASER -> R.string.tool_eraser
    ToolMode.LASER -> R.string.tool_laser
    ToolMode.TAPE -> R.string.tool_tape
}

@Composable
private fun ToolOptions(toolState: ToolState, onToolUpdate: ((ToolState) -> ToolState) -> Unit) {
    when (toolState.mode) {
        ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> {
            SwatchRow(
                colors = InkPalette,
                selectedArgb = toolState.penColorArgb,
                onSelect = { argb -> onToolUpdate { it.copy(penColorArgb = argb) } }
            )
            SizeSlider(
                value = toolState.penWidth,
                range = 1f..14f,
                onChange = { v -> onToolUpdate { it.copy(penWidth = v) } }
            )
        }
        ToolMode.HIGHLIGHTER -> {
            SwatchRow(
                colors = HighlightPalette,
                selectedArgb = toolState.highlighterColorArgb,
                onSelect = { argb -> onToolUpdate { it.copy(highlighterColorArgb = argb) } }
            )
            SizeSlider(
                value = toolState.highlighterWidth,
                range = 6f..40f,
                onChange = { v -> onToolUpdate { it.copy(highlighterWidth = v) } }
            )
        }
        ToolMode.ERASER -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = toolState.eraserMode == EraserMode.STROKE,
                    onClick = { onToolUpdate { it.copy(eraserMode = EraserMode.STROKE) } },
                    label = { Text(stringResource(R.string.eraser_stroke)) }
                )
                FilterChip(
                    selected = toolState.eraserMode == EraserMode.AREA,
                    onClick = { onToolUpdate { it.copy(eraserMode = EraserMode.AREA) } },
                    label = { Text(stringResource(R.string.eraser_area)) }
                )
            }
            SizeSlider(
                value = toolState.eraserWidth,
                range = 10f..120f,
                onChange = { v -> onToolUpdate { it.copy(eraserWidth = v) } }
            )
        }
        ToolMode.LASER -> SwatchRow(
            colors = listOf(LaserRed, LaserCyan),
            selectedArgb = toolState.laserColorArgb,
            onSelect = { argb -> onToolUpdate { it.copy(laserColorArgb = argb) } }
        )
        ToolMode.TAPE -> {
            SwatchRow(
                colors = TapePalette,
                selectedArgb = toolState.tapeColorArgb,
                onSelect = { argb -> onToolUpdate { it.copy(tapeColorArgb = argb) } }
            )
            FilterChip(
                selected = toolState.tapeStriped,
                onClick = { onToolUpdate { it.copy(tapeStriped = !it.tapeStriped) } },
                label = { Text(stringResource(R.string.tape_striped)) },
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun SwatchRow(colors: List<Color>, selectedArgb: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        colors.forEach { color ->
            val argb = color.toArgb()
            val selected = argb == selectedArgb
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                    .clickable { onSelect(argb) }
            )
        }
    }
}

@Composable
private fun SizeSlider(value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Rounded.BorderColor,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(18.dp)
                .alpha(0.8f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.width_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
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
    var sliderValue by remember { mutableStateOf((currentPage + 1).toFloat()) }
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
