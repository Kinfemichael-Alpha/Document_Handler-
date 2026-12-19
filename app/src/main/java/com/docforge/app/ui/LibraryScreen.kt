package com.docforge.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.docforge.app.data.IndexedDoc
import com.docforge.app.data.SearchIndex
import com.docforge.app.pdf.CompressionTools
import com.docforge.app.pdf.PdfTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Library: the local index of documents, with search, filters and multi-select actions.
 *
 * Long-press a card (or right-click it with a mouse) to select it. The bottom bar then offers
 * compress, merge, tag, trash and share for the whole selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(onBack: () -> Unit, onOpen: (Uri, String) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    val dao = remember { SearchIndex.get(context).dao() }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(listOf<IndexedDoc>()) }
    var filter by remember { mutableStateOf("all") }
    var indexing by remember { mutableStateOf(false) }
    var indexedCount by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var status by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var tagDialog by remember { mutableStateOf(false) }
    var tagText by remember { mutableStateOf("") }
    var pickMerge by remember { mutableStateOf(false) }

    LaunchedEffect(filter, query) {
        results = when {
            query.isNotBlank() -> dao.search("%$query%")
            filter == "favorites" -> dao.favorites()
            filter == "trash" -> dao.trash()
            else -> dao.all()
        }
    }

    val mergeSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { out ->
        if (out != null) {
            val uris = results.filter { it.uri in selected }.map { Uri.parse(it.uri) }
            scope.launch {
                val result = runCatching { withContext(Dispatchers.IO) { PdfTools.merge(context, uris, out) } }
                status = if (result.isSuccess) "Merged ${uris.size} file(s)." else "Merge failed: ${result.exceptionOrNull()?.message}"
                selected = emptySet()
            }
        }
        pickMerge = false
    }

    val compressFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) {
            val docs = results.filter { it.uri in selected }
            scope.launch {
                val dir = DocumentFile.fromTreeUri(context, folder)
                var done = 0
                docs.forEach { doc ->
                    val base = doc.name.removeSuffix(".pdf")
                    val target = dir?.createFile("application/pdf", "${base}_compressed.pdf")
                    if (target != null) {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                CompressionTools.compress(context, Uri.parse(doc.uri), target.uri, 150, 72)
                            }
                        }
                        if (result.isSuccess) done++
                    }
                }
                status = "Compressed $done of ${docs.size} file(s)."
                selected = emptySet()
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Library") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            indexing = true
                            val store = com.docforge.app.data.RecentStore(context)
                            var n = 0
                            for (r in store.load()) {
                                val d = com.docforge.app.data.DocumentIndexer.index(context, Uri.parse(r.uri), r.name)
                                if (d != null) n++
                            }
                            indexedCount = n
                            indexing = false
                            results = dao.all()
                        }
                    }, enabled = !indexing) { Text(if (indexing) "Indexing…" else "Scan library") }
                    if (indexedCount > 0) Text("Indexed $indexedCount documents", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(query, { query = it }, label = { Text("Search documents") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all", "favorites", "trash").forEach { f ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f) })
                    }
                }
                if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
                results.forEach { doc ->
                    LibraryCard(
                        doc = doc,
                        selected = doc.uri in selected,
                        menuOpen = menuFor == doc.uri,
                        onOpenMenu = { menuFor = if (menuFor == doc.uri) null else doc.uri },
                        onCloseMenu = { menuFor = null },
                        onClick = {
                            if (selected.isEmpty()) onOpen(Uri.parse(doc.uri), doc.name) else {
                                selected = if (doc.uri in selected) selected - doc.uri else selected + doc.uri
                            }
                        },
                        onLongClick = {
                            selected = if (doc.uri in selected) selected - doc.uri else selected + doc.uri
                        },
                        onFavorite = {
                            scope.launch { dao.upsert(doc.copy(favorite = !doc.favorite)); results = reload(dao, filter, query) }
                        },
                        onTrash = {
                            scope.launch {
                                if (doc.trashed) dao.restoreUri(doc.uri) else dao.trashUri(doc.uri)
                                results = reload(dao, filter, query)
                            }
                        },
                        onTag = {
                            menuFor = null
                            tagText = doc.tags
                            tagDialog = true
                        },
                        onInfo = { status = "${doc.name} · ${doc.pageCount} page(s) · ${doc.uri}" }
                    )
                }
                if (results.isEmpty()) Text("No documents indexed yet. Open a PDF to index it.")
            }

            if (selected.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "${selected.size} selected",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        TextButton(onClick = { compressFolder.launch(null) }) { Text("Compress") }
                        TextButton(
                            enabled = selected.size >= 2,
                            onClick = { mergeSaver.launch("merged.pdf") }
                        ) { Text("Merge") }
                        TextButton(onClick = { tagDialog = true; tagText = "" }) { Text("Tag") }
                        TextButton(onClick = {
                            scope.launch {
                                selected.forEach { dao.trashUri(it) }
                                selected = emptySet()
                                results = reload(dao, filter, query)
                            }
                        }) { Text("Trash") }
                        TextButton(onClick = {
                            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                type = "application/pdf"
                                putParcelableArrayListExtra(
                                    Intent.EXTRA_STREAM,
                                    ArrayList(selected.map { Uri.parse(it) })
                                )
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(Intent.createChooser(intent, "Share PDFs")) }
                        }) { Text("Share") }
                        TextButton(onClick = { selected = emptySet() }) { Text("Done") }
                    }
                }
            }
        }
    }

    if (tagDialog) {
        AlertDialog(
            onDismissRequest = { tagDialog = false },
            title = { Text("Tags") },
            text = {
                OutlinedTextField(
                    value = tagText,
                    onValueChange = { tagText = it },
                    label = { Text("Comma separated tags") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val targets = if (selected.isEmpty()) emptyList() else selected
                        targets.forEach { uri ->
                            val doc = dao.get(uri) ?: return@forEach
                            dao.upsert(doc.copy(tags = tagText))
                        }
                        results = reload(dao, filter, query)
                    }
                    tagDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { tagDialog = false }) { Text("Cancel") } }
        )
    }
}

private suspend fun reload(
    dao: com.docforge.app.data.SearchDao,
    filter: String,
    query: String
): List<IndexedDoc> = when {
    query.isNotBlank() -> dao.search("%$query%")
    filter == "favorites" -> dao.favorites()
    filter == "trash" -> dao.trash()
    else -> dao.all()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryCard(
    doc: IndexedDoc,
    selected: Boolean,
    menuOpen: Boolean,
    onOpenMenu: () -> Unit,
    onCloseMenu: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavorite: () -> Unit,
    onTrash: () -> Unit,
    onTag: () -> Unit,
    onInfo: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .pointerInput(doc.uri) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                onOpenMenu()
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(12.dp)
        ) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    (if (selected) "✓ " else "") + doc.name,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.DropdownMenu(expanded = menuOpen, onDismissRequest = onCloseMenu) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Info") }, onClick = { onInfo(); onCloseMenu() })
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Tag") }, onClick = onTag)
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Favorite") }, onClick = { onFavorite(); onCloseMenu() })
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(if (doc.trashed) "Restore" else "Delete") },
                        onClick = { onTrash(); onCloseMenu() }
                    )
                }
            }
            Text(doc.uri, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            if (doc.tags.isNotBlank()) Text("Tags: ${doc.tags}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onFavorite) { Text(if (doc.favorite) "Unfavorite" else "Favorite") }
                TextButton(onClick = onTrash) { Text(if (doc.trashed) "Restore" else "Trash") }
            }
        }
    }
}
