package com.docforge.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.docforge.app.data.AppSettings
import com.docforge.app.data.RecentDoc
import com.docforge.app.data.ThemeMode
import com.docforge.app.workflow.ContinueEntry
import com.docforge.app.workflow.ContinueWorking
import com.docforge.app.workflow.InboxStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Home dashboard: recent documents with thumbnails, a row of pinned quick actions, and the full
 * tool list. Pinned tools and the tool order come from the Customize screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: DocumentViewModel,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    onOpen: (Uri, String) -> Unit,
    onOpenTool: (String) -> Unit,
    onCustomize: () -> Unit,
    onHelp: () -> Unit
) {
    val context = LocalContext.current
    val recents by vm.recents.collectAsState()
    val settings = remember { AppSettings(context.applicationContext) }
    // Re-read order and pins whenever this screen comes back to the front.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val pinnedKeys by produceState(settings.pinnedTools, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) value = settings.pinnedTools
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        awaitDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val orderKeys by produceState(settings.toolOrder, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) value = settings.toolOrder
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        awaitDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val pinned = pinnedKeys.mapNotNull { ToolCatalog.byKey(it) }
    val tools = ToolCatalog.ordered(orderKeys)
    // v9: Inbox count and the last places the user worked.
    val workflowState by produceState(0 to emptyList<ContinueEntry>(), lifecycleOwner) {
        fun read() {
            value = InboxStore(context.applicationContext).count() to
                ContinueWorking(context.applicationContext).entries(3)
        }
        read()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) read()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        awaitDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val inboxCount = workflowState.first
    val continueEntries = workflowState.second
    // DeX / Chrome OS desktop mode: a wide window with a hardware keyboard gets a 3-column home.
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val desktopLike = remember(configuration.smallestScreenWidthDp) {
        isDesktopLike(context, configuration.smallestScreenWidthDp)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.open(uri) { name -> onOpen(uri, name) }
    }
    var showMenu by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }

    fun openTool(tool: ToolEntry) {
        when {
            tool.key == "read" -> picker.launch(arrayOf("application/pdf"))
            tool.route != null -> onOpenTool(tool.route)
            else -> onOpenTool(ToolCatalog.tools.first { it.key == "merge" }.route ?: Routes.TOOLS)
        }
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("DocForge") },
                actions = {
                    IconButton(onClick = onCustomize) {
                        Icon(Icons.Filled.Tune, contentDescription = "Custom shortcuts")
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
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
                                text = { Text("Appearance") },
                                onClick = { showMenu = false; showAppearance = true }
                            )
                            DropdownMenuItem(
                                text = { Text("User guide") },
                                onClick = { showMenu = false; onHelp() }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (desktopLike) {
            DesktopHome(
                modifier = Modifier.padding(padding),
                recents = recents,
                tools = tools,
                onOpenRecent = { uri -> vm.open(uri) { name -> onOpen(uri, name) } },
                onOpenTool = onOpenTool,
                onHelp = onHelp,
                onCustomize = onCustomize,
                onPick = { picker.launch(arrayOf("application/pdf")) }
            )
            return@Scaffold
        }
        GlassBackground {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        Card(
                            onClick = { onOpenTool(Routes.INBOX) },
                            shape = RoundedCornerShape(Glass.cornerSmall),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                            )
                        ) {
                            Text(
                                "Inbox" + if (inboxCount > 0) " ($inboxCount)" else "",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                if (continueEntries.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Continue working", style = MaterialTheme.typography.titleMedium)
                            continueEntries.forEach { entry ->
                                Card(
                                    onClick = {
                                        val target = Uri.parse(entry.uri)
                                        vm.open(target) { name -> onOpen(target, name) }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(Glass.cornerSmall),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    )
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                        Text(
                                            entry.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            (if (entry.page > 0) "Page ${entry.page + 1} · " else "") + entry.lastAction,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (recents.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Filled.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text("No documents yet", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Open a PDF to see it here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(recents, key = { it.uri }) { doc ->
                        val uri = Uri.parse(doc.uri)
                        RecentCard(
                            name = doc.name,
                            openedAt = doc.openedAt,
                            uri = uri,
                            onClick = { vm.open(uri) { name -> onOpen(uri, name) } }
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Quick actions", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = onCustomize) { Text("Edit") }
                    }
                }
                item {
                    if (pinned.isEmpty()) {
                        Card(
                            onClick = onCustomize,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(Glass.cornerMedium),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.PushPin, contentDescription = null)
                                Text(
                                    "Pin up to 3 tools for one-tap access.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pinned.forEach { tool ->
                                Card(
                                    onClick = { openTool(tool) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(Glass.cornerSmall),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(tool.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Text(
                                            tool.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        "All tools",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(tools.chunked(2)) { rowTools ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowTools.forEach { tool ->
                            MiniToolCard(tool, Modifier.weight(1f)) { openTool(tool) }
                        }
                        if (rowTools.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                item {
                    Button(
                        onClick = { picker.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Open PDF")
                    }
                }
            }
        }
    }

    if (showAppearance) {
        AlertDialog(
            onDismissRequest = { showAppearance = false },
            title = { Text("Appearance") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onThemeChange(mode)
                                    showAppearance = false
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = themeMode == mode, onClick = {
                                onThemeChange(mode)
                                showAppearance = false
                            })
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppearance = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun RecentCard(name: String, openedAt: Long, uri: Uri, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Glass.cornerMedium),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        ),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RecentThumbnail(uri)
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    DateFormat.getDateTimeInstance().format(Date(openedAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** First page of a recent document as a small white thumbnail. */
@Composable
private fun RecentThumbnail(uri: Uri) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount == 0) return@use null
                        renderer.openPage(0).use { page ->
                            val width = 96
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
        modifier = Modifier
            .width(42.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(6.dp))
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
        }
    }
}

/**
 * Three-column home for DeX and Chrome OS desktop mode: navigation rail, recent documents and
 * the tool grid, so a wide window is not just a stretched phone layout.
 */
@Composable
private fun DesktopHome(
    modifier: Modifier,
    recents: List<RecentDoc>,
    tools: List<ToolEntry>,
    onOpenRecent: (Uri) -> Unit,
    onOpenTool: (String) -> Unit,
    onHelp: () -> Unit,
    onCustomize: () -> Unit,
    onPick: () -> Unit
) {
    Row(modifier.fillMaxSize()) {
        NavigationRail {
            NavigationRailItem(
                selected = true,
                onClick = {},
                icon = { Icon(Icons.Filled.Description, contentDescription = "Documents") },
                label = { Text("Docs") }
            )
            NavigationRailItem(
                selected = false,
                onClick = { onOpenTool(Routes.TOOLS) },
                icon = { Icon(Icons.Filled.Build, contentDescription = "Tools") },
                label = { Text("Tools") }
            )
            NavigationRailItem(
                selected = false,
                onClick = onCustomize,
                icon = { Icon(Icons.Filled.Tune, contentDescription = "Customize") },
                label = { Text("Setup") }
            )
            NavigationRailItem(
                selected = false,
                onClick = onHelp,
                icon = { Icon(Icons.Filled.Info, contentDescription = "Help") },
                label = { Text("Help") }
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Text("Recent", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            if (recents.isEmpty()) {
                item { Text("No documents yet.", style = MaterialTheme.typography.bodySmall) }
            } else {
                items(recents, key = { it.uri }) { doc ->
                    val uri = Uri.parse(doc.uri)
                    RecentCard(name = doc.name, openedAt = doc.openedAt, uri = uri) { onOpenRecent(uri) }
                }
            }
            item {
                Button(onClick = onPick, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text("Open PDF")
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1.2f).fillMaxHeight().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Text("Tools", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(tools.chunked(2)) { rowTools ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowTools.forEach { tool ->
                        MiniToolCard(tool, Modifier.weight(1f)) {
                            if (tool.route != null) onOpenTool(tool.route) else onPick()
                        }
                    }
                    if (rowTools.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MiniToolCard(tool: ToolEntry, modifier: Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.height(76.dp),
        onClick = onClick,
        shape = RoundedCornerShape(Glass.cornerSmall),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                tool.icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                tool.title,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
