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
import androidx.compose.ui.platform.LocalConfiguration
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
    // The whole slot is the draft: its tool, colour, size and every setting it owns. Nothing here
    // reaches the tool itself until the slot is saved and then tapped.
    var draft by remember { mutableStateOf(slot) }
    var settingsOpen by remember { mutableStateOf(false) }
    val paletteState = LocalPalettes.current
    val recentState = LocalRecentColors.current

    fun colorsOf(t: ToolMode): List<Int>? =
        paletteKeyFor(t)?.let { key -> paletteState.values[key] }

    fun choose(newTool: ToolMode) {
        var next = draft.copy(tool = newTool)
        colorsOf(newTool)?.let { colors ->
            if (colors.none { (it and 0xFFFFFF) == (draft.colorArgb and 0xFFFFFF) }) {
                next = next.copy(colorArgb = colors.first())
            }
        }
        sizeRangeFor(newTool)?.let { range ->
            if (draft.size !in range) next = next.copy(size = (range.start + range.endInclusive) / 2f)
        }
        draft = next
    }

    val paletteKey = paletteKeyFor(draft.tool)
    val sizeRange = sizeRangeFor(draft.tool)
    val opacityTool = hasOpacity(draft.tool)
    val alpha = ((draft.colorArgb ushr 24) and 0xFF).let { if (it == 0) 255 else it } / 255f

    // Same as the Save button. Also used when the dialog is closed by tapping outside or Back.
    val saveAndClose = {
        if (paletteKey != null && (draft.colorArgb and 0xFFFFFF) != (slot.colorArgb and 0xFFFFFF)) {
            recentState.add(draft.colorArgb)
        }
        onSave(draft)
    }

    // A share of the screen rather than a fixed width: on a narrow display a fixed 372dp leaves no
    // room beside the bar, and the panel reads as glued to the edge.
    val configuration = LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val screenHeight = configuration.screenHeightDp.dp
    val panelWidth = minOf(430.dp, screenWidth * 0.88f)

    // Beside the bar, not over it, with a pointer aimed at the tool that was held down.
    GlassPopup(anchor = anchor, gap = 5.dp, beside = true, onDismiss = saveAndClose) {
        FrostedPanel(
            modifier = Modifier
                .width(panelWidth)
                // As tall as the screen allows beside the tool, so every option is on screen at
                // once; the list only scrolls when the content is genuinely taller than that.
                .heightIn(max = (screenHeight - 28.dp).coerceAtLeast(240.dp)),
            contentPadding = 14.dp,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.quick_customize),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            // Only the middle scrolls, and it takes just the height that is left. The panel therefore
            // always fits beside the tool, and the buttons under it stay at its bottom edge.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolMode.entries.forEach { mode ->
                        val selected = mode == draft.tool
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
                if (paletteKey != null) {
                    // The palette, with the spectrum beside it. The basic and recent rows belong to
                    // the colour window, not here.
                    ColorPickBlock(
                        selectedRgb = draft.colorArgb and 0xFFFFFF,
                        highlighter = draft.tool == ToolMode.HIGHLIGHTER,
                        compact = true
                    ) { argb ->
                        val keepAlpha = ((draft.colorArgb ushr 24) and 0xFF).let { if (it == 0) 255 else it }
                        draft = draft.copy(colorArgb = (keepAlpha shl 24) or (argb and 0xFFFFFF))
                    }
                }
                if (sizeRange != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.width_label) + " " +
                                if (sizeRange.endInclusive <= 30f) String.format("%.1f", draft.size)
                                else draft.size.roundToInt().toString(),
                            style = MaterialTheme.typography.labelLarge
                        )
                        QuickStepperButton(minus = true) {
                            draft = draft.copy(size = (draft.size - 1f).coerceAtLeast(sizeRange.start))
                        }
                        Slider(
                            value = draft.size.coerceIn(sizeRange.start, sizeRange.endInclusive),
                            onValueChange = { draft = draft.copy(size = it) },
                            valueRange = sizeRange,
                            modifier = Modifier.weight(1f)
                        )
                        QuickStepperButton(minus = false) {
                            draft = draft.copy(size = (draft.size + 1f).coerceAtMost(sizeRange.endInclusive))
                        }
                    }
                }
                // The pen and the highlighter set their opacity inside the settings section, so the
                // same control is not repeated out here. Only the text tool keeps it here.
                if (opacityTool && !hasToolSettings(draft.tool)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFCFCFCF))
                        ) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .background(Color(draft.colorArgb))
                            )
                        }
                        Text(
                            text = stringResource(R.string.opacity) + " " + (alpha * 100f).roundToInt() + "%",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            modifier = Modifier.weight(1f),
                            value = alpha.coerceIn(0.1f, 1f),
                            onValueChange = { a ->
                                val bytes = (a * 255f).roundToInt().coerceIn(1, 255)
                                draft = draft.copy(colorArgb = (bytes shl 24) or (draft.colorArgb and 0xFFFFFF))
                            },
                            valueRange = 0.1f..1f
                        )
                    }
                }
                // This slot's own settings, opened in place. They belong to the slot, not to the
                // tool, so two pen slots can be set up differently.
                if (hasToolSettings(draft.tool)) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { settingsOpen = !settingsOpen }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(settingsLabel(draft.tool)),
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
                if (settingsOpen && hasToolSettings(draft.tool)) {
                    ToolSettingsSection(
                        slot = draft,
                        toolState = toolState,
                        onChange = { draft = it },
                        onToolUpdate = onToolUpdate
                    )
                }
                Text(
                    text = stringResource(R.string.quick_customize_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(4.dp))
            // One row under the content: delete on one side, cancel and save on the other.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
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
