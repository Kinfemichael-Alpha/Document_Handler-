package com.docforge.app.ui

import android.content.Intent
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.docforge.app.data.SearchIndex
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.EmptyState
import com.docforge.app.workflow.Bundle
import com.docforge.app.workflow.BundleBuilder
import com.docforge.app.workflow.BundleDoc
import com.docforge.app.workflow.BundleStore
import com.docforge.app.workflow.BundleTemplate
import com.docforge.app.workflow.OperationKind
import com.docforge.app.workflow.OperationQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bundles: named collections with a purpose. A bundle can be opened as tabs, searched, shared as
 * several files, or exported as one PDF with a cover, a contents page and dividers.
 */
@Composable
fun BundlesScreen(onBack: () -> Unit, onOpenDocument: (Uri, String) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { BundleStore(context) }
    var bundles by remember { mutableStateOf(store.load()) }
    var openId by remember { mutableStateOf<String?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var createTemplate by remember { mutableStateOf(BundleTemplate.CASE_FILE) }
    var templateMenu by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newDescription by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchHits by remember { mutableStateOf(listOf<String>()) }
    var manifestImport by remember { mutableStateOf(false) }

    val saveBundlePdf = rememberTempFileSaver { ok ->
        status = if (ok) "Bundle PDF saved." else "The bundle PDF was not saved."
    }

    fun refresh() {
        bundles = store.load()
    }

    fun update(bundle: Bundle) {
        store.upsert(bundle)
        refresh()
    }

    val addDocuments = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val bundle = bundles.firstOrNull { it.id == openId } ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val added = uris.map { BundleDoc(it.toString(), documentName(context, it)) }
        update(bundle.copy(docs = (bundle.docs + added).distinctBy { it.uri }))
        status = "${added.size} document(s) added."
    }

    val saveManifest = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val bundle = bundles.firstOrNull { it.id == openId }
        if (uri != null && bundle != null) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use {
                        it.write(store.manifest(bundle).toByteArray(Charsets.UTF_8))
                    }
                }
                status = "Bundle manifest saved."
            }
        }
    }

    val readManifest = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }
                        .getOrNull().orEmpty()
                }
                val imported = withContext(Dispatchers.IO) { store.importManifest(text) }
                status = if (imported != null) "Imported \"${imported.name}\"." else "That file is not a bundle."
                refresh()
            }
        }
    }

    WfScaffold("Document bundles", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showCreate = true }) { Text("Create bundle") }
                OutlinedButton(onClick = { readManifest.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                    Text("Import")
                }
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)

            if (bundles.isEmpty()) {
                EmptyState(
                    icon = DocForgeIcons.layers,
                    headline = "No bundles",
                    body = "A bundle keeps related documents together: a case, an invoice set, a project. Export it as one PDF with a cover and contents."
                )
            }

            bundles.forEach { bundle ->
                val open = openId == bundle.id
                WfCard(bundle.name) {
                    Text(bundle.description, style = MaterialTheme.typography.bodySmall)
                    Text("${bundle.docs.size} document(s)", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { openId = if (open) null else bundle.id }) {
                            Text(if (open) "Close" else "Open")
                        }
                        TextButton(onClick = { addDocuments.launch(arrayOf("application/pdf")) }) { Text("Add") }
                        TextButton(onClick = { store.delete(bundle.id); refresh() }) { Text("Delete") }
                    }

                    if (open) {
                        bundle.docs.forEachIndexed { index, doc ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(
                                    "${index + 1}. ${doc.name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    update(bundle.copy(docs = bundle.docs.filterIndexed { i, _ -> i != index }))
                                }) { Text("✕") }
                            }
                        }
                        if (bundle.docs.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = {
                                    bundle.docs.forEach { onOpenDocument(Uri.parse(it.uri), it.name) }
                                }) { Text("Open all") }
                                TextButton(onClick = {
                                    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                        type = "application/pdf"
                                        putParcelableArrayListExtra(
                                            Intent.EXTRA_STREAM,
                                            ArrayList(bundle.docs.map { Uri.parse(it.uri) })
                                        )
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(Intent.createChooser(intent, "Share bundle")) }
                                }) { Text("Share all") }
                                TextButton(onClick = {
                                    OperationQueue.enqueue(
                                        context,
                                        OperationKind.BUNDLE,
                                        "Bundle ${bundle.name}",
                                        "",
                                        bundle.name,
                                        mapOf("bundleId" to bundle.id)
                                    )
                                    status = "The bundle PDF is built in the background. See Operations for the result."
                                }) { Text("Export PDF") }
                                TextButton(onClick = { saveManifest.launch(bundle.name.replace(' ', '_') + ".bundle.json") }) {
                                    Text("Manifest")
                                }
                            }
                        }

                        WfField(searchQuery, { searchQuery = it }, "Search inside this bundle")
                        TextButton(
                            enabled = searchQuery.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    searchHits = withContext(Dispatchers.IO) {
                                        val dao = SearchIndex.get(context).dao()
                                        bundle.docs.mapNotNull { doc ->
                                            val indexed = dao.get(doc.uri) ?: return@mapNotNull null
                                            if (indexed.text.contains(searchQuery, ignoreCase = true)) {
                                                doc.name
                                            } else {
                                                null
                                            }
                                        }
                                    }
                                    status = "${searchHits.size} document(s) contain \"$searchQuery\"."
                                }
                            }
                        ) { Text("Search") }
                        searchHits.forEach { hit ->
                            Text("• $hit", style = MaterialTheme.typography.bodySmall)
                        }

                        Text("Cover", style = MaterialTheme.typography.labelSmall)
                        WfField(bundle.coverTitle, { update(bundle.copy(coverTitle = it)) }, "Cover title")
                        WfField(bundle.coverSubtitle, { update(bundle.copy(coverSubtitle = it)) }, "Cover subtitle")
                        WfField(bundle.coverColor, { update(bundle.copy(coverColor = it)) }, "Cover colour (hex, e.g. #15213A)")
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Create bundle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { templateMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Template: ${createTemplate.label}")
                    }
                    DropdownMenu(expanded = templateMenu, onDismissRequest = { templateMenu = false }) {
                        BundleTemplate.entries.forEach { template ->
                            DropdownMenuItem(
                                text = { Text(template.label) },
                                onClick = {
                                    templateMenu = false
                                    createTemplate = template
                                    newName = template.defaultName
                                    newDescription = template.description
                                }
                            )
                        }
                    }
                    WfField(newName, { newName = it }, "Name")
                    WfField(newDescription, { newDescription = it }, "Description")
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val bundle = Bundle(
                            name = newName.trim(),
                            description = newDescription.trim(),
                            templateLabel = createTemplate.label,
                            coverTitle = newName.trim(),
                            coverSubtitle = createTemplate.label
                        )
                        store.upsert(bundle)
                        openId = bundle.id
                        showCreate = false
                        newName = ""
                        newDescription = ""
                        refresh()
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
        )
    }
}
