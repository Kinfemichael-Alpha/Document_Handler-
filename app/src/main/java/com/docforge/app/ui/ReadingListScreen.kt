package com.docforge.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.data.ReadingItem
import com.docforge.app.data.ReadingListStore
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.EmptyState

/** Queue of documents to read, with progress and order controls. */
@Composable
fun ReadingListScreen(onBack: () -> Unit, onOpen: (ReadingItem) -> Unit) {
    val context = LocalContext.current
    val store = remember { ReadingListStore(context.applicationContext) }
    var items by remember { mutableStateOf(store.load()) }

    fun update(next: List<ReadingItem>) {
        store.save(next)
        items = next
    }

    ToolScaffold(title = "Reading list", onBack = onBack) { padding ->
        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    icon = DocForgeIcons.read,
                    headline = "Nothing to read",
                    body = "Open a PDF and choose Add to reading list from its menu."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Text(
                        "${items.count { !it.done }} of ${items.size} still to read",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
                itemsIndexed(items, key = { _, item -> item.uri }) { index, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = item.done,
                            onCheckedChange = { done -> update(items.map { if (it.uri == item.uri) it.copy(done = done) else it }) }
                        )
                        Column(
                            modifier = Modifier.weight(1f).clickable { onOpen(item) }
                        ) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            val progress = if (item.total > 0) "Page ${item.page + 1} of ${item.total}" else "Not opened yet"
                            Text(
                                if (item.done) "Finished" else progress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                if (index > 0) {
                                    val next = items.toMutableList()
                                    val moved = next.removeAt(index)
                                    next.add(index - 1, moved)
                                    update(next)
                                }
                            },
                            enabled = index > 0
                        ) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up") }
                        IconButton(
                            onClick = {
                                if (index < items.lastIndex) {
                                    val next = items.toMutableList()
                                    val moved = next.removeAt(index)
                                    next.add(index + 1, moved)
                                    update(next)
                                }
                            },
                            enabled = index < items.lastIndex
                        ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down") }
                        OutlinedButton(onClick = { update(items.filterNot { it.uri == item.uri }) }) {
                            Text("Remove")
                        }
                    }
                }
            }
        }
    }
}
