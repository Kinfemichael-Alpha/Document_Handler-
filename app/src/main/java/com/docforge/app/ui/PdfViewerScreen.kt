package com.docforge.app.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import java.io.File
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Search
import com.docforge.app.ui.design.ModeToggle
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.CompositionLocalProvider
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationHistoryStore
import com.docforge.app.annotations.AnnotationStore
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.Calibration
import com.docforge.app.annotations.DimensionKind
import com.docforge.app.annotations.MeasureKind
import com.docforge.app.annotations.MeasureMath
import com.docforge.app.annotations.MeasureUnit
import com.docforge.app.annotations.NormPoint
import com.docforge.app.annotations.StampItem
import com.docforge.app.annotations.StampLibrary
import com.docforge.app.annotations.Stamps
import com.docforge.app.data.MeasureStore
import com.docforge.app.data.TabStore
import com.docforge.app.pdf.BookmarkNode
import com.docforge.app.pdf.BookmarkTools
import kotlin.math.hypot
import com.docforge.app.annotations.SignatureAnnotation
import com.docforge.app.annotations.SignatureItem
import com.docforge.app.annotations.PageText
import com.docforge.app.data.AppSettings
import com.docforge.app.data.DocumentInfo
import com.docforge.app.data.DocumentRepository
import com.docforge.app.pdf.SearchTools
import com.docforge.app.pdf.SearchableDocument
import com.docforge.app.pdf.TextSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_ZOOM = 2.5f
private const val MAX_TEXTURE_WIDTH = 2048f
private const val PAGE_ASPECT = 0.707f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    uri: Uri,
    title: String,
    onBack: () -> Unit,
    onSwitchDocument: (Uri, String) -> Unit = { _, _ -> },
    onOpenBookmarks: () -> Unit = {},
    onOpenTool: (String) -> Unit = {},
    onQuickAccess: () -> Unit = {}
) {
    val context = LocalContext.current
    val pfd = remember(uri) { runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() }
    val renderer = remember(pfd) { pfd?.let { runCatching { PdfRenderer(it) }.getOrNull() } }

    DisposableEffect(renderer) {
        onDispose {
            renderer?.close()
            pfd?.close()
        }
    }

    BackHandler(onBack = onBack)

    if (renderer == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("This file cannot be opened.", color = MaterialTheme.colorScheme.error)
            }
        }
    } else {
        ViewerContent(
            renderer = renderer,
            uri = uri,
            title = title,
                                    onBack = onBack,
                        onSwitchDocument = onSwitchDocument,
                        onOpenBookmarks = onOpenBookmarks,
                        onOpenTool = onOpenTool,
                        onQuickAccess = onQuickAccess
                    )
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ViewerContent(
    renderer: PdfRenderer,
    uri: Uri,
    title: String,
    onBack: () -> Unit,
    onSwitchDocument: (Uri, String) -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenTool: (String) -> Unit = {},
    onQuickAccess: () -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val screenWidthPx = (LocalConfiguration.current.screenWidthDp * LocalDensity.current.density).toInt()
    val count = renderer.pageCount
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val repo = remember { DocumentRepository(appContext) }
    val store = remember(uri) { AnnotationStore(appContext) }
    val settings = remember { AppSettings(appContext) }
    val historyStore = remember { AnnotationHistoryStore(appContext) }
    val editor = remember(uri) { AnnotationEditorState(store, uri.toString(), settings, historyStore) }

    // v9: workflow hooks (suggestions, voice, checkpoints).
    val sessionStore = remember { com.docforge.app.workflow.SessionStore(appContext) }
    val daoIndex = remember { com.docforge.app.data.SearchIndex.get(appContext).dao() }
    var showVoice by remember { mutableStateOf(false) }
    var suggestion by remember { mutableStateOf<com.docforge.app.workflow.Suggestion?>(null) }
    var suggestionHidden by remember { mutableStateOf(false) }

    // v8a: tabs, measurement scale and stamps.
    val tabStore = remember { TabStore(appContext) }
    var tabs by remember { mutableStateOf(tabStore.open(uri, title)) }
    val measureStore = remember { MeasureStore(appContext) }
    var calibration by remember(uri) { mutableStateOf(measureStore.load(uri.toString())) }
    var measureKind by remember { mutableStateOf(MeasureKind.DISTANCE) }
    var measureUnit by remember(uri) { mutableStateOf(calibration.unit) }
    var dimensionKind by remember { mutableStateOf(DimensionKind.ALIGNED) }
    var measureFinishTick by remember { mutableIntStateOf(0) }
    var measurePointCount by remember { mutableIntStateOf(0) }
    var pendingCalibrationPt by remember { mutableStateOf<Float?>(null) }
    var showCalibration by remember { mutableStateOf(false) }
    val stampLibrary = remember { StampLibrary(appContext) }
    var customStamps by remember { mutableStateOf(stampLibrary.custom()) }
    var showStampPicker by remember { mutableStateOf(false) }
    var pendingStampPoint by remember { mutableStateOf<NormPoint?>(null) }
    var showBookmarks by remember { mutableStateOf(false) }
    var bookmarkTree by remember { mutableStateOf<List<BookmarkNode>>(emptyList()) }
    val tabPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) onSwitchDocument(picked, documentName(appContext, picked))
    }

    val wide = LocalConfiguration.current.screenWidthDp >= 600
    var paged by rememberSaveable { mutableStateOf(false) }
    // On tablets (>= 600 dp) a paged view shows a two-page spread.
    val spread = paged && wide
    var rotation by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var renderZoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var showJump by remember { mutableStateOf(false) }
    var annotateMode by rememberSaveable { mutableStateOf(false) }
    var tool by remember { mutableStateOf(AnnotateTool.SELECT) }
    var activeStyle by remember {
        mutableStateOf(AnnotationStyleValue.from(Annotation.defaultStyleFor(AnnotationType.HIGHLIGHT)))
    }
    var showStyleSheet by remember { mutableStateOf(false) }
    var styleSheetForSelection by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var docInfo by remember { mutableStateOf<DocumentInfo?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var recentColors by remember { mutableStateOf(settings.recentColors()) }
    var editingTextId by remember { mutableStateOf<String?>(null) }
    var previewNoteId by remember { mutableStateOf<String?>(null) }
    var showSignaturePicker by remember { mutableStateOf(false) }
    var pendingSignature by remember { mutableStateOf<SignatureItem?>(null) }
    var showSearch by remember { mutableStateOf(false) }

    // v8b: per-document extras.
    val notesStore = remember { com.docforge.app.data.DocumentNotesStore(appContext) }
    val readingStore = remember { com.docforge.app.data.ReadingListStore(appContext) }
    val statsStore = remember { com.docforge.app.data.ReadingStatsStore(appContext) }
    val patternStore = remember { com.docforge.app.data.RedactionPatternStore(appContext) }
    val voiceStore = remember { com.docforge.app.data.VoiceProfileStore(appContext) }
    var detectedMeta by remember(uri) { mutableStateOf<com.docforge.app.pdf.DetectedMetadata?>(null) }
    var sensitiveData by remember(uri) { mutableStateOf("") }
    var onReadingList by remember(uri) { mutableStateOf(false) }
    var showVoiceProfiles by remember { mutableStateOf(false) }
    var voiceProfiles by remember { mutableStateOf(voiceStore.profiles()) }
    var profileName by remember { mutableStateOf("") }
    val acceptMetadataLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val meta = detectedMeta
        if (out != null && meta != null) {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        com.docforge.app.pdf.MetadataDetect.apply(
                            appContext, uri, out, meta.title.orEmpty(), meta.author.orEmpty()
                        )
                    }
                }
                snackbar.showSnackbar(result.fold({ "Metadata saved to a new copy." }, { "Failed: ${it.message}" }))
            }
        }
    }

    val listState = rememberLazyListState()
    val pagerState = rememberPagerState(pageCount = { if (paged && wide) (count + 1) / 2 else count })
    val current = if (paged) pagerState.currentPage * (if (spread) 2 else 1) else listState.firstVisibleItemIndex

    // One suggestion for this document, computed off the main thread.
    LaunchedEffect(uri) {
        suggestion = withContext(Dispatchers.IO) {
            runCatching {
                val indexed = daoIndex.get(uri.toString())
                val size = com.docforge.app.pdf.PdfIo.sizeOf(appContext, uri)
                com.docforge.app.workflow.SuggestionEngine(appContext).suggest(
                    com.docforge.app.workflow.SuggestionContext(
                        uri = uri.toString(),
                        name = title,
                        tags = indexed?.tags.orEmpty(),
                        pageCount = count,
                        sizeBytes = size,
                        hasTextLayer = !indexed?.text.isNullOrBlank(),
                        titleBlank = indexed?.name.isNullOrBlank() == true,
                        docType = indexed?.let {
                            com.docforge.app.smart.AutoTagger.analyze(it.text).tags.firstOrNull().orEmpty()
                        }.orEmpty()
                    )
                )
            }.getOrNull()
        }
    }

    // Auto-checkpoint every 30 seconds, so a crash never loses more than half a minute.
    LaunchedEffect(uri) {
        while (true) {
            delay(30_000)
            runCatching {
                sessionStore.saveCheckpoint(
                    uri.toString(), title, current,
                    "Page ${current + 1}, ${editor.items.size} annotation(s)",
                    "$current|${editor.items.size}"
                )
                sessionStore.remember(uri.toString(), title, current)
            }
        }
    }

    /** Scrolls to a page in either view mode, and to the right spread on a wide screen. */
    fun goToPage(index: Int) {
        val target = index.coerceIn(0, count - 1)
        scope.launch {
            if (paged) pagerState.scrollToPage(if (spread) target / 2 else target)
            else listState.scrollToItem(target)
        }
    }

    fun notify(message: String) {
        scope.launch { snackbar.showSnackbar(message, duration = SnackbarDuration.Short) }
    }

    fun chooseTool(newTool: AnnotateTool) {
        tool = newTool
        if (newTool != AnnotateTool.SELECT) editor.select(null)
        val type = newTool.type
        if (type != null) activeStyle = AnnotationStyleValue.from(Annotation.defaultStyleFor(type))
        // The signature tool opens the picker first; placement happens on the next page tap.
        if (newTool == AnnotateTool.SIGNATURE) showSignaturePicker = true
        // Stamps are chosen after the tap, so the box lands where the user pointed.
        if (newTool == AnnotateTool.STAMP) notify("Tap the page, then choose a stamp.")
        if (newTool == AnnotateTool.MEASURE) measurePointCount = 0
    }

    /** Places the chosen signature centered on a tap point and returns to the select tool. */
    fun placeSignature(pageIndex: Int, pageSize: Pair<Float, Float>, point: NormPoint) {
        val item = pendingSignature ?: return
        if (pageSize.first <= 0f || pageSize.second <= 0f) return
        val pageAspect = pageSize.first / pageSize.second
        val bounds = SignatureAnnotation.boundsAt(item, point, pageAspect)
        val ink = Annotation.defaultStyleFor(AnnotationType.SIGNATURE).color
        val annotation = SignatureAnnotation.create(item, pageIndex, bounds, ink)
        editor.add(annotation)
        pendingSignature = null
        tool = AnnotateTool.SELECT
    }

    fun sharePageImage() {
        scope.launch {
            val page = current
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    synchronized(renderer) {
                        renderer.openPage(page).use { rendered ->
                            val targetWidth = (rendered.width * 2).coerceIn(320, 2600)
                            val targetHeight = (rendered.height.toFloat() * targetWidth / rendered.width).toInt()
                            val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            rendered.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }.getOrNull()
            }
            if (bitmap == null) {
                snackbar.showSnackbar("Cannot render this page")
                return@launch
            }
            val file = File(appContext.cacheDir, "page_${page + 1}.png")
            withContext(Dispatchers.IO) {
                runCatching { file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            val shareUri = runCatching {
                androidx.core.content.FileProvider.getUriForFile(
                    appContext, "${appContext.packageName}.fileprovider", file
                )
            }.getOrNull()
            if (shareUri == null) {
                snackbar.showSnackbar("Cannot share this page")
                return@launch
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(Intent.createChooser(intent, "Share page")) }
                .onFailure { snackbar.showSnackbar("No app available to share") }
        }
    }

    fun sharePageText() {
        scope.launch {
            val pages = runCatching { repo.textLayout(uri) }.getOrNull()
            val page = pages?.firstOrNull { it.pageIndex == current }
            val body = page?.boxes?.joinToString(" ") { it.text }.orEmpty().trim()
            if (body.isBlank()) {
                snackbar.showSnackbar("No text on this page")
                return@launch
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, body)
            }
            runCatching { context.startActivity(Intent.createChooser(intent, "Share text")) }
                .onFailure { snackbar.showSnackbar("No app available to share") }
        }
    }

    fun sharePdf() {
        com.docforge.app.workflow.ActionRecorder.record(
            appContext, com.docforge.app.workflow.RecipeStepType.SHARE, "Share", uri.toString()
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share PDF")) }
            .onFailure { notify("No app available to share") }
    }

    LaunchedEffect(uri) {
        tabs = tabStore.open(uri, title)
    }

    LaunchedEffect(showBookmarks) {
        if (showBookmarks) {
            bookmarkTree = withContext(Dispatchers.IO) {
                runCatching { BookmarkTools.read(appContext, uri) }.getOrDefault(emptyList())
            }
        }
    }

    // Keyboard shortcuts for this viewer. Cleared when the viewer leaves.
    DisposableEffect(uri) {
        HotkeyBus.onFind = { showSearch = true }
        HotkeyBus.onUndo = { editor.undo() }
        HotkeyBus.onRedo = { editor.redo() }
        HotkeyBus.onBookmark = { showBookmarks = true }
        HotkeyBus.onSave = { editor.saveNow(); notify("Annotations saved.") }
        HotkeyBus.onPageDelta = { delta ->
            val target = (current + delta).coerceIn(0, count - 1)
            if (target != current) {
                goToPage(target)
                true
            } else {
                false
            }
        }
        HotkeyBus.onEscape = {
            if (annotateMode) {
                annotateMode = false
                editor.select(null)
                true
            } else {
                false
            }
        }
        onDispose { HotkeyBus.clear() }
    }

    // ------------------------------------------------------------ async data

    val pageSizes by produceState<List<Pair<Float, Float>>?>(null, renderer) {
        value = runCatching {
            withContext(Dispatchers.IO) {
                synchronized(renderer) {
                    (0 until renderer.pageCount).map { i ->
                        renderer.openPage(i).use { p -> p.width.toFloat() to p.height.toFloat() }
                    }
                }
            }
        }.getOrNull()
    }

    // Real text bounds for text-hugging annotations; loaded once in the background.
    val textLayout by produceState<List<PageText>?>(null, uri) {
        value = runCatching { repo.textLayout(uri) }.getOrNull()
    }

    // Searchable text is loaded only when the search dialog opens. OCR text wins when present.
    val searchDocument by produceState<SearchableDocument?>(null, uri, showSearch) {
        value = null
        if (showSearch) {
            value = withContext(Dispatchers.IO) { runCatching { SearchTools.load(appContext, uri) }.getOrNull() }
        }
    }

    // Read Aloud: lines come from the real text boxes, and TTS reads one line at a time.
    val reader = remember { SpeechReader(appContext) }
    val readUnits by produceState<List<ReadUnit>>(emptyList(), textLayout) {
        value = withContext(Dispatchers.Default) {
            textLayout?.let { ReadUnits.build(it) } ?: emptyList()
        }
    }
    var reading by remember { mutableStateOf(false) }
    var readIndex by remember { mutableIntStateOf(-1) }
    var speechRate by remember { mutableFloatStateOf(settings.speechRate) }
    // Reopen with the last voice profile used, if one was saved.
    LaunchedEffect(Unit) {
        voiceStore.active()?.let { profile ->
            speechRate = profile.rate
            reader.setRate(profile.rate)
            reader.setPitch(profile.pitch)
            if (profile.voice.isNotBlank()) reader.setVoice(profile.voice)
        }
    }
    val activeUnit = readUnits.getOrNull(readIndex)

    LaunchedEffect(reader, readUnits) {
        reader.onProblem = { message ->
            reading = false
            readIndex = -1
            notify(message)
        }
        reader.onFinished = {
            reading = false
            readIndex = -1
        }
        reader.onUnit = { index ->
            readIndex = index
            val unit = readUnits.getOrNull(index)
            if (unit != null) goToPage(unit.pageIndex)
        }
    }

    DisposableEffect(reader) {
        onDispose { reader.release() }
    }

    fun toggleReading() {
        if (reading) {
            reader.stop()
            reading = false
            readIndex = -1
            return
        }
        val start = readUnits.indexOfFirst { it.pageIndex >= current }
        if (start < 0) {
            notify(
                if (textLayout.isNullOrEmpty()) {
                    "No selectable text in this document. Run OCR first for scanned pages."
                } else {
                    "There is nothing left to read after this page."
                }
            )
            return
        }
        reading = true
        reader.setRate(speechRate)
        reader.start(readUnits, start)
    }

    LaunchedEffect(showInfo) {
        if (showInfo) {
            docInfo = null
            val loaded = runCatching { repo.documentInfo(uri, title) }.getOrNull()
            docInfo = loaded
            if (loaded != null) {
                detectedMeta = withContext(Dispatchers.IO) {
                    runCatching { com.docforge.app.pdf.MetadataDetect.detect(appContext, uri, loaded) }.getOrNull()
                }
            }
            sensitiveData = patternStore.foundFor(uri.toString())
            onReadingList = readingStore.load().any { it.uri == uri.toString() }
        }
    }

    // v8b: local reading statistics and reading-list progress.
    LaunchedEffect(uri) { statsStore.recordOpen() }
    LaunchedEffect(current, count) {
        if (count > 0) {
            statsStore.recordPage()
            if (readingStore.load().any { it.uri == uri.toString() }) {
                readingStore.progress(uri.toString(), current)
            }
        }
    }
    DisposableEffect(uri) {
        val started = System.currentTimeMillis()
        onDispose {
            statsStore.recordSeconds(((System.currentTimeMillis() - started) / 1000).toInt())
        }
    }

    // ------------------------------------------------------------ zoom / page sync

    LaunchedEffect(zoom) {
        if (zoom <= 1f) {
            panX = 0f
            panY = 0f
        }
        delay(200)
        renderZoom = zoom
    }

    LaunchedEffect(paged) {
        if (paged) {
            val fromList = listState.firstVisibleItemIndex
            pagerState.scrollToPage(if (wide) fromList / 2 else fromList)
        } else {
            listState.scrollToItem(pagerState.currentPage * (if (wide) 2 else 1))
        }
    }

    val renderScale = min(renderZoom, MAX_TEXTURE_WIDTH / screenWidthPx.toFloat())
    val renderWidth = (screenWidthPx * renderScale).roundToInt()
    val visualScale = zoom / renderScale

    // ------------------------------------------------------------ export actions

    val baseName = title.removeSuffix(".pdf").ifBlank { "document" }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { out ->
        if (out != null) {
            scope.launch {
                val result = runCatching {
                    repo.writeText(out, store.exportJson(uri.toString(), editor.items.toList()))
                }
                notify(if (result.isSuccess) "Annotations saved" else "Could not save annotations: ${result.exceptionOrNull()?.message}")
            }
        }
    }

    val exportCleanLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out != null) {
            scope.launch {
                val result = runCatching { repo.copyDocument(uri, out) }
                result.fold(
                    onSuccess = {
                        notify("Original PDF saved. Choose where to save the annotations file.")
                        exportJsonLauncher.launch("$baseName.annotations.json")
                    },
                    onFailure = { notify("Export failed: ${it.message}") }
                )
            }
        }
    }

    val exportFlattenLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out != null) {
            scope.launch {
                notify("Exporting flattened PDF…")
                val list = editor.items.toList()
                val result = runCatching { repo.flatten(uri, list, out) }
                notify(if (result.isSuccess) "Flattened PDF saved" else "Export failed: ${result.exceptionOrNull()?.message}")
            }
        }
    }

    // ------------------------------------------------------------ UI

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = true }) {
                        Icon(Icons.Filled.Search, contentDescription = "Find text")
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Find text") },
                                onClick = { showMenu = false; showSearch = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Voice command") },
                                onClick = { showMenu = false; showVoice = true }
                            )
                            DropdownMenuItem(
                                text = { Text(if (reading) "Stop reading aloud" else "Read aloud") },
                                onClick = { showMenu = false; toggleReading() }
                            )
                            DropdownMenuItem(
                                text = { Text("Document info") },
                                onClick = { showMenu = false; showInfo = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Share document") },
                                onClick = { showMenu = false; sharePdf() }
                            )
                            DropdownMenuItem(
                                text = { Text("Go to page") },
                                onClick = { showMenu = false; showJump = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Share page as image") },
                                onClick = { showMenu = false; sharePageImage() }
                            )
                            DropdownMenuItem(
                                text = { Text("Share page as text") },
                                onClick = { showMenu = false; sharePageText() }
                            )
                            DropdownMenuItem(
                                text = { Text("Add to reading list") },
                                onClick = {
                                    showMenu = false
                                    readingStore.add(uri, title, count)
                                    onReadingList = true
                                    notify("Added to your reading list.")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Voice profiles") },
                                onClick = { showMenu = false; showVoiceProfiles = true }
                            )
                            DropdownMenuItem(
                                text = { Text(if (paged) "Continuous view" else "Single page view") },
                                onClick = { showMenu = false; paged = !paged }
                            )
                            DropdownMenuItem(
                                text = { Text("Rotate") },
                                onClick = {
                                    showMenu = false
                                    rotation = (rotation + 1) % 4
                                    com.docforge.app.workflow.ActionRecorder.record(
                                        appContext,
                                        com.docforge.app.workflow.RecipeStepType.ROTATE,
                                        "Rotate view",
                                        uri.toString(),
                                        mapOf("degrees" to "90")
                                    )
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Export flattened PDF") },
                                onClick = {
                                    showMenu = false
                                    exportFlattenLauncher.launch("${baseName}_annotated.pdf")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Export clean (original + annotations)") },
                                onClick = {
                                    showMenu = false
                                    exportCleanLauncher.launch("$baseName.pdf")
                                }
                            )
                        }
                    }
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ModeToggle(
                    options = listOf("Read", "Annotate", "Edit"),
                    selectedIndex = if (annotateMode) 1 else 0,
                    onSelect = { index ->
                        when (index) {
                            0 -> {
                                annotateMode = false
                                editor.select(null)
                                pendingSignature = null
                            }
                            1 -> annotateMode = true
                            else -> onOpenTool(Routes.PAGES)
                        }
                    }
                )
                Text(
                    "${current + 1} / $count",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            }
        },
        bottomBar = {
            if (annotateMode) {
                val selected = editor.selected()
                Column {
                    if (tool == AnnotateTool.MEASURE) {
                        MeasureBar(
                            kind = measureKind,
                            unit = measureUnit,
                            calibration = calibration,
                            pointCount = measurePointCount,
                            onKindChange = { measureKind = it; measurePointCount = 0 },
                            onUnitChange = { measureUnit = it },
                            onFinish = { measureFinishTick++ },
                            onCancel = {
                                measureKind = MeasureKind.DISTANCE
                                measureFinishTick++
                                measurePointCount = 0
                            },
                            onCalibrate = {
                                measureKind = MeasureKind.CALIBRATION
                                measurePointCount = 0
                                notify("Tap two points on a length you know.")
                            }
                        )
                    }
                    if (tool == AnnotateTool.DIMENSION) {
                        DimensionKindChips(
                            selected = dimensionKind,
                            onSelect = { dimensionKind = it },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (tool == AnnotateTool.SELECT && selected != null) {
                        SelectionBar(
                            annotation = selected,
                            onDelete = { editor.deleteSelected() },
                            onDuplicate = { editor.duplicateSelected() },
                            onStyle = {
                                styleSheetForSelection = true
                                showStyleSheet = true
                            },
                            onEdit = if (selected.type == AnnotationType.TEXT_BOX ||
                                selected.type == AnnotationType.STICKY_NOTE ||
                                selected.type == AnnotationType.CALLOUT
                            ) {
                                { editingTextId = selected.id }
                            } else null,
                            onDeselect = { editor.select(null) }
                        )
                    } else {
                        ToolOptionsBar(
                            tool = tool,
                            style = activeStyle,
                            onStyleChange = { activeStyle = it },
                            onOpenMore = {
                                styleSheetForSelection = false
                                showStyleSheet = true
                            }
                        )
                    }
                    AnnotationToolbar(
                        tool = tool,
                        onToolChange = { chooseTool(it) },
                        canUndo = editor.canUndo,
                        canRedo = editor.canRedo,
                        onUndo = { editor.undo() },
                        onRedo = { editor.redo() },
                        onLayers = { showLayers = true }
                    )
                }
            } else {
                Column {
                    if (reading) {
                        ReadAloudBar(
                            speaking = reader.speaking,
                            paused = reader.paused,
                            rate = speechRate,
                            line = activeUnit?.text.orEmpty(),
                            onPause = { reader.pause() },
                            onResume = { reader.resume() },
                            onStop = {
                                reader.stop()
                                reading = false
                                readIndex = -1
                            },
                            onRateChange = { value ->
                                speechRate = value
                                settings.speechRate = value
                                reader.setRate(value)
                            }
                        )
                    }
                    ThumbnailStrip(renderer, count, current, rotation) { index -> goToPage(index) }
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val liveSuggestion = suggestion
            if (liveSuggestion != null && !suggestionHidden) {
                SuggestionBar(
                    suggestion = liveSuggestion,
                    onAccept = {
                        suggestionHidden = true
                        val quoted = Regex("\"([^\"]+)\"").find(liveSuggestion.text)?.groupValues?.getOrNull(1).orEmpty()
                        when (liveSuggestion.kind) {
                            com.docforge.app.workflow.SuggestionKind.TAG_INHERITANCE -> {
                                if (quoted.isNotBlank()) {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            daoIndex.get(uri.toString())?.let { indexed ->
                                                daoIndex.upsert(indexed.copy(tags = quoted))
                                            }
                                        }
                                        notify("Tagged as $quoted.")
                                    }
                                }
                            }
                            com.docforge.app.workflow.SuggestionKind.FOLDER_HABIT -> {
                                if (quoted.isNotBlank()) {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            daoIndex.get(uri.toString())?.let { indexed ->
                                                daoIndex.upsert(indexed.copy(folder = quoted))
                                            }
                                        }
                                        notify("Moved to $quoted.")
                                    }
                                }
                            }
                            com.docforge.app.workflow.SuggestionKind.COMPRESS_LARGE -> onOpenTool(Routes.COMPRESS)
                            com.docforge.app.workflow.SuggestionKind.OCR_SCANNED -> onOpenTool(Routes.OCR)
                            com.docforge.app.workflow.SuggestionKind.REPEAT_RECIPE -> onOpenTool(Routes.RECIPES)
                            else -> showInfo = true
                        }
                    },
                    onDismiss = {
                        suggestionHidden = true
                        com.docforge.app.workflow.SuggestionSettings(appContext).recordDismiss(liveSuggestion.kind)
                    },
                    onNever = {
                        suggestionHidden = true
                        com.docforge.app.workflow.SuggestionSettings(appContext).setEnabled(liveSuggestion.kind, false)
                    }
                )
            }
            ViewerTabStrip(
                tabs = tabs,
                activeUri = uri.toString(),
                onSelect = { tab -> onSwitchDocument(Uri.parse(tab.uri), tab.name) },
                onClose = { tab ->
                    tabs = tabStore.close(tab.uri)
                    if (tab.uri == uri.toString()) {
                        tabs.firstOrNull()?.let { next ->
                            onSwitchDocument(Uri.parse(next.uri), next.name)
                        }
                    }
                },
                onNew = { tabPicker.launch(arrayOf("application/pdf")) }
            )
            CompositionLocalProvider(
                LocalMeasureConfig provides MeasureConfig(
                    kind = measureKind,
                    dimensionKind = dimensionKind,
                    calibration = calibration,
                    unit = measureUnit,
                    finishTick = measureFinishTick,
                    onPoints = { measurePointCount = it },
                    onCommit = { editor.add(it) },
                    onCalibrate = { points ->
                        val pageSize = pageSizes?.getOrNull(current) ?: (595f to 842f)
                        val pagePoints = MeasureMath.toPagePoints(points, pageSize.first, pageSize.second)
                        pendingCalibrationPt = if (pagePoints.size >= 2) {
                            MeasureMath.distance(pagePoints[0], pagePoints[1])
                        } else {
                            0f
                        }
                        showCalibration = true
                    },
                    onStamp = { point ->
                        pendingStampPoint = point
                        showStampPicker = true
                    }
                )
            ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clipToBounds()
                .pinchToZoom { factor, pan ->
                    val next = (zoom * factor).coerceIn(1f, MAX_ZOOM)
                    if (next > 1f) {
                        panX += pan.x
                        panY += pan.y
                    }
                    zoom = next
                }
                .graphicsLayer {
                    scaleX = visualScale
                    scaleY = visualScale
                    translationX = panX
                    translationY = panY
                }
        ) {
            if (paged) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1
                ) { slot ->
                    if (spread) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val first = slot * 2
                            val firstSize = pageSizes?.getOrNull(first) ?: (595f to 842f)
                            Box(Modifier.weight(1f).aspectRatio(displayAspect(firstSize, rotation))) {
                                PageSlot(
                                    renderer, first, firstSize, rotation, renderWidth,
                                    ContentScale.Fit, annotateMode, tool, activeStyle, editor,
                                    textLayout?.getOrNull(first), activeUnit,
                                    { editingTextId = it.id }, { previewNoteId = it.id },
                                    { pt -> placeSignature(first, firstSize, pt) }, { notify(it) }
                                )
                            }
                            val second = first + 1
                            if (second < count) {
                                val secondSize = pageSizes?.getOrNull(second) ?: (595f to 842f)
                                Box(Modifier.weight(1f).aspectRatio(displayAspect(secondSize, rotation))) {
                                    PageSlot(
                                        renderer, second, secondSize, rotation, renderWidth,
                                        ContentScale.Fit, annotateMode, tool, activeStyle, editor,
                                        textLayout?.getOrNull(second), activeUnit,
                                        { editingTextId = it.id }, { previewNoteId = it.id },
                                        { pt -> placeSignature(second, secondSize, pt) }, { notify(it) }
                                    )
                                }
                            }
                        }
                    } else {
                        val size = pageSizes?.getOrNull(slot) ?: (595f to 842f)
                        val aspect = displayAspect(size, rotation)
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(Modifier.aspectRatio(aspect)) {
                                PageSlot(
                                    renderer, slot, size, rotation, renderWidth,
                                    ContentScale.Fit, annotateMode, tool, activeStyle, editor,
                                    textLayout?.getOrNull(slot), activeUnit,
                                    { editingTextId = it.id }, { previewNoteId = it.id },
                                    { pt -> placeSignature(slot, size, pt) }, { notify(it) }
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(count) { index ->
                        val size = pageSizes?.getOrNull(index) ?: (595f to 842f)
                        val aspect = displayAspect(size, rotation)
                        Box(Modifier.fillMaxWidth().aspectRatio(aspect)) {
                            PageSlot(
                                renderer, index, size, rotation, renderWidth,
                                ContentScale.FillWidth, annotateMode, tool, activeStyle, editor,
                                textLayout?.getOrNull(index), activeUnit,
                                { editingTextId = it.id }, { previewNoteId = it.id },
                                { pt -> placeSignature(index, size, pt) }, { notify(it) }
                            )
                        }
                    }
                }
            }
        }
            }
        }
    }

    if (showSignaturePicker) {
        Dialog(
            onDismissRequest = {
                showSignaturePicker = false
                if (pendingSignature == null && tool == AnnotateTool.SIGNATURE) tool = AnnotateTool.SELECT
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                SignatureScreen(
                    onBack = {
                        showSignaturePicker = false
                        if (tool == AnnotateTool.SIGNATURE) {
                            pendingSignature = null
                            tool = AnnotateTool.SELECT
                        }
                    },
                    onPick = { item ->
                        pendingSignature = item
                        showSignaturePicker = false
                        tool = AnnotateTool.SIGNATURE
                        editor.select(null)
                        notify("Tap the page to place your signature.")
                    }
                )
            }
        }
    }

    // ------------------------------------------------------------ v8a dialogs

    if (showStampPicker) {
        StampPickerDialog(
            presets = stampLibrary.presets(),
            custom = customStamps,
            onPick = { stamp: StampItem ->
                val point = pendingStampPoint
                val pageIndex = current
                if (point != null) {
                    val size = pageSizes?.getOrNull(pageIndex) ?: (595f to 842f)
                    val aspect = size.first / size.second.coerceAtLeast(1f)
                    editor.add(Stamps.create(stamp, pageIndex, point, aspect))
                    notify("Stamp placed.")
                }
                pendingStampPoint = null
                showStampPicker = false
                tool = AnnotateTool.SELECT
            },
            onCreate = { text, color ->
                val saved = stampLibrary.add(StampItem(text = text, color = color))
                customStamps = stampLibrary.custom()
                val point = pendingStampPoint
                if (point != null) {
                    val size = pageSizes?.getOrNull(current) ?: (595f to 842f)
                    editor.add(Stamps.create(saved, current, point, size.first / size.second.coerceAtLeast(1f)))
                    pendingStampPoint = null
                    showStampPicker = false
                    tool = AnnotateTool.SELECT
                }
            },
            onDeleteCustom = { stamp ->
                stampLibrary.remove(stamp.id)
                customStamps = stampLibrary.custom()
            },
            onDismiss = {
                showStampPicker = false
                pendingStampPoint = null
                if (tool == AnnotateTool.STAMP) tool = AnnotateTool.SELECT
            }
        )
    }

    if (showCalibration) {
        CalibrationDialog(
            drawnLengthPt = pendingCalibrationPt ?: 0f,
            initialUnit = measureUnit,
            onApply = { result ->
                calibration = result
                measureUnit = result.unit
                measureStore.save(uri.toString(), result)
                showCalibration = false
                pendingCalibrationPt = null
                measureKind = MeasureKind.DISTANCE
                notify("Scale saved: %s per point.".format(result.unitsPerPoint))
            },
            onDismiss = {
                showCalibration = false
                pendingCalibrationPt = null
                measureKind = MeasureKind.DISTANCE
            }
        )
    }

    if (showBookmarks) {
        AlertDialog(
            onDismissRequest = { showBookmarks = false },
            title = { Text("Bookmarks") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (bookmarkTree.isEmpty()) {
                        Text("This document has no bookmarks.", style = MaterialTheme.typography.bodySmall)
                    }
                    bookmarkTree.take(40).forEach { node ->
                        Text(
                            node.title + "  ·  p${node.pageIndex + 1}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth().clickable {
                                goToPage(node.pageIndex)
                                showBookmarks = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBookmarks = false; onOpenBookmarks() }) { Text("Manage") }
            },
            dismissButton = { TextButton(onClick = { showBookmarks = false }) { Text("Close") } }
        )
    }

    // ------------------------------------------------------------ sheets & dialogs

    if (showVoice) {
        VoiceCommandDialog(
            onCommand = { command ->
                showVoice = false
                val action = VoiceCommands.parse(
                    command,
                    com.docforge.app.workflow.RecipeStore(appContext).load().map { it.name }
                )
                when (action) {
                    is VoiceAction.GoToPage -> goToPage(action.index)
                    is VoiceAction.PageDelta -> goToPage(current + action.value)
                    VoiceAction.ZoomIn -> zoom = (zoom + 0.25f).coerceAtMost(MAX_ZOOM)
                    VoiceAction.ZoomOut -> zoom = (zoom - 0.25f).coerceAtLeast(0.5f)
                    VoiceAction.FitPage -> {
                        zoom = 1f
                        panX = 0f
                        panY = 0f
                    }
                    VoiceAction.Highlight -> {
                        annotateMode = true
                        chooseTool(AnnotateTool.HIGHLIGHT)
                    }
                    VoiceAction.Compress -> onOpenTool(Routes.COMPRESS)
                    VoiceAction.Share -> sharePdf()
                    VoiceAction.Undo -> editor.undo()
                    VoiceAction.Redo -> editor.redo()
                    VoiceAction.ReadAloud -> toggleReading()
                    VoiceAction.OpenLast -> onOpenTool(Routes.HOME)
                    is VoiceAction.RunRecipe -> {
                        onOpenTool(Routes.RECIPES)
                        notify("Recipe \"${action.name}\" is ready on the recipes screen.")
                    }
                    is VoiceAction.Unknown -> notify("Command not recognized: \"${action.text}\"")
                }
            },
            onDismiss = { showVoice = false }
        )
    }

    if (showLayers) {
        LayersSheet(editor = editor, onSelect = { showLayers = false }, onDismiss = { showLayers = false })
    }

    if (showStyleSheet) {
        if (styleSheetForSelection) {
            val sel = editor.selected()
            if (sel != null) {
                val fillable = sel.type == AnnotationType.RECTANGLE || sel.type == AnnotationType.ELLIPSE
                val widthable = sel.type == AnnotationType.FREEHAND || fillable ||
                    sel.type == AnnotationType.UNDERLINE || sel.type == AnnotationType.STRIKETHROUGH
                StyleSheet(
                    title = "Style · ${sel.type.displayName}",
                    style = AnnotationStyleValue.from(sel.style),
                    allowFill = fillable,
                    showWidth = widthable,
                    showOpacity = true,
                    recentColors = recentColors,
                    onStyleChange = { newStyle ->
                        editor.updateSelectedStyle { it.withStyle(newStyle.toStyle()) }
                    },
                    onColorRemembered = { hex ->
                        editor.rememberColor(hex)
                        recentColors = settings.recentColors()
                    },
                    onDismiss = { showStyleSheet = false }
                )
            }
        } else {
            val fillable = tool.type == AnnotationType.RECTANGLE || tool.type == AnnotationType.ELLIPSE
            val widthable = tool == AnnotateTool.FREEHAND || tool.isShape ||
                tool == AnnotateTool.UNDERLINE || tool == AnnotateTool.STRIKETHROUGH
            StyleSheet(
                title = "Style · ${tool.label}",
                style = activeStyle,
                allowFill = fillable,
                showWidth = widthable,
                showOpacity = true,
                recentColors = recentColors,
                onStyleChange = { activeStyle = it },
                onColorRemembered = { hex ->
                    editor.rememberColor(hex)
                    recentColors = settings.recentColors()
                },
                onDismiss = { showStyleSheet = false }
            )
        }
    }

    val editing = editingTextId?.let { id -> editor.items.firstOrNull { it.id == id } }
    if (editing != null) {
        TextEditorDialog(
            annotation = editing,
            showTypography = editing.type == AnnotationType.TEXT_BOX || editing.type == AnnotationType.CALLOUT,
            recentColors = recentColors,
            onApply = { updated ->
                editor.mutate(select = updated.id) { list -> list.map { if (it.id == updated.id) updated else it } }
                editor.rememberColor(updated.style.color)
                recentColors = settings.recentColors()
                editingTextId = null
            },
            onDismiss = { editingTextId = null }
        )
    }

    val previewing = previewNoteId?.let { id -> editor.items.firstOrNull { it.id == id } }
    if (previewing != null) {
        NotePreviewDialog(
            annotation = previewing,
            onEdit = {
                previewNoteId = null
                editingTextId = previewing.id
            },
            onDelete = {
                editor.mutate(select = null) { list -> list.filter { it.id != previewing.id } }
                previewNoteId = null
            },
            onDismiss = { previewNoteId = null }
        )
    }

    if (showInfo) {
        DocumentInfoSheet(
            info = docInfo,
            onDismiss = { showInfo = false },
            detected = detectedMeta,
            notes = notesStore.load(uri.toString()),
            sensitive = sensitiveData
                .split(',')
                .filter { it.isNotBlank() }
                .joinToString(", ") { id -> id.replace('_', ' ') },
            inReadingList = onReadingList,
            onSaveNotes = { notesStore.save(uri.toString(), it); notify("Note saved.") },
            onAcceptDetected = { acceptMetadataLauncher.launch("${baseName}_meta.pdf") },
            onAddReadingList = {
                readingStore.add(uri, title, count)
                onReadingList = true
                notify("Added to your reading list.")
            }
        )
    }

    if (showVoiceProfiles) {
        AlertDialog(
            onDismissRequest = { showVoiceProfiles = false },
            title = { Text("Voice profiles") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (reader.offlineVoice) "An offline voice is available." else "Only the system voice is available.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    voiceProfiles.forEach { profile ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                voiceStore.activeId = profile.id
                                speechRate = profile.rate
                                reader.setRate(profile.rate)
                                reader.setPitch(profile.pitch)
                                if (profile.voice.isNotBlank()) reader.setVoice(profile.voice)
                                notify("Profile \"${profile.name}\" applied.")
                                showVoiceProfiles = false
                            }) { Text(profile.name, modifier = Modifier.weight(1f, fill = false)) }
                            TextButton(onClick = {
                                voiceStore.delete(profile.id)
                                voiceProfiles = voiceStore.profiles()
                            }) { Text("Delete") }
                        }
                    }
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text("Save current as") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (profileName.isNotBlank()) {
                        val saved = voiceStore.profiles() + com.docforge.app.data.VoiceProfile(
                            name = profileName,
                            voice = reader.voiceLabel,
                            pitch = 1f,
                            rate = speechRate
                        )
                        voiceStore.save(saved)
                        voiceProfiles = voiceStore.profiles()
                        profileName = ""
                    }
                }) { Text("Save profile") }
            },
            dismissButton = { TextButton(onClick = { showVoiceProfiles = false }) { Text("Close") } }
        )
    }

    if (showSearch) {
        TextSearchDialog(
            pages = searchDocument?.pages,
            source = searchDocument?.source ?: TextSource.PDF_TEXT,
            onGoToPage = { index -> goToPage(index) },
            onDismiss = { showSearch = false }
        )
    }

    if (showJump) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJump = false },
            title = { Text("Go to page") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toIntOrNull()?.let { page ->
                        val target = (page - 1).coerceIn(0, count - 1)
                        scope.launch {
                            if (paged) pagerState.scrollToPage(target)
                            else listState.scrollToItem(target)
                        }
                    }
                    showJump = false
                }) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { showJump = false }) { Text("Cancel") }
            }
        )
    }
}

/** Display aspect ratio of a page after applying the viewer rotation quarter turns. */
private fun displayAspect(size: Pair<Float, Float>, rotation: Int): Float {
    val w = if (rotation % 2 == 0) size.first else size.second
    val h = if (rotation % 2 == 0) size.second else size.first
    return (w / h.coerceAtLeast(1f)).coerceAtLeast(0.05f)
}

/** One page with its image, annotation layer and the Read Aloud highlight. */
@Composable
@Suppress("LongParameterList")
private fun PageSlot(
    renderer: PdfRenderer,
    index: Int,
    pageSize: Pair<Float, Float>,
    rotation: Int,
    widthPx: Int,
    contentScale: ContentScale,
    annotateMode: Boolean,
    tool: AnnotateTool,
    activeStyle: AnnotationStyleValue,
    editor: AnnotationEditorState,
    textPage: PageText?,
    readUnit: ReadUnit?,
    onEditText: (Annotation) -> Unit,
    onOpenNote: (Annotation) -> Unit,
    onPlaceSignature: (NormPoint) -> Unit,
    onMessage: (String) -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        PageImage(
            renderer = renderer,
            index = index,
            widthPx = widthPx,
            rotation = rotation,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize()
        )
        PageAnnotationLayer(
            index = index,
            pageSize = pageSize,
            rotation = rotation,
            annotateMode = annotateMode,
            tool = tool,
            activeStyle = activeStyle,
            editor = editor,
            textPage = textPage,
            onEditText = onEditText,
            onOpenNote = onOpenNote,
            onPlaceSignature = onPlaceSignature,
            onMessage = onMessage
        )
        ReadAloudHighlight(
            unit = readUnit,
            pageIndex = index,
            rotation = rotation,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Annotation overlay for one page, wired to the shared editor state. */
@Composable
private fun PageAnnotationLayer(
    index: Int,
    pageSize: Pair<Float, Float>,
    rotation: Int,
    annotateMode: Boolean,
    tool: AnnotateTool,
    activeStyle: AnnotationStyleValue,
    editor: AnnotationEditorState,
    textPage: PageText?,
    onEditText: (Annotation) -> Unit,
    onOpenNote: (Annotation) -> Unit,
    onPlaceSignature: (NormPoint) -> Unit,
    onMessage: (String) -> Unit
) {
    val pageAnnotations = editor.items.filter { it.pageIndex == index }
    val config = LocalMeasureConfig.current
    AnnotationLayer(
        pageIndex = index,
        pageWidthPt = pageSize.first,
        pageHeightPt = pageSize.second,
        rotation = rotation,
        annotations = pageAnnotations,
        selectedId = if (annotateMode && tool == AnnotateTool.SELECT) editor.selectedId else null,
        tool = tool,
        activeStyle = activeStyle,
        interactive = annotateMode,
        editor = editor,
        textPage = textPage,
        onEditText = onEditText,
        onOpenNote = onOpenNote,
        onPlaceSignature = onPlaceSignature,
        onMessage = onMessage,
        modifier = Modifier.fillMaxSize(),
        measureKind = config.kind,
        dimensionKind = config.dimensionKind,
        calibration = config.calibration,
        measureUnit = config.unit,
        measureFinishTick = config.finishTick,
        onMeasurePoints = config.onPoints,
        onMeasureCommit = config.onCommit,
        onCalibrate = config.onCalibrate,
        onPlaceStamp = config.onStamp
    )
}

@Composable
private fun ThumbnailStrip(
    renderer: PdfRenderer,
    count: Int,
    current: Int,
    rotation: Int,
    onSelect: (Int) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(count) { index ->
            val selected = index == current
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 80.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(6.dp)
                    )
                    .clickable { onSelect(index) }
            ) {
                ThumbnailPage(renderer, index, rotation)
            }
        }
    }
}

@Composable
private fun ThumbnailPage(renderer: PdfRenderer, index: Int, rotation: Int) {
    val bitmap: Bitmap? by produceState<Bitmap?>(null, renderer, index, rotation) {
        value = withContext(Dispatchers.IO) { renderPage(renderer, index, 144, rotation) }
    }
    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = "Page ${index + 1}",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        }
    }
}

private fun Modifier.pinchToZoom(onTransform: (Float, Offset) -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var previous: Offset? = null
            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    val a = pressed[0]
                    val b = pressed[1]
                    val centroid = (a.position + b.position) / 2f
                    val previousDistance = (a.previousPosition - b.previousPosition).getDistance()
                    val distance = (a.position - b.position).getDistance()
                    val factor = if (previousDistance > 0f) distance / previousDistance else 1f
                    val pan = previous?.let { centroid - it } ?: Offset.Zero
                    previous = centroid
                    onTransform(factor, pan)
                    event.changes.forEach { it.consume() }
                } else {
                    previous = null
                }
            } while (event.changes.any { it.pressed })
        }
    }

@Composable
private fun PageImage(
    renderer: PdfRenderer,
    index: Int,
    widthPx: Int,
    rotation: Int,
    contentScale: ContentScale,
    modifier: Modifier
) {
    val bitmap: Bitmap? by produceState<Bitmap?>(null, renderer, index, widthPx, rotation) {
        value = withContext(Dispatchers.IO) { renderPage(renderer, index, widthPx, rotation) }
    }
    val current = bitmap
    if (current == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = "Page ${index + 1}",
            modifier = modifier,
            contentScale = contentScale
        )
    }
}

private fun renderPage(renderer: PdfRenderer, index: Int, widthPx: Int, rotation: Int): Bitmap =
    synchronized(renderer) {
        renderer.openPage(index).use { page ->
            val scale = widthPx.toFloat() / page.width
            val bitmap = Bitmap.createBitmap(widthPx, (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            if (rotation == 0) bitmap else rotate(bitmap, rotation)
        }
    }

private fun rotate(source: Bitmap, quarterTurns: Int): Bitmap {
    val matrix = Matrix().apply { postRotate(90f * quarterTurns) }
    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    source.recycle()
    return rotated
}
