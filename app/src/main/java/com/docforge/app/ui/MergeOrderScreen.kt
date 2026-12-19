package com.docforge.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.MergeOrderTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Merge with a visible order and an optional page interleave. */
@Composable
fun MergeOrderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var order by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var interleave by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) order = uris
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { out ->
        if (out != null && order.size >= 2) {
            scope.launch {
                busy = true
                val result = runCatching {
                    withContext(Dispatchers.IO) { MergeOrderTools.merge(context, order, out, interleave) }
                }
                busy = false
                status = result.fold(
                    onSuccess = { "Merged PDF saved." },
                    onFailure = { "Merge failed: ${it.message}" }
                )
            }
        }
    }

    ToolScaffold(title = "Merge in order", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (order.isEmpty()) "Pick two or more PDFs" else "Pick again (${order.size} files)")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = order.size >= 2,
                    onClick = { order = order.reversed() }
                ) { Text("Reverse") }
                OutlinedButton(
                    enabled = order.size >= 2 && !busy,
                    onClick = { saver.launch("merged.pdf") }
                ) { Text(if (busy) "Merging…" else "Save merged") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = interleave, onCheckedChange = { interleave = it })
                Text(
                    "Interleave pages (A1, B1, A2, B2…)",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)

            order.forEachIndexed { index, uri ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("${index + 1}.", style = MaterialTheme.typography.labelLarge)
                        PdfThumb(uri)
                        Column(Modifier.weight(1f)) {
                            Text(
                                documentName(context, uri),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2
                            )
                        }
                        TextButton(
                            enabled = index > 0,
                            onClick = {
                                order = order.toMutableList().also {
                                    val previous = it[index - 1]
                                    it[index - 1] = it[index]
                                    it[index] = previous
                                }
                            }
                        ) { Text("Up") }
                        TextButton(
                            enabled = index < order.size - 1,
                            onClick = {
                                order = order.toMutableList().also {
                                    val next = it[index + 1]
                                    it[index + 1] = it[index]
                                    it[index] = next
                                }
                            }
                        ) { Text("Down") }
                        TextButton(onClick = { order = order.filterIndexed { i, _ -> i != index } }) {
                            Text("Remove")
                        }
                    }
                }
            }
        }
    }
}

/** First-page thumbnail of a picked file. */
@Composable
private fun PdfThumb(uri: Uri) {
    val context = LocalContext.current
    val bitmap: Bitmap? by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@runCatching null
                var renderer: PdfRenderer? = null
                try {
                    renderer = PdfRenderer(pfd)
                    if (renderer.pageCount == 0) return@runCatching null
                    val page = renderer.openPage(0)
                    try {
                        val width = 120
                        val height = (page.height.toFloat() / page.width * width).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    } finally {
                        page.close()
                    }
                } finally {
                    renderer?.close()
                    pfd.close()
                }
            }.getOrNull()
        }
    }
    Box(Modifier.width(60.dp).height(80.dp)) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(width = 60.dp, height = 80.dp),
                contentScale = ContentScale.Fit
            )
        }
    }
}
