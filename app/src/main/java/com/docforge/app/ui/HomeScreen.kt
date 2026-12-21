package com.docforge.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.docforge.app.data.AppSettings
import com.docforge.app.data.RecentDoc
import com.docforge.app.workflow.ContinueEntry
import com.docforge.app.workflow.ContinueWorking
import com.docforge.app.workflow.InboxStore
import com.docforge.app.workflow.RecipeStore
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeBadge
import com.docforge.app.ui.design.DocForgeButton
import com.docforge.app.ui.design.DocForgeCard
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.DocForgeTheme
import com.docforge.app.ui.design.DocForgeTopBar
import com.docforge.app.ui.design.EmptyState
import com.docforge.app.ui.design.SectionHeader
import com.docforge.app.ui.design.listEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/**
 * Home dashboard (v10). Top to bottom: greeting, continue working, four quick actions, one quiet
 * suggestion, recent documents, recipes that can run now. When nothing is saved yet the screen
 * shows one empty state with one button, not an empty grid of cards.
 */
@Composable
fun HomeScreen(
    vm: DocumentViewModel,
    onOpen: (Uri, String) -> Unit,
    onOpenTool: (String) -> Unit,
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPalette: () -> Unit,
    onCustomize: () -> Unit,
    onHelp: () -> Unit,
    onOpenRecipes: () -> Unit
) {
    val context = LocalContext.current
    val recents by vm.recents.collectAsState()
    val settings = remember { AppSettings(context.applicationContext) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var showMenu by remember { mutableStateOf(false) }

    // Counts, continue-working entries and recipes refresh whenever Home comes back to the front.
    val homeState by produceState(
        Triple(0, emptyList<ContinueEntry>(), emptyList<String>()),
        lifecycleOwner
    ) {
        fun read() {
            value = Triple(
                InboxStore(context.applicationContext).count(),
                ContinueWorking(context.applicationContext).entries(3),
                RecipeStore(context.applicationContext).load().map { it.name }.take(3)
            )
        }
        read()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) read()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        awaitDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val inboxCount = homeState.first
    val continueEntries = homeState.second
    val recipeNames = homeState.third

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.open(uri) { name -> onOpen(uri, name) }
    }

    fun openPdf() = picker.launch(arrayOf("application/pdf"))

    fun openTool(key: String) {
        val tool = ToolCatalog.byKey(key) ?: return
        settings.recordTool(key)
        when {
            tool.key == "read" || tool.key == "merge" || tool.key == "split" -> openPdf()
            tool.route != null -> onOpenTool(tool.route)
        }
    }

    Column(Modifier.fillMaxSize()) {
        DocForgeTopBar(
            title = "DocForge",
            subtitle = greeting(),
            actions = {
                IconButton(onClick = onOpenPalette) {
                    Icon(Icons.Filled.Search, contentDescription = "Search everything")
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            onClick = { showMenu = false; onOpenSettings() }
                        )
                        DropdownMenuItem(
                            text = { Text("Custom shortcuts") },
                            onClick = { showMenu = false; onCustomize() }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear recents") },
                            enabled = recents.isNotEmpty(),
                            onClick = { showMenu = false; vm.clearRecents() }
                        )
                        DropdownMenuItem(
                            text = { Text("User guide") },
                            onClick = { showMenu = false; onHelp() }
                        )
                    }
                }
            }
        )

        if (recents.isEmpty()) {
            EmptyState(
                icon = DocForgeIcons.folderOpen,
                headline = "Your workspace is empty",
                body = "Open a PDF or scan a document to get started.",
                actionLabel = "Open PDF",
                onAction = { openPdf() },
                modifier = Modifier.weight(1f).padding(top = Dimens.xl)
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.screenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.sm)
            ) {
                DocForgeButton(
                    text = "Scan a document",
                    onClick = { onOpenTool(Routes.SCAN) },
                    variant = com.docforge.app.ui.design.DocForgeButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Dimens.lg))
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = Dimens.screenPadding,
                end = Dimens.screenPadding,
                top = Dimens.sm,
                bottom = Dimens.xl
            ),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap)
        ) {
            // 1-2. Continue working
            continueEntries.firstOrNull()?.let { entry ->
                item {
                    SectionHeader("Continue working", Modifier.listEntry(0))
                    Spacer(Modifier.height(Dimens.sm))
                    DocForgeCardModifier(raised = true) {
                        ContinueCard(entry) {
                            val target = Uri.parse(entry.uri)
                            vm.open(target) { name -> onOpen(target, name) }
                        }
                    }
                }
            }

            // 3. Quick actions
            item {
                SectionHeader("Quick actions", Modifier.listEntry(1))
                Spacer(Modifier.height(Dimens.sm))
                Column(verticalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                        QuickTile(
                            icon = DocForgeIcons.scan,
                            label = "Scan",
                            modifier = Modifier.weight(1f)
                        ) { onOpenTool(Routes.SCAN) }
                        QuickTile(
                            icon = DocForgeIcons.add,
                            label = "New document",
                            modifier = Modifier.weight(1f)
                        ) { openTool("doceditor") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                        QuickTile(
                            icon = DocForgeIcons.compress,
                            label = "Compress",
                            modifier = Modifier.weight(1f)
                        ) { onOpenTool(Routes.COMPRESS) }
                        QuickTile(
                            icon = DocForgeIcons.inbox,
                            label = "Open Inbox",
                            badge = inboxCount,
                            modifier = Modifier.weight(1f)
                        ) { onOpenInbox() }
                    }
                }
            }

            // 5. Recent documents
            item {
                SectionHeader(
                    "Recent documents",
                    Modifier.listEntry(2),
                    actionLabel = "All",
                    onAction = { onOpenTool(Routes.LIBRARY) }
                )
                Spacer(Modifier.height(Dimens.sm))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                    itemsIndexed(recents, key = { _, doc -> doc.uri }) { index, doc ->
                        RecentDocCard(
                            doc = doc,
                            modifier = Modifier.listEntry(index),
                            onClick = {
                                val uri = Uri.parse(doc.uri)
                                vm.open(uri) { name -> onOpen(uri, name) }
                            }
                        )
                    }
                }
            }

            // 6. Recipes ready
            if (recipeNames.isNotEmpty()) {
                item {
                    SectionHeader(
                        "Recipes ready",
                        Modifier.listEntry(3),
                        actionLabel = "Open",
                        onAction = onOpenRecipes
                    )
                    Spacer(Modifier.height(Dimens.sm))
                    Column(verticalArrangement = Arrangement.spacedBy(Dimens.sm)) {
                        recipeNames.forEach { name ->
                            DocForgeCard(onClick = onOpenRecipes) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(Dimens.cardPadding),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Dimens.md)
                                ) {
                                    Icon(
                                        DocForgeIcons.play,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "Run",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = DocForgeTheme.colors.info
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                DocForgeButton(
                    text = "Open PDF",
                    onClick = { openPdf() },
                    icon = Icons.Filled.Add,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DocForgeCardModifier(raised: Boolean, content: @Composable () -> Unit) {
    DocForgeCard(raised = raised, modifier = Modifier.fillMaxWidth()) { content() }
}

/** "Continue working" hero card: document name, last place, open button. */
@Composable
private fun ContinueCard(entry: ContinueEntry, onOpen: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(Dimens.cardPadding),
        verticalArrangement = Arrangement.spacedBy(Dimens.xs)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                DocForgeIcons.document,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(Dimens.sm))
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            buildString {
                if (entry.page > 0) append("Page ${entry.page + 1} · ")
                append(entry.lastAction)
            },
            style = MaterialTheme.typography.bodySmall,
            color = DocForgeTheme.colors.textSecondary
        )
        Spacer(Modifier.height(Dimens.xs))
        DocForgeButton(
            text = "Open",
            onClick = onOpen,
            variant = com.docforge.app.ui.design.DocForgeButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** One quick action tile with an icon, a label and an optional counter badge. */
@Composable
private fun QuickTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    badge: Int = 0,
    onClick: () -> Unit
) {
    DocForgeCard(modifier = modifier, onClick = onClick, raised = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.cardPadding)
                .semantics { contentDescription = label },
            verticalArrangement = Arrangement.spacedBy(Dimens.xs)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(Dimens.iconMedium)
                )
                if (badge > 0) {
                    Spacer(Modifier.width(Dimens.xs))
                    DocForgeBadge(badge.toString())
                }
            }
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** A document card for the horizontal recent row: page 1 thumbnail over the name. */
@Composable
private fun RecentDocCard(doc: RecentDoc, modifier: Modifier = Modifier, onClick: () -> Unit) {
    DocForgeCard(modifier = modifier.width(132.dp), onClick = onClick) {
        Column(Modifier.padding(Dimens.sm)) {
            RecentThumbnail(Uri.parse(doc.uri), Modifier.fillMaxWidth().height(120.dp))
            Spacer(Modifier.height(Dimens.xs))
            Text(
                doc.name,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.openedAt)),
                style = MaterialTheme.typography.bodySmall,
                color = DocForgeTheme.colors.textTertiary
            )
        }
    }
}

/** First page of a document as a thumbnail. Returns an empty white page until it renders. */
@Composable
fun RecentThumbnail(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount == 0) return@use null
                        renderer.openPage(0).use { page ->
                            val width = 240
                            val scale = width.toFloat() / page.width
                            val bmp = Bitmap.createBitmap(
                                width,
                                (page.height * scale).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            }.getOrNull()
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(androidx.compose.ui.graphics.Color.White),
        contentAlignment = Alignment.Center
    ) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        } else {
            Icon(
                DocForgeIcons.document,
                contentDescription = null,
                tint = androidx.compose.ui.graphics.Color(0xFF94A3B8)
            )
        }
    }
}

private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
}
