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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationHistoryStore
import com.docforge.app.annotations.AnnotationStore
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.NormPoint
import com.docforge.app.annotations.PageText
import com.docforge.app.annotations.PdfTextLayout
import com.docforge.app.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Split screen: two documents side by side (landscape) or top and bottom (portrait). Each pane
 * keeps its own page position, and each pane can annotate with the small tool row above it.
 */
@Composable
fun SplitViewerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var left by remember { mutableStateOf<Uri?>(null) }
    var right by remember { mutableStateOf<Uri?>(null) }

    val pickLeft = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) left = uri
    }
    val pickRight = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) right = uri
    }

    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp

    ToolScaffold(title = "Split screen", onBack = onBack) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = { pickLeft.launch(arrayOf("application/pdf")) }, modifier = Modifier.weight(1f)) {
                    Text("Left: " + (left?.let { documentName(context, it) } ?: "Pick"))
                }
                Button(onClick = { pickRight.launch(arrayOf("application/pdf")) }, modifier = Modifier.weight(1f)) {
                    Text("Right: " + (right?.let { documentName(context, it) } ?: "Pick"))
                }
            }
            if (left == null && right == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Pick two documents. In landscape they sit side by side; in portrait one above the other.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            } else {
                val container = Modifier.fillMaxSize().padding(4.dp)
                if (landscape) {
                    Row(container, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SplitPane(left, Modifier.weight(1f))
                        SplitPane(right, Modifier.weight(1f))
                    }
                } else {
                    Column(container, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SplitPane(left, Modifier.weight(1f))
                        SplitPane(right, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** One document pane with page navigation and the basic annotate tools. */
@Composable
private fun SplitPane(uri: Uri?, modifier: Modifier = Modifier) {
    if (uri == null) {
        Box(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Text("Pick a document", style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    val context = LocalContext.current
    val pfd = remember(uri) { runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() }
    val renderer = remember(pfd) { pfd?.let { runCatching { PdfRenderer(it) }.getOrNull() } }
    DisposableEffect(renderer) {
        onDispose {
            renderer?.close()
            pfd?.close()
        }
    }
    if (renderer == null) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Cannot open this file", style = MaterialTheme.typography.bodySmall)
        }
        return
    }

    val store = remember(uri) { AnnotationStore(context.applicationContext) }
    val settings = remember { AppSettings(context.applicationContext) }
    val historyStore = remember { AnnotationHistoryStore(context.applicationContext) }
    val editor = remember(uri) { AnnotationEditorState(store, uri.toString(), settings, historyStore) }
    var page by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(AnnotateTool.SELECT) }
    var annotating by remember { mutableStateOf(false) }
    val style = remember { AnnotationStyleValue.from(Annotation.defaultStyleFor(AnnotationType.HIGHLIGHT)) }
    val textPage by produceState<PageText?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { PdfTextLayout.extract(context, uri) }.getOrNull()?.getOrNull(0)
        }
    }

    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                documentName(context, uri),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                enabled = page > 0,
                onClick = { page = (page - 1).coerceAtLeast(0) }
            ) { Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous page") }
            Text("${page + 1}/${renderer.pageCount}", style = MaterialTheme.typography.labelSmall)
            IconButton(
                enabled = page < renderer.pageCount - 1,
                onClick = { page = (page + 1).coerceAtMost(renderer.pageCount - 1) }
            ) { Icon(Icons.Filled.ChevronRight, contentDescription = "Next page") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = annotating,
                onClick = { annotating = !annotating },
                label = { Text("Annotate", style = MaterialTheme.typography.labelSmall) }
            )
            if (annotating) {
                listOf(AnnotateTool.SELECT, AnnotateTool.FREEHAND, AnnotateTool.HIGHLIGHT).forEach { option ->
                    FilterChip(
                        selected = tool == option,
                        onClick = { tool = option },
                        label = { Text(option.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
        val pageWidth = renderer.pageWidth(page)
        val pageHeight = renderer.pageHeight(page, pageWidth)
        Box(Modifier.fillMaxWidth().aspectRatio(pageWidth / pageHeight)) {
            PanePage(renderer, page)
            AnnotationLayer(
                pageIndex = page,
                pageWidthPt = pageWidth,
                pageHeightPt = pageHeight,
                rotation = 0,
                annotations = editor.items.filter { it.pageIndex == page },
                selectedId = editor.selectedId,
                tool = tool,
                activeStyle = style,
                interactive = annotating,
                editor = editor,
                textPage = textPage,
                onEditText = {},
                onOpenNote = {},
                onPlaceSignature = {},
                onMessage = {}
            )
        }
    }
}

private fun PdfRenderer.pageWidth(index: Int): Float =
    synchronized(this) { openPage(index).use { it.width.toFloat() } }

private fun PdfRenderer.pageHeight(index: Int, width: Float): Float =
    synchronized(this) { openPage(index).use { p -> p.height.toFloat() / p.width * width } }

@Composable
private fun PanePage(renderer: PdfRenderer, index: Int) {
    val bitmap: Bitmap? by produceState<Bitmap?>(null, renderer, index) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                synchronized(renderer) {
                    renderer.openPage(index).use { page ->
                        val width = 1080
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
            }.getOrNull()
        }
    }
    val current = bitmap
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = "Page ${index + 1}",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )
    }
}
