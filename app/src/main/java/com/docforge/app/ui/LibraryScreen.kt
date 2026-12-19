package com.docforge.app.ui

import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.data.IndexedDoc
import com.docforge.app.data.SearchIndex
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dao = remember { SearchIndex.get(context).dao() }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(listOf<IndexedDoc>()) }
    var filter by remember { mutableStateOf("all") }
    var indexing by remember { mutableStateOf(false) }
    var indexedCount by remember { mutableStateOf(0) }

    LaunchedEffect(filter, query) {
        scope.launch {
            results = when {
                query.isNotBlank() -> dao.search("%$query%")
                filter == "favorites" -> dao.favorites()
                filter == "trash" -> dao.trash()
                else -> dao.all()
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Library") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    scope.launch {
                        indexing = true
                        val store = com.docforge.app.data.RecentStore(context)
                        val recents = store.load()
                        var n = 0
                        for (r in recents) {
                            val uri = android.net.Uri.parse(r.uri)
                            val d = com.docforge.app.data.DocumentIndexer.index(context, uri, r.name)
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
            results.forEach { d ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(d.name, style = MaterialTheme.typography.titleSmall)
                        Text(d.uri, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        if (d.tags.isNotBlank()) Text("Tags: ${d.tags}", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                scope.launch { dao.upsert(d.copy(favorite = !d.favorite)) }
                            }) { Text(if (d.favorite) "Unfavorite" else "Favorite") }
                            if (!d.trashed) TextButton(onClick = { scope.launch { dao.trashUri(d.uri) } }) { Text("Trash") }
                            else TextButton(onClick = { scope.launch { dao.restoreUri(d.uri) } }) { Text("Restore") }
                        }
                    }
                }
            }
            if (results.isEmpty()) Text("No documents indexed yet. Open a PDF to index it.")
        }
    }
}