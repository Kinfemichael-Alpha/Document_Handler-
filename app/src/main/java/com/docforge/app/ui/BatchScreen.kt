package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Pending
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.docforge.app.data.AppSettings
import com.docforge.app.pdf.BatchConfig
import com.docforge.app.pdf.BatchFileState
import com.docforge.app.pdf.BatchInput
import com.docforge.app.pdf.BatchProgress
import com.docforge.app.pdf.BatchRegistry
import com.docforge.app.pdf.BatchRunner
import com.docforge.app.pdf.BatchWorker
import com.docforge.app.pdf.CompressionTools
import com.docforge.app.pdf.WatermarkSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Batch screen: one operation over many PDFs.
 *
 * The screen only collects input files, an output folder and the operation configuration. All the
 * per-file work is done by the worker registered in [BatchRegistry], and [BatchRunner] reports one
 * [BatchProgress] entry per file so the list updates while the run goes on.
 */
@Composable
fun BatchScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { AppSettings(context.applicationContext) }

    var files by remember { mutableStateOf<List<BatchInput>>(emptyList()) }
    var folder by remember { mutableStateOf<Uri?>(null) }
    var folderName by remember { mutableStateOf("") }
    var workerId by remember { mutableStateOf(BatchRegistry.workers.first().id) }
    var presetKey by remember { mutableStateOf(CompressionTools.presets[1].key) }
    var watermark by remember { mutableStateOf<WatermarkSpec?>(settings.savedWatermark()) }
    var password by remember { mutableStateOf("") }

    var progress by remember { mutableStateOf<List<BatchProgress>>(emptyList()) }
    var running by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf("") }

    val worker: BatchWorker = BatchRegistry.byId(workerId) ?: BatchRegistry.workers.first()

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            files = uris.map { uri -> BatchInput(uri, documentName(context, uri)) }
            progress = emptyList()
            summary = ""
        }
    }
    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            folder = uri
            folderName = uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "Selected folder" }
        }
    }

    ToolScaffold(title = "Batch operations", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = { pickFiles.launch(arrayOf("application/pdf")) }, enabled = !running) {
                Text(if (files.isEmpty()) "Choose PDFs" else "${files.size} file(s) selected")
            }
            files.take(5).forEach { input ->
                Text("· ${input.name}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            if (files.size > 5) {
                Text("… and ${files.size - 5} more", style = MaterialTheme.typography.bodySmall)
            }

            Text("Operation", style = MaterialTheme.typography.titleMedium)
            BatchRegistry.workers.forEach { candidate ->
                val selected = candidate.id == workerId
                Card(
                    onClick = { if (!running) { workerId = candidate.id; summary = "" } },
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(candidate.label, style = MaterialTheme.typography.titleSmall)
                        Text(candidate.description, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            when {
                worker.needsWatermark -> {
                    val saved = watermark
                    if (saved == null) {
                        Text(
                            "No saved watermark. Open the Watermark tool, apply it once, then come back.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text(
                            "Saved watermark: \"${saved.text}\" (${(saved.opacity * 100).toInt()}% opacity)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            onClick = { watermark = settings.savedWatermark() },
                            enabled = !running
                        ) { Text("Reload saved watermark") }
                    }
                }
                worker.id == "compress" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompressionTools.presets.forEach { preset ->
                            FilterChip(
                                selected = presetKey == preset.key,
                                onClick = { presetKey = preset.key },
                                label = { Text(preset.label) },
                                enabled = !running
                            )
                        }
                    }
                }
                worker.needsPassword -> {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password for every file") },
                        singleLine = true,
                        enabled = !running,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "A random owner password is generated per file; it is not stored anywhere.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            OutlinedButton(onClick = { pickFolder.launch(null) }, enabled = !running) {
                Text(if (folder == null) "Choose output folder" else "Folder: $folderName")
            }

            val ready = files.isNotEmpty() && folder != null &&
                (!worker.needsWatermark || watermark != null) &&
                (!worker.needsPassword || password.isNotBlank())

            Button(
                onClick = {
                    val target = folder ?: return@Button
                    running = true
                    summary = ""
                    progress = emptyList()
                    val config = BatchConfig(
                        compression = CompressionTools.presets.firstOrNull { it.key == presetKey }
                            ?: CompressionTools.presets[1],
                        watermark = watermark,
                        password = password
                    )
                    scope.launch {
                        val outcome = runCatching {
                            withContext(Dispatchers.IO) {
                                BatchRunner.run(context, files, target, worker, config) { updates ->
                                    progress = updates
                                }
                            }
                        }
                        running = false
                        outcome.fold(
                            onSuccess = { result ->
                                summary = "Finished: ${result.done} succeeded, ${result.failed} failed."
                            },
                            onFailure = { summary = "Batch failed: ${it.message}" }
                        )
                    }
                },
                enabled = ready && !running,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (running) "Working…" else "Start batch") }

            if (running) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (summary.isNotEmpty()) Text(summary, style = MaterialTheme.typography.bodyMedium)

            if (progress.isNotEmpty()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    progress.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = when (entry.state) {
                                    BatchFileState.PENDING -> Icons.Filled.Pending
                                    BatchFileState.RUNNING -> Icons.Filled.HourglassEmpty
                                    BatchFileState.DONE -> Icons.Filled.CheckCircle
                                    BatchFileState.FAILED -> Icons.Filled.ErrorOutline
                                },
                                contentDescription = entry.state.name,
                                tint = when (entry.state) {
                                    BatchFileState.FAILED -> MaterialTheme.colorScheme.error
                                    BatchFileState.DONE -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Column(Modifier.fillMaxWidth()) {
                                Text(entry.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                if (entry.message.isNotEmpty()) {
                                    Text(
                                        entry.message,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (entry.state == BatchFileState.FAILED) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (files.isEmpty() && progress.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Filled.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                    Text("No files yet. Pick PDFs to start a batch.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
