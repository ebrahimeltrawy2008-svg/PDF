package com.studynotes.app.ui.viewer

import android.app.Activity
import android.content.res.Configuration
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studynotes.app.ui.components.BookmarksListDialog
import com.studynotes.app.ui.components.PageBookmarksDialog
import com.studynotes.app.ui.components.StudyPageDialog
import com.studynotes.app.R
import com.studynotes.app.StudyNotesApp
import com.studynotes.app.data.ImageStore
import com.studynotes.app.data.model.ImageData
import com.studynotes.app.data.model.TextData
import com.studynotes.app.data.model.MAX_QUICK_SLOTS
import com.studynotes.app.data.model.defaultQuickSlots
import com.studynotes.app.data.model.toSlot
import com.studynotes.app.data.model.withSlot
import com.studynotes.app.data.model.ToolMode
import com.studynotes.app.data.model.ToolbarEdge
import com.studynotes.app.pdf.PdfPageSource
import com.studynotes.app.pdf.PdfSourceCache
import com.studynotes.app.pdf.StudyPageTemplates
import com.studynotes.app.ui.components.GlassPopup
import com.studynotes.app.ui.components.GlassSurface
import com.studynotes.app.ui.components.TailSide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private enum class InsertKind { PASTE, PDF, STUDY, IMAGE }

/** The picture formats a page can be made of. */
private val IMAGE_PAGE_TYPES = arrayOf("image/png", "image/jpeg", "image/webp")

private data class TextEditorState(
    val page: Int,
    val existing: TextData?,
    val x: Float,
    val y: Float
)

/** The element the floating bar belongs to. */
private data class SelectionRef(val page: Int, val kind: Int, val id: String)

private var openViewers = 0

@Composable
fun PdfViewerScreen(
    documentId: Long,
    onBack: () -> Unit,
    onSwitchDocument: (Long) -> Unit,
    viewModel: ViewerViewModel = viewModel(
        key = "viewer-$documentId",
        factory = ViewerViewModel.factory(documentId)
    )
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val app = context.applicationContext as StudyNotesApp
    val settings = app.settings
    val savedRecordings by app.recorder.recordings.collectAsStateWithLifecycle()
    val loadedRecording by app.recorder.state.collectAsStateWithLifecycle()
    var showRecordings by remember { mutableStateOf(false) }

    val document by viewModel.document.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val toolState by viewModel.toolState.collectAsStateWithLifecycle()
    val revealed by viewModel.revealedTapeIds.collectAsStateWithLifecycle()
    val clipboardCount by viewModel.clipboardCount.collectAsStateWithLifecycle()
    val thumbDirty by viewModel.thumbDirty.collectAsStateWithLifecycle()
    val bookmarkCategories by viewModel.bookmarkCategories.collectAsStateWithLifecycle()
    val pageBookmarks by viewModel.pageBookmarks.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val edge by settings.toolbarEdge.collectAsStateWithLifecycle(initialValue = ToolbarEdge.TOP)
    val allowZoomOut by settings.allowZoomOut.collectAsStateWithLifecycle(initialValue = false)

    var source by remember(documentId) { mutableStateOf<PdfPageSource?>(null) }
    // Publish the count/token the source has actually applied, not the incoming Room row.
    var appliedLayoutToken by remember(documentId) { mutableIntStateOf(0) }
    var appliedPageCount by remember(documentId) { mutableIntStateOf(0) }
    var openFailed by remember { mutableStateOf(false) }
    var initialPage by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var activePage by remember { mutableIntStateOf(0) }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var confirmClear by remember { mutableStateOf(false) }
    var showPages by rememberSaveable { mutableStateOf(false) }
    var pagesExpanded by rememberSaveable { mutableStateOf(false) }
    var selectedPages by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var pendingDelete by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var askInsert by remember { mutableStateOf<InsertKind?>(null) }
    var bookmarkPage by remember { mutableStateOf<Int?>(null) }
    var showBookmarks by remember { mutableStateOf(false) }
    val bookmarkColorById = remember(bookmarkCategories) {
        bookmarkCategories.associate { it.id to it.color }
    }
    val bookmarkColors = remember(pageBookmarks, bookmarkColorById) {
        pageBookmarks.mapValues { entry -> entry.value.mapNotNull { bookmarkColorById[it] } }
    }
    var pendingPdfAt by remember { mutableIntStateOf(1) }
    var pendingStudyAt by remember { mutableIntStateOf(1) }
    var pendingImageAt by remember { mutableIntStateOf(1) }
    var pendingImageUri by remember { mutableStateOf<Uri?>(null) }
    var showStudyPages by remember { mutableStateOf(false) }
    val closePages: () -> Unit = {
        showPages = false
        pagesExpanded = false
        selectedPages = emptySet()
    }
    var jumpPage by remember { mutableIntStateOf(0) }
    var jumpNonce by remember { mutableIntStateOf(0) }
    var textEditor by remember { mutableStateOf<TextEditorState?>(null) }
    var editText by remember { mutableStateOf("") }
    // The box a new text edit becomes. It is put on the page as soon as the first letter is typed,
    // so the box is visible while the keyboard is still up, not only after it closes.
    var draftTextId by remember { mutableStateOf<String?>(null) }
    var docView by remember { mutableStateOf<DocumentView?>(null) }
    // The eyedropper: armed from the colour panel, then the next tap on a page delivers its colour here.
    var eyedropperApply by remember { mutableStateOf<((Int) -> Unit)?>(null) }
    // Where the quick-tool slot is, so its panel opens beside it instead of over the page.
    var editingSlotBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val eyedropperState = LocalEyedropper.current
    DisposableEffect(eyedropperState) {
        eyedropperState.start = { apply ->
            eyedropperApply = apply
            docView?.eyedropperMode = true
        }
        onDispose { eyedropperState.start = null }
    }
    var viewportTick by remember { mutableIntStateOf(0) }
    var temporaryTool by remember { mutableStateOf<ToolMode?>(null) }
    var selectPage by remember { mutableIntStateOf(-1) }
    var selectId by remember { mutableStateOf<String?>(null) }
    var selectNonce by remember { mutableIntStateOf(0) }
    // What is selected on the page, so the floating bar can hang off it and act on it.
    var selection by remember { mutableStateOf<SelectionRef?>(null) }
    var selectionTick by remember { mutableIntStateOf(0) }
    var docOrigin by remember { mutableStateOf(Offset.Zero) }
    var cropping by remember { mutableStateOf(false) }
    var clipImage by remember { mutableStateOf<ImageData?>(null) }
    var clipText by remember { mutableStateOf<TextData?>(null) }
    val selectedText = selection?.takeIf { it.kind == SelectionKind.TEXT }?.let { it.page to it.id }
    val quickSlots by settings.quickSlots.collectAsStateWithLifecycle(initialValue = defaultQuickSlots())
    var editingSlot by remember { mutableStateOf<Int?>(null) }
    var quickSize by remember { mutableStateOf(IntSize.Zero) }
    var quickOffset by remember { mutableStateOf<Offset?>(null) }
    var quickLoaded by remember { mutableStateOf(false) }
    var pendingImagePage by remember { mutableIntStateOf(0) }
    var pendingImageX by remember { mutableFloatStateOf(0.5f) }
    var pendingImageY by remember { mutableFloatStateOf(0.5f) }

    // ---- Toolbar docking: drag state and the space reserved for it ----
    val density = LocalDensity.current
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var dragTarget by remember { mutableStateOf<ToolbarEdge?>(null) }
    var dockBounds by remember { mutableStateOf<Rect?>(null) }
    var dockBoundsEdge by remember { mutableStateOf<ToolbarEdge?>(null) }
    // The container the bar's box was measured in. A box measured on the other side of a rotation
    // describes the old screen, and using it to reserve space makes the pages shorter than they
    // really are, which is what moved the reading position.
    var dockBoundsSize by remember { mutableStateOf(IntSize.Zero) }
    // The bar is pulled back inside the screen by this much when a layout pass finds any part of
    // it outside. It is recomputed on every pass, so a rotation, a resize or a drag can never
    // leave the bar, or its handle, off the screen.
    var fitOffset by remember { mutableStateOf(IntOffset.Zero) }

    val gapPx = with(density) { 2.dp.roundToPx() }
    val bounds = dockBounds
    val boundsValid = chromeVisible && bounds != null && dockBoundsEdge == edge &&
        dockBoundsSize == containerSize && containerSize != IntSize.Zero

    // ---- File tabs (recent files) ----
    val repository = app.repository
    val openTabIds by settings.openTabs.collectAsStateWithLifecycle(initialValue = emptyList())
    var tabTitles by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var tabsBottomPx by remember { mutableIntStateOf(0) }
    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration.orientation) {
        // A new orientation means a new screen: the tab bar is measured again, and a drag that was
        // in flight when the device turned over cannot leave the bar parked off-screen.
        tabsBottomPx = 0
        dragging = false
        dragTarget = null
        dragOffset = Offset.Zero
        fitOffset = IntOffset.Zero
        dockBounds = null
        dockBoundsEdge = null
        dockBoundsSize = IntSize.Zero
    }
    LaunchedEffect(edge) {
        // A new edge is a new placement; the fit is measured again from that edge.
        fitOffset = IntOffset.Zero
    }
    LaunchedEffect(containerSize) {
        // A new screen size is a new placement too: the bar goes back to the edge it is docked on
        // and is only moved from there if that edge puts it outside. Both directions of rotation.
        fitOffset = IntOffset.Zero
        dockBounds = null
        dockBoundsEdge = null
        dockBoundsSize = IntSize.Zero
    }
    val wideLandscape = configuration.smallestScreenWidthDp >= 600 &&
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val fileTabs = openTabIds.mapNotNull { id ->
        val title = if (id == documentId) document?.title ?: tabTitles[id] else tabTitles[id]
        title?.let { FileTab(id, it) }
    }
    val showTabs = toolState.tabsVisible && chromeVisible && fileTabs.isNotEmpty()
    val tabsInset = if (showTabs) tabsBottomPx + gapPx else 0

    val insetTopTarget = if (boundsValid && edge == ToolbarEdge.TOP) bounds!!.bottom.roundToInt() + gapPx else tabsInset
    val insetBottomTarget = if (boundsValid && edge == ToolbarEdge.BOTTOM) containerSize.height - bounds!!.top.roundToInt() + gapPx else 0
    val insetLeftTarget = if (boundsValid && edge == ToolbarEdge.LEFT) bounds!!.right.roundToInt() + gapPx else 0
    val insetRightTarget = if (boundsValid && edge == ToolbarEdge.RIGHT) containerSize.width - bounds!!.left.roundToInt() + gapPx else 0
    val insetTop by animateIntAsState(insetTopTarget.coerceAtLeast(0), label = "insetTop")
    val insetBottom by animateIntAsState(insetBottomTarget.coerceAtLeast(0), label = "insetBottom")
    // Left/right insets change the page width, so they are applied at once instead of animating every frame.
    val insetLeft = insetLeftTarget.coerceAtLeast(0)
    val insetRight = insetRightTarget.coerceAtLeast(0)

    // Full screen while reading: hide status/navigation bars (swipe from an edge to peek) and keep the screen on.
    val hostView = LocalView.current
    DisposableEffect(hostView) {
        val window = hostView.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, hostView) }
        val previousBehavior = controller?.systemBarsBehavior
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        openViewers++
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (window != null && Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        onDispose {
            openViewers--
            if (openViewers <= 0) {
                openViewers = 0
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
    }

    LaunchedEffect(Unit) {
        val quick = settings.quickBarVisible.first()
        val tabs = settings.showFileTabs.first()
        viewModel.updateTool { it.copy(quickBarVisible = quick, tabsVisible = tabs) }
        quickLoaded = true
    }
    LaunchedEffect(toolState.quickBarVisible, quickLoaded) {
        if (quickLoaded) settings.setQuickBarVisible(toolState.quickBarVisible)
    }
    LaunchedEffect(toolState.tabsVisible, quickLoaded) {
        if (quickLoaded) settings.setShowFileTabs(toolState.tabsVisible)
    }
    LaunchedEffect(documentId) { settings.addOpenTab(documentId) }
    LaunchedEffect(openTabIds) {
        val titles = LinkedHashMap<Long, String>()
        for (id in openTabIds) {
            val doc = repository.getDocument(id)
            if (doc != null) titles[id] = doc.title else settings.removeOpenTab(id)
        }
        tabTitles = titles
    }
    LaunchedEffect(containerSize, quickSize) {
        if (quickOffset == null && containerSize.width > 0 && quickSize.width > 0) {
            val (fx, fy) = settings.quickBarPosition.first()
            quickOffset = Offset(
                fx.coerceIn(0f, 1f) * max(0, containerSize.width - quickSize.width),
                fy.coerceIn(0f, 1f) * max(0, containerSize.height - quickSize.height)
            )
        }
    }

    val documentUri = document?.uriString
    val pageLayout = document?.pageLayout
    // The document on screen owns its source: the cache never closes it while the reader is here.
    DisposableEffect(documentId) {
        PdfSourceCache.setInUse(documentId)
        onDispose { PdfSourceCache.setInUse(null) }
    }
    // Change the open source in place. The reader and the panel switch together only once
    // the source has installed the matching page order and sizes.
    LaunchedEffect(documentUri, pageLayout) {
        val uriString = documentUri ?: return@LaunchedEffect
        val landing = viewModel.pendingPage.value ?: document?.lastOpenedPage ?: 0
        val s = PdfSourceCache.openIfNeeded(context, documentId, uriString, pageLayout)
        if (s != null) {
            viewModel.resetPages()
            initialPage = landing.coerceIn(0, (s.pageCount - 1).coerceAtLeast(0))
            currentPage = initialPage
            activePage = initialPage
            selectedPages = emptySet()
            viewModel.clearPendingPage()
            appliedLayoutToken = s.layoutVersion
            appliedPageCount = s.pageCount
            source = s
            openFailed = false
        } else if (source == null || source?.isClosed == true) {
            // Nothing usable to show: report it. Otherwise the page already on screen stays.
            openFailed = true
        }
    }
    LaunchedEffect(openTabIds, source) {
        if (source == null) return@LaunchedEffect
        // Only the tabs next to this one are kept warm: opening every tab would push the file being
        // read out of the cache and cost memory the tablet does not have.
        for (id in openTabIds.take(3)) {
            if (id == documentId || PdfSourceCache.get(id) != null) continue
            val doc = repository.getDocument(id) ?: continue
            PdfSourceCache.openIfNeeded(context, id, doc.uriString, doc.pageLayout)
            delay(300)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.flush() }

    // The box a text edit produces, from the finger position and the current text settings.
    fun newTextBox(editor: TextEditorState, text: String): TextData {
        // The box starts where the finger touched. Text that reads right to left grows leftwards
        // from that point, so its right edge stays under the finger; text that reads left to right
        // grows rightwards from it.
        val width = 0.5f
        val tapX = editor.x.coerceIn(0f, 1f)
        val rightToLeft = toolState.textAlign == 2
        val x = if (rightToLeft) {
            (tapX - width).coerceIn(0f, 1f - width)
        } else {
            tapX.coerceIn(0f, 1f - width)
        }
        return TextData(
            x = x,
            y = editor.y.coerceIn(0f, 0.98f),
            width = width,
            text = text,
            colorArgb = toolState.textColorArgb,
            size = toolState.textSize,
            font = toolState.textFont,
            bold = toolState.textBold,
            italic = toolState.textItalic,
            align = toolState.textAlign,
            backgroundArgb = toolState.textBackgroundArgb,
            borderArgb = toolState.textBorderArgb,
            cornerRadius = toolState.textCornerRadius
        )
    }

    // Writes whatever is typed in the text box that sits on the page, then closes it.
    val commitInlineText: () -> Unit = {
        val editor = textEditor
        if (editor != null) {
            val text = editText.trim()
            val existing = editor.existing
            if (existing == null) {
                val draft = draftTextId
                if (draft != null) {
                    // The box was already put on the page while typing; finish it here.
                    if (text.isEmpty()) {
                        viewModel.removeText(editor.page, draft)
                    } else {
                        val current = pages[editor.page]?.texts?.firstOrNull { it.id == draft }
                        if (current != null) viewModel.updateText(editor.page, current.copy(text = text))
                        selectPage = editor.page
                        selectId = draft
                        selectNonce++
                    }
                } else if (text.isNotEmpty()) {
                    val box = newTextBox(editor, text)
                    viewModel.addText(editor.page, box)
                    selectPage = editor.page
                    selectId = box.id
                    selectNonce++
                }
            } else if (text.isEmpty()) {
                viewModel.removeText(editor.page, existing.id)
            } else if (text != existing.text) {
                val current = pages[editor.page]?.texts?.firstOrNull { it.id == existing.id } ?: existing
                viewModel.updateText(editor.page, current.copy(text = text))
            }
            textEditor = null
            draftTextId = null
        }
    }

    LaunchedEffect(textEditor?.existing?.id, textEditor != null) {
        docView?.setHiddenText(textEditor?.existing?.id)
    }
    LaunchedEffect(toolState.mode) {
        if (toolState.mode != ToolMode.TEXT) commitInlineText()
    }
    BackHandler(enabled = textEditor != null) { commitInlineText() }
    BackHandler(enabled = showPages) { closePages() }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val current = source
            if (current != null) viewModel.exportTo(context, current, uri)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val page = pendingImagePage
            val tapX = pendingImageX
            val tapY = pendingImageY
            scope.launch {
                val imported = ImageStore.import(context, uri)
                if (imported == null) {
                    snackbarHostState.showSnackbar(context.getString(R.string.image_import_failed))
                } else {
                    val size = source?.pageSize(page)
                    val pageRatio = if (size != null && size.height > 0f) size.width / size.height else 0.7f
                    var width = 0.4f
                    if (width * imported.aspect * pageRatio > 0.9f) width = 0.9f / (imported.aspect * pageRatio)
                    val height = width * imported.aspect * pageRatio
                    val image = ImageData(
                        path = imported.path,
                        x = (tapX - width / 2f).coerceIn(0f, max(0f, 1f - width)),
                        y = (tapY - height / 2f).coerceIn(0f, max(0f, 1f - height)),
                        width = width,
                        aspect = imported.aspect
                    )
                    viewModel.addImage(page, image)
                    selectPage = page
                    selectId = image.id
                    selectNonce++
                }
            }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val at = pendingPdfAt
            scope.launch {
                val info = app.repository.importPagePdf(uri).getOrNull()
                val done = info != null && viewModel.insertPdfAt(at, info.uriString, info.pageCount)
                snackbarHostState.showSnackbar(
                    context.getString(if (done) R.string.pages_inserted_pdf else R.string.page_insert_failed)
                )
                if (done) selectedPages = emptySet()
            }
        }
    }

    // A picture becomes a page of its own: picked first, then asked which way round the page is.
    val pageImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImageUri = uri
    }
    val insertImagePage: (Uri, Boolean) -> Unit = { uri, landscape ->
        val at = pendingImageAt
        scope.launch {
            val imported = ImageStore.import(context, uri)
            if (imported == null) {
                snackbarHostState.showSnackbar(context.getString(R.string.image_import_failed))
            } else {
                // The new page is the shape of the page it goes next to, the way a study page is, so a
                // picture page sits in the document instead of towering over it.
                val anchorSize = source?.pageSize(at.coerceIn(0, (appliedPageCount - 1).coerceAtLeast(0)))
                val longSide = anchorSize?.let { maxOf(it.width, it.height) } ?: 842f
                val shortSide = anchorSize?.let { minOf(it.width, it.height) } ?: 595f
                val widthPt = if (landscape) longSide else shortSide
                val heightPt = if (landscape) shortSide else longSide
                val key = com.studynotes.app.pdf.template.TemplateMedia.pageImageKey(imported.path)
                val done = viewModel.insertStudyPageAt(
                    at, key, widthPt, heightPt, null, null, source, docView?.baseRenderWidth ?: 0
                )
                if (done) selectedPages = emptySet()
                snackbarHostState.showSnackbar(
                    context.getString(if (done) R.string.pages_inserted_image else R.string.page_op_failed)
                )
            }
        }
    }

    val runPasteAt: (Int) -> Unit = { at ->
        scope.launch {
            val done = viewModel.pasteAt(at)
            selectedPages = emptySet()
            snackbarHostState.showSnackbar(
                context.getString(if (done) R.string.pages_pasted else R.string.page_op_failed)
            )
        }
    }
    val runCut: (Set<Int>) -> Unit = { pages ->
        scope.launch {
            val done = viewModel.cutPages(pages)
            if (done) selectedPages = emptySet()
            val result = snackbarHostState.showSnackbar(
                message = context.getString(if (done) R.string.pages_cut else R.string.page_op_failed),
                actionLabel = if (done) context.getString(R.string.undo) else null,
                withDismissAction = done,
                duration = SnackbarDuration.Long
            )
            if (done && result == SnackbarResult.ActionPerformed) {
                viewModel.undoPageChange()
                snackbarHostState.showSnackbar(context.getString(R.string.pages_restored))
            }
        }
    }
    val runCopy: (Set<Int>) -> Unit = { pages ->
        scope.launch {
            val done = viewModel.copyPages(pages)
            if (done) selectedPages = emptySet()
            snackbarHostState.showSnackbar(
                context.getString(if (done) R.string.pages_copied else R.string.page_op_failed)
            )
        }
    }
    // The first page is the only one with two sides, so adding there asks before or after.
    val startInsert: (InsertKind, Int) -> Unit = { kind, page ->
        if (page <= 0) {
            askInsert = kind
        } else {
            when (kind) {
                InsertKind.PASTE -> runPasteAt(page + 1)
                InsertKind.PDF -> {
                    pendingPdfAt = page + 1
                    pdfPicker.launch(arrayOf("application/pdf"))
                }
                InsertKind.STUDY -> {
                    pendingStudyAt = page + 1
                    showStudyPages = true
                }
                InsertKind.IMAGE -> {
                    pendingImageAt = page + 1
                    pageImagePicker.launch(IMAGE_PAGE_TYPES)
                }
            }
        }
    }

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
    val pageCount = appliedPageCount
    val activeState = pages[activePage]
    val verticalBar = edge == ToolbarEdge.LEFT || edge == ToolbarEdge.RIGHT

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
                .onSizeChanged { containerSize = it }
        ) {
            DrawingCanvas(
                source = source,
                initialPage = initialPage,
                layoutToken = appliedLayoutToken,
                pages = pages,
                toolState = toolState,
                allowZoomOut = allowZoomOut,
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
                onTapeMoved = { page, tape ->
                    activePage = page
                    viewModel.updateTape(page, tape)
                },
                onViewReady = { view ->
                    view.viewportListener = { viewportTick++ }
                    docView = view
                },
                onErased = { page, removedStrokes, removedTapes, removedTexts, removedImages, added ->
                    activePage = page
                    viewModel.eraseElements(page, removedStrokes, removedTapes, removedTexts, removedImages, added)
                },
                onTapeTapped = viewModel::toggleTapeReveal,
                onTextRequested = { page, existing, x, y ->
                    activePage = page
                    // A box that is still open is written first, then the new one opens right on the page.
                    commitInlineText()
                    editText = existing?.text.orEmpty()
                    textEditor = TextEditorState(page, existing, x, y)
                },
                onTextMoved = { page, text ->
                    activePage = page
                    viewModel.updateText(page, text)
                },
                onImagePlacementRequested = { page, x, y ->
                    activePage = page
                    pendingImagePage = page
                    pendingImageX = x
                    pendingImageY = y
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onImageChanged = { page, image ->
                    activePage = page
                    viewModel.updateImage(page, image)
                },
                onSelectionChanged = { page, kind, id ->
                    selection = if (kind != SelectionKind.NONE && id != null) SelectionRef(page, kind, id) else null
                    if (cropping && (kind == SelectionKind.NONE || id == null)) cropping = false
                },
                onSelectionFrameChanged = { selectionTick++ },
                selectPage = selectPage,
                selectId = selectId,
                selectNonce = selectNonce,
                jumpPage = jumpPage,
                jumpNonce = jumpNonce,
                onTwoFingerTap = { viewModel.undo(activePage) },
                onColorSampled = { argb ->
                    eyedropperApply?.invoke(argb)
                    eyedropperApply = null
                },
                onTemporaryToolChanged = { tool -> temporaryTool = tool },
                insetLeft = insetLeft,
                insetTop = insetTop,
                insetRight = insetRight,
                insetBottom = insetBottom,
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { docOrigin = it.positionInWindow() }
            )

            // The bar that hangs over whatever is selected: crop and arrange for a picture,
            // formatting for a text box. It follows the element and never takes the page's touches.
            val chosen = selection
            if (chosen != null && textEditor == null) {
                @Suppress("UNUSED_VARIABLE") val followSelection = selectionTick + viewportTick
                val frame = docView?.selectionFrame()
                if (frame != null) {
                    val anchor = Rect(
                        docOrigin.x + frame[0],
                        docOrigin.y + frame[1],
                        docOrigin.x + frame[2],
                        docOrigin.y + frame[3]
                    )
                    val text = pages[chosen.page]?.texts?.firstOrNull { it.id == chosen.id }
                    val image = pages[chosen.page]?.images?.firstOrNull { it.id == chosen.id }
                    GlassPopup(
                        anchor = anchor,
                        above = true,
                        passThrough = true,
                        tailSide = TailSide.Bottom,
                        onDismiss = {}
                    ) {
                        SelectionBar(
                            kind = chosen.kind,
                            cropping = cropping,
                            cropped = image?.cropped == true,
                            aboveInk = image?.aboveInk == true,
                            canPaste = clipImage != null || clipText != null,
                            style = TextBoxStyle(
                                font = text?.font ?: toolState.textFont,
                                bold = text?.bold ?: toolState.textBold,
                                italic = text?.italic ?: toolState.textItalic,
                                align = text?.align ?: toolState.textAlign,
                                backgroundArgb = text?.backgroundArgb ?: toolState.textBackgroundArgb,
                                borderArgb = text?.borderArgb ?: toolState.textBorderArgb,
                                cornerRadius = text?.cornerRadius ?: toolState.textCornerRadius
                            ),
                            onCrop = {
                                cropping = true
                                docView?.beginCrop(chosen.page, chosen.id)
                            },
                            onCropDone = {
                                cropping = false
                                docView?.applyCrop()
                            },
                            onCropReset = { docView?.resetCrop() },
                            onCropCancel = {
                                cropping = false
                                docView?.cancelCrop()
                            },
                            onDelete = {
                                if (chosen.kind == SelectionKind.TEXT) viewModel.removeText(chosen.page, chosen.id)
                                else viewModel.removeImage(chosen.page, chosen.id)
                                docView?.deselect()
                            },
                            onCut = {
                                if (chosen.kind == SelectionKind.TEXT && text != null) clipText = text
                                if (chosen.kind == SelectionKind.IMAGE && image != null) clipImage = image
                                if (chosen.kind == SelectionKind.TEXT) viewModel.removeText(chosen.page, chosen.id)
                                else viewModel.removeImage(chosen.page, chosen.id)
                                docView?.deselect()
                            },
                            onCopy = {
                                if (chosen.kind == SelectionKind.TEXT && text != null) clipText = text
                                if (chosen.kind == SelectionKind.IMAGE && image != null) clipImage = image
                            },
                            onDuplicate = {
                                if (text != null) {
                                    val copy = text.copy(
                                        id = java.util.UUID.randomUUID().toString(),
                                        x = (text.x + 0.03f).coerceIn(0f, max(0f, 1f - text.width)),
                                        y = (text.y + 0.02f).coerceIn(0f, 1f)
                                    )
                                    viewModel.addText(chosen.page, copy)
                                    selectPage = chosen.page
                                    selectId = copy.id
                                    selectNonce++
                                } else if (image != null) {
                                    val copy = image.copy(
                                        id = java.util.UUID.randomUUID().toString(),
                                        x = (image.x + 0.03f).coerceIn(-0.5f, 1f),
                                        y = (image.y + 0.02f).coerceIn(-0.2f, 1f)
                                    )
                                    viewModel.addImage(chosen.page, copy)
                                    selectPage = chosen.page
                                    selectId = copy.id
                                    selectNonce++
                                }
                            },
                            onPaste = {
                                pasteElement(
                                    viewModel = viewModel,
                                    page = chosen.page,
                                    image = clipImage,
                                    text = clipText,
                                    onPasted = { page, kind, id ->
                                        selectPage = page
                                        selectId = id
                                        selectNonce++
                                    }
                                )
                            },
                            onArrange = { action ->
                                if (chosen.kind == SelectionKind.TEXT) {
                                    val list = pages[chosen.page]?.texts.orEmpty()
                                    viewModel.setTexts(chosen.page, reorder(list, chosen.id, action) { it.id })
                                } else {
                                    val list = pages[chosen.page]?.images.orEmpty()
                                    val moved = reorder(list, chosen.id, action) { it.id }
                                    val atFront = moved.lastOrNull()?.id == chosen.id
                                    val atBack = moved.firstOrNull()?.id == chosen.id
                                    viewModel.setImages(
                                        chosen.page,
                                        moved.map {
                                            when {
                                                it.id != chosen.id -> it
                                                action == 0 -> it.copy(aboveInk = true)
                                                action == 3 -> it.copy(aboveInk = false)
                                                action == 1 && atFront -> it.copy(aboveInk = true)
                                                action == 2 && atBack -> it.copy(aboveInk = false)
                                                else -> it
                                            }
                                        }
                                    )
                                }
                                selectionTick++
                            },
                            onFlipH = { image?.let { viewModel.updateImage(chosen.page, it.copy(flipH = !it.flipH)) } },
                            onFlipV = { image?.let { viewModel.updateImage(chosen.page, it.copy(flipV = !it.flipV)) } },
                            onTurn90 = {
                                image?.let {
                                    viewModel.updateImage(
                                        chosen.page,
                                        it.copy(rotation = (it.rotation + 90f) % 360f)
                                    )
                                }
                            },
                            onLayer = { above ->
                                image?.let { viewModel.updateImage(chosen.page, it.copy(aboveInk = above)) }
                            },
                            onFullImage = {
                                image?.let {
                                    viewModel.updateImage(
                                        chosen.page,
                                        it.copy(cropLeft = 0f, cropTop = 0f, cropRight = 0f, cropBottom = 0f)
                                    )
                                }
                            },
                            onStyle = { style ->
                                viewModel.updateTool { tool ->
                                    tool.copy(
                                        textFont = style.font,
                                        textBold = style.bold,
                                        textItalic = style.italic,
                                        textAlign = style.align,
                                        textBackgroundArgb = style.backgroundArgb,
                                        textBorderArgb = style.borderArgb,
                                        textCornerRadius = style.cornerRadius
                                    )
                                }
                                text?.let {
                                    viewModel.updateText(
                                        chosen.page,
                                        it.copy(
                                            font = style.font,
                                            bold = style.bold,
                                            italic = style.italic,
                                            align = style.align,
                                            backgroundArgb = style.backgroundArgb,
                                            borderArgb = style.borderArgb,
                                            cornerRadius = style.cornerRadius
                                        )
                                    )
                                }
                                selectionTick++
                            }
                        )
                    }
                }
            }

            // A cut or copied element stays within reach until it is pasted or cleared.
            if (selection == null && (clipImage != null || clipText != null)) {
                val chipAnchor = Rect(
                    docOrigin.x + containerSize.width / 2f,
                    docOrigin.y + insetTop.toFloat(),
                    docOrigin.x + containerSize.width / 2f,
                    docOrigin.y + insetTop.toFloat()
                )
                GlassPopup(anchor = chipAnchor, passThrough = true, onDismiss = {}) {
                    PasteChip(
                        onPaste = {
                            pasteElement(
                                viewModel = viewModel,
                                page = activePage,
                                image = clipImage,
                                text = clipText,
                                onPasted = { page, kind, id ->
                                    selectPage = page
                                    selectId = id
                                    selectNonce++
                                }
                            )
                        },
                        onClear = {
                            clipImage = null
                            clipText = null
                        }
                    )
                }
            }


            val editor = textEditor
            if (editor != null) {
                // Reading the tick makes the box follow the page when it scrolls or zooms.
                @Suppress("UNUSED_VARIABLE") val follow = viewportTick
                val live = editor.existing?.let { e -> pages[editor.page]?.texts?.firstOrNull { it.id == e.id } ?: e }
                val nx = live?.x ?: editor.x.coerceIn(0f, 0.8f)
                val ny = live?.y ?: editor.y.coerceIn(0f, 0.98f)
                val nw = live?.width ?: minOf(0.5f, 1f - nx - 0.02f)
                val frame = docView?.textScreenFrame(editor.page, nx, ny, nw, live?.size ?: toolState.textSize)
                if (frame != null) {
                    InlineTextEditor(
                        frame = frame,
                        text = editText,
                        colorArgb = live?.colorArgb ?: toolState.textColorArgb,
                        rotation = live?.rotation ?: 0f,
                        font = live?.font ?: toolState.textFont,
                        bold = live?.bold ?: toolState.textBold,
                        italic = live?.italic ?: toolState.textItalic,
                        align = live?.align ?: toolState.textAlign,
                        backgroundArgb = live?.backgroundArgb ?: toolState.textBackgroundArgb,
                        onTextChange = { typed ->
                            editText = typed
                            val ed = textEditor
                            if (ed != null && ed.existing == null) {
                                val text = typed.trim()
                                val id = draftTextId
                                if (id == null) {
                                    if (text.isNotEmpty()) {
                                        val box = newTextBox(ed, text)
                                        viewModel.addText(ed.page, box)
                                        draftTextId = box.id
                                    }
                                } else {
                                    val current = pages[ed.page]?.texts?.firstOrNull { it.id == id }
                                    if (current != null) viewModel.updateText(ed.page, current.copy(text = text))
                                }
                            }
                        },
                        onDone = { commitInlineText() },
                        onDelete = editor.existing?.let { e ->
                            {
                                viewModel.removeText(editor.page, e.id)
                                textEditor = null
                            }
                        }
                    )
                }
            }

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

            // Where the toolbar will land when released.
            val target = dragTarget
            if (dragging && target != null) {
                val marker = Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                when (target) {
                    ToolbarEdge.TOP -> Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(6.dp).then(marker))
                    ToolbarEdge.BOTTOM -> Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(6.dp).then(marker))
                    ToolbarEdge.LEFT -> Box(Modifier.align(AbsoluteAlignment.CenterLeft).fillMaxHeight().width(6.dp).then(marker))
                    ToolbarEdge.RIGHT -> Box(Modifier.align(AbsoluteAlignment.CenterRight).fillMaxHeight().width(6.dp).then(marker))
                }
            }

            AnimatedVisibility(
                visible = showTabs,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                FileTabsBar(
                    tabs = fileTabs,
                    activeId = documentId,
                    compact = wideLandscape,
                    roundBottom = edge != ToolbarEdge.TOP,
                    onSelect = { id ->
                        if (id != documentId) {
                            viewModel.flush()
                            onSwitchDocument(id)
                        }
                    },
                    onReorder = { ids -> scope.launch { settings.setOpenTabOrder(ids) } },
                    onClose = { id ->
                        scope.launch {
                            val ids = openTabIds
                            val index = ids.indexOf(id)
                            settings.removeOpenTab(id)
                            PdfSourceCache.remove(id)
                            if (id == documentId) {
                                val remaining = ids.filter { it != id }
                                val next = remaining.getOrNull(index.coerceIn(0, max(0, remaining.size - 1)))
                                viewModel.flush()
                                if (next != null) onSwitchDocument(next) else onBack()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { tabsBottomPx = it.boundsInRoot().bottom.roundToInt() }
                )
            }

            val enter: EnterTransition = when (edge) {
                ToolbarEdge.TOP -> slideInVertically { -it } + fadeIn()
                ToolbarEdge.BOTTOM -> slideInVertically { it } + fadeIn()
                ToolbarEdge.LEFT -> slideInHorizontally { -it } + fadeIn()
                ToolbarEdge.RIGHT -> slideInHorizontally { it } + fadeIn()
            }
            val exit: ExitTransition = when (edge) {
                ToolbarEdge.TOP -> slideOutVertically { -it } + fadeOut()
                ToolbarEdge.BOTTOM -> slideOutVertically { it } + fadeOut()
                ToolbarEdge.LEFT -> slideOutHorizontally { -it } + fadeOut()
                ToolbarEdge.RIGHT -> slideOutHorizontally { it } + fadeOut()
            }
            // The tab bar is measured in the orientation it was drawn in. After a rotation that
            // measurement belongs to the old screen, and a stale one can push a side-docked bar
            // past the bottom of the new one, which is how it ended up outside the screen.
            val tabsRoom = with(density) { (containerSize.height * 0.25f).toDp() }
            val tabsPad = if (showTabs && tabsBottomPx > 0) {
                with(density) { tabsBottomPx.toDp() }.coerceAtMost(tabsRoom)
            } else {
                0.dp
            }
            val dockModifier = when (edge) {
                ToolbarEdge.TOP -> Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = tabsPad)
                ToolbarEdge.BOTTOM -> Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                // Same edge and same side placement as before; the fit pass below keeps the
                // whole box inside the screen after a rotation.
                ToolbarEdge.LEFT -> Modifier.align(AbsoluteAlignment.CenterLeft).fillMaxHeight().padding(top = tabsPad)
                ToolbarEdge.RIGHT -> Modifier.align(AbsoluteAlignment.CenterRight).fillMaxHeight().padding(top = tabsPad)
            }

            AnimatedVisibility(
                visible = chromeVisible,
                modifier = dockModifier.absoluteOffset {
                    IntOffset(
                        dragOffset.x.roundToInt() + fitOffset.x,
                        dragOffset.y.roundToInt() + fitOffset.y
                    )
                },
                enter = enter,
                exit = exit
            ) {
                Box(
                    modifier = Modifier.onGloballyPositioned {
                        if (!dragging) {
                            dockBounds = it.boundsInRoot()
                            dockBoundsEdge = edge
                            dockBoundsSize = containerSize
                            // Keep the whole box inside the screen. The correction is worked out
                            // from where the edge would put the bar, with the correction removed
                            // again, so it is an absolute answer rather than a running total: a
                            // correction that was needed for one frame can never be carried into
                            // the next one and leave the bar parked past the edge.
                            val r = it.boundsInRoot()
                            val w = containerSize.width
                            val h = containerSize.height
                            if (w > 0 && h > 0) {
                                val naturalLeft = r.left - fitOffset.x
                                val naturalRight = r.right - fitOffset.x
                                val naturalTop = r.top - fitOffset.y
                                val naturalBottom = r.bottom - fitOffset.y
                                var dx = 0f
                                var dy = 0f
                                if (r.width > w) {
                                    dx = -naturalLeft
                                } else if (naturalRight > w) {
                                    dx = w - naturalRight
                                } else if (naturalLeft < 0f) {
                                    dx = -naturalLeft
                                }
                                if (r.height > h) {
                                    dy = -naturalTop
                                } else if (naturalBottom > h) {
                                    dy = h - naturalBottom
                                } else if (naturalTop < 0f) {
                                    dy = -naturalTop
                                }
                                val next = IntOffset(dx.roundToInt(), dy.roundToInt())
                                if (next != fitOffset) fitOffset = next
                            }
                        }
                    }
                ) {
                    CompactToolbar(
                        edge = edge,
                        pageLabel = stringResource(R.string.page_indicator, currentPage + 1, pageCount),
                        onPageClick = { if (pageCount > 0) showPages = true },
                        canUndo = activeState?.canUndo == true,
                        canRedo = activeState?.canRedo == true,
                        toolState = toolState,
                        highlightedTool = temporaryTool ?: toolState.mode,
                        onBack = onBack,
                        onUndo = { viewModel.undo(activePage) },
                        onRedo = { viewModel.redo(activePage) },
                        onToolSelected = { mode -> viewModel.setToolMode(mode) },
                        onToolUpdate = { transform ->
                            val before = toolState
                            val after = transform(before)
                            viewModel.updateTool(transform)
                            val selection = selectedText
                            if (selection != null &&
                                (after.textColorArgb != before.textColorArgb || after.textSize != before.textSize)
                            ) {
                                pages[selection.first]?.texts?.firstOrNull { it.id == selection.second }?.let { text ->
                                    viewModel.updateText(
                                        selection.first,
                                        text.copy(colorArgb = after.textColorArgb, size = after.textSize)
                                    )
                                }
                            }
                        },
                        onOpenRecordings = {
                            app.recorder.refresh()
                            showRecordings = true
                        },
                        onExport = {
                            val name = (document?.title ?: "document").replace(Regex("[\\\\/:*?\"<>|]"), "_")
                            exportLauncher.launch("$name-annotated.pdf")
                        },
                        onClearPage = { confirmClear = true },
                        onTogglePalm = { viewModel.updateTool { it.copy(palmRejection = !it.palmRejection) } },
                        onHideToolbars = { chromeVisible = false },
                        onDragStart = {
                            dragging = true
                            dragTarget = edge
                        },
                        onDrag = { delta, rootPosition ->
                            dragOffset += delta
                            dragTarget = nearestEdge(rootPosition, containerSize)
                        },
                        onDragEnd = {
                            val landing = dragTarget ?: edge
                            dragging = false
                            dragOffset = Offset.Zero
                            dragTarget = null
                            if (landing != edge) scope.launch { settings.setToolbarEdge(landing) }
                        },
                        modifier = if (verticalBar) Modifier.fillMaxHeight() else Modifier.fillMaxWidth()
                    )
                }
            }

            // Floating audio controller (Telegram recording or any audio playing on the phone).
            RecordingBarOverlay(containerSize)

            // Customizable quick tools, draggable anywhere.
            if (toolState.quickBarVisible && quickSlots.isNotEmpty()) {
                QuickToolsBar(
                    slots = quickSlots,
                    toolState = toolState,
                    onSlotClick = { index -> viewModel.updateTool { it.withSlot(quickSlots[index]) } },
                    onSlotLongClick = { index, bounds ->
                        editingSlotBounds = bounds
                        editingSlot = index
                    },
                    onAddSlot = {
                        if (quickSlots.size < MAX_QUICK_SLOTS) {
                            val list = quickSlots + toolState.toSlot()
                            scope.launch { settings.setQuickSlots(list) }
                            editingSlot = list.lastIndex
                        }
                    },
                    onDrag = { delta ->
                        val current = quickOffset ?: Offset.Zero
                        val maxX = max(0, containerSize.width - quickSize.width).toFloat()
                        val maxY = max(0, containerSize.height - quickSize.height).toFloat()
                        quickOffset = Offset(
                            (current.x + delta.x).coerceIn(0f, maxX),
                            (current.y + delta.y).coerceIn(0f, maxY)
                        )
                    },
                    onDragEnd = {
                        val current = quickOffset
                        if (current != null) {
                            val spanX = max(1, containerSize.width - quickSize.width).toFloat()
                            val spanY = max(1, containerSize.height - quickSize.height).toFloat()
                            scope.launch { settings.setQuickBarPosition(current.x / spanX, current.y / spanY) }
                        }
                    },
                    modifier = Modifier
                        .align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset {
                            val position = quickOffset ?: Offset.Zero
                            IntOffset(position.x.roundToInt(), position.y.roundToInt())
                        }
                        .onSizeChanged { quickSize = it }
                        .graphicsLayer { alpha = if (quickOffset == null) 0f else 1f }
                )
            }

            // Small button that brings the toolbar back when it is hidden.
            val showButtonAlignment = when (edge) {
                ToolbarEdge.TOP -> AbsoluteAlignment.TopRight
                ToolbarEdge.BOTTOM -> AbsoluteAlignment.BottomRight
                ToolbarEdge.LEFT -> AbsoluteAlignment.TopLeft
                ToolbarEdge.RIGHT -> AbsoluteAlignment.TopRight
            }
            AnimatedVisibility(
                visible = !chromeVisible,
                modifier = Modifier
                    .align(showButtonAlignment)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(10.dp),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                GlassSurface(shape = CircleShape) {
                    IconButton(onClick = { chromeVisible = true }) {
                        Icon(
                            imageVector = when (edge) {
                                ToolbarEdge.TOP -> Icons.Rounded.KeyboardArrowDown
                                ToolbarEdge.BOTTOM -> Icons.Rounded.KeyboardArrowUp
                                ToolbarEdge.LEFT -> Icons.Rounded.ChevronRight
                                ToolbarEdge.RIGHT -> Icons.Rounded.ChevronLeft
                            },
                            contentDescription = stringResource(R.string.show_toolbars)
                        )
                    }
                }
            }
            // Page panel: thumbnails over the document. The scrim takes the taps, so nothing is drawn
            // on the page behind the panel, and tapping beside the panel closes it.
            AnimatedVisibility(
                visible = showPages,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.16f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { closePages() }
                )
            }
            val panelOnRight = edge != ToolbarEdge.RIGHT
            AnimatedVisibility(
                visible = showPages,
                modifier = Modifier.align(
                    if (panelOnRight) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft
                ),
                enter = slideInHorizontally { if (panelOnRight) it else -it } + fadeIn(),
                exit = slideOutHorizontally { if (panelOnRight) it else -it } + fadeOut()
            ) {
                PagePanel(
                    source = source,
                    pageCount = pageCount,
                    currentPage = activePage,
                    selected = selectedPages,
                    expanded = pagesExpanded,
                    clipboardCount = clipboardCount,
                    cacheKey = "$documentId:$appliedLayoutToken:$pageCount",
                    documentKey = documentId.toString(),
                    layoutToken = appliedLayoutToken,
                    thumbDirty = thumbDirty,
                    onPageAnnotations = { page -> viewModel.annotationsFor(page) },
                    onThumbDrawn = { page -> viewModel.clearThumbDirty(page) },
                    bookmarkColors = bookmarkColors,
                    onBookmarks = { page -> bookmarkPage = page },
                    onShowBookmarks = { showBookmarks = true },
                    onExpandedChange = { pagesExpanded = it },
                    onClose = { closePages() },
                    onJump = { page ->
                        jumpPage = page
                        jumpNonce++
                        closePages()
                    },
                    onSelectionChange = { selectedPages = it },
                    onReorder = { order, focus ->
                        scope.launch { viewModel.reorderPages(order, focus) }
                    },
                    onDeletePages = { pages -> pendingDelete = pages },
                    onCutPages = { pages -> runCut(pages) },
                    onCopyPages = { pages -> runCopy(pages) },
                    onPasteAfter = { page -> startInsert(InsertKind.PASTE, page) },
                    onInsertPdfAfter = { page -> startInsert(InsertKind.PDF, page) },
                    onInsertStudyPageAfter = { page -> startInsert(InsertKind.STUDY, page) },
                    onInsertImageAfter = { page -> startInsert(InsertKind.IMAGE, page) },
                    modifier = Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(8.dp)
                )
            }
        }
    }

    editingSlot?.let { index ->
        if (index in quickSlots.indices) {
            QuickSlotDialog(
                slot = quickSlots[index],
                currentTool = toolState.toSlot(),
                toolState = toolState,
                onToolUpdate = { update -> viewModel.updateTool(update) },
                onDismiss = { editingSlot = null },
                onSave = { updated ->
                    val list = quickSlots.toMutableList()
                    list[index] = updated
                    scope.launch { settings.setQuickSlots(list) }
                    // Keep the edited tool selected, so it does not need another tap after saving.
                    viewModel.updateTool { it.withSlot(updated) }
                    editingSlot = null
                },
                anchor = editingSlotBounds,
                onDelete = if (quickSlots.size > 1) {
                    {
                        val list = quickSlots.toMutableList()
                        list.removeAt(index)
                        scope.launch { settings.setQuickSlots(list) }
                        editingSlot = null
                    }
                } else null
            )
        }
    }

    if (showRecordings) {
        RecordingsDialog(
            recordings = savedRecordings,
            currentPath = loadedRecording?.path,
            onSelect = { info ->
                app.recorder.play(info)
                showRecordings = false
            },
            onDelete = { info -> app.recorder.delete(info) },
            onRename = { info, name -> app.recorder.rename(info, name) },
            onDismiss = { showRecordings = false }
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

    if (pendingDelete.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingDelete = emptySet() },
            title = { Text(stringResource(R.string.pages_delete_title)) },
            text = { Text(stringResource(R.string.pages_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    val pages = pendingDelete
                    pendingDelete = emptySet()
                    scope.launch {
                        val done = viewModel.deletePages(pages)
                        if (done) selectedPages = emptySet()
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(if (done) R.string.pages_deleted else R.string.page_op_failed),
                            actionLabel = if (done) context.getString(R.string.undo) else null,
                            withDismissAction = done,
                            duration = SnackbarDuration.Long
                        )
                        if (done && result == SnackbarResult.ActionPerformed) {
                            viewModel.undoPageChange()
                            snackbarHostState.showSnackbar(context.getString(R.string.pages_restored))
                        }
                    }
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = emptySet() }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showStudyPages) {
        StudyPageDialog(
            onDismiss = { showStudyPages = false },
            onPick = { style, landscape, paper, params ->
                showStudyPages = false
                val at = pendingStudyAt
                val anchorSize = source?.pageSize(at.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
                // A new page follows the size of the page it goes next to, and the picker decides which
                // way round it is, so a landscape page sits in a portrait document and the other way round.
                val longSide = anchorSize?.let { maxOf(it.width, it.height) } ?: 842f
                val shortSide = anchorSize?.let { minOf(it.width, it.height) } ?: 595f
                val widthPt = if (landscape) longSide else shortSide
                val heightPt = if (landscape) shortSide else longSide
                // A template made from a picture or a PDF page is as big as its own page, not as the picker's.
                val own = com.studynotes.app.pdf.template.TemplateLibrary.ownSize(style)
                val pageWidthPt = own?.first ?: widthPt
                val pageHeightPt = own?.second ?: heightPt
                scope.launch {
                    val done = viewModel.insertStudyPageAt(at, style, pageWidthPt, pageHeightPt, paper, params, source, docView?.baseRenderWidth ?: 0)
                    if (done) selectedPages = emptySet()
                    snackbarHostState.showSnackbar(
                        context.getString(if (done) R.string.pages_inserted_study else R.string.page_op_failed)
                    )
                }
            }
        )
    }

    val markedPage = bookmarkPage
    if (markedPage != null) {
        PageBookmarksDialog(
            page = markedPage,
            categories = bookmarkCategories,
            marked = pageBookmarks[markedPage].orEmpty(),
            onToggle = { categoryId -> viewModel.toggleBookmark(markedPage, categoryId) },
            onAddCategory = { name, color -> viewModel.addBookmarkCategory(name, color) },
            onDeleteCategory = { id -> viewModel.deleteBookmarkCategory(id) },
            onDismiss = { bookmarkPage = null }
        )
    }

    if (showBookmarks) {
        BookmarksListDialog(
            marks = pageBookmarks,
            categories = bookmarkCategories,
            onJump = { page ->
                showBookmarks = false
                jumpPage = page
                jumpNonce++
                closePages()
            },
            onDismiss = { showBookmarks = false }
        )
    }

    val ask = askInsert
    if (ask != null) {
        InsertPositionDialog(
            title = when (ask) {
                InsertKind.PASTE -> R.string.page_menu_paste
                InsertKind.PDF -> R.string.page_menu_add_pdf
                InsertKind.STUDY -> R.string.page_menu_add_study
                InsertKind.IMAGE -> R.string.page_menu_add_image
            },
            onDismiss = { askInsert = null },
            onPick = { before ->
                askInsert = null
                val at = if (before) 0 else 1
                when (ask) {
                    InsertKind.PASTE -> runPasteAt(at)
                    InsertKind.PDF -> {
                        pendingPdfAt = at
                        pdfPicker.launch(arrayOf("application/pdf"))
                    }
                    InsertKind.STUDY -> {
                        pendingStudyAt = at
                        showStudyPages = true
                    }
                    InsertKind.IMAGE -> {
                        pendingImageAt = at
                        pageImagePicker.launch(IMAGE_PAGE_TYPES)
                    }
                }
            }
        )
    }

    val imagePageUri = pendingImageUri
    if (imagePageUri != null) {
        ImagePageOrientationDialog(
            onDismiss = { pendingImageUri = null },
            onPick = { landscape ->
                pendingImageUri = null
                insertImagePage(imagePageUri, landscape)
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

/** The screen border closest to [point]. */
private fun nearestEdge(point: Offset, size: IntSize): ToolbarEdge {
    val toTop = point.y
    val toBottom = size.height - point.y
    val toLeft = point.x
    val toRight = size.width - point.x
    val nearest = minOf(minOf(toTop, toBottom), minOf(toLeft, toRight))
    return when (nearest) {
        toTop -> ToolbarEdge.TOP
        toBottom -> ToolbarEdge.BOTTOM
        toLeft -> ToolbarEdge.LEFT
        else -> ToolbarEdge.RIGHT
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


/**
 * A text box typed straight on the page, in the place where the text will be. Small buttons under it
 * finish or delete it. Tapping elsewhere on the page also finishes it.
 */
@Composable
private fun InlineTextEditor(
    frame: FloatArray,
    text: String,
    colorArgb: Int,
    rotation: Float = 0f,
    font: Int = 0,
    bold: Boolean = false,
    italic: Boolean = false,
    align: Int = 0,
    backgroundArgb: Int = 0,
    onTextChange: (String) -> Unit,
    onDone: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    val fontSize = with(density) { frame[3].coerceAtLeast(6f).toSp() }
    val widthDp = with(density) { frame[2].coerceAtLeast(40f).toDp() }
    val blue = Color(0xFF2979FF)
    val family = when (font) {
        1 -> FontFamily.Serif
        2 -> FontFamily.Monospace
        3 -> FontFamily.Cursive
        else -> FontFamily.SansSerif
    }
    Column(
        Modifier
            .absoluteOffset { IntOffset(frame[0].roundToInt(), frame[1].roundToInt()) }
            .width(widthDp)
            // Typing into a turned box happens in a turned editor, so the text lands where it looks.
            .graphicsLayer { rotationZ = rotation }
    ) {
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            textStyle = TextStyle(
                color = Color(colorArgb or (0xFF shl 24)),
                fontSize = fontSize,
                lineHeight = fontSize * 1.15f,
                fontFamily = family,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                textAlign = when (align) {
                    1 -> TextAlign.Center
                    2 -> TextAlign.End
                    else -> TextAlign.Start
                }
            ),
            cursorBrush = SolidColor(blue),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, blue)
                .background(
                    if (backgroundArgb != 0) Color(backgroundArgb)
                    else Color.White.copy(alpha = 0.35f)
                )
                .focusRequester(focusRequester)
        )
        Row(Modifier.padding(top = 4.dp)) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(blue)
                    .clickable(onClick = onDone),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.save), tint = Color.White)
            }
            if (onDelete != null) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE53935))
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.delete), tint = Color.White)
                }
            }
        }
    }
}

/**
 * A copy of [id] moved by [action] (0 front, 1 forward, 2 backward, 3 back) in the list it belongs
 * to. Order in the list is the order on the page, so this is the whole of arranging.
 */
private fun <T> reorder(list: List<T>, id: String, action: Int, idOf: (T) -> String): List<T> {
    val index = list.indexOfFirst { idOf(it) == id }
    if (index < 0) return list
    val target = when (action) {
        0 -> list.lastIndex
        3 -> 0
        1 -> (index + 1).coerceAtMost(list.lastIndex)
        else -> (index - 1).coerceAtLeast(0)
    }
    if (target == index) return list
    val mutable = list.toMutableList()
    val item = mutable.removeAt(index)
    mutable.add(target, item)
    return mutable
}

/** Drops a cut or copied element onto [page], a little off where it came from, and reports its id. */
private fun pasteElement(
    viewModel: ViewerViewModel,
    page: Int,
    image: ImageData?,
    text: TextData?,
    onPasted: (Int, Int, String) -> Unit
) {
    when {
        text != null -> {
            val copy = text.copy(
                id = java.util.UUID.randomUUID().toString(),
                x = (text.x + 0.03f).coerceIn(0f, max(0f, 1f - text.width)),
                y = (text.y + 0.02f).coerceIn(0f, 1f)
            )
            viewModel.addText(page, copy)
            onPasted(page, SelectionKind.TEXT, copy.id)
        }
        image != null -> {
            val copy = image.copy(
                id = java.util.UUID.randomUUID().toString(),
                x = (image.x + 0.03f).coerceIn(-0.5f, 1f),
                y = (image.y + 0.02f).coerceIn(-0.2f, 1f)
            )
            viewModel.addImage(page, copy)
            onPasted(page, SelectionKind.IMAGE, copy.id)
        }
    }
}
