package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.docforge.app.data.AppSettings

/**
 * The Tools grid. The order comes from AppSettings, so the Customize screen can reorder it, and a
 * new tool only needs one entry in [ToolCatalog]. Merge, split and Read aloud open a file picker
 * before they need a screen; every other card navigates to its tool route.
 */
@Composable
fun ToolsScreen(
    vm: DocumentViewModel,
    onOpenTool: (String) -> Unit = {},
    onOpenDocument: (Uri, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context.applicationContext) }
    // Re-read the saved order whenever the screen comes back to the front.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val orderKeys by produceState(settings.toolOrder, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) value = settings.toolOrder
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        awaitDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val status by vm.status.collectAsState()

    var pendingMerge by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showPalette by remember { mutableStateOf(false) }
    var showShortcuts by remember { mutableStateOf(false) }
    var pendingSplit by remember { mutableStateOf<Uri?>(null) }

    val createMerged = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out != null) vm.merge(pendingMerge, out)
    }
    val pickMerge = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        when {
            uris.size >= 2 -> {
                pendingMerge = uris
                createMerged.launch("merged.pdf")
            }
            uris.isNotEmpty() -> vm.setStatus("Select at least two PDFs to merge.")
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { folder ->
        val input = pendingSplit
        if (folder != null && input != null) vm.split(input, folder)
    }
    val pickSplit = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingSplit = uri
            folderPicker.launch(null)
        }
    }
    val pickRead = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onOpenDocument(uri, documentName(context, uri))
    }

    fun openTool(tool: ToolEntry) {
        when (tool.key) {
            "merge" -> pickMerge.launch(arrayOf("application/pdf"))
            "split" -> pickSplit.launch(arrayOf("application/pdf"))
            "read" -> pickRead.launch(arrayOf("application/pdf"))
            else -> tool.route?.let(onOpenTool)
        }
    }

    val tools = ToolCatalog.ordered(orderKeys)

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showPalette = true }) { Text("Command palette") }
                Button(onClick = { showShortcuts = true }) { Text("Shortcuts") }
            }
            tools.chunked(2).forEach { rowTools ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowTools.forEach { tool ->
                        ToolCard(
                            tool = tool,
                            modifier = Modifier.weight(1f),
                            onClick = { openTool(tool) }
                        )
                    }
                    if (rowTools.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            if (status.isNotEmpty()) {
                Spacer(Modifier.size(4.dp))
                Text(status, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (showPalette) {
            CommandPalette(
                actions = tools.map { it.title to { openTool(it) } },
                onDismiss = { showPalette = false }
            )
        }
        if (showShortcuts) ShortcutsHelp { showShortcuts = false }
    }
}

@Composable
private fun ToolCard(tool: ToolEntry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.height(132.dp),
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(Glass.cornerMedium),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                tool.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                tool.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                tool.subtitle,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
