package com.docforge.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.workflow.OperationQueue
import com.docforge.app.workflow.OperationRecord
import com.docforge.app.workflow.OperationStore
import kotlinx.coroutines.delay

/**
 * Background operation history: what is running, what finished, and where the result file is.
 *
 * Operations continue while the user works elsewhere. A finished result can be saved or shared.
 */
@Composable
fun OperationsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { OperationStore(context) }
    var records by remember { mutableStateOf(store.load()) }
    var saveTarget by remember { mutableStateOf<java.io.File?>(null) }
    val save = rememberTempFileSaver()
    var tick by remember { mutableStateOf(0) }

    // While something runs, refresh twice a second.
    LaunchedEffect(records.any { it.running }) {
        while (records.any { it.running }) {
            delay(500)
            records = store.load()
            tick++
        }
        records = store.load()
    }

    WfScaffold("Background operations", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (records.isEmpty()) {
                WfCard("Nothing yet") {
                    Text(
                        "Long tasks (compress, OCR, convert, recipe runs, bundle export) run here in the background. You can leave the screen while they work.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            records.sortedWith(compareByDescending<OperationRecord> { it.running }.thenByDescending { it.startedAt })
                .forEach { record ->
                    WfCard(record.title.ifBlank { record.kind?.label ?: "Operation" }) {
                        Text(
                            "${record.kind?.label ?: "Operation"} · ${record.status}" +
                                if (record.message.isNotBlank()) " · ${record.message}" else "",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (record.running) {
                            LinearProgressIndicator(
                                progress = { record.progress.coerceIn(0, 100) / 100f },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            )
                        }
                        Text(
                            "Started ${RecipeTimes.label(record.startedAt)}" +
                                if (record.finishedAt > 0) " · finished ${RecipeTimes.label(record.finishedAt)}" else "",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (record.running) {
                                TextButton(onClick = {
                                    OperationQueue.cancel(context, record.id)
                                    records = store.load()
                                }) { Text("Cancel") }
                            }
                            record.outputFile?.takeIf { it.exists() }?.let { file ->
                                TextButton(onClick = { saveTarget = file }) { Text("Save result") }
                                TextButton(onClick = { shareFile(context, file, mimeFor(file)) }) { Text("Share") }
                            }
                        }
                    }
                }

            if (records.any { !it.running }) {
                TextButton(onClick = { store.clearFinished(); records = store.load() }) {
                    Text("Clear finished")
                }
            }
            if (records.isNotEmpty()) {
                TextButton(onClick = { store.clearAll(); records = emptyList() }) { Text("Clear all") }
            }
        }
    }

    saveTarget?.let { file ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { saveTarget = null },
            title = { Text("Save the result") },
            text = { Text(file.name, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = {
                    save(file, file.name)
                    saveTarget = null
                }) { Text("Choose location") }
            },
            dismissButton = { TextButton(onClick = { saveTarget = null }) { Text("Cancel") } }
        )
    }
}

private fun mimeFor(file: java.io.File): String = when (file.extension.lowercase()) {
    "txt" -> "text/plain"
    "md" -> "text/markdown"
    "html" -> "text/html"
    else -> "application/pdf"
}

/** Small time helper shared by the workflow screens. */
object RecipeTimes {
    fun label(at: Long): String =
        if (at <= 0) "—"
        else java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(at))
}
