package com.studynotes.app.ui.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.studynotes.app.data.model.PageEditState
import com.studynotes.app.data.model.StrokeData
import com.studynotes.app.data.model.TapeData
import com.studynotes.app.data.model.TextData
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolState
import com.studynotes.app.pdf.PdfPageSource

@Composable
fun DrawingCanvas(
    source: PdfPageSource?,
    initialPage: Int,
    pages: Map<Int, PageEditState>,
    toolState: ToolState,
    revealedTapeIds: Set<String>,
    backgroundColor: Int,
    pageTint: Int,
    onVisiblePageChanged: (Int) -> Unit,
    onPageNeedsData: (Int) -> Unit,
    onStrokeCommitted: (Int, StrokeData) -> Unit,
    onTapeCommitted: (Int, TapeData) -> Unit,
    onErased: (Int, Set<String>, Set<String>, Set<String>, List<StrokeData>) -> Unit,
    onTapeTapped: (String) -> Unit,
    onTextRequested: (Int, TextData?, Float, Float) -> Unit,
    onTextMoved: (Int, TextData) -> Unit,
    jumpPage: Int,
    jumpNonce: Int,
    onTwoFingerTap: () -> Unit,
    onTemporaryToolChanged: (ToolMode?) -> Unit,
    insetLeft: Int = 0,
    insetTop: Int = 0,
    insetRight: Int = 0,
    insetBottom: Int = 0,
    modifier: Modifier = Modifier
) {
    val visibleCallback by rememberUpdatedState(onVisiblePageChanged)
    val dataCallback by rememberUpdatedState(onPageNeedsData)
    val strokeCallback by rememberUpdatedState(onStrokeCommitted)
    val tapeCallback by rememberUpdatedState(onTapeCommitted)
    val eraseCallback by rememberUpdatedState(onErased)
    val tapTapeCallback by rememberUpdatedState(onTapeTapped)
    val textRequestCallback by rememberUpdatedState(onTextRequested)
    val textMovedCallback by rememberUpdatedState(onTextMoved)
    val twoFingerCallback by rememberUpdatedState(onTwoFingerTap)
    val temporaryToolCallback by rememberUpdatedState(onTemporaryToolChanged)

    val listener = remember {
        object : DocumentView.Listener {
            override fun onVisiblePageChanged(page: Int) = visibleCallback(page)
            override fun onPageNeedsData(page: Int) = dataCallback(page)
            override fun onStrokeCommitted(page: Int, stroke: StrokeData) = strokeCallback(page, stroke)
            override fun onTapeCommitted(page: Int, tape: TapeData) = tapeCallback(page, tape)
            override fun onErased(
                page: Int,
                removedStrokeIds: Set<String>,
                removedTapeIds: Set<String>,
                removedTextIds: Set<String>,
                addedStrokes: List<StrokeData>
            ) = eraseCallback(page, removedStrokeIds, removedTapeIds, removedTextIds, addedStrokes)

            override fun onTextRequested(page: Int, existing: TextData?, x: Float, y: Float) =
                textRequestCallback(page, existing, x, y)

            override fun onTextMoved(page: Int, text: TextData) = textMovedCallback(page, text)
            override fun onTapeTapped(tapeId: String) = tapTapeCallback(tapeId)
            override fun onTwoFingerTap() = twoFingerCallback()
            override fun onTemporaryToolChanged(tool: ToolMode?) = temporaryToolCallback(tool)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context -> DocumentView(context).also { it.listener = listener } },
        update = { view ->
            view.listener = listener
            view.setColors(backgroundColor, pageTint)
            view.setToolState(toolState)
            view.setRevealedTapes(revealedTapeIds)
            view.setPages(pages)
            view.setContentInsets(insetLeft, insetTop, insetRight, insetBottom)
            view.setSource(source, initialPage)
            view.setJumpRequest(jumpPage, jumpNonce)
        }
    )
}
