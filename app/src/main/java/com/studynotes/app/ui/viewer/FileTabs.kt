package com.studynotes.app.ui.viewer

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.zIndex
import com.studynotes.app.R
import com.studynotes.app.ui.components.GlassSurface
import kotlinx.coroutines.launch

data class FileTab(val id: Long, val title: String)

/**
 * Recent files as tabs. Tap to switch, tap the x to close, press and hold a tab and drag it sideways to
 * re-order: the other tabs slide out of the way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileTabsBar(
    tabs: List<FileTab>,
    activeId: Long,
    compact: Boolean,
    roundBottom: Boolean,
    onSelect: (Long) -> Unit,
    onClose: (Long) -> Unit,
    onReorder: (List<Long>) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape: Shape = if (roundBottom) RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp) else RectangleShape
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val spacingPx = with(LocalDensity.current) { 6.dp.toPx() }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f

    var order by remember { mutableStateOf(tabs) }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragDx by remember { mutableFloatStateOf(0f) }

    // Follow changes made elsewhere (a tab opened or closed, a title renamed) unless a drag is in progress.
    LaunchedEffect(tabs) {
        if (draggingId == null) order = tabs
    }

    fun trySwap() {
        val id = draggingId ?: return
        val infos = listState.layoutInfo.visibleItemsInfo
        if (infos.isEmpty()) return
        val dragged = infos.firstOrNull { it.key == id } ?: return
        // The measured positions must belong to the current order, otherwise they predate the last swap.
        val first = infos.first().index
        val last = infos.last().index
        if (last >= order.size) return
        if (infos.map { it.key } != order.subList(first, last + 1).map { it.id }) return

        val logicalShift = dragDx * direction
        val center = dragged.offset + dragged.size / 2f + logicalShift
        val target = infos.firstOrNull { it.key != id && center > it.offset && center < it.offset + it.size } ?: return
        val from = order.indexOfFirst { it.id == id }
        val to = order.indexOfFirst { it.id == target.key }
        if (from < 0 || to < 0) return

        val updated = order.toMutableList()
        updated.add(to, updated.removeAt(from))
        order = updated
        // The dragged tab's slot moved; compensate so it stays under the finger.
        val slot = target.size + spacingPx
        dragDx = (if (to > from) logicalShift - slot else logicalShift + slot) * direction
    }

    fun finishDrag() {
        if (draggingId == null) return
        scope.launch {
            animate(initialValue = dragDx, targetValue = 0f, animationSpec = tween(180)) { value, _ -> dragDx = value }
            draggingId = null
            onReorder(order.map { it.id })
        }
    }

    GlassSurface(modifier = modifier, shape = shape, shadowElevation = 4.dp) {
        LazyRow(
            state = listState,
            modifier = Modifier.statusBarsPadding(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(order, key = { it.id }) { tab ->
                val selected = tab.id == activeId
                val dragging = draggingId == tab.id
                val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                Row(
                    modifier = Modifier
                        .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItemPlacement(tween(220)))
                        .graphicsLayer {
                            if (dragging) {
                                translationX = dragDx
                                scaleX = 1.06f
                                scaleY = 1.06f
                            }
                        }
                        .height(if (compact) 30.dp else 34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
                        )
                        .clickable { onSelect(tab.id) }
                        .pointerInput(tab.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingId = tab.id
                                    dragDx = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragDx += amount.x
                                    trySwap()
                                },
                                onDragEnd = { finishDrag() },
                                onDragCancel = { finishDrag() }
                            )
                        }
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 150.dp)
                    )
                    Box(
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { onClose(tab.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close_tab),
                            tint = content,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}
