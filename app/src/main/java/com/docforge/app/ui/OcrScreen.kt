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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.ocr.OcrDocument
import com.docforge.app.ocr.OcrEngine
import com.docforge.app.ocr.OcrStore
import com.docforge.app.pdf.PdfIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * OCR screen. Recognizes scanned pages with the bundled English model, stores the result in the
 * OCR sidecar, lets the user correct the text page by page, and can write a searchable copy of
 * the PDF with an invisible text layer.
 */
@Composable
fun OcrScreen(onBack: () -> Unit, onHandwriting: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { OcrStore(context.applicationContext) }

    var uri by remember { mutableStateOf<Uri?>(null) }
    val name = rememberDocumentName(uri)
    var pageRange by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progressDone by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var ocr by remember { mutableStateOf<OcrDocument?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    // Load the sidecar and the page count as soon as a document is picked.
    val loaded by produceState<Pair<OcrDocument?, Int>?>(null, uri) {
        val picked = uri
        value = null
        if (picked != null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val count = PdfIo.open(context, picked).use { it.numberOfPages }
                    store.load(picked.toString()) to count
                }.getOrNull()
            }
            val pair = value
            if (pair != null) {
                ocr = pair.first
                pageCount = pair.second
                if (pair.first != null) message = "Loaded saved OCR text."
            }
        }
    }

    val createSearchable = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val picked = uri
        val current = ocr
        if (out != null && picked != null && current != null) {
            busy = true
            message = ""
            failed = false
            scope.launch {
                val attempted = runCatching {
                    withContext(Dispatchers.IO) {
                        store.save(picked.toString(), current)
                        OcrEngine.makeSearchable(context, picked, current, out)
                    }
                }
                busy = false
                attempted.fold(
                    onSuccess = { pages -> message = "Searchable PDF saved. Text layer written on $pages page(s)." },
                    onFailure = { failed = true; message = "Failed: ${it.message}" }
                )
            }
        }
    }

    fun runOcr() {
        val picked = uri ?: return
        val indices = if (pageRange.isBlank()) {
            (0 until pageCount).toList()
        } else {
            com.docforge.app.pdf.WatermarkTools.parsePageRange(pageRange, pageCount)
        }
        if (indices.isEmpty()) {
            failed = true
            message = "The page range does not match any page."
            return
        }
        busy = true
        failed = false
        message = ""
        progressDone = 0
        progressTotal = indices.size
        scope.launch {
            val attempted = runCatching {
                OcrEngine.recognizePdf(context, picked, indices) { done, total ->
                    progressDone = done
                    progressTotal = total
                }
            }
            busy = false
            attempted.fold(
                onSuccess = { result ->
                    val merged = mergeOcr(ocr, result)
                    ocr = merged
                    withContext(Dispatchers.IO) { store.save(picked.toString(), merged) }
                    val characters = merged.pages.sumOf { it.text.length }
                    message = "Recognized ${result.pages.size} page(s), $characters character(s). Review the text below."
                },
                onFailure = { failed = true; message = "OCR failed: ${it.message}" }
            )
        }
    }

    ToolScaffold(title = "OCR (searchable scans)", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uri == null) {
                Text(
                    "Read the text of scanned PDF pages on this device. The English model is bundled with the app, so OCR works offline. Results are stored next to the document and can be corrected before you save a searchable copy.",
                    style = MaterialTheme.typography.bodyMedium
                )
                PickPdfButton(label = "Choose PDF") { picked ->
                    uri = picked
                    ocr = null
                    pageRange = ""
                    message = ""
                    failed = false
                }
                OutlinedButton(onClick = onHandwriting) {
                    Text("Handwriting (write on a pad)")
                }
                return@Column
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { uri = null; ocr = null; message = ""; failed = false },
                    enabled = !busy
                ) { Text("Change") }
                OutlinedButton(onClick = onHandwriting) { Text("Handwriting") }
            }
            Text(
                when {
                    loaded == null -> "Reading document…"
                    pageCount > 0 -> "$pageCount page(s)"
                    else -> "Page count unknown"
                },
                style = MaterialTheme.typography.bodySmall
            )

            OutlinedTextField(
                value = pageRange,
                onValueChange = { pageRange = it },
                label = { Text("Pages to OCR, e.g. 1-3,5 (empty = all)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { runOcr() },
                enabled = !busy && pageCount > 0,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Reading pages…" else "Run OCR") }

            if (busy && progressTotal > 0) {
                LinearProgressIndicator(
                    progress = { progressDone.toFloat() / progressTotal.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Page $progressDone of $progressTotal", style = MaterialTheme.typography.labelSmall)
            }

            val current = ocr
            if (current != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("OCR text is available", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${current.recognizedPages().size} page(s) with text, " +
                                "${current.pages.sumOf { it.text.length }} character(s)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "The viewer search uses this text. Correct anything below, then save.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val picked = uri ?: return@OutlinedButton
                            scope.launch {
                                withContext(Dispatchers.IO) { store.save(picked.toString(), current) }
                                message = "OCR corrections saved."
                                failed = false
                            }
                        },
                        enabled = !busy
                    ) { Text("Save corrections") }
                    OutlinedButton(
                        onClick = {
                            val picked = uri ?: return@OutlinedButton
                            scope.launch {
                                withContext(Dispatchers.IO) { store.delete(picked.toString()) }
                                ocr = null
                                message = "Stored OCR text removed."
                                failed = false
                            }
                        },
                        enabled = !busy
                    ) { Text("Clear OCR text") }
                }

                Button(
                    onClick = { createSearchable.launch(name.removeSuffix(".pdf") + "_searchable.pdf") },
                    enabled = !busy && current.recognizedPages().isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (busy) "Working…" else "Make searchable PDF and save") }

                Text(
                    "The searchable copy gets an invisible text layer, so other PDF apps can select and search the recognized text. The page image does not change.",
                    style = MaterialTheme.typography.bodySmall
                )

                Text("Review and correct", style = MaterialTheme.typography.titleMedium)
                current.pages.sortedBy { it.pageIndex }.forEach { page ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Page ${page.pageIndex + 1} · ${page.text.length} character(s)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        OutlinedTextField(
                            value = page.text,
                            onValueChange = { updated ->
                                val pages = current.pages.map {
                                    if (it.pageIndex == page.pageIndex) it.withCorrectedText(updated) else it
                                }
                                ocr = current.copy(pages = pages)
                            },
                            enabled = !busy,
                            minLines = 5,
                            textStyle = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (message.isNotEmpty()) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/**
 * Merges a new OCR run into the stored document: pages that were not part of this run keep
 * their earlier text, so batching a large document does not throw away other pages.
 */
private fun mergeOcr(existing: OcrDocument?, fresh: OcrDocument): OcrDocument {
    if (existing == null) return fresh
    val byIndex = existing.pages.associateBy { it.pageIndex }.toMutableMap()
    fresh.pages.forEach { byIndex[it.pageIndex] = it }
    return fresh.copy(pages = byIndex.values.sortedBy { it.pageIndex })
}
