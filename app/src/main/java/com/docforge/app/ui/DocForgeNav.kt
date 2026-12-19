package com.docforge.app.ui

import android.net.Uri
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
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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
    fun viewer(uri: String, name: String) = "viewer/${Uri.encode(uri)}/${Uri.encode(name)}"
}

@Composable
fun DocForgeNav(
    vm: DocumentViewModel,
    incomingUri: Uri?,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit
) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val showBar = route == Routes.HOME || route == Routes.TOOLS

    // A PDF shared/opened from another app: register it and jump straight to the viewer.
    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            vm.open(incomingUri) { name ->
                nav.navigate(Routes.viewer(incomingUri.toString(), name)) { launchSingleTop = true }
            }
        }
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
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding)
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
            composable(Routes.OCR) { OcrScreen { nav.popBackStack() } }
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
            composable(Routes.LIBRARY) { LibraryScreen { nav.popBackStack() } }
            composable(Routes.PRINT) { PrintScreen { nav.popBackStack() } }
            composable(Routes.SECURITY) { SecurityScreen { nav.popBackStack() } }
            composable(Routes.ACCESSIBILITY) { AccessibilityScreen { nav.popBackStack() } }
            composable(Routes.AUTOMATION) { AutomationScreen { nav.popBackStack() } }
            composable(Routes.BARCODE) { BarcodeScreen { nav.popBackStack() } }
            composable(Routes.DUPLICATES) { DuplicatesScreen { nav.popBackStack() } }
            composable(Routes.HELP) { HelpScreen { nav.popBackStack() } }
            composable(
                Routes.VIEWER,
                arguments = listOf(
                    navArgument("uri") { type = NavType.StringType },
                    navArgument("name") { type = NavType.StringType }
                )
            ) { entry ->
                val uri = Uri.parse(entry.arguments?.getString("uri").orEmpty())
                val name = entry.arguments?.getString("name").orEmpty()
                PdfViewerScreen(uri = uri, title = name) { nav.popBackStack() }
            }
        }
    }
}
