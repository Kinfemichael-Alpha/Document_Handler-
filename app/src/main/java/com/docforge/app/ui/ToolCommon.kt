package com.docforge.app.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.DocForgeTheme
import com.docforge.app.ui.design.DocForgeTopBar
import com.docforge.app.ui.design.FirstUseHint
import com.docforge.app.ui.design.InfoSheet

/**
 * The universal tool screen template (v10):
 *
 * ```
 *  <- Title                       (i)      header: back, title, help
 *  [ one-line first-use hint, once only ]
 *  [ optional preview / form fields ]      content
 *  [ Primary action ]                      sticky bottom, full width
 * ```
 *
 * A tool never shows a floating action button: the bottom action is the only action. Tools that
 * still draw their own button inside the content keep working, because [primaryAction] and the
 * hint are optional.
 */
@Composable
fun ToolScaffold(
    title: String,
    onBack: (() -> Unit)?,
    help: String = DEFAULT_TOOL_HELP,
    hint: String? = DEFAULT_TOOL_HINT,
    primaryAction: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit
) {
    var showInfo by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            DocForgeTopBar(
                title = title,
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showInfo = true }) {
                        Icon(DocForgeIcons.info, contentDescription = "About this tool")
                    }
                }
            )
        },
        bottomBar = {
            if (primaryAction != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 3.dp
                ) {
                    Box(Modifier.fillMaxWidth().padding(Dimens.screenPadding)) {
                        primaryAction()
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            if (hint != null) {
                FirstUseHint(
                    hintKey = title,
                    text = hint,
                    modifier = Modifier.padding(
                        horizontal = Dimens.screenPadding,
                        vertical = Dimens.xs
                    )
                )
            }
            Box(Modifier.weight(1f)) {
                content(PaddingValues(bottom = padding.calculateBottomPadding()))
            }
        }
    }
    if (showInfo) {
        InfoSheet(title = title, text = help, onDismiss = { showInfo = false })
    }
}

const val DEFAULT_TOOL_HELP =
    "This tool runs entirely on your phone. Nothing is uploaded. Saving writes a new file to the " +
        "place you choose, so the original stays as it is."

const val DEFAULT_TOOL_HINT =
    "Everything here works offline. Your original file is never changed."

/** Button that opens the system PDF picker. */
@Composable
fun PickPdfButton(label: String, modifier: Modifier = Modifier, onPick: (Uri) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPick(uri)
    }
    com.docforge.app.ui.design.DocForgeButton(
        text = label,
        onClick = { picker.launch(arrayOf("application/pdf")) },
        modifier = modifier.fillMaxWidth()
    )
}

/** Resolves a display name for a picked Uri (falls back to the last path segment). */
fun documentName(context: Context, uri: Uri): String {
    val fromFile = runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
    return fromFile?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "document.pdf"
}

/** Compose-friendly display name for the picked document. */
@Composable
fun rememberDocumentName(uri: Uri?): String {
    val context = LocalContext.current
    val name by produceState("", uri) {
        value = if (uri == null) "" else documentName(context.applicationContext, uri)
    }
    return name
}

/** Small caption used under a tool title in lists. */
@Composable
fun ToolCaption(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = DocForgeTheme.colors.textSecondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}
