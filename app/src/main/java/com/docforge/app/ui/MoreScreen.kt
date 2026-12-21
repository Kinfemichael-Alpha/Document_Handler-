package com.docforge.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeCard
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.DocForgeRow
import com.docforge.app.ui.design.DocForgeTheme
import com.docforge.app.ui.design.DocForgeTopBar
import com.docforge.app.ui.design.SectionHeader
import com.docforge.app.ui.design.listEntry

/**
 * More tab (v10): the short list of everything that is not a document or a tool.
 *
 * Each row opens an existing screen, so nothing from v2-v9 became unreachable when the bottom
 * bar went from two items to five.
 */
@Composable
fun MoreScreen(
    onOpenRoute: (String) -> Unit,
    onOpenPalette: () -> Unit
) {
    data class Entry(val title: String, val subtitle: String, val route: String)

    val groups = listOf(
        "Workflow" to listOf(
            Entry("Inbox", "New documents waiting for a decision", Routes.INBOX),
            Entry("Recipes", "Record once, replay on any document", Routes.RECIPES),
            Entry("Bundles", "Collections with a cover and contents page", Routes.BUNDLES),
            Entry("Background operations", "Running tasks and their results", Routes.OPERATIONS),
            Entry("Quick access", "Recent actions, gestures and voice", Routes.QUICK_ACCESS),
            Entry("Auto-naming", "Names, batch rename and folder rules", Routes.AUTONAMING),
            Entry("Smart suggestions", "What the app notices and may suggest", Routes.SUGGESTIONS),
            Entry("Workflow settings", "Inbox, recovery and diagnostic bundle", Routes.WORKFLOW_SETTINGS)
        ),
        "Reading" to listOf(
            Entry("Reading list", "A queue of documents to read next", Routes.READING_LIST),
            Entry("Reading stats", "Pages read and time spent", Routes.STATS),
            Entry("Bookmarks", "Edit the outline and build a TOC", Routes.BOOKMARKS)
        ),
        "App" to listOf(
            Entry("Settings", "Appearance, reading, privacy and storage", Routes.SETTINGS),
            Entry("Custom shortcuts", "Reorder tools and pin quick actions", Routes.CUSTOMIZE),
            Entry("Library", "Search, tag, favorite and trash", Routes.LIBRARY),
            Entry("User guide", "How each feature works", Routes.HELP),
            Entry("About", "Version, privacy and licenses", Routes.ABOUT)
        )
    )

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            DocForgeTopBar(
                title = "More",
                actions = {
                    androidx.compose.material3.IconButton(onClick = onOpenPalette) {
                        androidx.compose.material3.Icon(
                            DocForgeIcons.search,
                            contentDescription = "Search everything"
                        )
                    }
                }
            )
            LazyColumn(
                contentPadding = PaddingValues(Dimens.screenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.lg),
                modifier = Modifier.fillMaxSize()
            ) {
                groups.forEach { (groupTitle, entries) ->
                    item(key = "header-$groupTitle") {
                        SectionHeader(groupTitle)
                    }
                    itemsIndexed(entries, key = { _, entry -> entry.route }) { index, entry ->
                        DocForgeCard(modifier = Modifier.fillMaxWidth().listEntry(index)) {
                            DocForgeRow(
                                title = entry.title,
                                subtitle = entry.subtitle,
                                icon = DocForgeIcons.document,
                                onClick = { onOpenRoute(entry.route) }
                            )
                        }
                    }
                }
                item {
                    Column(Modifier.padding(top = Dimens.sm)) {
                        androidx.compose.material3.Text(
                            "DocForge 10.0.0 · offline only · English",
                            style = MaterialTheme.typography.bodySmall,
                            color = DocForgeTheme.colors.textTertiary
                        )
                    }
                }
            }
        }
    }
}
