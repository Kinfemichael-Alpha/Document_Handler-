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
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.BookmarkNode
import com.docforge.app.pdf.BookmarkTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Splits a PDF at every bookmark. The outline mode keeps only first-level bookmarks. */
@Composable
fun SplitBookmarkScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var tree by remember { mutableStateOf<List<BookmarkNode>>(emptyList()) }
    var topLevelOnly by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pendingFolder by remember { mutableStateOf(false) }

    fun load(picked: Uri) {
        uri = picked
        scope.launch {
            busy = true
            val result = runCatching { withContext(Dispatchers.IO) { BookmarkTools.read(context, picked) } }
            busy = false
            result.fold(
                onSuccess = {
                    tree = it
                    status = if (it.isEmpty()) "This PDF has no bookmarks to split at." else "${it.size} top-level bookmark(s)."
                },
                onFailure = { status = "Could not read bookmarks: ${it.message}" }
            )
        }
    }

    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { target ->
        val source = uri
        if (target != null && source != null) {
            scope.launch {
                busy = true
                val name = documentName(context, source).removeSuffix(".pdf")
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        BookmarkTools.splitByBookmarks(context, source, target, topLevelOnly, name)
                    }
                }
                busy = false
                result.fold(
                    onSuccess = { status = "Saved ${it.size} file(s)." },
                    onFailure = { status = "Split failed: ${it.message}" }
                )
            }
        }
        pendingFolder = false
    }

    ToolScaffold(title = "Split by bookmarks", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PickPdfButton(label = uri?.let { "PDF: ${documentName(context, it)}" } ?: "Pick a PDF") { load(it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = topLevelOnly, onCheckedChange = { topLevelOnly = it })
                Text("Only first-level bookmarks start a new file", style = MaterialTheme.typography.bodySmall)
            }
            Button(
                enabled = uri != null && tree.isNotEmpty() && !busy,
                onClick = { folder.launch(null) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Splitting…" else "Choose output folder and split") }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                tree.forEach { node ->
                    Text("• ${node.title}  (p${node.pageIndex + 1})", style = MaterialTheme.typography.bodySmall)
                    if (!topLevelOnly) {
                        node.children.forEach { child ->
                            Text("    – ${child.title}  (p${child.pageIndex + 1})", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
