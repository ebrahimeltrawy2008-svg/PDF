package com.studynotes.app.ui.viewer

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lens
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Texture
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.studynotes.app.R
import com.studynotes.app.data.model.EraserMode
import com.studynotes.app.data.model.defaultSizePresets
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.data.model.ToolbarEdge
import com.studynotes.app.ui.components.GlassSurface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val TRAY_SHAPE = RoundedCornerShape(18.dp)

/** True on tablets held sideways: smaller controls and a single-row toolbar to leave more room for the page. */
private val LocalDense = compositionLocalOf { false }

@Composable
private fun sz(normal: Int, dense: Int): Dp = if (LocalDense.current) dense.dp else normal.dp

@Composable
private fun trayColor(): Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.62f)

/** Hairline on the side of the bar that faces the page. */
private fun Modifier.edgeLine(edge: ToolbarEdge, color: Color): Modifier = drawBehind {
    val w = 1.dp.toPx()
    when (edge) {
        ToolbarEdge.TOP -> drawLine(color, Offset(0f, size.height - w / 2f), Offset(size.width, size.height - w / 2f), w)
        ToolbarEdge.BOTTOM -> drawLine(color, Offset(0f, w / 2f), Offset(size.width, w / 2f), w)
        ToolbarEdge.LEFT -> drawLine(color, Offset(size.width - w / 2f, 0f), Offset(size.width - w / 2f, size.height), w)
        ToolbarEdge.RIGHT -> drawLine(color, Offset(w / 2f, 0f), Offset(w / 2f, size.height), w)
    }
}

/**
 * Full-width (or full-height) glass toolbar that can be docked to any screen border.
 * Top/bottom: two rows. Left/right: the same content as two columns.
 * Drag the grip to move it; the caller snaps it to the nearest border.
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
    val configuration = LocalConfiguration.current
    val dense = configuration.smallestScreenWidthDp >= 600 &&
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val radius = if (dense) 22.dp else 26.dp
    val barShape = when (edge) {
        ToolbarEdge.TOP -> AbsoluteRoundedCornerShape(bottomLeft = radius, bottomRight = radius)
        ToolbarEdge.BOTTOM -> AbsoluteRoundedCornerShape(topLeft = radius, topRight = radius)
        ToolbarEdge.LEFT -> AbsoluteRoundedCornerShape(topRight = radius, bottomRight = radius)
        ToolbarEdge.RIGHT -> AbsoluteRoundedCornerShape(topLeft = radius, bottomLeft = radius)
    }
    val sheen = if (vertical) {
        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.Transparent))
    }
    CompositionLocalProvider(LocalDense provides dense) {
    GlassSurface(
        modifier = modifier,
        shape = barShape,
        shadowElevation = 8.dp
    ) {
        Box(
            modifier = (if (vertical) Modifier.fillMaxHeight() else Modifier.fillMaxWidth()).background(sheen)
        ) {
            if (vertical) {
                VerticalBar(
                    edge, pageLabel, onPageClick, canUndo, canRedo, toolState, highlightedTool,
                    onBack, onUndo, onRedo, onToolSelected, onToolUpdate, onToggleStudy, onHideAllTapes,
                    onExport, onClearPage, onTogglePalm, onHideToolbars, onDragStart, onDrag, onDragEnd
                )
            } else {
                HorizontalBar(
                    edge, pageLabel, onPageClick, canUndo, canRedo, toolState, highlightedTool,
                    onBack, onUndo, onRedo, onToolSelected, onToolUpdate, onToggleStudy, onHideAllTapes,
                    onExport, onClearPage, onTogglePalm, onHideToolbars, onDragStart, onDrag, onDragEnd
                )
            }
        }
    }
    }
}

@Composable
private fun HorizontalBar(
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
    onDrag: (Offset, Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    if (LocalDense.current) {
        SingleRowBar(
            edge, pageLabel, onPageClick, canUndo, canRedo, toolState, highlightedTool,
            onBack, onUndo, onRedo, onToolSelected, onToolUpdate, onToggleStudy, onHideAllTapes,
            onExport, onClearPage, onTogglePalm, onHideToolbars, onDragStart, onDrag, onDragEnd
        )
        return
    }
    Column(
        modifier = Modifier
            .then(if (edge == ToolbarEdge.TOP) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DragHandle(onDragStart, onDrag, onDragEnd)
            MiniIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), modifier = Modifier.size(20.dp))
            }
            PageChip(text = pageLabel, onClick = onPageClick)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (toolState.studyMode) {
                    Text(
                        text = stringResource(R.string.study_mode),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .clip(TRAY_SHAPE)
                            .background(trayColor())
                            .horizontalScroll(rememberScrollState())
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ToolButtons(highlightedTool, onToolSelected)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .clip(TRAY_SHAPE)
                    .background(trayColor())
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionButtons(toolState, onToolUpdate, onToggleStudy, onExport, onClearPage, onTogglePalm)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (toolState.studyMode) {
                Text(
                    text = stringResource(R.string.study_mode_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp)
                )
                FilledTonalButton(onClick = onHideAllTapes, modifier = Modifier.height(34.dp)) {
                    Text(stringResource(R.string.hide_all_tapes), style = MaterialTheme.typography.labelMedium)
                }
            } else {
                Row(
                    modifier = Modifier
                        .clip(TRAY_SHAPE)
                        .background(trayColor())
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniIconButton(onClick = onUndo, enabled = canUndo) {
                        Icon(Icons.Rounded.Undo, contentDescription = stringResource(R.string.undo), modifier = Modifier.size(20.dp))
                    }
                    MiniIconButton(onClick = onRedo, enabled = canRedo) {
                        Icon(Icons.Rounded.Redo, contentDescription = stringResource(R.string.redo), modifier = Modifier.size(20.dp))
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    Row(
                        modifier = Modifier
                            .clip(TRAY_SHAPE)
                            .background(trayColor())
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ToolOptions(toolState, onToolUpdate, vertical = false)
                    }
                }
            }
            HideButton(edge, onHideToolbars)
        }
    }
}

/** Everything on one line: used on tablets in landscape, where there is room, to save height. */
@Composable
private fun SingleRowBar(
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
    onDrag: (Offset, Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    Row(
        modifier = Modifier
            .then(if (edge == ToolbarEdge.TOP) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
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
                maxLines = 1
            )
            Text(
                text = stringResource(R.string.study_mode_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp)
            )
            FilledTonalButton(onClick = onHideAllTapes, modifier = Modifier.height(32.dp)) {
                Text(stringResource(R.string.hide_all_tapes), style = MaterialTheme.typography.labelMedium)
            }
        } else {
            Row(
                modifier = Modifier
                    .clip(TRAY_SHAPE)
                    .background(trayColor())
                    .horizontalScroll(rememberScrollState())
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolButtons(highlightedTool, onToolSelected)
            }
            Row(
                modifier = Modifier
                    .clip(TRAY_SHAPE)
                    .background(trayColor())
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniIconButton(onClick = onUndo, enabled = canUndo) {
                    Icon(Icons.Rounded.Undo, contentDescription = stringResource(R.string.undo), modifier = Modifier.size(20.dp))
                }
                MiniIconButton(onClick = onRedo, enabled = canRedo) {
                    Icon(Icons.Rounded.Redo, contentDescription = stringResource(R.string.redo), modifier = Modifier.size(20.dp))
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                Row(
                    modifier = Modifier
                        .clip(TRAY_SHAPE)
                        .background(trayColor())
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolOptions(toolState, onToolUpdate, vertical = false)
                }
            }
        }
        Row(
            modifier = Modifier
                .clip(TRAY_SHAPE)
                .background(trayColor())
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActionButtons(toolState, onToolUpdate, onToggleStudy, onExport, onClearPage, onTogglePalm)
        }
        HideButton(edge, onHideToolbars)
    }
}

@Composable
private fun VerticalBar(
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
    onDrag: (Offset, Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    Row(
        modifier = Modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 6.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(
            modifier = Modifier
                .width(46.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DragHandle(onDragStart, onDrag, onDragEnd)
            MiniIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), modifier = Modifier.size(20.dp))
            }
            PageChip(text = pageLabel.substringBefore(' '), onClick = onPageClick)
            if (!toolState.studyMode) {
                Column(
                    modifier = Modifier
                        .clip(TRAY_SHAPE)
                        .background(trayColor())
                        .padding(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ToolButtons(highlightedTool, onToolSelected)
                }
            }
            Column(
                modifier = Modifier
                    .clip(TRAY_SHAPE)
                    .background(trayColor())
                    .padding(3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                ActionButtons(toolState, onToolUpdate, onToggleStudy, onExport, onClearPage, onTogglePalm)
            }
        }
        Column(
            modifier = Modifier
                .width(46.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HideButton(edge, onHideToolbars)
            if (toolState.studyMode) {
                MiniIconButton(onClick = onHideAllTapes) {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = stringResource(R.string.hide_all_tapes), modifier = Modifier.size(20.dp))
                }
            } else {
                Column(
                    modifier = Modifier
                        .clip(TRAY_SHAPE)
                        .background(trayColor())
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MiniIconButton(onClick = onUndo, enabled = canUndo) {
                        Icon(Icons.Rounded.Undo, contentDescription = stringResource(R.string.undo), modifier = Modifier.size(20.dp))
                    }
                    MiniIconButton(onClick = onRedo, enabled = canRedo) {
                        Icon(Icons.Rounded.Redo, contentDescription = stringResource(R.string.redo), modifier = Modifier.size(20.dp))
                    }
                }
                Column(
                    modifier = Modifier
                        .clip(TRAY_SHAPE)
                        .background(trayColor())
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolOptions(toolState, onToolUpdate, vertical = true)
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
            .size(width = sz(34, 30), height = sz(36, 32))
            .clip(RoundedCornerShape(12.dp))
            .background(trayColor())
            .onGloballyPositioned { coords = it }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { startState() },
                    onDragEnd = { endState() },
                    onDragCancel = { endState() },
                    onDrag = { change, amount ->
                        change.consume()
                        val attached = coords?.takeIf { it.isAttached }
                        val root = attached?.localToRoot(change.position) ?: change.position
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
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f))
            .clickable(onClick = onClick)
            .padding(horizontal = sz(12, 10), vertical = sz(7, 5))
    )
}

@Composable
private fun ToolButtons(highlightedTool: ToolMode, onToolSelected: (ToolMode) -> Unit) {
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
                text = { Text(stringResource(R.string.quick_tools)) },
                trailingIcon = {
                    if (toolState.quickBarVisible) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
                onClick = {
                    menuOpen = false
                    onToolUpdate { it.copy(quickBarVisible = !it.quickBarVisible) }
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.file_tabs)) },
                trailingIcon = {
                    if (toolState.tabsVisible) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
                onClick = {
                    menuOpen = false
                    onToolUpdate { it.copy(tabsVisible = !it.tabsVisible) }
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
        Icon(icon, contentDescription = stringResource(R.string.hide_toolbars), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun MiniIconButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(sz(38, 34))) { content() }
}

@Composable
private fun ToolIconButton(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    val container by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "toolBackground"
    )
    val tint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "toolTint"
    )
    Box(
        modifier = Modifier
            .size(sz(38, 34))
            .clip(RoundedCornerShape(14.dp))
            .background(container)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = description, tint = tint, modifier = Modifier.size(sz(21, 19)))
    }
}

internal fun toolIcon(mode: ToolMode): ImageVector = when (mode) {
    ToolMode.BALLPOINT -> Icons.Rounded.Edit
    ToolMode.FOUNTAIN -> Icons.Rounded.Brush
    ToolMode.HIGHLIGHTER -> MarkerIcon
    ToolMode.ERASER -> EraserIcon
    ToolMode.LASER -> Icons.Rounded.RadioButtonChecked
    ToolMode.TAPE -> Icons.Rounded.CropSquare
    ToolMode.TEXT -> Icons.Rounded.TextFields
    ToolMode.IMAGE -> Icons.Rounded.Image
    ToolMode.HAND -> Icons.Rounded.PanTool
}

internal fun toolLabel(mode: ToolMode): Int = when (mode) {
    ToolMode.BALLPOINT -> R.string.tool_ballpoint
    ToolMode.FOUNTAIN -> R.string.tool_fountain
    ToolMode.HIGHLIGHTER -> R.string.tool_highlighter
    ToolMode.ERASER -> R.string.tool_eraser
    ToolMode.LASER -> R.string.tool_laser
    ToolMode.TAPE -> R.string.tool_tape
    ToolMode.TEXT -> R.string.tool_text
    ToolMode.IMAGE -> R.string.tool_image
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
            ColorDots("ink", toolState.penColorArgb) { argb -> onToolUpdate { it.copy(penColorArgb = argb) } }
            SizeDots("pen", 1f..24f, toolState.penWidth) { v -> onToolUpdate { it.copy(penWidth = v) } }
        }
        ToolMode.HIGHLIGHTER -> {
            ColorDots("highlight", toolState.highlighterColorArgb, highlighter = true) { argb -> onToolUpdate { it.copy(highlighterColorArgb = argb) } }
            SizeDots("highlighter", 4f..60f, toolState.highlighterWidth) { v -> onToolUpdate { it.copy(highlighterWidth = v) } }
            MiniToggle(
                icon = Icons.Rounded.Gesture,
                description = "Free drawing",
                selected = !toolState.highlighterStraight,
                onClick = { onToolUpdate { it.copy(highlighterStraight = false) } }
            )
            MiniToggle(
                icon = Icons.Rounded.HorizontalRule,
                description = "Straight line",
                selected = toolState.highlighterStraight,
                onClick = { onToolUpdate { it.copy(highlighterStraight = true) } }
            )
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
            SizeDots("eraser", 6f..160f, toolState.eraserWidth) { v -> onToolUpdate { it.copy(eraserWidth = v) } }
        }
        ToolMode.LASER -> {
            ColorDots("laser", toolState.laserColorArgb, opacity = false) { argb -> onToolUpdate { it.copy(laserColorArgb = argb) } }
        }
        ToolMode.TAPE -> {
            ColorDots("tape", toolState.tapeColorArgb, opacity = false) { argb -> onToolUpdate { it.copy(tapeColorArgb = argb) } }
            MiniToggle(
                icon = Icons.Rounded.Texture,
                description = stringResource(R.string.tape_striped),
                selected = toolState.tapeStriped,
                onClick = { onToolUpdate { it.copy(tapeStriped = !it.tapeStriped) } }
            )
        }
        ToolMode.TEXT -> {
            ColorDots("ink", toolState.textColorArgb) { argb -> onToolUpdate { it.copy(textColorArgb = argb) } }
            SizeDots("text", 8f..120f, toolState.textSize) { v -> onToolUpdate { it.copy(textSize = v) } }
            FontStepper(toolState.textSize) { v -> onToolUpdate { it.copy(textSize = v) } }
        }
        ToolMode.IMAGE, ToolMode.HAND -> {
            if (!vertical) {
                Text(
                    text = stringResource(if (toolState.mode == ToolMode.IMAGE) R.string.image_hint else R.string.hand_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FontStepper(size: Float, onChange: (Float) -> Unit) {
    val step = max(1f, (size * 0.1f).roundToInt().toFloat())
    RoundButton(Icons.Rounded.Remove, stringResource(R.string.font_smaller)) { onChange((size - step).coerceAtLeast(6f)) }
    Text(
        text = size.roundToInt().toString(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1
    )
    RoundButton(Icons.Rounded.Add, stringResource(R.string.font_larger)) { onChange((size + step).coerceAtMost(300f)) }
}

@Composable
private fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(sz(28, 24))
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun MiniToggle(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(sz(30, 26))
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

/**
 * Color choices from a named palette. Tap to use a color; press and hold one to open the full
 * palette, where the picked color replaces that dot. A selected color that is not in the palette
 * shows up as an extra dot.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColorDots(
    paletteKey: String,
    selectedArgb: Int,
    opacity: Boolean = true,
    highlighter: Boolean = false,
    onSelect: (Int) -> Unit
) {
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    val selectedRgb = selectedArgb and 0xFFFFFF
    val paletteState = LocalPalettes.current
    val recentState = LocalRecentColors.current
    val palette = paletteState.values[paletteKey] ?: emptyList()
    val dots = if (palette.any { (it and 0xFFFFFF) == selectedRgb }) palette else palette + (selectedArgb or (0xFF shl 24))
    val keepAlpha = ((selectedArgb ushr 24) and 0xFF).let { if (it == 0) 255 else it }
    dots.forEachIndexed { index, argb ->
        val selected = (argb and 0xFFFFFF) == selectedRgb
        Box(
            modifier = Modifier
                .size(sz(26, 22))
                .clip(CircleShape)
                .background(Color(argb or (0xFF shl 24)))
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
                .combinedClickable(
                    onClick = {
                        onSelect(if (opacity) (keepAlpha shl 24) or (argb and 0xFFFFFF) else argb or (0xFF shl 24))
                    },
                    onLongClick = { editingIndex = index }
                )
        )
    }
    editingIndex?.let { index ->
        val baseRgb = dots.getOrNull(index)?.and(0xFFFFFF)
        ColorShadePopup(
            base = dots.getOrNull(index) ?: selectedArgb,
            current = selectedArgb,
            opacity = opacity,
            highlighter = highlighter,
            onDismiss = { editingIndex = null },
            onPick = { argb ->
                onSelect(argb)
                if (baseRgb != null && (argb and 0xFFFFFF) != baseRgb && index < palette.size) {
                    // A different color from the full palette replaces this dot.
                    paletteState.update(paletteKey, index, argb or (0xFF shl 24))
                }
            },
            onDone = { argb ->
                // Recent colors change only when the user confirms with Done.
                if (baseRgb != null && (argb and 0xFFFFFF) != baseRgb) recentState.add(argb)
            }
        )
    }
}

private fun dotDiameter(size: Float, range: ClosedFloatingPointRange<Float>): Dp {
    val t = ((size - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    return (5f + sqrt(t) * 11f).dp
}

/**
 * Four size slots. Tap to use one, press and hold to change it. Slot four starts empty (a "+") and can be
 * filled with any size you like.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SizeDots(
    key: String,
    range: ClosedFloatingPointRange<Float>,
    current: Float,
    onSelect: (Float) -> Unit
) {
    val state = LocalSizePresets.current
    val presets = state.values[key] ?: listOf(0f, 0f, 0f, 0f)
    val defaults = defaultSizePresets()[key] ?: presets
    var editing by remember { mutableStateOf<Int?>(null) }
    val selectedIndex = presets.indices.filter { presets[it] > 0f }.minByOrNull { abs(presets[it] - current) }
    presets.forEachIndexed { index, preset ->
        if (preset > 0f) {
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .size(sz(30, 26))
                    .clip(CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .combinedClickable(
                        onClick = { onSelect(preset) },
                        onLongClick = { editing = index }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(dotDiameter(preset, range))
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(sz(30, 26))
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .combinedClickable(
                        onClick = { editing = index },
                        onLongClick = { editing = index }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.size_empty_slot),
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
    editing?.let { index ->
        SizeEditDialog(
            initial = presets[index].takeIf { it > 0f } ?: current.coerceIn(range.start, range.endInclusive),
            range = range,
            onDismiss = { editing = null },
            onSave = { value ->
                state.update(key, index, value)
                onSelect(value)
                editing = null
            },
            onReset = {
                state.update(key, index, defaults.getOrElse(index) { 0f })
                editing = null
            }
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
    var size by remember { mutableFloatStateOf(initialSize.coerceIn(8f, 120f)) }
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
                    ColorDots("ink", color) { color = it }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.font_size) + ": " + size.roundToInt(),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = size,
                        onValueChange = { size = it },
                        valueRange = 8f..120f,
                        modifier = Modifier.weight(1f)
                    )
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
