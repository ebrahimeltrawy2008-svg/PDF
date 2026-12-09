package com.studynotes.app.ui.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.studynotes.app.data.model.ImageData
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
    layoutToken: Int,
    pages: Map<Int, PageEditState>,
    toolState: ToolState,
    allowZoomOut: Boolean = false,
    revealedTapeIds: Set<String>,
    backgroundColor: Int,
    pageTint: Int,
    onVisiblePageChanged: (Int) -> Unit,
    onPageNeedsData: (Int) -> Unit,
    onStrokeCommitted: (Int, StrokeData) -> Unit,
    onTapeCommitted: (Int, TapeData) -> Unit,
    onTapeMoved: (Int, TapeData) -> Unit = { _, _ -> },
    onErased: (Int, Set<String>, Set<String>, Set<String>, Set<String>, List<StrokeData>) -> Unit,
    onTapeTapped: (String) -> Unit,
    onTextRequested: (Int, TextData?, Float, Float) -> Unit,
    onTextMoved: (Int, TextData) -> Unit,
    onImagePlacementRequested: (Int, Float, Float) -> Unit,
    onImageChanged: (Int, ImageData) -> Unit,
    onSelectionChanged: (Int, Int, String?) -> Unit,
    onSelectionFrameChanged: () -> Unit = {},
    selectPage: Int,
    selectId: String?,
    selectNonce: Int,
    jumpPage: Int,
    jumpNonce: Int,
    onTwoFingerTap: () -> Unit,
    onColorSampled: (Int) -> Unit = {},
    onTemporaryToolChanged: (ToolMode?) -> Unit,
    insetLeft: Int = 0,
    insetTop: Int = 0,
    insetRight: Int = 0,
    insetBottom: Int = 0,
    onViewReady: (DocumentView) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val visibleCallback by rememberUpdatedState(onVisiblePageChanged)
    val dataCallback by rememberUpdatedState(onPageNeedsData)
    val strokeCallback by rememberUpdatedState(onStrokeCommitted)
    val tapeCallback by rememberUpdatedState(onTapeCommitted)
    val tapeMovedCallback by rememberUpdatedState(onTapeMoved)
    val eraseCallback by rememberUpdatedState(onErased)
    val tapTapeCallback by rememberUpdatedState(onTapeTapped)
    val textRequestCallback by rememberUpdatedState(onTextRequested)
    val textMovedCallback by rememberUpdatedState(onTextMoved)
    val imagePlacementCallback by rememberUpdatedState(onImagePlacementRequested)
    val imageChangedCallback by rememberUpdatedState(onImageChanged)
    val selectionCallback by rememberUpdatedState(onSelectionChanged)
    val frameCallback by rememberUpdatedState(onSelectionFrameChanged)
    val twoFingerCallback by rememberUpdatedState(onTwoFingerTap)
    val colorSampledCallback by rememberUpdatedState(onColorSampled)
    val temporaryToolCallback by rememberUpdatedState(onTemporaryToolChanged)

    val listener = remember {
        object : DocumentView.Listener {
            override fun onVisiblePageChanged(page: Int) = visibleCallback(page)
            override fun onPageNeedsData(page: Int) = dataCallback(page)
            override fun onStrokeCommitted(page: Int, stroke: StrokeData) = strokeCallback(page, stroke)
            override fun onTapeCommitted(page: Int, tape: TapeData) = tapeCallback(page, tape)
            override fun onTapeMoved(page: Int, tape: TapeData) = tapeMovedCallback(page, tape)
            override fun onErased(
                page: Int,
                removedStrokeIds: Set<String>,
                removedTapeIds: Set<String>,
                removedTextIds: Set<String>,
                removedImageIds: Set<String>,
                addedStrokes: List<StrokeData>
            ) = eraseCallback(page, removedStrokeIds, removedTapeIds, removedTextIds, removedImageIds, addedStrokes)

            override fun onTextRequested(page: Int, existing: TextData?, x: Float, y: Float) =
                textRequestCallback(page, existing, x, y)

            override fun onTextMoved(page: Int, text: TextData) = textMovedCallback(page, text)
            override fun onImagePlacementRequested(page: Int, x: Float, y: Float) = imagePlacementCallback(page, x, y)
            override fun onImageChanged(page: Int, image: ImageData) = imageChangedCallback(page, image)
            override fun onSelectionChanged(page: Int, kind: Int, id: String?) = selectionCallback(page, kind, id)
            override fun onSelectionFrameChanged() = frameCallback()
            override fun onTapeTapped(tapeId: String) = tapTapeCallback(tapeId)
            override fun onTwoFingerTap() = twoFingerCallback()
            override fun onColorSampled(argb: Int) = colorSampledCallback(argb)
            override fun onTemporaryToolChanged(tool: ToolMode?) = temporaryToolCallback(tool)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context -> DocumentView(context).also { it.listener = listener; onViewReady(it) } },
        update = { view ->
            view.listener = listener
            view.setColors(backgroundColor, pageTint)
            view.setAllowZoomOut(allowZoomOut)
            view.setToolState(toolState)
            view.setRevealedTapes(revealedTapeIds)
            view.setPages(pages)
            view.setSelectRequest(selectPage, selectId, selectNonce)
            view.setContentInsets(insetLeft, insetTop, insetRight, insetBottom)
            view.setSource(source, initialPage, layoutToken)
            view.setJumpRequest(jumpPage, jumpNonce)
        }
    )
}
