package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.docforge.app.data.AppSettings
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeCard
import com.docforge.app.ui.design.DocForgeChip
import com.docforge.app.ui.design.DocForgeTheme
import com.docforge.app.ui.design.DocForgeTopBar
import com.docforge.app.ui.design.EmptyState
import com.docforge.app.ui.design.SectionHeader
import com.docforge.app.ui.design.listEntry

/**
 * Tools tab (v10): a search box, the six tools used last, then eight category cards. Tapping a
 * category opens the tools in it. Every tool in [ToolCatalog] is still reachable; merge, split
 * and read aloud ask for a file first.
 */
@Composable
fun ToolsScreen(
    vm: DocumentViewModel,
    onOpenTool: (String) -> Unit = {},
    onOpenDocument: (Uri, String) -> Unit = { _, _ -> },
    onOpenPalette: () -> Unit = {}
) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context.applicationContext) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val recentKeys by produceState(settings.recentTools, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) value = settings.recentTools
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        awaitDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var query by remember { mutableStateOf("") }
    var openCategory by remember { mutableStateOf<String?>(null) }

    val pickRead = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenDocument(uri, documentName(context, uri))
    }
    var pendingMerge by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pendingSplit by remember { mutableStateOf<Uri?>(null) }
    var pickTarget by remember { mutableStateOf<String?>(null) }

    val createMerged = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out != null) vm.merge(pendingMerge, out)
    }
    val pickMerge = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        when {
            uris.size >= 2 -> {
                pendingMerge = uris
                createMerged.launch("merged.pdf")
            }
            uris.isNotEmpty() -> vm.setStatus("Select at least two PDFs to merge.")
        }
    }
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { folder ->
        val input = pendingSplit
        if (folder != null && input != null) vm.split(input, folder)
    }
    val pickSplit = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingSplit = uri
            folderPicker.launch(null)
        }
    }

    fun openTool(tool: ToolEntry) {
        settings.recordTool(tool.key)
        // Keep the state in a var so a recomposition cannot reorder the pickers below.
        pickTarget = tool.key
        when (tool.key) {
            "merge" -> pickMerge.launch(arrayOf("application/pdf"))
            "split" -> pickSplit.launch(arrayOf("application/pdf"))
            "read" -> pickRead.launch(arrayOf("application/pdf"))
            else -> tool.route?.let(onOpenTool)
        }
    }

    val categories = ToolCategories.resolved()
    val allTools = categories.flatMap { it.tools() }
    val matches = if (query.isBlank()) emptyList() else allTools.filter { tool ->
        tool.title.contains(query, ignoreCase = true) ||
            tool.subtitle.contains(query, ignoreCase = true)
    }
    val recentTools = recentKeys.mapNotNull { ToolCatalog.byKey(it) }
    val category = openCategory?.let { key -> categories.firstOrNull { it.key == key } }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            DocForgeTopBar(
                title = category?.title ?: "Tools",
                onBack = if (category != null) {
                    { openCategory = null }
                } else null,
                subtitle = category?.description ?: "Every tool, sorted by what it does",
                actions = {
                    if (category == null) {
                        IconButton(onClick = onOpenPalette) {
                            Icon(Icons.Filled.Search, contentDescription = "Search actions")
                        }
                    }
                }
            )

            if (category == null) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("Search tools") },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    shape = DocForgeShapesMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.screenPadding)
                )
            }

            when {
                query.isNotBlank() && category == null -> {
                    if (matches.isEmpty()) {
                        EmptyState(
                            icon = DocForgeIconsSearch,
                            headline = "No matches for \"$query\"",
                            body = "Try a shorter word, such as compress or sign.",
                            actionLabel = "Clear search",
                            onAction = { query = "" }
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(Dimens.screenPadding),
                            verticalArrangement = Arrangement.spacedBy(Dimens.listItemGap)
                        ) {
                            itemsIndexed(matches, key = { _, tool -> tool.key }) { index, tool ->
                                ToolRow(tool, Modifier.listEntry(index)) { openTool(tool) }
                            }
                        }
                    }
                }
                category == null -> {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = Dimens.screenPadding,
                            end = Dimens.screenPadding,
                            top = Dimens.md,
                            bottom = Dimens.xl
                        ),
                        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap)
                    ) {
                        if (recentTools.isNotEmpty()) {
                            item {
                                SectionHeader("Recent tools", Modifier.listEntry(0))
                                Spacer(Modifier.height(Dimens.sm))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                                    items(recentTools, key = { it.key }) { tool ->
                                        DocForgeChip(
                                            label = tool.title,
                                            selected = false,
                                            onClick = { openTool(tool) }
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            SectionHeader("Categories", Modifier.listEntry(1))
                            Spacer(Modifier.height(Dimens.sm))
                            Column(verticalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                                categories.chunked(2).forEachIndexed { rowIndex, rowItems ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                                        rowItems.forEachIndexed { columnIndex, item ->
                                            CategoryCard(
                                                category = item,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .listEntry(rowIndex * 2 + columnIndex + 2)
                                            ) { openCategory = item.key }
                                        }
                                        if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        item {
                            Text(
                                "All ${allTools.size} tools are listed above. Nothing needs " +
                                    "an internet connection.",
                                style = MaterialTheme.typography.bodySmall,
                                color = DocForgeTheme.colors.textTertiary
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(Dimens.screenPadding),
                        verticalArrangement = Arrangement.spacedBy(Dimens.listItemGap)
                    ) {
                        itemsIndexed(category.tools(), key = { _, tool -> tool.key }) { index, tool ->
                            ToolRow(tool, Modifier.listEntry(index)) { openTool(tool) }
                        }
                    }
                }
            }
        }
    }
}

private val DocForgeShapesMedium = RoundedCornerShape(16.dp)
private val DocForgeIconsSearch = androidx.compose.material.icons.Icons.Filled.Search

/** One category card: icon, title, tool count, one-line description. */
@Composable
private fun CategoryCard(
    category: ToolCategory,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    DocForgeCard(modifier = modifier, onClick = onClick, raised = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.cardPadding)
                .semantics { contentDescription = "${category.title}, ${category.count} tools" },
            verticalArrangement = Arrangement.spacedBy(Dimens.xs)
        ) {
            Icon(
                category.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Dimens.iconLarge)
            )
            Text(category.title, style = MaterialTheme.typography.titleMedium)
            Text(
                "${category.count} tools",
                style = MaterialTheme.typography.bodySmall,
                color = DocForgeTheme.colors.textTertiary
            )
            Text(
                category.description,
                style = MaterialTheme.typography.bodySmall,
                color = DocForgeTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** One tool row inside a category or a search result. */
@Composable
private fun ToolRow(tool: ToolEntry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    DocForgeCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.md)
        ) {
            Icon(
                tool.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Dimens.iconMedium)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    tool.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    tool.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DocForgeTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
