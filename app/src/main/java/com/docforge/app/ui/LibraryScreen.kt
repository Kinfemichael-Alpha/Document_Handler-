package com.docforge.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import com.docforge.app.data.IndexedDoc
import com.docforge.app.data.SearchIndex
import com.docforge.app.pdf.CompressionTools
import com.docforge.app.pdf.PdfTools
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeButton
import com.docforge.app.ui.design.DocForgeButtonVariant
import com.docforge.app.ui.design.DocForgeCard
import com.docforge.app.ui.design.DocForgeChip
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.DocForgeTheme
import com.docforge.app.ui.design.DocForgeTopBar
import com.docforge.app.ui.design.EmptyState
import com.docforge.app.ui.design.listEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DocFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    RECENT("Recent"),
    TAGGED("Tagged"),
    TRASH("Trash")
}

private enum class DocSort(val label: String) {
    NAME("Name"),
    DATE("Date"),
    PAGES("Pages")
}

/**
 * Docs tab (v10): search, filter chips, sort chips, grid or list, and a multi-select bar.
 *
 * Long-press a card to select it. The bottom bar then offers compress, merge, tag, trash and
 * share for the whole selection - the same actions as the v8a library.
 */
@Composable
fun LibraryScreen(
    onBack: (() -> Unit)? = null,
    onOpen: (Uri, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val dao = remember { SearchIndex.get(context).dao() }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(listOf<IndexedDoc>()) }
    var loaded by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(DocFilter.ALL) }
    var sort by remember { mutableStateOf(DocSort.DATE) }
    var ascending by remember { mutableStateOf(false) }
    var grid by remember { mutableStateOf(true) }
    var indexing by remember { mutableStateOf(false) }
    var indexedCount by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var status by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var tagDialog by remember { mutableStateOf(false) }
    var tagText by remember { mutableStateOf("") }
    var confirmTrash by remember { mutableStateOf(false) }

    suspend fun load(): List<IndexedDoc> {
        val rows = when {
            query.isNotBlank() -> dao.search("%$query%")
            filter == DocFilter.FAVORITES -> dao.favorites()
            filter == DocFilter.TRASH -> dao.trash()
            else -> dao.all()
        }
        val byFilter = when (filter) {
            DocFilter.TAGGED -> rows.filter { it.tags.isNotBlank() }
            DocFilter.RECENT -> rows.sortedByDescending { it.indexedAt }.take(20)
            else -> rows
        }
        val sorted = when (sort) {
            DocSort.NAME -> byFilter.sortedBy { it.name.lowercase() }
            DocSort.DATE -> byFilter.sortedBy { it.indexedAt }
            DocSort.PAGES -> byFilter.sortedBy { it.pageCount }
        }
        return if (ascending) sorted else sorted.reversed()
    }

    LaunchedEffect(filter, query, sort, ascending) {
        results = load()
        loaded = true
    }

    val mergeSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out != null) {
            val uris = results.filter { it.uri in selected }.map { Uri.parse(it.uri) }
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) { PdfTools.merge(context, uris, out) }
                }
                status = if (result.isSuccess) "Merged ${uris.size} file(s)."
                else "Merge failed: ${result.exceptionOrNull()?.message}"
                selected = emptySet()
            }
        }
    }

    val compressFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { folder ->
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

    fun scanLibrary() {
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
            results = load()
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            DocForgeTopBar(
                title = if (selected.isEmpty()) "Documents" else "${selected.size} selected",
                onBack = if (selected.isNotEmpty()) {
                    { selected = emptySet() }
                } else onBack,
                subtitle = if (selected.isEmpty()) "${results.size} indexed" else null,
                actions = {
                    IconButton(onClick = {
                        grid = !grid
                        status = if (grid) "Grid view" else "List view"
                    }) {
                        Icon(
                            if (grid) DocForgeIcons.document else DocForgeIcons.layers,
                            contentDescription = if (grid) "Switch to list view" else "Switch to grid view"
                        )
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Library actions")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (indexing) "Indexing…" else "Scan library") },
                                enabled = !indexing,
                                onClick = { menuOpen = false; scanLibrary() }
                            )
                            DropdownMenuItem(
                                text = { Text("Sort: ${sort.label}") },
                                onClick = {
                                    menuOpen = false
                                    sort = DocSort.entries[(sort.ordinal + 1) % DocSort.entries.size]
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (ascending) "Descending" else "Ascending") },
                                onClick = { menuOpen = false; ascending = !ascending }
                            )
                        }
                    }
                }
            )

            Column(Modifier.padding(horizontal = Dimens.screenPadding)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("Search documents") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Dimens.xs))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.xs)) {
                    items(DocFilter.entries.toList()) { item ->
                        DocForgeChip(
                            label = item.label,
                            selected = filter == item,
                            onClick = { filter = item }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.xs)) {
                    items(DocSort.entries.toList()) { item ->
                        DocForgeChip(
                            label = if (sort == item) "${item.label} ${if (ascending) "↑" else "↓"}" else item.label,
                            selected = sort == item,
                            onClick = {
                                if (sort == item) ascending = !ascending else {
                                    sort = item
                                    ascending = item == DocSort.NAME
                                }
                            }
                        )
                    }
                }
                if (status.isNotBlank()) {
                    Text(
                        status,
                        style = MaterialTheme.typography.bodySmall,
                        color = DocForgeTheme.colors.textTertiary
                    )
                }
            }

            if (loaded && results.isEmpty()) {
                when {
                    query.isNotBlank() -> EmptyState(
                        icon = DocForgeIcons.search,
                        headline = "No matches for \"$query\"",
                        body = "Try a shorter word, or clear the search.",
                        actionLabel = "Clear search",
                        onAction = { query = "" }
                    )
                    filter == DocFilter.FAVORITES -> EmptyState(
                        icon = DocForgeIcons.favouriteOff,
                        headline = "No favorites",
                        body = "Star a document and it waits here.",
                        actionLabel = "Browse library",
                        onAction = { filter = DocFilter.ALL }
                    )
                    filter == DocFilter.TRASH -> EmptyState(
                        icon = DocForgeIcons.delete,
                        headline = "Trash is empty",
                        body = "Deleted documents wait here before you remove them."
                    )
                    else -> EmptyState(
                        icon = DocForgeIcons.folder,
                        headline = "No documents yet",
                        body = "Scan library reads the documents you already opened, then lists them here.",
                        actionLabel = if (indexing) "Indexing…" else "Scan library",
                        onAction = { if (!indexing) scanLibrary() }
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (grid) 2 else 1),
                    contentPadding = PaddingValues(Dimens.screenPadding),
                    verticalArrangement = Arrangement.spacedBy(Dimens.listItemGap),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.listItemGap),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(results, key = { _, doc -> doc.uri }) { index, doc ->
                        DocumentCard(
                            doc = doc,
                            selected = doc.uri in selected,
                            compact = grid,
                            modifier = Modifier.listEntry(index),
                            onClick = {
                                if (selected.isEmpty()) {
                                    onOpen(Uri.parse(doc.uri), doc.name)
                                } else {
                                    selected = if (doc.uri in selected) selected - doc.uri
                                    else selected + doc.uri
                                }
                            },
                            onLongClick = {
                                selected = if (doc.uri in selected) selected - doc.uri
                                else selected + doc.uri
                            },
                            onMenu = { menuFor = doc.uri },
                            onFavorite = {
                                scope.launch {
                                    dao.upsert(doc.copy(favorite = !doc.favorite))
                                    results = load()
                                }
                            }
                        )
                    }
                }
            }

            if (selected.isNotEmpty()) {
                Surface(tonalElevation = 4.dp, color = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dimens.sm, vertical = Dimens.xs)
                    ) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.xs)) {
                            item {
                                DocForgeButton(
                                    text = "Compress",
                                    onClick = { compressFolder.launch(null) },
                                    variant = DocForgeButtonVariant.Secondary
                                )
                            }
                            item {
                                DocForgeButton(
                                    text = "Merge",
                                    onClick = { mergeSaver.launch("merged.pdf") },
                                    enabled = selected.size >= 2,
                                    variant = DocForgeButtonVariant.Secondary
                                )
                            }
                            item {
                                DocForgeButton(
                                    text = "Tag",
                                    onClick = { tagText = ""; tagDialog = true },
                                    variant = DocForgeButtonVariant.Secondary
                                )
                            }
                            item {
                                DocForgeButton(
                                    text = "Trash",
                                    onClick = { confirmTrash = true },
                                    variant = DocForgeButtonVariant.Secondary
                                )
                            }
                            item {
                                DocForgeButton(
                                    text = "Share",
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "application/pdf"
                                            putParcelableArrayListExtra(
                                                Intent.EXTRA_STREAM,
                                                ArrayList(selected.map { Uri.parse(it) })
                                            )
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(intent, "Share PDFs"))
                                        }
                                    },
                                    variant = DocForgeButtonVariant.Secondary
                                )
                            }
                            item {
                                DocForgeButton(
                                    text = "Done",
                                    onClick = { selected = emptySet() },
                                    variant = DocForgeButtonVariant.Text
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Per-document overflow menu, shared by all cards.
    Box {
        val target = menuFor?.let { uri -> results.firstOrNull { it.uri == uri } }
        DropdownMenu(expanded = target != null, onDismissRequest = { menuFor = null }) {
            if (target != null) {
                DropdownMenuItem(
                    text = { Text("Info") },
                    onClick = {
                        status = "${target.name} · ${target.pageCount} page(s)"
                        menuFor = null
                    }
                )
                DropdownMenuItem(
                    text = { Text("Tags") },
                    onClick = {
                        selected = setOf(target.uri)
                        tagText = target.tags
                        tagDialog = true
                        menuFor = null
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (target.favorite) "Remove favorite" else "Add favorite") },
                    onClick = {
                        scope.launch {
                            dao.upsert(target.copy(favorite = !target.favorite))
                            results = load()
                        }
                        menuFor = null
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (target.trashed) "Restore" else "Move to trash") },
                    onClick = {
                        scope.launch {
                            if (target.trashed) dao.restoreUri(target.uri) else dao.trashUri(target.uri)
                            results = load()
                        }
                        menuFor = null
                    }
                )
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
                        selected.forEach { uri ->
                            val doc = dao.get(uri) ?: return@forEach
                            dao.upsert(doc.copy(tags = tagText))
                        }
                        results = load()
                        selected = emptySet()
                    }
                    tagDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { tagDialog = false }) { Text("Cancel") } }
        )
    }

    if (confirmTrash) {
        AlertDialog(
            onDismissRequest = { confirmTrash = false },
            title = { Text("Move ${selected.size} document(s) to trash?") },
            text = { Text("They can be restored from the Trash filter.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        selected.forEach { dao.trashUri(it) }
                        selected = emptySet()
                        results = load()
                    }
                    confirmTrash = false
                }) { Text("Move to trash") }
            },
            dismissButton = { TextButton(onClick = { confirmTrash = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentCard(
    doc: IndexedDoc,
    selected: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
    onFavorite: () -> Unit
) {
    DocForgeCard(modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(Dimens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.xs)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(Dimens.icon)
                    )
                    Spacer(Modifier.size(Dimens.xs))
                }
                if (compact) {
                    RecentThumbnail(Uri.parse(doc.uri), Modifier.fillMaxWidth().height(96.dp))
                } else {
                    Icon(
                        DocForgeIcons.document,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.size(Dimens.xs))
                    Text(
                        doc.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (compact) {
                Text(
                    doc.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                buildString {
                    if (doc.pageCount > 0) append("${doc.pageCount} pages · ")
                    if (doc.tags.isNotBlank()) append(doc.tags.split(',').first().trim())
                    else if (doc.trashed) append("In trash")
                },
                style = MaterialTheme.typography.bodySmall,
                color = DocForgeTheme.colors.textTertiary,
                maxLines = 1
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (doc.favorite) DocForgeIcons.favourite else DocForgeIcons.favouriteOff,
                        contentDescription = if (doc.favorite) "Remove favorite" else "Add favorite",
                        modifier = Modifier.size(Dimens.icon),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onMenu) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "More actions for ${doc.name}"
                    )
                }
            }
        }
    }
}
