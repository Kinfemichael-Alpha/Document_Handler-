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
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.docforge.app.data.TabStore
import com.docforge.app.data.ThemeMode

object Routes {
    const val HOME = "home"
    const val TOOLS = "tools"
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
    const val LIBRARY = "library"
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

    fun viewer(uri: String, name: String) = "viewer/${Uri.encode(uri)}/${Uri.encode(name)}"
}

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
    Routes.LIBRARY
)

@Composable
fun DocForgeNav(
    vm: DocumentViewModel,
    incomingUri: Uri?,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit
) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val showBar = route == Routes.HOME || route == Routes.TOOLS
    val tabStore = remember { TabStore(context.applicationContext) }
    var showShortcuts by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    val openPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            vm.open(picked) { name -> nav.navigate(Routes.viewer(picked.toString(), name)) }
        }
    }

    // A PDF shared/opened from another app: register it and jump straight to the viewer.
    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            vm.open(incomingUri) { name ->
                nav.navigate(Routes.viewer(incomingUri.toString(), name)) { launchSingleTop = true }
            }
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
            nav.navigate(Routes.viewer(tab.uri, tab.name)) {
                popUpTo(Routes.HOME)
            }
        } ?: nav.popBackStack()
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
                        nav.navigate(Routes.LIBRARY) { launchSingleTop = true }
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

    Scaffold(
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = route == Routes.HOME,
                        onClick = {
                            nav.navigate(Routes.HOME) {
                                launchSingleTop = true
                                popUpTo(Routes.HOME) { inclusive = false }
                            }
                        },
                        icon = { Icon(Icons.Filled.Description, contentDescription = "Documents") },
                        label = { Text("Documents") }
                    )
                    NavigationBarItem(
                        selected = route == Routes.TOOLS,
                        onClick = {
                            nav.navigate(Routes.TOOLS) {
                                launchSingleTop = true
                                popUpTo(Routes.HOME) { inclusive = false }
                            }
                        },
                        icon = { Icon(Icons.Filled.Build, contentDescription = "Tools") },
                        label = { Text("Tools") }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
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
                        themeMode = themeMode,
                        onThemeChange = onThemeChange,
                        onOpen = { uri, name -> nav.navigate(Routes.viewer(uri.toString(), name)) },
                        onOpenTool = { target -> nav.navigate(target) },
                        onCustomize = { nav.navigate(Routes.CUSTOMIZE) },
                        onHelp = { nav.navigate(Routes.HELP) }
                    )
                }
                composable(Routes.TOOLS) {
                    ToolsScreen(
                        vm = vm,
                        onOpenTool = { target -> nav.navigate(target) },
                        onOpenDocument = { uri, name -> nav.navigate(Routes.viewer(uri.toString(), name)) }
                    )
                }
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
                composable(Routes.LIBRARY) {
                    LibraryScreen(
                        onBack = { nav.popBackStack() },
                        onOpen = { uri, name -> nav.navigate(Routes.viewer(uri.toString(), name)) }
                    )
                }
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
                        onOpenBookmarks = { nav.navigate(Routes.BOOKMARKS) }
                    )
                }
            }
            if (showShortcuts) {
                ShortcutsHelp { showShortcuts = false }
            }
        }
    }
}
