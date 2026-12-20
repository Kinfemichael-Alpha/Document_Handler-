package com.docforge.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import com.docforge.app.data.Portfolio
import com.docforge.app.data.PortfolioDoc
import com.docforge.app.data.PortfolioStore
import com.docforge.app.pdf.PortfolioBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Collections of documents rendered as one PDF with a cover and a table of contents. */
@Composable
fun PortfolioScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { PortfolioStore(context.applicationContext) }
    var list by remember { mutableStateOf(store.load()) }
    var creating by remember { mutableStateOf(false) }
    var addingTo by remember { mutableStateOf<Portfolio?>(null) }
    var saveTarget by remember { mutableStateOf<Portfolio?>(null) }
    var captionFor by remember { mutableStateOf<Pair<Portfolio, PortfolioDoc>?>(null) }
    var caption by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    val pickForPortfolio = rememberPdfPicker { uri ->
        val portfolio = addingTo ?: return@rememberPdfPicker
        val name = resolveDocumentName(context, uri)
        val doc = PortfolioDoc(uri.toString(), name)
        val updated = portfolio.copy(documents = portfolio.documents + doc)
        store.upsert(updated)
        list = store.load()
        addingTo = null
        captionFor = updated to doc
        caption = ""
    }

    val save = rememberPdfCreator { out ->
        val portfolio = saveTarget ?: return@rememberPdfCreator
        busy = true
        scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { PortfolioBuilder.build(context, portfolio, out) } }
            failed = result.isFailure
            message = result.fold({ "Portfolio PDF saved." }, { "Failed: ${it.message}" })
            busy = false
        }
    }

    ToolScaffold(title = "Portfolios", onBack = onBack) { padding ->
        if (creating) {
            NameDialog(
                title = "New portfolio",
                onDismiss = { creating = false },
                onSave = { name, description ->
                    store.upsert(Portfolio(title = name, description = description))
                    list = store.load()
                    creating = false
                }
            )
        }
        captionFor?.let { (portfolio, doc) ->
            AlertDialog(
                onDismissRequest = { captionFor = null },
                title = { Text("Caption") },
                text = {
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it },
                        label = { Text("Shown above the document") },
                        minLines = 2
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val updated = portfolio.copy(
                            documents = portfolio.documents.map { if (it.uri == doc.uri) it.copy(caption = caption) else it }
                        )
                        store.upsert(updated)
                        list = store.load()
                        captionFor = null
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { captionFor = null }) { Text("Skip") } }
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = { creating = true }) { Text("New portfolio") }
                }
            }
            if (list.isEmpty()) {
                item { Text("No portfolios yet.", style = MaterialTheme.typography.bodyMedium) }
            }
            items(list, key = { it.id }) { portfolio ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(portfolio.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        portfolio.description.ifBlank { "${portfolio.documents.size} document(s)" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    portfolio.documents.forEach { doc ->
                        Text(
                            "· ${doc.name}${if (doc.caption.isNotBlank()) " — ${doc.caption}" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { addingTo = portfolio; pickForPortfolio() }) { Text("Add PDF") }
                        OutlinedButton(
                            onClick = {
                                saveTarget = portfolio
                                save("portfolio_${System.currentTimeMillis()}.pdf")
                            },
                            enabled = !busy && portfolio.documents.isNotEmpty()
                        ) { Text(if (busy) "Building…" else "Build PDF") }
                        OutlinedButton(onClick = { store.delete(portfolio.id); list = store.load() }) { Text("Delete") }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
            }
            item {
                Text(
                    message.ifBlank {
                        "Building writes a cover page, a contents page and one caption page before each document."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    }
}

/** Resolves a display name for a picked URI without a composable context. */
private fun resolveDocumentName(context: android.content.Context, uri: Uri): String {
    var name: String? = null
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index)
            }
        }
    }
    return name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "document.pdf"
}

/** Two-field dialog used for a new portfolio. */
@Composable
fun NameDialog(
    title: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.ifBlank { "Portfolio" }, description) }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
