package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.workflow.Diagnostics
import com.docforge.app.workflow.InboxSettings
import com.docforge.app.workflow.InboxSource
import com.docforge.app.workflow.OperationStore
import com.docforge.app.workflow.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings for the workflow features: Inbox, background operations, recovery and the diagnostic
 * bundle. Every stored state file is listed so the user knows what exists on the device.
 */
@Composable
fun WorkflowSettingsScreen(
    onBack: () -> Unit,
    onSuggestions: () -> Unit = {},
    onOperations: () -> Unit = {},
    onInbox: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val inboxSettings = remember { InboxSettings(context) }
    val sessionStore = remember { SessionStore(context) }
    var master by remember { mutableStateOf(inboxSettings.masterEnabled) }
    var version by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("") }
    var session by remember { mutableStateOf(sessionStore.load()) }
    var checkpoint by remember { mutableStateOf(sessionStore.latestCheckpoint()) }
    var showStores by remember { mutableStateOf(false) }
    var pendingZip by remember { mutableStateOf<java.io.File?>(null) }

    val saveZip = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val file = pendingZip
        pendingZip = null
        if (uri != null && file != null) {
            status = if (copyFileToUri(context, file, uri)) "Diagnostic bundle saved." else "The bundle was not saved."
        }
    }

    WfScaffold("Workflow settings", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WfCard("Suggestions") {
                Text("Turn suggestion types on or off, and see what the app has learned.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onSuggestions) { Text("Smart suggestions") }
            }

            WfCard("Document Inbox") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Add new documents to the Inbox", style = MaterialTheme.typography.titleSmall)
                        Text("Shared, opened, scanned and dropped files wait in the Inbox.", style = MaterialTheme.typography.labelSmall)
                    }
                    Switch(
                        checked = master,
                        onCheckedChange = {
                            master = it
                            inboxSettings.masterEnabled = it
                        }
                    )
                }
                InboxSource.entries.forEach { source ->
                    val enabled = remember(version, source) { inboxSettings.incomingEnabled(source) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(source.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(
                            checked = enabled,
                            onCheckedChange = {
                                inboxSettings.setIncomingEnabled(source, it)
                                version++
                            }
                        )
                    }
                }
                TextButton(onClick = onInbox) { Text("Open the Inbox") }
            }

            WfCard("Background operations") {
                val store = remember { OperationStore(context) }
                val running = remember { store.load().count { it.running } }
                Text(
                    if (running == 0) "Nothing is running." else "$running operation(s) running.",
                    style = MaterialTheme.typography.bodySmall
                )
                TextButton(onClick = onOperations) { Text("Operation history") }
            }

            WfCard("Recovery") {
                val current = session
                if (current == null) {
                    Text("No saved session yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        "Last session: ${current.documentName.ifBlank { "no document" }}" +
                            if (current.documentUri.isNotBlank()) " · page ${current.page + 1}" else "",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("${current.tabs.size} open tab(s) saved · ${RecipeTimes.label(current.savedAt)}", style = MaterialTheme.typography.labelSmall)
                }
                val savedCheckpoint = checkpoint
                if (savedCheckpoint != null) {
                    Text(
                        "Checkpoint: ${savedCheckpoint.documentName} (${savedCheckpoint.label}) · ${RecipeTimes.label(savedCheckpoint.savedAt)}",
                        style = MaterialTheme.typography.labelSmall
                    )
                    TextButton(onClick = {
                        sessionStore.clearCheckpoint(savedCheckpoint.documentUri)
                        checkpoint = sessionStore.latestCheckpoint()
                    }) { Text("Drop checkpoint") }
                }
                TextButton(onClick = {
                    sessionStore.clearCrashMarker()
                    status = "The crash marker was cleared."
                }) { Text("Clear crash marker") }
            }

            WfCard("Diagnostic bundle") {
                Text(
                    "Creates one ZIP with every app-private JSON file: recipes, Inbox, bundles, learned data, session, checkpoints, operations and settings. Documents are not included.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showStores = true }) { Text("What is stored") }
                    TextButton(onClick = {
                        scope.launch {
                            val file = withContext(Dispatchers.IO) { runCatching { Diagnostics.export(context) }.getOrNull() }
                            if (file == null) {
                                status = "The bundle could not be created."
                            } else {
                                pendingZip = file
                                saveZip.launch(file.name)
                            }
                        }
                    }) { Text("Export ZIP") }
                }
            }

            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (showStores) {
        AlertDialog(
            onDismissRequest = { showStores = false },
            title = { Text("App-private state") },
            text = {
                Column {
                    Diagnostics.stores(context).forEach { entry ->
                        Text("${entry.path} — ${entry.size} file(s)/byte(s)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showStores = false }) { Text("Close") } }
        )
    }
}
