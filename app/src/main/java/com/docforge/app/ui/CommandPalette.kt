package com.docforge.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeTheme

/**
 * A row in the command palette. [group] decides the section: recent actions first, then smart
 * suggestions, then recipes, then every tool by category.
 */
data class PaletteAction(
    val label: String,
    val group: String,
    val detail: String = "",
    val run: () -> Unit
)

/**
 * The universal command palette (v10). A full-screen overlay: search box at the top, grouped
 * results below, one tap runs an action, a long press shows what it does.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CommandPalette(
    actions: List<PaletteAction>,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var detailFor by remember { mutableStateOf<PaletteAction?>(null) }

    val filtered = remember(query, actions) {
        if (query.isBlank()) actions
        else actions.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.detail.contains(query, ignoreCase = true) ||
                it.group.contains(query, ignoreCase = true)
        }
    }
    val grouped = filtered.groupBy { it.group }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Dimens.screenPadding, vertical = Dimens.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search actions, tools and recipes") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close search")
                }
            }

            if (filtered.isEmpty()) {
                Column(Modifier.padding(Dimens.lg)) {
                    Text("No matches for \"$query\"", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Try a shorter word, such as compress or sign.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DocForgeTheme.colors.textSecondary
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = Dimens.screenPadding,
                        end = Dimens.screenPadding,
                        bottom = Dimens.xl
                    )
                ) {
                    grouped.forEach { (group, items) ->
                        item(key = "header-$group") {
                            Text(
                                group.uppercase(),
                                style = MaterialTheme.typography.bodySmall,
                                color = DocForgeTheme.colors.textTertiary,
                                modifier = Modifier.padding(
                                    start = Dimens.xs,
                                    top = Dimens.md,
                                    bottom = Dimens.xs
                                )
                            )
                        }
                        itemsIndexed(items, key = { index, action -> "$group-$index-${action.label}" }) { _, action ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .combinedClickable(
                                        onClick = {
                                            action.run()
                                            onDismiss()
                                        },
                                        onLongClick = { detailFor = action }
                                    )
                            ) {
                                Column(Modifier.padding(horizontal = Dimens.md, vertical = Dimens.sm)) {
                                    Text(
                                        action.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (action.detail.isNotBlank()) {
                                        Text(
                                            action.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DocForgeTheme.colors.textTertiary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(Dimens.md))
                        Text(
                            "Tap to run. Long-press for details.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DocForgeTheme.colors.textTertiary
                        )
                    }
                }
            }
        }
    }

    detailFor?.let { action ->
        AlertDialog(
            onDismissRequest = { detailFor = null },
            title = { Text(action.label) },
            text = {
                Text(
                    "${action.group}${if (action.detail.isNotBlank()) "\n\n${action.detail}" else ""}"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    action.run()
                    detailFor = null
                    onDismiss()
                }) { Text("Run") }
            },
            dismissButton = {
                TextButton(onClick = { detailFor = null }) { Text("Close") }
            }
        )
    }
}
