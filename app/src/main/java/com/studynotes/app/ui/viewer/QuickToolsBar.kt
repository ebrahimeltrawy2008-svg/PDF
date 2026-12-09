package com.studynotes.app.ui.viewer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.studynotes.app.ui.components.GlassAlertDialog
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableStateMapOf
import com.studynotes.app.ui.components.FrostedPanel
import com.studynotes.app.ui.components.GlassPopup
import com.studynotes.app.R
import com.studynotes.app.data.model.MAX_QUICK_SLOTS
import com.studynotes.app.data.model.QuickSlot
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.data.model.hasOpacity
import com.studynotes.app.data.model.matches
import com.studynotes.app.data.model.paletteKeyFor
import com.studynotes.app.data.model.sizeRangeFor
import com.studynotes.app.ui.components.GlassSurface
import kotlin.math.roundToInt

/**
 * Small floating bar with up to nine quick tools. Tap one to switch to its tool, color and size at
 * once, press and hold to change what it does, drag the grip to move the bar anywhere on screen.
 * A small plus under the last tool adds another one.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickToolsBar(
    slots: List<QuickSlot>,
    toolState: ToolState,
    onSlotClick: (Int) -> Unit,
    onSlotLongClick: (Int, Rect) -> Unit,
    onAddSlot: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dragState by rememberUpdatedState(onDrag)
    val endState by rememberUpdatedState(onDragEnd)
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 24.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { endState() },
                            onDragCancel = { endState() },
                            onDrag = { change, amount ->
                                change.consume()
                                dragState(amount)
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = stringResource(R.string.quick_drag),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            val slotBounds = remember { mutableStateMapOf<Int, Rect>() }
            slots.forEachIndexed { index, slot ->
                val selected = toolState.matches(slot)
                val colored = paletteKeyFor(slot.tool) != null
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .onGloballyPositioned { slotBounds[index] = it.boundsInWindow() }
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
                        )
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                        .combinedClickable(
                            onClick = { onSlotClick(index) },
                            onLongClick = { onSlotLongClick(index, slotBounds[index] ?: Rect.Zero) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = toolIcon(slot.tool),
                        contentDescription = stringResource(toolLabel(slot.tool)),
                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                    if (colored) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(2.dp)
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(Color(slot.colorArgb))
                                .border(1.5.dp, Color.White, CircleShape)
                        )
                    }
                }
            }
            if (slots.size < MAX_QUICK_SLOTS) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable(onClick = onAddSlot),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.quick_add_tool),
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Edits one quick tool: the tool itself, its color from the full palette (with the last ten picked
 * colors underneath), a size bar with a counter, and an opacity bar for the tools that have one.
 */
@Composable
fun QuickSlotDialog(
    slot: QuickSlot,
    currentTool: QuickSlot,
    toolState: ToolState,
    onToolUpdate: ((ToolState) -> ToolState) -> Unit,
    onDismiss: () -> Unit,
    onSave: (QuickSlot) -> Unit,
    onDelete: (() -> Unit)? = null,
    anchor: Rect? = null
) {
    var tool by remember { mutableStateOf(slot.tool) }
    var color by remember { mutableIntStateOf(slot.colorArgb) }
    var size by remember { mutableFloatStateOf(slot.size) }
    var settingsOpen by remember { mutableStateOf(false) }
    val paletteState = LocalPalettes.current
    val recentState = LocalRecentColors.current

    fun colorsOf(t: ToolMode): List<Int>? =
        paletteKeyFor(t)?.let { key -> paletteState.values[key] }

    fun choose(newTool: ToolMode) {
        tool = newTool
        colorsOf(newTool)?.let { colors ->
            if (colors.none { (it and 0xFFFFFF) == (color and 0xFFFFFF) }) {
                color = colors.first()
            }
        }
        sizeRangeFor(newTool)?.let { range ->
            if (size !in range) size = (range.start + range.endInclusive) / 2f
        }
    }

    val paletteKey = paletteKeyFor(tool)
    val palette = colorsOf(tool)
    val sizeRange = sizeRangeFor(tool)
    val opacityTool = hasOpacity(tool)
    val alpha = ((color ushr 24) and 0xFF) / 255f

    // Same as the Save button. Also used when the dialog is closed by tapping outside or Back.
    val saveAndClose = {
        if (paletteKey != null && (color and 0xFFFFFF) != (slot.colorArgb and 0xFFFFFF)) recentState.add(color)
        onSave(QuickSlot(tool, color, size))
    }

    // Beside the bar, not over it, with a pointer aimed at the tool that was held down.
    GlassPopup(anchor = anchor, gap = 5.dp, beside = true, onDismiss = saveAndClose) {
        FrostedPanel(
            modifier = Modifier
                .width(372.dp)
                .heightIn(max = if (settingsOpen) 560.dp else 470.dp),
            contentPadding = 16.dp,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.quick_customize),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            // Only the middle scrolls, and it takes just the height that is left. The panel therefore
            // always fits beside the tool, and the buttons under it stay at its bottom edge.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolMode.entries.forEach { mode ->
                        val selected = mode == tool
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                .clickable { choose(mode) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = toolIcon(mode),
                                contentDescription = stringResource(toolLabel(mode)),
                                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                if (paletteKey != null && palette != null) {
                    if (tool == ToolMode.HIGHLIGHTER) {
                        // The highlighter has its own palette: vivid colors only.
                        VividColorGrid(selectedRgb = color and 0xFFFFFF) { argb ->
                            color = ((if (opacityTool) (alpha * 255f).roundToInt().coerceIn(1, 255) else 255) shl 24) or (argb and 0xFFFFFF)
                        }
                    } else {
                        FullColorGrid(selectedRgb = color and 0xFFFFFF) { argb ->
                            color = ((if (opacityTool) (alpha * 255f).roundToInt().coerceIn(1, 255) else 255) shl 24) or (argb and 0xFFFFFF)
                        }
                        BasicColorsRow(selectedRgb = color and 0xFFFFFF) { argb ->
                            color = ((if (opacityTool) (alpha * 255f).roundToInt().coerceIn(1, 255) else 255) shl 24) or (argb and 0xFFFFFF)
                        }
                    }
                    RecentColorsRow(selectedRgb = color and 0xFFFFFF) { argb ->
                        color = ((if (opacityTool) (alpha * 255f).roundToInt().coerceIn(1, 255) else 255) shl 24) or (argb and 0xFFFFFF)
                    }
                }
                if (sizeRange != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.width_label) + ": " +
                                if (sizeRange.endInclusive <= 30f) String.format("%.1f", size) else size.roundToInt().toString(),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickStepperButton(minus = true) {
                            size = (size - 1f).coerceAtLeast(sizeRange.start)
                        }
                        Slider(
                            value = size.coerceIn(sizeRange.start, sizeRange.endInclusive),
                            onValueChange = { size = it },
                            valueRange = sizeRange,
                            modifier = Modifier.weight(1f)
                        )
                        QuickStepperButton(minus = false) {
                            size = (size + 1f).coerceAtMost(sizeRange.endInclusive)
                        }
                    }
                }
                if (opacityTool) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFCFCFCF))
                        ) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .background(Color(color))
                            )
                        }
                        Text(
                            text = stringResource(R.string.opacity) + "  " + (alpha * 100f).roundToInt() + "%",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Slider(
                        value = alpha.coerceIn(0.1f, 1f),
                        onValueChange = { a ->
                            color = ((a * 255f).roundToInt().coerceIn(1, 255) shl 24) or (color and 0xFFFFFF)
                        },
                        valueRange = 0.1f..1f
                    )
                }
                // The tool's own settings, opened in place: no need to leave the quick tools to tune
                // the pen or the highlighter, and every tool keeps its own set.
                if (hasToolSettings(tool)) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { settingsOpen = !settingsOpen }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(settingsLabel(tool)),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (settingsOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (settingsOpen && hasToolSettings(tool)) {
                    ToolSettingsSection(tool = tool, toolState = toolState, onToolUpdate = onToolUpdate)
                }
                Text(
                    text = stringResource(R.string.quick_customize_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(8.dp))
            // Two rows: the long labels get their own line, so nothing is wrapped or cut off.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { onSave(currentTool) }) { Text(stringResource(R.string.quick_use_current)) }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                // Nothing is saved while editing; only Save or closing the panel outside saves.
                TextButton(onClick = saveAndClose) { Text(stringResource(R.string.save)) }
            }
        }
    }
}

/** The settings row's label, named for the tool being edited. */
private fun settingsLabel(tool: ToolMode): Int = when (tool) {
    ToolMode.BALLPOINT, ToolMode.FOUNTAIN -> R.string.quick_settings_pen
    ToolMode.HIGHLIGHTER -> R.string.quick_settings_highlighter
    ToolMode.ERASER -> R.string.quick_settings_eraser
    ToolMode.TAPE -> R.string.quick_settings_tape
    ToolMode.TEXT -> R.string.quick_settings_text
    else -> R.string.quick_settings_generic
}

@Composable
private fun QuickStepperButton(minus: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (minus) Icons.Rounded.Remove else Icons.Rounded.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}
