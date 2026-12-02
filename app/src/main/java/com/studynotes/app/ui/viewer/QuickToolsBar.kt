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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.studynotes.app.R
import com.studynotes.app.data.model.QuickSlot
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.data.model.matches
import com.studynotes.app.data.model.sizePresetKey
import com.studynotes.app.ui.components.GlassSurface
import kotlin.math.abs

/**
 * Small floating bar with five quick tools. Tap one to switch to its tool, color and size at once,
 * press and hold to change what it does, drag the grip to move the bar anywhere on screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickToolsBar(
    slots: List<QuickSlot>,
    toolState: ToolState,
    onSlotClick: (Int) -> Unit,
    onSlotLongClick: (Int) -> Unit,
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
            slots.forEachIndexed { index, slot ->
                val selected = toolState.matches(slot)
                val colored = paletteFor(slot.tool) != null
                Box(
                    modifier = Modifier
                        .size(42.dp)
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
                            onLongClick = { onSlotLongClick(index) }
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
        }
    }
}

@Composable
fun QuickSlotDialog(
    slot: QuickSlot,
    currentTool: QuickSlot,
    onDismiss: () -> Unit,
    onSave: (QuickSlot) -> Unit
) {
    var tool by remember { mutableStateOf(slot.tool) }
    var color by remember { mutableIntStateOf(slot.colorArgb) }
    var size by remember { mutableFloatStateOf(slot.size) }
    val sizeState = LocalSizePresets.current
    fun sizesOf(t: ToolMode): List<Float>? =
        sizePresetKey(t)?.let { key -> sizeState.values[key]?.filter { it > 0f } }

    val palette = paletteFor(tool)
    val presets = sizesOf(tool)

    fun choose(newTool: ToolMode) {
        tool = newTool
        paletteFor(newTool)?.let { colors ->
            if (colors.none { it.toArgb() == color }) color = colors.first().toArgb()
        }
        sizesOf(newTool)?.let { sizes ->
            if (sizes.isNotEmpty() && sizes.none { abs(it - size) < 0.01f }) size = sizes.getOrElse(1) { sizes.first() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quick_customize)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                if (palette != null) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        palette.forEach { swatch ->
                            val argb = swatch.toArgb()
                            val selected = argb == color
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                                    .clickable { color = argb }
                            )
                        }
                    }
                }
                if (presets != null) {
                    val diameters = listOf(8.dp, 14.dp, 20.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        presets.forEachIndexed { index, preset ->
                            val selected = abs(preset - size) < 0.01f
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    .clickable { size = preset },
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
                }
                Text(
                    text = stringResource(R.string.quick_customize_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(QuickSlot(tool, color, size)) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(currentTool) }) { Text(stringResource(R.string.quick_use_current)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
}
