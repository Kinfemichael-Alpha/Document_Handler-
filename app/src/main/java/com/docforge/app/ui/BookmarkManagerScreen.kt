package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.docforge.app.pdf.AutoToc
import com.docforge.app.pdf.BookmarkNode
import com.docforge.app.pdf.BookmarkTools
import com.docforge.app.pdf.TocEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Editable bookmark row. [level] is the nesting depth (1 = top level). */
data class EditBookmark(
    var title: String,
    var page: Int,
    var level: Int
)

/**
 * Bookmark manager: read the outline, edit it as a flat list with levels, and write it back.
 *
 * The flat list keeps the editing code small and predictable: moving a row up or down changes
 * its order, and indenting changes its parent when the tree is rebuilt on save.
 */
@Composable
fun BookmarkManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var items by remember { mutableStateOf<List<EditBookmark>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var editingText by remember { mutableStateOf("") }

    var toc by remember { mutableStateOf<List<TocEntry>>(emptyList()) }
    var prependToc by remember { mutableStateOf(false) }

    fun load(picked: Uri) {
        uri = picked
        scope.launch {
            busy = true
            val result = runCatching {
                withContext(Dispatchers.IO) { BookmarkTools.read(context, picked) }
            }
            busy = false
            result.fold(
                onSuccess = { tree ->
                    items = flatten(tree)
                    status = if (items.isEmpty()) "This PDF has no bookmarks yet." else "${items.size} bookmark(s)."
                },
                onFailure = { status = "Could not read bookmarks: ${it.message}" }
            )
        }
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { out ->
        val source = uri
        if (out != null && source != null) {
            scope.launch {
                busy = true
                val tree = build(items)
                val result = runCatching {
                    withContext(Dispatchers.IO) { BookmarkTools.saveWithBookmarks(context, source, tree, out) }
                }
                busy = false
                status = result.fold(
                    onSuccess = { "Saved a copy with ${items.size} bookmark(s)." },
                    onFailure = { "Could not save: ${it.message}" }
                )
            }
        }
    }

    val tocSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { out ->
        val source = uri
        if (out != null && source != null) {
            scope.launch {
                busy = true
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        AutoToc.apply(
                            context,
                            source,
                            toc,
                            prependToc,
                            "Contents",
                            out
                        )
                    }
                }
                busy = false
                status = result.fold(
                    onSuccess = { "Saved with ${toc.size} heading(s)${if (prependToc) " and a TOC page" else ""}." },
                    onFailure = { "Could not save: ${it.message}" }
                )
            }
        }
    }

    ToolScaffold(title = "Bookmarks", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PickPdfButton(label = uri?.let { "PDF: ${documentName(context, it)}" } ?: "Pick a PDF") { load(it) }
            if (busy) Text("Working…", style = MaterialTheme.typography.bodySmall)
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = uri != null,
                    onClick = {
                        items = items + EditBookmark("New bookmark", 1, 1)
                    }
                ) { Text("Add bookmark") }
                Button(
                    enabled = uri != null && items.isNotEmpty(),
                    onClick = { saver.launch("bookmarks.pdf") }
                ) { Text("Save PDF") }
            }

            items.forEachIndexed { index, item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(
                                "  ".repeat((item.level - 1).coerceIn(0, 6)) + item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text("p${item.page}", style = MaterialTheme.typography.labelSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = {
                                editing = index
                                editingText = item.title
                            }) { Text("Rename") }
                            TextButton(onClick = {
                                items = items.toMutableList().also { list ->
                                    val copy = item.copy(page = (item.page + 1).coerceAtMost(9999))
                                    list[index] = copy
                                }
                            }) { Text("Page +1") }
                            TextButton(onClick = {
                                items = items.toMutableList().also { list ->
                                    list[index] = item.copy(level = (item.level + 1).coerceAtMost(6))
                                }
                            }) { Text("In") }
                            TextButton(onClick = {
                                items = items.toMutableList().also { list ->
                                    list[index] = item.copy(level = (item.level - 1).coerceAtLeast(1))
                                }
                            }) { Text("Out") }
                            TextButton(
                                enabled = index > 0,
                                onClick = {
                                    items = items.toMutableList().also { list ->
                                        val previous = list[index - 1]
                                        list[index - 1] = list[index]
                                        list[index] = previous
                                    }
                                }
                            ) { Text("Up") }
                            TextButton(
                                enabled = index < items.size - 1,
                                onClick = {
                                    items = items.toMutableList().also { list ->
                                        val next = list[index + 1]
                                        list[index + 1] = list[index]
                                        list[index] = next
                                    }
                                }
                            ) { Text("Down") }
                            TextButton(onClick = { items = items.filterIndexed { i, _ -> i != index } }) { Text("Delete") }
                        }
                    }
                }
            }

            HorizontalDivider()
            Text("Auto table of contents", style = MaterialTheme.typography.titleSmall)
            Text(
                "Finds heading-like lines (larger font, bold, or numbered) and turns them into bookmarks.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = uri != null && !busy,
                    onClick = {
                        val source = uri ?: return@Button
                        scope.launch {
                            busy = true
                            val result = runCatching {
                                withContext(Dispatchers.IO) { AutoToc.detect(context, source) }
                            }
                            busy = false
                            result.fold(
                                onSuccess = { toc = it; status = "${it.size} heading(s) found." },
                                onFailure = { status = "Detection failed: ${it.message}" }
                            )
                        }
                    }
                ) { Text("Detect headings") }
                OutlinedButton(
                    enabled = toc.isNotEmpty(),
                    onClick = { tocSaver.launch("with_toc.pdf") }
                ) { Text("Apply") }
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = prependToc, onCheckedChange = { prependToc = it })
                Text("Add a TOC page at the front", style = MaterialTheme.typography.bodySmall)
            }
            Column(modifier = Modifier.heightIn(max = 320.dp)) {
                toc.forEach { entry ->
                    Text(
                        "  ".repeat((entry.level - 1).coerceIn(0, 4)) + entry.title +
                            "   ·  p${entry.pageIndex + 1}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        val editIndex = editing
        if (editIndex != null) {
            AlertDialog(
                onDismissRequest = { editing = null },
                title = { Text("Rename bookmark") },
                text = {
                    OutlinedTextField(
                        value = editingText,
                        onValueChange = { editingText = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        items = items.toMutableList().also { list ->
                            list[editIndex] = list[editIndex].copy(title = editingText)
                        }
                        editing = null
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
            )
        }
    }
}

/** Flattens the outline tree into editing rows, keeping nesting levels. */
fun flatten(nodes: List<BookmarkNode>, level: Int = 1): List<EditBookmark> {
    val out = ArrayList<EditBookmark>()
    nodes.forEach { node ->
        out += EditBookmark(node.title, node.pageIndex + 1, level)
        out += flatten(node.children, level + 1)
    }
    return out
}

/** Rebuilds the outline tree from the editing rows. A row nests under the nearest shallower row. */
fun build(items: List<EditBookmark>): List<BookmarkNode> {
    data class Builder(val title: String, val page: Int, val level: Int, val children: MutableList<Builder> = mutableListOf())
    val roots = mutableListOf<Builder>()
    val stack = ArrayList<Builder>()
    items.forEach { item ->
        val level = item.level.coerceAtLeast(1)
        val builder = Builder(item.title.ifBlank { "Untitled" }, (item.page - 1).coerceAtLeast(0), level)
        while (stack.isNotEmpty() && stack.last().level >= level) stack.removeAt(stack.size - 1)
        if (stack.isEmpty()) roots += builder else stack.last().children += builder
        stack += builder
    }
    fun convert(list: List<Builder>): List<BookmarkNode> =
        list.map { BookmarkNode(it.title, it.page, convert(it.children)) }
    return convert(roots)
}
