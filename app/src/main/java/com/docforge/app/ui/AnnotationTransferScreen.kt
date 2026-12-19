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
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationStore
import com.docforge.app.annotations.AnnotationTransfer
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.PageText
import com.docforge.app.annotations.PdfTextLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the transfer screen is doing right now. */
enum class TransferMode(val label: String) {
    EXPORT("Export"),
    IMPORT("Import"),
    MERGE("Merge"),
    HIGHLIGHTS("Highlights")
}

/**
 * Annotation export, import, set merging and highlight-only export.
 *
 * The JSON that the viewer already writes is the interchange format, so a file from this screen
 * opens in the viewer and the other way round. Import validates the schema version and gives
 * clashing ids a new id instead of dropping the annotation.
 */
@Composable
fun AnnotationTransferScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var annotations by remember { mutableStateOf<List<Annotation>>(emptyList()) }
    var mode by remember { mutableStateOf(TransferMode.EXPORT) }
    var asXml by remember { mutableStateOf(false) }
    var asCsv by remember { mutableStateOf(false) }
    var incoming by remember { mutableStateOf<String?>(null) }
    var incomingCount by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun load(picked: Uri) {
        uri = picked
        annotations = AnnotationStore(context).load(picked.toString())
        status = if (annotations.isEmpty()) {
            "No annotations saved for this document yet."
        } else {
            "${annotations.size} annotation(s) loaded."
        }
    }

    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { out ->
        val source = uri
        if (out != null && source != null) {
            val text = AnnotationTransfer.toJson(source.toString(), annotations)
            status = writeText(context, out, text)
        }
    }
    val saveXml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/xml")) { out ->
        val source = uri
        if (out != null && source != null) {
            val text = AnnotationTransfer.toXml(source.toString(), annotations)
            status = writeText(context, out, text)
        }
    }
    val saveTxT = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { out ->
        val source = uri
        if (out == null || source == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val pages = runCatching {
                withContext(Dispatchers.IO) { PdfTextLayout.extract(context, source) }
            }.getOrDefault(emptyList<PageText>())
            val text = AnnotationTransfer.highlightsText(annotations, pages, csv = asCsv)
            busy = false
            status = writeText(context, out, text)
        }
    }
    val saveMerged = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { out ->
        val source = uri
        val raw = incoming
        if (out != null && source != null && raw != null) {
            val document = AnnotationTransfer.decodeAny(raw)
            if (document == null) {
                status = "That file is not a DocForge annotation file."
            } else {
                val merged = AnnotationTransfer.merge(annotations, document.annotations)
                status = writeText(context, out, AnnotationTransfer.encodeMerged(source.toString(), merged))
            }
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val raw = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(picked)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }
            }.getOrNull()
            busy = false
            if (raw == null) {
                status = "Could not read that file."
                return@launch
            }
            val document = AnnotationTransfer.decodeAny(raw)
            if (document == null) {
                status = "That file is not a DocForge annotation file (or a newer schema)."
                return@launch
            }
            incoming = raw
            incomingCount = document.annotations.size
            status = "${document.annotations.size} annotation(s) read from the file. Pick an action."
        }
    }

    ToolScaffold(title = "Annotation files", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PickPdfButton(label = uri?.let { "PDF: ${documentName(context, it)}" } ?: "Pick a PDF") { load(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransferMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = { mode = option },
                        label = { Text(option.label) }
                    )
                }
            }
            if (busy) Text("Working…", style = MaterialTheme.typography.bodySmall)
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)

            when (mode) {
                TransferMode.EXPORT -> Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Export", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Writes every annotation of the document. JSON keeps the full sidecar format, " +
                                "XML carries the common fields.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = annotations.isNotEmpty(),
                                onClick = { saveJson.launch("annotations.json") }
                            ) { Text("JSON") }
                            OutlinedButton(
                                enabled = annotations.isNotEmpty(),
                                onClick = { saveXml.launch("annotations.xml") }
                            ) { Text("XML") }
                        }
                    }
                }

                TransferMode.IMPORT -> Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Import", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Reads a DocForge annotation file and adds it to the open document. " +
                                "Clashing ids get a new id.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                pickFile.launch(arrayOf("application/json", "application/xml", "text/xml", "text/plain"))
                            }) { Text("Pick file") }
                            OutlinedButton(
                                enabled = incoming != null && uri != null,
                                onClick = {
                                    val source = uri
                                    val raw = incoming
                                    if (source != null && raw != null) {
                                        val document = AnnotationTransfer.decodeAny(raw)
                                        if (document == null) {
                                            status = "That file is not a DocForge annotation file."
                                        } else {
                                            val merged = AnnotationTransfer.merge(annotations, document.annotations)
                                            AnnotationStore(context).save(source.toString(), merged)
                                            annotations = merged
                                            incoming = null
                                            incomingCount = 0
                                            status = "Imported. The document now has ${merged.size} annotation(s)."
                                        }
                                    }
                                }
                            ) { Text("Add to document") }
                        }
                        if (incoming != null) {
                            Text("$incomingCount annotation(s) ready to import.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                TransferMode.MERGE -> Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Merge two sets", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Combines this document's annotations with a second annotation file and " +
                                "saves the result as one JSON file.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                pickFile.launch(arrayOf("application/json", "application/xml", "text/xml", "text/plain"))
                            }) { Text("Pick second file") }
                            OutlinedButton(
                                enabled = incoming != null && uri != null && annotations.isNotEmpty(),
                                onClick = { saveMerged.launch("merged_annotations.json") }
                            ) { Text("Save merged") }
                        }
                        if (incoming != null) {
                            Text("$incomingCount annotation(s) in the second file.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                TransferMode.HIGHLIGHTS -> Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Highlights", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Exports only the highlights, grouped by page, with the text they cover.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "${annotations.count { it.type == AnnotationType.HIGHLIGHT }} highlight(s) in this document.",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = !asCsv, onClick = { asCsv = false }, label = { Text("Text") })
                            FilterChip(selected = asCsv, onClick = { asCsv = true }, label = { Text("CSV") })
                        }
                        Button(
                            enabled = annotations.any { it.type == AnnotationType.HIGHLIGHT },
                            onClick = { saveTxT.launch(if (asCsv) "highlights.csv" else "highlights.txt") }
                        ) { Text("Export") }
                    }
                }
            }
        }
    }
}

private fun writeText(context: android.content.Context, target: Uri, text: String): String {
    val result = runCatching {
        context.contentResolver.openOutputStream(target, "wt")?.use {
            it.write(text.toByteArray(Charsets.UTF_8))
        } ?: error("Cannot write output")
    }
    return if (result.isSuccess) "Saved." else "Could not save: ${result.exceptionOrNull()?.message}"
}
