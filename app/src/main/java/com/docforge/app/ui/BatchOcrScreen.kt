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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.ocr.BatchOcr
import com.docforge.app.ocr.BatchOcrOutcome
import kotlinx.coroutines.launch

/** OCRs every PDF in a folder and writes searchable copies into another folder. */
@Composable
fun BatchOcrScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Uri?>(null) }
    var target by remember { mutableStateOf<Uri?>(null) }
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }
    var total by remember { mutableStateOf(0) }
    var current by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<BatchOcrOutcome>>(emptyList()) }

    val pickSource = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { source = it }
    val pickTarget = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { target = it }

    ToolScaffold(title = "Batch OCR", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Pick a folder of PDFs and an output folder. Every file is OCR'd with the on-device English model and saved as a searchable copy.",
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickSource.launch(null) }, enabled = !running) {
                    Text(if (source == null) "Input folder" else "Change input")
                }
                OutlinedButton(onClick = { pickTarget.launch(null) }, enabled = !running) {
                    Text(if (target == null) "Output folder" else "Change output")
                }
            }
            Text(
                when {
                    source == null -> "Choose the folder to read."
                    target == null -> "Choose where the searchable copies go."
                    else -> "Ready. Files are processed one at a time."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = {
                    val input = source ?: return@Button
                    val output = target ?: return@Button
                    running = true
                    results = emptyList()
                    done = 0
                    total = 0
                    scope.launch {
                        val outcome = runCatching {
                            BatchOcr.run(context, input, output) { finished, count, name ->
                                done = finished
                                total = count
                                current = name
                            }
                        }
                        results = outcome.getOrElse {
                            listOf(BatchOcrOutcome("—", false, it.message ?: "Batch failed"))
                        }
                        running = false
                    }
                },
                enabled = !running && source != null && target != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (running) "Working…" else "Start batch OCR") }
            if (running) {
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("$done / $total · $current", style = MaterialTheme.typography.bodySmall)
            }
            if (results.isNotEmpty()) {
                val ok = results.count { it.success }
                Text("$ok succeeded, ${results.size - ok} failed", style = MaterialTheme.typography.titleSmall)
                HorizontalDivider()
                results.forEach { outcome ->
                    Text(
                        "${if (outcome.success) "✓" else "✕"} ${outcome.name} — ${outcome.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (outcome.success) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
