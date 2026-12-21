package com.docforge.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.AnnotationStore
import com.docforge.app.annotations.Bounds
import com.docforge.app.pdf.PageNumberTools
import com.docforge.app.workflow.CrossClip
import com.docforge.app.workflow.CrossClipboard
import com.docforge.app.workflow.CrossDocumentTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Cross-document work: copy pages, move pages, and paste annotations or text between documents.
 *
 * Page operations write a new PDF; the user saves it to a chosen place. Copying to the in-app
 * clipboard never touches the system clipboard.
 */
@Composable
fun CrossDocScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Uri?>(null) }
    var target by remember { mutableStateOf<Uri?>(null) }
    var pages by remember { mutableStateOf("") }
    var position by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var annotationLines by remember { mutableStateOf(listOf<String>()) }
    var textToPaste by remember { mutableStateOf("") }
    var pastePage by remember { mutableStateOf("1") }
    var busy by remember { mutableStateOf(false) }
    var lastFile by remember { mutableStateOf<File?>(null) }

    val saveResult = rememberTempFileSaver { ok ->
        status = if (ok) "Saved." else "The result was not saved."
    }
    val pickSource = rememberPdfPicker { source = it; annotationLines = emptyList() }
    val pickTarget = rememberPdfPicker { target = it }

    fun pageIndices(count: Int): List<Int> = PageNumberTools.parseRange(pages, count)

    fun runOnSource(block: (Uri) -> Unit) {
        val from = source
        if (from == null) {
            status = "Choose a source document first."
            return
        }
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { block(from) } }
            busy = false
            status = result.exceptionOrNull()?.message ?: status
        }
    }

    WfScaffold("Move between documents", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WfCard("Source") {
                SourcePdfRow(source, { pickSource() })
                WfField(pages, { pages = it }, "Pages (e.g. 2, 4-5)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            val lines = withContext(Dispatchers.IO) {
                                source?.let { uri ->
                                    AnnotationStore(context).load(uri.toString()).take(20).map {
                                        "Page ${it.pageIndex + 1}: ${it.type.displayName} " + it.content.take(40)
                                    }
                                }.orEmpty()
                            }
                            annotationLines = lines
                            status = if (lines.isEmpty()) "No annotations on the source." else "${lines.size} annotation(s)."
                        }
                    }) { Text("List annotations") }
                    OutlinedButton(onClick = {
                        val from = source
                        if (from != null) {
                            scope.launch {
                                val count = withContext(Dispatchers.IO) {
                                    com.docforge.app.pdf.PdfIo.open(context, from).use { it.numberOfPages }
                                }
                                val index = (PageNumberTools.parseRange(pages, count).firstOrNull() ?: 0)
                                CrossClipboard.set(
                                    CrossClip.Page(from.toString(), documentName(context, from), index, count)
                                )
                                status = "Copied page ${index + 1} to the in-app clipboard."
                            }
                        }
                    }) { Text("Copy page to clipboard") }
                }
                annotationLines.forEach { line ->
                    Text("• $line", style = MaterialTheme.typography.bodySmall)
                }
                if (CrossClipboard.clip != null) {
                    Text("Clipboard: ${CrossClipboard.clip?.label()}", style = MaterialTheme.typography.labelSmall)
                }
            }

            WfCard("Target") {
                SourcePdfRow(target, { pickTarget() })
                WfField(position, { position = it }, "Insert at page (empty appends)")
            }

            WfCard("Page actions") {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled = !busy, onClick = {
                        val to = target
                        if (to == null) {
                            status = "Choose a target document."
                            return@TextButton
                        }
                        runOnSource { from ->
                            val count = com.docforge.app.pdf.PdfIo.open(context, from).use { it.numberOfPages }
                            val index = PageNumberTools.parseRange(pages, count).firstOrNull()
                                ?: error("Enter a page number")
                            val insert = position.toIntOrNull() ?: 0
                            val file = CrossDocumentTools.insertPage(context, from, index, to, insert)
                            status = "A new copy with the page inserted is ready."
                            lastFile = file
                        }
                    }) { Text("Copy page into target") }

                    TextButton(enabled = !busy, onClick = {
                        val to = target ?: run { status = "Choose a target document."; return@TextButton }
                        runOnSource { from ->
                            val count = com.docforge.app.pdf.PdfIo.open(context, from).use { it.numberOfPages }
                            val indices = pageIndices(count)
                            if (indices.isEmpty()) error("Enter a page range")
                            lastFile = CrossDocumentTools.appendPages(context, from, indices, to)
                            status = "${indices.size} page(s) appended to a new copy of the target."
                        }
                    }) { Text("Append pages (copy)") }

                    TextButton(enabled = !busy, onClick = {
                        runOnSource { from ->
                            val count = com.docforge.app.pdf.PdfIo.open(context, from).use { it.numberOfPages }
                            val indices = pageIndices(count)
                            lastFile = CrossDocumentTools.extractPages(context, from, indices)
                            status = "Extracted ${indices.size} page(s)."
                        }
                    }) { Text("Extract to new file") }

                    TextButton(enabled = !busy, onClick = {
                        runOnSource { from ->
                            val count = com.docforge.app.pdf.PdfIo.open(context, from).use { it.numberOfPages }
                            val indices = pageIndices(count)
                            lastFile = CrossDocumentTools.removePages(context, from, indices)
                            status = "A copy without ${indices.size} page(s) is ready."
                        }
                    }) { Text("Remove pages (copy)") }
                }
                Text(
                    "Copy and move steps work on copies. The source document is never changed.",
                    style = MaterialTheme.typography.labelSmall
                )
                lastFile?.let { file ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { saveResult(file, file.name) }) { Text("Save result") }
                        TextButton(onClick = { shareFile(context, file) }) { Text("Share result") }
                    }
                }
            }

            WfCard("Paste an annotation or text") {
                Text(
                    "Copy an annotation in the viewer, then paste it here. Text becomes a text box.",
                    style = MaterialTheme.typography.bodySmall
                )
                WfField(textToPaste, { textToPaste = it }, "Text to paste as a text box")
                WfField(pastePage, { pastePage = it }, "Target page")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val clip = CrossClipboard.clip
                        val to = target
                        if (clip == null || to == null) {
                            status = "A clipboard item and a target document are needed."
                            return@TextButton
                        }
                        val page = (pastePage.toIntOrNull() ?: 1) - 1
                        CrossDocumentTools.pasteAnnotation(
                            context, clip, to.toString(), page,
                            Bounds(0.1f, 0.1f, 0.35f, 0.08f)
                        )
                        status = "Pasted on page ${page + 1}."
                    }) { Text("Paste clipboard") }
                    TextButton(enabled = textToPaste.isNotBlank(), onClick = {
                        val to = target ?: run { status = "Choose a target document."; return@TextButton }
                        val page = (pastePage.toIntOrNull() ?: 1) - 1
                        CrossDocumentTools.pasteAnnotation(
                            context,
                            CrossClip.Text(textToPaste, source?.toString().orEmpty()),
                            to.toString(),
                            page,
                            Bounds(0.1f, 0.1f, 0.4f, 0.12f)
                        )
                        status = "Text box added on page ${page + 1}."
                    }) { Text("Paste text as text box") }
                }
            }

            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}
