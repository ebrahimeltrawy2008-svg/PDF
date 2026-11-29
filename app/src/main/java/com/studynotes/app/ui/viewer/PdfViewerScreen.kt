package com.studynotes.app.ui.viewer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studynotes.app.R
import com.studynotes.app.data.model.TextData
import com.studynotes.app.pdf.PdfPageSource
import com.studynotes.app.ui.components.GlassSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class TextEditorState(
    val page: Int,
    val existing: TextData?,
    val x: Float,
    val y: Float
)

@Composable
fun PdfViewerScreen(
    documentId: Long,
    onBack: () -> Unit,
    viewModel: ViewerViewModel = viewModel(
        key = "viewer-$documentId",
        factory = ViewerViewModel.factory(documentId)
    )
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val document by viewModel.document.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val toolState by viewModel.toolState.collectAsStateWithLifecycle()
    val revealed by viewModel.revealedTapeIds.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    var source by remember { mutableStateOf<PdfPageSource?>(null) }
    var openFailed by remember { mutableStateOf(false) }
    var initialPage by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var activePage by remember { mutableIntStateOf(0) }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var confirmClear by remember { mutableStateOf(false) }
    var showGoTo by remember { mutableStateOf(false) }
    var jumpPage by remember { mutableIntStateOf(0) }
    var jumpNonce by remember { mutableIntStateOf(0) }
    var textEditor by remember { mutableStateOf<TextEditorState?>(null) }

    // Full screen while reading: hide status/navigation bars (swipe from an edge to peek) and keep the screen on.
    val hostView = LocalView.current
    DisposableEffect(hostView) {
        val window = hostView.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, hostView) }
        val previousBehavior = controller?.systemBarsBehavior
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (window != null && Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (previousBehavior != null) controller.systemBarsBehavior = previousBehavior
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null && Build.VERSION.SDK_INT >= 28) {
                window.attributes = window.attributes.also {
                    it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
            }
        }
    }

    val documentUri = document?.uriString
    LaunchedEffect(documentUri) {
        val uriString = documentUri ?: return@LaunchedEffect
        initialPage = viewModel.resolveInitialPage()
        currentPage = initialPage
        activePage = initialPage
        val newSource = PdfPageSource(context.applicationContext, Uri.parse(uriString))
        try {
            if (newSource.open()) {
                source = newSource
            } else {
                newSource.close()
                openFailed = true
            }
        } catch (e: CancellationException) {
            newSource.close()
            throw e
        }
    }
    DisposableEffect(source) {
        val current = source
        onDispose { current?.close() }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.flush() }
    BackHandler(enabled = toolState.studyMode) { viewModel.setStudyMode(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> if (uri != null) viewModel.exportTo(context, uri) }

    LaunchedEffect(exportState) {
        val message = when (exportState) {
            ExportState.Done -> context.getString(R.string.export_done)
            is ExportState.Failed -> context.getString(R.string.export_failed)
            else -> null
        }
        if (message != null) {
            viewModel.dismissExportState()
            scope.launch { snackbarHostState.showSnackbar(message) }
        }
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val canvasBackground = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
    val pageTint = if (isDark) 0xFFE9E6DF.toInt() else 0xFFFFF9EC.toInt()
    val pageCount = document?.pageCount ?: 0
    val activeState = pages[activePage]

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(snackbarHostState, modifier = Modifier.navigationBarsPadding().padding(bottom = 24.dp))
        }
    ) { _ ->
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            DrawingCanvas(
                source = source,
                initialPage = initialPage,
                pages = pages,
                toolState = toolState,
                revealedTapeIds = revealed,
                backgroundColor = canvasBackground,
                pageTint = pageTint,
                onVisiblePageChanged = { page ->
                    currentPage = page
                    activePage = page
                    viewModel.onPageChanged(page)
                },
                onPageNeedsData = viewModel::loadPage,
                onStrokeCommitted = { page, stroke ->
                    activePage = page
                    viewModel.addStroke(page, stroke)
                },
                onTapeCommitted = { page, tape ->
                    activePage = page
                    viewModel.addTape(page, tape)
                },
                onErased = { page, removedStrokes, removedTapes, removedTexts, added ->
                    activePage = page
                    viewModel.eraseElements(page, removedStrokes, removedTapes, removedTexts, added)
                },
                onTapeTapped = viewModel::toggleTapeReveal,
                onTextRequested = { page, existing, x, y ->
                    activePage = page
                    textEditor = TextEditorState(page, existing, x, y)
                },
                onTextMoved = { page, text ->
                    activePage = page
                    viewModel.updateText(page, text)
                },
                jumpPage = jumpPage,
                jumpNonce = jumpNonce,
                onTwoFingerTap = { viewModel.undo(activePage) },
                modifier = Modifier.fillMaxSize()
            )

            when {
                openFailed -> Text(
                    text = stringResource(R.string.open_failed),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp)
                )
                source == null -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.loading_pdf),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = chromeVisible,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding(),
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    CompactToolbar(
                        pageLabel = stringResource(R.string.page_indicator, currentPage + 1, pageCount),
                        onPageClick = { if (pageCount > 0) showGoTo = true },
                        canUndo = activeState?.canUndo == true,
                        canRedo = activeState?.canRedo == true,
                        toolState = toolState,
                        onBack = onBack,
                        onUndo = { viewModel.undo(activePage) },
                        onRedo = { viewModel.redo(activePage) },
                        onToolSelected = { mode -> viewModel.setToolMode(mode) },
                        onToolUpdate = { transform -> viewModel.updateTool(transform) },
                        onToggleStudy = { viewModel.setStudyMode(!toolState.studyMode) },
                        onHideAllTapes = viewModel::hideAllTapes,
                        onExport = {
                            val name = (document?.title ?: "document").replace(Regex("[\\\\/:*?\"<>|]"), "_")
                            exportLauncher.launch("$name-annotated.pdf")
                        },
                        onClearPage = { confirmClear = true },
                        onTogglePalm = { viewModel.updateTool { it.copy(palmRejection = !it.palmRejection) } },
                        onHideToolbars = { chromeVisible = false },
                        modifier = Modifier.widthIn(max = 640.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = !chromeVisible,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(10.dp),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                GlassSurface(shape = CircleShape) {
                    IconButton(onClick = { chromeVisible = true }) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.show_toolbars)
                        )
                    }
                }
            }
        }
    }

    if (showGoTo && pageCount > 0) {
        GoToPageDialog(
            currentPage = currentPage,
            pageCount = pageCount,
            onDismiss = { showGoTo = false },
            onGo = { page ->
                jumpPage = page
                jumpNonce++
                showGoTo = false
            }
        )
    }

    textEditor?.let { editor ->
        TextEditDialog(
            initialText = editor.existing?.text.orEmpty(),
            initialColor = editor.existing?.colorArgb ?: toolState.textColorArgb,
            initialSize = editor.existing?.size ?: toolState.textSize,
            isEditing = editor.existing != null,
            onDismiss = { textEditor = null },
            onSave = { text, color, size ->
                val existing = editor.existing
                if (existing == null) {
                    val x = editor.x.coerceIn(0f, 0.8f)
                    val box = TextData(
                        x = x,
                        y = editor.y.coerceIn(0f, 0.98f),
                        width = minOf(0.5f, 1f - x - 0.02f),
                        text = text,
                        colorArgb = color,
                        size = size
                    )
                    viewModel.addText(editor.page, box)
                } else {
                    viewModel.updateText(editor.page, existing.copy(text = text, colorArgb = color, size = size))
                }
                viewModel.updateTool { it.copy(textColorArgb = color, textSize = size) }
                textEditor = null
            },
            onDelete = {
                editor.existing?.let { viewModel.removeText(editor.page, it.id) }
                textEditor = null
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.clear_page_title)) },
            text = { Text(stringResource(R.string.clear_page_message)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearPage(activePage)
                    confirmClear = false
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    val running = exportState as? ExportState.Running
    if (running != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.exporting)) },
            text = {
                LinearProgressIndicator(
                    progress = { if (running.total > 0) running.done.toFloat() / running.total else 0f },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {}
        )
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
