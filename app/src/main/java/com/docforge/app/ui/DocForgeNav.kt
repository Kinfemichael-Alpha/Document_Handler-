package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.docforge.app.data.ThemeMode
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.workflow.InboxStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Routes {
    // Top-level tabs (v10)
    const val HOME = "home"
    const val DOCS = "docs"
    const val LIBRARY = DOCS
    const val INBOX = "inbox"
    const val TOOLS = "tools"
    const val MORE = "more"
    const val SETTINGS = "settings"
    const val ABOUT = "about"

    const val VIEWER = "viewer/{uri}/{name}"
    const val PAGES = "pages"
    const val COMPRESS = "compress"
    const val WATERMARK = "watermark"
    const val METADATA = "metadata"
    const val ENCRYPT = "encrypt"
    const val REDACT = "redact"
    const val OCR = "ocr"
    const val SCAN = "scan"
    const val CONVERT = "convert"
    const val COMPARE = "compare"
    const val BATCH = "batch"
    const val TEMPLATES = "templates"
    const val CUSTOMIZE = "customize"
    const val FORMS = "forms"
    const val FORM_FILL = "formfill"
    const val FORM_BUILD = "formbuild"
    const val DIGITAL_SIG = "digitalsig"
    const val DOC_EDITOR = "doceditor"
    const val TABLES = "tables"
    const val FINDREPLACE = "findreplace"
    const val PRINT = "print"
    const val SECURITY = "security"
    const val ACCESSIBILITY = "accessibility"
    const val AUTOMATION = "automation"
    const val BARCODE = "barcode"
    const val DUPLICATES = "duplicates"
    const val INSIGHTS = "insights"
    const val HELP = "help"
    // v8a
    const val EXTRACT = "extract"
    const val BOOKMARKS = "bookmarks"
    const val LAYERS = "layers"
    const val COMPARE3 = "compare3"
    const val MERGE_ORDER = "mergeorder"
    const val SPLIT_BOOKMARKS = "splitbookmarks"
    const val TRANSFER = "transfer"
    const val SPLIT_VIEW = "splitview"
    // v8b
    const val SMART_REDACT = "smartredact"
    const val PAGE_NUMBERS = "pagenumbers"
    const val HEADER_FOOTER = "headerfooter"
    const val READING_LIST = "readinglist"
    const val PORTFOLIO = "portfolio"
    const val FONTS = "fonts"
    const val STATS = "stats"
    const val BATCH_OCR = "batchocr"
    const val HANDWRITING = "handwriting"
    // v9
    const val RECIPES = "recipes"
    const val RECIPE_HISTORY = "recipehistory"
    const val SUGGESTIONS = "suggestions"
    const val BUNDLES = "bundles"
    const val CROSSDOC = "crossdoc"
    const val OPERATIONS = "operations"
    const val QUICK_ACCESS = "quickaccess"
    const val AUTONAMING = "autonaming"
    const val WORKFLOW_SETTINGS = "workflowsettings"

    fun viewer(uri: String, name: String) = "viewer/${Uri.encode(uri)}/${Uri.encode(name)}"
}

/** The five bottom-bar destinations. */
private val TABS = listOf(
    Routes.HOME to "Home",
    Routes.DOCS to "Docs",
    Routes.INBOX to "Inbox",
    Routes.TOOLS to "Tools",
    Routes.MORE to "More"
)

/** Tool screens in the order Ctrl+1 … Ctrl+9 open them. */
private val HOTKEY_ROUTES = listOf(
    Routes.PAGES,
    Routes.COMPRESS,
    Routes.WATERMARK,
    Routes.METADATA,
    Routes.OCR,
    Routes.SCAN,
    Routes.CONVERT,
    Routes.EXTRACT,
    Routes.DOCS
)

/**
 * The navigation host. Five tabs at the bottom, one shared top-bar pattern, a command palette
 * that can be opened from any screen, and every v2-v9 route kept where it was.
 */
@Composable
fun DocForgeNav(
    vm: DocumentViewModel,
    incomingUri: Uri?,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    startRoute: String? = null,
    incomingSource: String = "open",
    onShowTutorial: () -> Unit = {},
    onSettingsChanged: () -> Unit = {}
) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val showBar = TABS.any { it.first == route }
    val tabStore = remember { com.docforge.app.data.TabStore(context) }
    var showShortcuts by remember { mutableStateOf(false) }
    var showPalette by remember { mutableStateOf(false) }
    val gestureStore = remember { com.docforge.app.workflow.GestureStore(context) }
    val recipeStore = remember { com.docforge.app.workflow.RecipeStore(context) }
    val actionLog = remember { com.docforge.app.workflow.ActionLogStore(context) }
    val focus = remember { FocusRequester() }

    // Inbox badge: re-read whenever the route changes, so it is never stale.
    val inboxCount by produceState(0, route) {
        value = withContext(Dispatchers.IO) {
            runCatching { InboxStore(context.applicationContext).count() }.getOrDefault(0)
        }
    }

    val openPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            vm.open(picked) { name -> nav.navigate(Routes.viewer(picked.toString(), name)) }
        }
    }

    // A PDF shared/opened/dropped from another app: register it, put it in the Inbox and open it.
    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            vm.open(incomingUri) { name ->
                com.docforge.app.workflow.DocumentIntake.accept(
                    context, incomingUri, name,
                    com.docforge.app.workflow.InboxSource.fromKey(incomingSource)
                )
                nav.navigate(Routes.viewer(incomingUri.toString(), name)) { launchSingleTop = true }
            }
        }
    }

    // Launcher shortcuts and the scan/recent entry points.
    LaunchedEffect(startRoute) {
        com.docforge.app.workflow.Shortcuts.refresh(context)
        when (startRoute) {
            com.docforge.app.workflow.Shortcuts.ROUTE_LAST -> {
                val last = com.docforge.app.data.RecentStore(context).load().firstOrNull()
                if (last != null) {
                    nav.navigate(Routes.viewer(last.uri, last.name)) { launchSingleTop = true }
                }
            }
            com.docforge.app.workflow.Shortcuts.ROUTE_SCAN -> nav.navigate(Routes.SCAN) { launchSingleTop = true }
            com.docforge.app.workflow.Shortcuts.ROUTE_RECIPES -> nav.navigate(Routes.RECIPES) { launchSingleTop = true }
            com.docforge.app.workflow.Shortcuts.ROUTE_INBOX -> nav.navigate(Routes.INBOX) { launchSingleTop = true }
        }
    }

    // The root is focusable so hardware keyboards reach the app before any dialog.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    /** Switches to another open tab, if there is one. */
    fun switchTab(delta: Int) {
        val tabs = tabStore.tabs()
        if (tabs.size < 2) return
        val currentUri = nav.currentBackStackEntry?.arguments?.getString("uri")
        val index = tabs.indexOfFirst { it.uri == currentUri }
        val next = if (index < 0) 0 else (index + delta + tabs.size) % tabs.size
        val tab = tabs[next]
        nav.navigate(Routes.viewer(tab.uri, tab.name)) { launchSingleTop = true }
    }

    /** Closes the active tab and opens the next one. */
    fun closeTab() {
        val entry = nav.currentBackStackEntry ?: return
        val currentUri = entry.arguments?.getString("uri") ?: return
        val remaining = tabStore.close(currentUri)
        remaining.firstOrNull()?.let { tab ->
            nav.navigate(Routes.viewer(tab.uri, tab.name)) { popUpTo(Routes.HOME) }
        } ?: nav.popBackStack()
    }

    /** Runs a command chosen by a gesture, the palette or a speech command. */
    fun runAction(action: com.docforge.app.workflow.GestureAction) {
        when (action) {
            com.docforge.app.workflow.GestureAction.COMPRESS -> nav.navigate(Routes.COMPRESS) { launchSingleTop = true }
            com.docforge.app.workflow.GestureAction.RUN_LAST_RECIPE ->
                nav.navigate(Routes.RECIPES) { launchSingleTop = true }
            com.docforge.app.workflow.GestureAction.COMMAND_PALETTE -> showPalette = true
            com.docforge.app.workflow.GestureAction.PREV_TAB -> switchTab(-1)
            com.docforge.app.workflow.GestureAction.NEXT_TAB -> switchTab(1)
            com.docforge.app.workflow.GestureAction.CLOSE_TAB -> closeTab()
            com.docforge.app.workflow.GestureAction.STAMP_REVIEW -> Unit
            com.docforge.app.workflow.GestureAction.OPEN_INBOX -> nav.navigate(Routes.INBOX) { launchSingleTop = true }
            com.docforge.app.workflow.GestureAction.OPEN_RECIPES -> nav.navigate(Routes.RECIPES) { launchSingleTop = true }
            com.docforge.app.workflow.GestureAction.NONE -> Unit
        }
    }

    fun hotkeyTool(index: Int): Boolean {
        val target = HOTKEY_ROUTES.getOrNull(index) ?: return false
        nav.navigate(target) { launchSingleTop = true }
        return true
    }

    fun handleKey(event: androidx.compose.ui.input.key.KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val key = event.key
        if (key == Key.F1) {
            showShortcuts = true
            return true
        }
        if (key == Key.Escape) {
            if (showShortcuts) {
                showShortcuts = false
                return true
            }
            if (HotkeyBus.onEscape?.invoke() == true) return true
            if (nav.currentBackStackEntry != null && route != Routes.HOME) {
                nav.popBackStack()
                return true
            }
            return false
        }
        if (event.isCtrlPressed) {
            if (event.isShiftPressed) {
                return when (key) {
                    Key.F -> {
                        nav.navigate(Routes.DOCS) { launchSingleTop = true }
                        true
                    }
                    Key.Tab -> {
                        switchTab(-1)
                        true
                    }
                    else -> false
                }
            }
            when (key) {
                Key.Tab -> {
                    switchTab(1)
                    return true
                }
                Key.W -> {
                    closeTab()
                    return true
                }
                Key.N -> {
                    openPicker.launch(arrayOf("application/pdf"))
                    return true
                }
                Key.O -> {
                    openPicker.launch(arrayOf("application/pdf"))
                    return true
                }
                Key.S -> {
                    HotkeyBus.onSave?.invoke()
                    return true
                }
                Key.F -> {
                    HotkeyBus.onFind?.invoke()
                    return true
                }
                Key.Z -> {
                    HotkeyBus.onUndo?.invoke()
                    return true
                }
                Key.Y -> {
                    HotkeyBus.onRedo?.invoke()
                    return true
                }
                Key.B -> {
                    HotkeyBus.onBookmark?.invoke()
                    return true
                }
                Key.P -> {
                    nav.navigate(Routes.PRINT) { launchSingleTop = true }
                    return true
                }
                Key.NumPad1, Key.One -> return hotkeyTool(0)
                Key.NumPad2, Key.Two -> return hotkeyTool(1)
                Key.NumPad3, Key.Three -> return hotkeyTool(2)
                Key.NumPad4, Key.Four -> return hotkeyTool(3)
                Key.NumPad5, Key.Five -> return hotkeyTool(4)
                Key.NumPad6, Key.Six -> return hotkeyTool(5)
                Key.NumPad7, Key.Seven -> return hotkeyTool(6)
                Key.NumPad8, Key.Eight -> return hotkeyTool(7)
                Key.NumPad9, Key.Nine -> return hotkeyTool(8)
                else -> return false
            }
        }
        // Arrow keys move one page in the viewer.
        if (key == Key.DirectionDown || key == Key.DirectionLeft) {
            return HotkeyBus.onPageDelta?.invoke(-1) == true
        }
        if (key == Key.DirectionUp || key == Key.DirectionRight) {
            return HotkeyBus.onPageDelta?.invoke(1) == true
        }
        return false
    }

    fun goTab(target: String) {
        nav.navigate(target) {
            launchSingleTop = true
            popUpTo(Routes.HOME) { inclusive = false }
        }
    }

    fun paletteAction(label: String, group: String, detail: String = "", run: () -> Unit) =
        PaletteAction(label, group, detail, run)

    Scaffold(
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    TABS.forEach { (target, label) ->
                        NavigationBarItem(
                            selected = route == target,
                            onClick = { goTab(target) },
                            icon = {
                                val icon = when (target) {
                                    Routes.HOME -> DocForgeIcons.home
                                    Routes.DOCS -> DocForgeIcons.docs
                                    Routes.INBOX -> DocForgeIcons.inbox
                                    Routes.TOOLS -> DocForgeIcons.tools
                                    else -> DocForgeIcons.more
                                }
                                if (target == Routes.INBOX && inboxCount > 0) {
                                    BadgedBox(
                                        badge = { Badge { Text(inboxCount.toString()) } }
                                    ) {
                                        Icon(icon, contentDescription = null)
                                    }
                                } else {
                                    Icon(icon, contentDescription = null)
                                }
                            },
                            label = { Text(label) },
                            modifier = Modifier.semantics {
                                contentDescription = if (target == Routes.INBOX && inboxCount > 0) {
                                    "$label, $inboxCount waiting"
                                } else {
                                    label
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .multiFingerGestures { gesture -> runAction(gestureStore.actionFor(gesture)) }
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { event -> handleKey(event) }
        ) {
            NavHost(
                navController = nav,
                startDestination = Routes.HOME,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        vm = vm,
                        onOpen = { uri, name -> nav.navigate(Routes.viewer(uri.toString(), name)) },
                        onOpenTool = { target -> nav.navigate(target) { launchSingleTop = true } },
                        onOpenInbox = { goTab(Routes.INBOX) },
                        onOpenSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                        onOpenPalette = { showPalette = true },
                        onCustomize = { nav.navigate(Routes.CUSTOMIZE) { launchSingleTop = true } },
                        onHelp = { nav.navigate(Routes.HELP) { launchSingleTop = true } },
                        onOpenRecipes = { nav.navigate(Routes.RECIPES) { launchSingleTop = true } }
                    )
                }
                composable(Routes.DOCS) {
                    LibraryScreen(
                        onBack = null,
                        onOpen = { uri, name -> nav.navigate(Routes.viewer(uri.toString(), name)) }
                    )
                }
                composable(Routes.INBOX) {
                    InboxScreen(
                        onBack = null,
                        onOpenDocument = { docUri, name -> nav.navigate(Routes.viewer(docUri.toString(), name)) },
                        onOpenSettings = { nav.navigate(Routes.WORKFLOW_SETTINGS) { launchSingleTop = true } }
                    )
                }
                composable(Routes.TOOLS) {
                    ToolsScreen(
                        vm = vm,
                        onOpenTool = { target -> nav.navigate(target) { launchSingleTop = true } },
                        onOpenDocument = { uri, name -> nav.navigate(Routes.viewer(uri.toString(), name)) },
                        onOpenPalette = { showPalette = true }
                    )
                }
                composable(Routes.MORE) {
                    MoreScreen(
                        onOpenRoute = { target -> nav.navigate(target) { launchSingleTop = true } },
                        onOpenPalette = { showPalette = true }
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        onBack = { nav.popBackStack() },
                        themeMode = themeMode,
                        onThemeChange = onThemeChange,
                        onOpenRoute = { target -> nav.navigate(target) { launchSingleTop = true } },
                        onShowTutorial = onShowTutorial,
                        onSettingsChanged = onSettingsChanged
                    )
                }
                composable(Routes.ABOUT) { AboutScreen { nav.popBackStack() } }
                composable(Routes.PAGES) { PageManagerScreen { nav.popBackStack() } }
                composable(Routes.COMPRESS) { CompressScreen { nav.popBackStack() } }
                composable(Routes.WATERMARK) { WatermarkScreen { nav.popBackStack() } }
                composable(Routes.METADATA) { MetadataScreen { nav.popBackStack() } }
                composable(Routes.ENCRYPT) { EncryptionScreen { nav.popBackStack() } }
                composable(Routes.REDACT) { RedactionScreen { nav.popBackStack() } }
                composable(Routes.OCR) {
                    OcrScreen(
                        onBack = { nav.popBackStack() },
                        onHandwriting = { nav.navigate(Routes.HANDWRITING) }
                    )
                }
                composable(Routes.SCAN) { ScanScreen { nav.popBackStack() } }
                composable(Routes.CONVERT) { ConvertScreen { nav.popBackStack() } }
                composable(Routes.COMPARE) { CompareScreen { nav.popBackStack() } }
                composable(Routes.BATCH) { BatchScreen { nav.popBackStack() } }
                composable(Routes.TEMPLATES) {
                    TemplatesScreen(
                        onBack = { nav.popBackStack() },
                        onOpen = { uri, name -> nav.navigate(Routes.viewer(uri.toString(), name)) }
                    )
                }
                composable(Routes.CUSTOMIZE) { CustomizeScreen { nav.popBackStack() } }
                composable(Routes.FORM_FILL) { FormFillScreen { nav.popBackStack() } }
                composable(Routes.FORM_BUILD) { FormBuilderScreen { nav.popBackStack() } }
                composable(Routes.DIGITAL_SIG) { DigitalSignatureScreen { nav.popBackStack() } }
                composable(Routes.DOC_EDITOR) { DocumentEditorScreen { nav.popBackStack() } }
                composable(Routes.TABLES) { TableScreen { nav.popBackStack() } }
                composable(Routes.FINDREPLACE) { FindReplaceScreen { nav.popBackStack() } }
                composable(Routes.PRINT) { PrintScreen { nav.popBackStack() } }
                composable(Routes.SECURITY) { SecurityScreen { nav.popBackStack() } }
                composable(Routes.ACCESSIBILITY) { AccessibilityScreen { nav.popBackStack() } }
                composable(Routes.AUTOMATION) { AutomationScreen { nav.popBackStack() } }
                composable(Routes.BARCODE) { BarcodeScreen { nav.popBackStack() } }
                composable(Routes.DUPLICATES) { DuplicatesScreen { nav.popBackStack() } }
                composable(Routes.HELP) { HelpScreen { nav.popBackStack() } }
                // v8a screens
                composable(Routes.EXTRACT) { ExtractScreen { nav.popBackStack() } }
                composable(Routes.BOOKMARKS) { BookmarkManagerScreen { nav.popBackStack() } }
                composable(Routes.LAYERS) { LayersScreen { nav.popBackStack() } }
                composable(Routes.COMPARE3) { Compare3Screen { nav.popBackStack() } }
                composable(Routes.MERGE_ORDER) { MergeOrderScreen { nav.popBackStack() } }
                composable(Routes.SPLIT_BOOKMARKS) { SplitBookmarkScreen { nav.popBackStack() } }
                composable(Routes.TRANSFER) { AnnotationTransferScreen { nav.popBackStack() } }
                composable(Routes.SPLIT_VIEW) { SplitViewerScreen { nav.popBackStack() } }
                // v8b screens
                composable(Routes.SMART_REDACT) { SmartRedactionScreen { nav.popBackStack() } }
                composable(Routes.PAGE_NUMBERS) { PageNumbersScreen { nav.popBackStack() } }
                composable(Routes.HEADER_FOOTER) { HeaderFooterScreen { nav.popBackStack() } }
                composable(Routes.READING_LIST) {
                    ReadingListScreen(
                        onBack = { nav.popBackStack() },
                        onOpen = { item -> nav.navigate(Routes.viewer(item.uri, item.name)) }
                    )
                }
                composable(Routes.PORTFOLIO) { PortfolioScreen { nav.popBackStack() } }
                composable(Routes.FONTS) { FontsScreen { nav.popBackStack() } }
                composable(Routes.STATS) { ReadingStatsScreen { nav.popBackStack() } }
                composable(Routes.BATCH_OCR) { BatchOcrScreen { nav.popBackStack() } }
                composable(Routes.HANDWRITING) { HandwritingScreen { nav.popBackStack() } }
                // v9 screens
                composable(Routes.RECIPES) {
                    RecipesScreen(
                        onBack = { nav.popBackStack() },
                        onHistory = { nav.navigate(Routes.RECIPE_HISTORY) }
                    )
                }
                composable(Routes.RECIPE_HISTORY) { RecipeHistoryScreen { nav.popBackStack() } }
                composable(Routes.SUGGESTIONS) {
                    SuggestionsScreen(
                        onBack = { nav.popBackStack() },
                        onOpenInboxSettings = { nav.navigate(Routes.WORKFLOW_SETTINGS) }
                    )
                }
                composable(Routes.BUNDLES) {
                    BundlesScreen(
                        onBack = { nav.popBackStack() },
                        onOpenDocument = { docUri, name -> nav.navigate(Routes.viewer(docUri.toString(), name)) }
                    )
                }
                composable(Routes.CROSSDOC) { CrossDocScreen { nav.popBackStack() } }
                composable(Routes.OPERATIONS) { OperationsScreen { nav.popBackStack() } }
                composable(Routes.QUICK_ACCESS) {
                    QuickAccessScreen(
                        onBack = { nav.popBackStack() },
                        onRunRecipe = { nav.navigate(Routes.RECIPES) { launchSingleTop = true } }
                    )
                }
                composable(Routes.AUTONAMING) { AutoNamingScreen { nav.popBackStack() } }
                composable(Routes.WORKFLOW_SETTINGS) {
                    WorkflowSettingsScreen(
                        onBack = { nav.popBackStack() },
                        onSuggestions = { nav.navigate(Routes.SUGGESTIONS) { launchSingleTop = true } },
                        onOperations = { nav.navigate(Routes.OPERATIONS) { launchSingleTop = true } },
                        onInbox = { nav.navigate(Routes.INBOX) { launchSingleTop = true } }
                    )
                }
                composable(
                    Routes.VIEWER,
                    arguments = listOf(
                        navArgument("uri") { type = NavType.StringType },
                        navArgument("name") { type = NavType.StringType }
                    )
                ) { entry ->
                    val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
                    val name = entry.arguments?.getString("name").orEmpty()
                    PdfViewerScreen(
                        uri = uri,
                        title = name,
                        onBack = { nav.popBackStack() },
                        onSwitchDocument = { nextUri, nextName ->
                            nav.navigate(Routes.viewer(nextUri.toString(), nextName)) { launchSingleTop = true }
                        },
                        onOpenBookmarks = { nav.navigate(Routes.BOOKMARKS) },
                        onOpenTool = { target -> nav.navigate(target) { launchSingleTop = true } },
                        onQuickAccess = { showPalette = true }
                    )
                }
            }
            if (showShortcuts) {
                ShortcutsHelp { showShortcuts = false }
            }
            if (showPalette) {
                // Palette order: recent actions, suggestions, recipes, then every tool.
                val recent = remember { actionLog.recent(5) }
                val lastDoc = remember {
                    com.docforge.app.data.RecentStore(context).load().firstOrNull()
                }
                val suggestionText by produceState<String?>(null, lastDoc?.uri) {
                    val doc = lastDoc ?: return@produceState
                    value = withContext(Dispatchers.IO) {
                        runCatching {
                            val indexed = com.docforge.app.data.SearchIndex.get(context).dao().get(doc.uri)
                            com.docforge.app.workflow.SuggestionEngine(context).suggest(
                                com.docforge.app.workflow.SuggestionContext(
                                    uri = doc.uri,
                                    name = doc.name,
                                    tags = indexed?.tags.orEmpty(),
                                    pageCount = indexed?.pageCount ?: 0,
                                    sizeBytes = runCatching {
                                        com.docforge.app.pdf.PdfIo.sizeOf(context, Uri.parse(doc.uri))
                                    }.getOrDefault(0L),
                                    hasTextLayer = !indexed?.text.isNullOrBlank(),
                                    titleBlank = indexed?.name.isNullOrBlank() == true
                                )
                            )?.text
                        }.getOrNull()
                    }
                }
                val paletteActions = ArrayList<PaletteAction>()
                recent.forEach { entry ->
                    paletteActions += paletteAction(
                        label = "Repeat: ${entry.label}",
                        group = "Recent actions",
                        detail = "Open quick access to run it again"
                    ) { nav.navigate(Routes.QUICK_ACCESS) { launchSingleTop = true } }
                }
                suggestionText?.let { text ->
                    paletteActions += paletteAction(
                        label = text,
                        group = "Smart suggestions",
                        detail = lastDoc?.name.orEmpty()
                    ) {
                        if (lastDoc != null) {
                            nav.navigate(Routes.viewer(lastDoc.uri, lastDoc.name)) { launchSingleTop = true }
                        }
                    }
                }
                recipeStore.load().forEach { recipe ->
                    paletteActions += paletteAction(
                        label = recipe.name,
                        group = "Recipes",
                        detail = "Run on a document"
                    ) { nav.navigate(Routes.RECIPES) { launchSingleTop = true } }
                }
                ToolCategories.resolved().forEach { category ->
                    category.tools().forEach { tool ->
                        paletteActions += paletteAction(
                            label = tool.title,
                            group = category.title,
                            detail = tool.subtitle
                        ) {
                            tool.route?.let { nav.navigate(it) { launchSingleTop = true } }
                        }
                    }
                }
                paletteActions += paletteAction("Inbox", "Workflow", "New documents waiting") {
                    goTab(Routes.INBOX)
                }
                paletteActions += paletteAction("Settings", "Workflow", "Appearance, privacy, storage") {
                    nav.navigate(Routes.SETTINGS) { launchSingleTop = true }
                }
                CommandPalette(actions = paletteActions, onDismiss = { showPalette = false })
            }
        }
    }
}
