package com.docforge.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docforge.app.data.IndexedDoc
import com.docforge.app.data.SearchIndex
import com.docforge.app.smart.AutoTagger
import com.docforge.app.workflow.OperationKind
import com.docforge.app.workflow.OperationQueue
import com.docforge.app.workflow.BundleStore
import com.docforge.app.workflow.InboxItem
import com.docforge.app.workflow.InboxStore
import com.docforge.app.workflow.SuggestionEngine
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.EmptyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The document Inbox: one document at a time, with the actions that usually settle it.
 *
 * "Done" removes the item from the Inbox only; the document stays where it is. When the queue is
 * empty the screen says so and offers the way back to the library.
 */
@Composable
fun InboxScreen(onBack: (() -> Unit)? = null, onOpenDocument: (Uri, String) -> Unit = { _, _ -> }, onOpenSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { InboxStore(context) }
    val bundles = remember { BundleStore(context) }
    var items by remember { mutableStateOf(store.load()) }
    var showBatch by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tagFor by remember { mutableStateOf<InboxItem?>(null) }
    var tagText by remember { mutableStateOf("") }
    var folderFor by remember { mutableStateOf<InboxItem?>(null) }
    var folderText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var detectedType by remember { mutableStateOf("") }

    fun refresh() {
        items = store.load()
    }

    val current = items.firstOrNull()

    LaunchedEffect(current?.id) {
        detectedType = ""
        val item = current ?: return@LaunchedEffect
        detectedType = withContext(Dispatchers.IO) {
            val doc = SearchIndex.get(context).dao().get(item.uri)
            item.docType.ifBlank {
                doc?.let { AutoTagger.analyze(it.text).tags.firstOrNull().orEmpty() }.orEmpty()
            }
        }
    }

    fun done(item: InboxItem) {
        store.remove(item.id)
        refresh()
        status = "\"${item.name}\" marked as done."
    }

    fun tag(item: InboxItem) {
        scope.launch {
            val doc = withContext(Dispatchers.IO) { SearchIndex.get(context).dao().get(item.uri) }
            withContext(Dispatchers.IO) {
                val resolved = doc ?: IndexedDoc(
                    uri = item.uri,
                    name = item.name,
                    indexedAt = System.currentTimeMillis()
                )
                SearchIndex.get(context).dao().upsert(resolved.copy(tags = tagText))
                if (detectedType.isNotBlank()) SuggestionEngine(context).learnTagForType(detectedType, tagText)
            }
            store.update(item.copy(note = "Tagged: $tagText"))
            com.docforge.app.workflow.ActionRecorder.record(
                context,
                com.docforge.app.workflow.RecipeStepType.TAG,
                "Tag ${item.name}",
                item.uri,
                mapOf("tags" to tagText)
            )
            refresh()
            status = "Tagged ${item.name}."
        }
    }

    fun move(item: InboxItem) {
        scope.launch {
            withContext(Dispatchers.IO) {
                val dao = SearchIndex.get(context).dao()
                val doc = dao.get(item.uri) ?: IndexedDoc(
                    uri = item.uri,
                    name = item.name,
                    indexedAt = System.currentTimeMillis()
                )
                dao.upsert(doc.copy(folder = folderText))
            }
            store.update(item.copy(note = "Moved to $folderText"))
            com.docforge.app.workflow.ActionRecorder.record(
                context,
                com.docforge.app.workflow.RecipeStepType.MOVE_TO_FOLDER,
                "File ${item.name}",
                item.uri,
                mapOf("folder" to folderText)
            )
            refresh()
            status = "Moved ${item.name} to $folderText."
        }
    }

    WfScaffold("Inbox (${items.size})", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (items.isEmpty()) {
                EmptyState(
                    icon = DocForgeIcons.inbox,
                    headline = "Inbox zero!",
                    body = "Nothing is waiting. Documents that arrive from sharing, scanning, opening or drag and drop show up here."
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenSettings) { Text("Inbox settings") }
                }
                return@Column
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "1 of ${items.size}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { showBatch = true }) { Text("Process all (${items.size})") }
                TextButton(onClick = onOpenSettings) { Text("Settings") }
            }

            current?.let { item ->
                val uri = Uri.parse(item.uri)
                WfCard(item.name) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        InboxThumbnail(uri)
                        Column(Modifier.weight(1f)) {
                            Text(
                                "From: ${item.source.label}",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                if (detectedType.isBlank()) "Type: not detected yet" else "Detected type: $detectedType",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (item.note.isNotBlank()) {
                                Text(item.note, style = MaterialTheme.typography.labelSmall)
                            }
                            Text(
                                "Suggested: ${if (detectedType.isBlank()) "choose an action" else actionFor(detectedType)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onOpenDocument(uri, item.name) }) { Text("Open") }
                        TextButton(onClick = { tagFor = item; tagText = "" }) { Text("Tag") }
                        TextButton(onClick = { folderFor = item; folderText = "" }) { Text("Folder") }
                        TextButton(onClick = {
                            OperationQueue.enqueue(
                                context, OperationKind.COMPRESS, "Compress ${item.name}",
                                item.uri, item.name, mapOf("preset" to "balanced")
                            )
                            com.docforge.app.workflow.ActionRecorder.record(
                                context,
                                com.docforge.app.workflow.RecipeStepType.COMPRESS,
                                "Compress ${item.name}",
                                item.uri,
                                mapOf("preset" to "balanced")
                            )
                            status = "Compression runs in the background."
                        }) { Text("Compress") }
                        TextButton(onClick = {
                            OperationQueue.enqueue(
                                context, OperationKind.OCR, "OCR ${item.name}", item.uri, item.name
                            )
                            com.docforge.app.workflow.ActionRecorder.record(
                                context,
                                com.docforge.app.workflow.RecipeStepType.OCR,
                                "OCR ${item.name}",
                                item.uri
                            )
                            status = "OCR runs in the background."
                        }) { Text("OCR") }
                        TextButton(onClick = {
                            val bundle = bundles.load().firstOrNull()
                            if (bundle == null) {
                                status = "Create a bundle first."
                            } else {
                                bundles.upsert(
                                    bundle.copy(
                                        docs = bundle.docs.filterNot { it.uri == item.uri } +
                                            com.docforge.app.workflow.BundleDoc(item.uri, item.name)
                                    )
                                )
                                status = "Added to ${bundle.name}."
                            }
                        }) { Text("Bundle") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { done(item) }) { Text("Mark as done") }
                        OutlinedButton(onClick = {
                            store.skip(item.id)
                            refresh()
                            status = "Skipped to the end."
                        }) { Text("Skip") }
                    }
                    Text(
                        "${items.size - 1} more waiting.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)

            Text("Queue", style = MaterialTheme.typography.titleSmall)
            items.forEach { item ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${item.name} · ${item.source.label}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { store.remove(item.id); refresh() }) { Text("Done") }
                }
            }
        }
    }

    if (showBatch) {
        AlertDialog(
            onDismissRequest = { showBatch = false; selected = emptySet() },
            title = { Text("Process all") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Select documents, then apply one action to all of them.", style = MaterialTheme.typography.bodySmall)
                    items.forEach { item ->
                        val checked = item.id in selected
                        Text(
                            (if (checked) "✓ " else "○ ") + item.name,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (checked) selected - item.id else selected + item.id
                                }
                                .padding(vertical = 6.dp),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selected.isNotEmpty(),
                    onClick = {
                        val chosen = items.filter { it.id in selected }
                        chosen.forEach { item ->
                            OperationQueue.enqueue(
                                context, OperationKind.COMPRESS, "Compress ${item.name}", item.uri, item.name
                            )
                        }
                        store.save(items.filterNot { it.id in selected })
                        selected = emptySet()
                        showBatch = false
                        refresh()
                        status = "${chosen.size} document(s) queued for compression."
                    }
                ) { Text("Compress selected") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = selected.isNotEmpty(),
                        onClick = {
                            val chosen = items.filter { it.id in selected }
                            store.save(items.filterNot { it.id in selected })
                            selected = emptySet()
                            showBatch = false
                            refresh()
                            status = "${chosen.size} document(s) marked as done."
                        }
                    ) { Text("Mark done") }
                    TextButton(onClick = { showBatch = false; selected = emptySet() }) { Text("Cancel") }
                }
            }
        )
    }

    tagFor?.let { item ->
        AlertDialog(
            onDismissRequest = { tagFor = null },
            title = { Text("Tag ${item.name}") },
            text = { WfField(tagText, { tagText = it }, "Comma separated tags") },
            confirmButton = {
                TextButton(enabled = tagText.isNotBlank(), onClick = { tag(item); tagFor = null }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { tagFor = null }) { Text("Cancel") } }
        )
    }

    folderFor?.let { item ->
        AlertDialog(
            onDismissRequest = { folderFor = null },
            title = { Text("Move ${item.name}") },
            text = { WfField(folderText, { folderText = it }, "Folder name") },
            confirmButton = {
                TextButton(enabled = folderText.isNotBlank(), onClick = { move(item); folderFor = null }) { Text("Move") }
            },
            dismissButton = { TextButton(onClick = { folderFor = null }) { Text("Cancel") } }
        )
    }
}

private fun actionFor(type: String): String = when (type.lowercase()) {
    "invoice", "receipt" -> "tag as finance and file it"
    "contract" -> "tag as contract and add it to a bundle"
    "resume", "letter" -> "tag as personal"
    "id-document" -> "tag as ID and keep it out of shares"
    else -> "tag it, or compress it if it is large"
}

/** First page of an inbox document. */
@Composable
private fun InboxThumbnail(uri: Uri) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount == 0) return@use null
                        renderer.openPage(0).use { page ->
                            val width = 120
                            val scale = width.toFloat() / page.width
                            val bmp = Bitmap.createBitmap(
                                width,
                                (page.height * scale).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .width(64.dp)
            .height(86.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(androidx.compose.ui.graphics.Color.White),
        contentAlignment = Alignment.Center
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }
    }
}
