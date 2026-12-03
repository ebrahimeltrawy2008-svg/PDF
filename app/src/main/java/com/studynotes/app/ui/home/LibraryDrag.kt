package com.studynotes.app.ui.home

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull

/** Set to false to turn off the card move animation (it was suspected of causing gaps/overlap). */
const val AnimateLibraryItems = false

/** Value of LibrarySelection.hoverFolderId while the carried files hover over the "parent folder" strip. */
const val UpTargetId = -1L

/** Selection and drag state of the library grid. Only documents can be selected. */
class LibrarySelection {
    var selected by mutableStateOf<Set<Long>>(emptySet())
    var carrying by mutableStateOf(false)
    var pointer by mutableStateOf(Offset.Zero)
    var hoverFolderId by mutableStateOf<Long?>(null)

    fun toggle(id: Long) {
        selected = if (id in selected) selected - id else selected + id
    }

    fun clear() {
        selected = emptySet()
        carrying = false
        hoverFolderId = null
    }
}

private fun LazyGridState.keyAt(p: Offset): String? =
    layoutInfo.visibleItemsInfo.firstOrNull {
        p.x >= it.offset.x && p.x < it.offset.x + it.size.width &&
            p.y >= it.offset.y && p.y < it.offset.y + it.size.height
    }?.key as? String

private fun String?.docId(): Long? =
    if (this != null && startsWith("d")) drop(1).toLongOrNull() else null

private fun String?.folderId(): Long? =
    if (this != null && startsWith("f")) drop(1).toLongOrNull() else null

/** Draws a tint and outline over a selected document or a folder the carried files hover over. */
fun Modifier.selectionOverlay(selected: Boolean, hovered: Boolean, color: Color): Modifier =
    if (!selected && !hovered) this else drawWithContent {
        drawContent()
        val radius = CornerRadius(20.dp.toPx())
        drawRoundRect(color.copy(alpha = if (hovered) 0.22f else 0.28f), cornerRadius = radius)
        drawRoundRect(color, cornerRadius = radius, style = Stroke(3.dp.toPx()))
    }

/**
 * Long press on a document selects it, and dragging on from there selects the documents it passes over.
 * Long press on an already selected document picks up the whole selection. While carrying, holding over a
 * folder for a moment opens it. On release the files go into the folder under the finger, or into the
 * folder currently open if the finger is not on a folder.
 */
@Composable
fun Modifier.librarySelectionGestures(
    gridState: LazyGridState,
    selection: LibrarySelection,
    parentEnabled: Boolean,
    onOpenParent: () -> Unit,
    onDropParent: () -> Unit,
    onOpenFolder: (Long) -> Unit,
    onDrop: (folderId: Long?, overFolder: Boolean) -> Unit
): Modifier {
    val upEnabled by rememberUpdatedState(parentEnabled)
    val openParent by rememberUpdatedState(onOpenParent)
    val dropParent by rememberUpdatedState(onDropParent)
    val openFolder by rememberUpdatedState(onOpenFolder)
    val drop by rememberUpdatedState(onDrop)
    return pointerInput(gridState, selection) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val startId = gridState.keyAt(down.position).docId() ?: return@awaitEachGesture

            // Wait for a long press. Lifting or moving too far first means it was a tap or a scroll.
            val slop = viewConfiguration.touchSlop
            val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var result = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed ||
                        (change.position - down.position).getDistance() > slop
                    ) {
                        result = true
                        break
                    }
                }
                result
            }
            if (cancelled != null) return@awaitEachGesture

            val carry = startId in selection.selected
            if (!carry) selection.selected = selection.selected + startId
            selection.carrying = carry
            var pos = down.position
            selection.pointer = pos
            var hoverKey: Long? = null
            var hoverSince = 0L
            var cooldownUntil = 0L
            val edge = 72.dp.toPx()

            try {
                while (true) {
                    val event = withTimeoutOrNull(16L) { awaitPointerEvent(PointerEventPass.Initial) }
                    var released = false
                    if (event != null) {
                        event.changes.forEach { it.consume() }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) released = true else pos = change.position
                    }
                    selection.pointer = pos
                    val key = gridState.keyAt(pos)

                    if (released) {
                        if (carry) {
                            if (upEnabled && pos.y < 0f) {
                                dropParent()
                            } else {
                                val folderId = key.folderId()
                                drop(folderId, folderId != null)
                            }
                        }
                        break
                    }

                    // Scroll when the finger is near the top or bottom edge.
                    val h = size.height.toFloat()
                    val dy = when {
                        pos.y < edge -> -24f * ((edge - pos.y) / edge).coerceIn(0f, 1f)
                        pos.y > h - edge -> 24f * ((pos.y - (h - edge)) / edge).coerceIn(0f, 1f)
                        else -> 0f
                    }
                    if (dy != 0f) gridState.dispatchRawDelta(dy)

                    if (carry) {
                        val now = SystemClock.uptimeMillis()
                        // Above the grid (where the parent folder strip sits) counts as the parent folder.
                        val overUp = upEnabled && pos.y < 0f
                        val folderId = if (overUp) UpTargetId else key.folderId()
                        if (folderId != hoverKey) {
                            hoverKey = folderId
                            hoverSince = now
                        }
                        selection.hoverFolderId = folderId
                        if (folderId != null && now >= cooldownUntil && now - hoverSince >= 700L) {
                            if (folderId == UpTargetId) openParent() else openFolder(folderId)
                            hoverKey = null
                            selection.hoverFolderId = null
                            cooldownUntil = now + 700L
                        }
                    } else {
                        val id = key.docId()
                        if (id != null && id !in selection.selected) selection.selected = selection.selected + id
                    }
                }
            } finally {
                selection.carrying = false
                selection.hoverFolderId = null
            }
        }
    }
}
