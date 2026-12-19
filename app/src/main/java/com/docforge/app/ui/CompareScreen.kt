package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.CompareResult
import com.docforge.app.pdf.CompareTools
import com.docforge.app.pdf.DiffKind
import com.docforge.app.pdf.DiffLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Compare two PDFs.
 *
 * Text diff: both files are read with PdfBox and aligned page by page, then line by line with a
 * longest-common-subsequence diff. Additions are green, deletions are red.
 *
 * Visual diff: both pages are rendered to bitmaps and stacked; a divider reveals page B from the
 * left over page A. Drag the divider (or the slider) to wipe between the two versions.
 */
@Composable
fun CompareScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uriA by remember { mutableStateOf<Uri?>(null) }
    var uriB by remember { mutableStateOf<Uri?>(null) }
    val nameA = rememberDocumentName(uriA)
    val nameB = rememberDocumentName(uriB)

    var result by remember { mutableStateOf<CompareResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var showVisual by remember { mutableStateOf(false) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var split by remember { mutableFloatStateOf(0.5f) }
    // v8a: synced zoom and scroll for the visual diff.
    var syncZoom by remember { mutableStateOf(true) }
    var syncScroll by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offsetA by remember { mutableFloatStateOf(0f) }
    var offsetB by remember { mutableFloatStateOf(0f) }

    val pickA = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { uriA = uri; result = null; message = "" }
    }
    val pickB = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { uriB = uri; result = null; message = "" }
    }
    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val current = result
        if (out != null && current != null) {
            busy = true
            scope.launch {
                val outcome = runCatching {
                    withContext(Dispatchers.IO) {
                        CompareTools.exportReport(context, current, nameA, nameB, out)
                    }
                }
                busy = false
                outcome.fold(
                    onSuccess = { message = "Report saved ($it page(s))." },
                    onFailure = { message = "Report failed: ${it.message}" }
                )
            }
        }
    }

    ToolScaffold(title = "Compare PDFs", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { pickA.launch(arrayOf("application/pdf")) }, modifier = Modifier.weight(1f)) {
                    Text(if (uriA == null) "Pick PDF A" else "PDF A: $nameA", maxLines = 1)
                }
                OutlinedButton(onClick = { pickB.launch(arrayOf("application/pdf")) }, modifier = Modifier.weight(1f)) {
                    Text(if (uriB == null) "Pick PDF B" else "PDF B: $nameB", maxLines = 1)
                }
            }

            Button(
                onClick = {
                    val a = uriA
                    val b = uriB
                    if (a == null || b == null) {
                        message = "Pick both PDFs first."
                        return@Button
                    }
                    busy = true
                    message = ""
                    result = null
                    scope.launch {
                        val outcome = runCatching {
                            withContext(Dispatchers.IO) { CompareTools.compare(context, a, b) }
                        }
                        busy = false
                        outcome.fold(
                            onSuccess = { r ->
                                result = r
                                pageIndex = 0
                                message = if (r.isIdentical) {
                                    "No text differences found."
                                } else {
                                    "${r.added} addition(s), ${r.removed} deletion(s)."
                                }
                            },
                            onFailure = { message = "Compare failed: ${it.message}" }
                        )
                    }
                },
                enabled = uriA != null && uriB != null && !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Compare") }

            if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodyMedium)

            val current = result ?: return@Column

            Text(
                "PDF A has ${current.aPages} page(s), PDF B has ${current.bPages} page(s).",
                style = MaterialTheme.typography.bodySmall
            )
            if (!current.aligned) {
                Text(
                    "Page counts differ. Pages are aligned by number and extra pages are shown in full.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !showVisual, onClick = { showVisual = false }, label = { Text("Text diff") })
                FilterChip(selected = showVisual, onClick = { showVisual = true }, label = { Text("Visual diff") })
            }

            if (showVisual) {
                VisualDiff(
                    uriA = uriA,
                    uriB = uriB,
                    pageIndex = pageIndex,
                    pageCount = maxOf(current.aPages, current.bPages),
                    split = split,
                    onSplitChange = { split = it },
                    onPageChange = { pageIndex = it.coerceIn(0, maxOf(current.aPages, current.bPages) - 1) },
                    zoom = zoom,
                    onZoomChange = { zoom = it },
                    syncZoom = syncZoom,
                    onSyncZoomChange = { syncZoom = it },
                    syncScroll = syncScroll,
                    onSyncScrollChange = { syncScroll = it },
                    offsetA = offsetA,
                    offsetB = offsetB,
                    onOffsetChange = { pane, value ->
                        if (pane == 0) {
                            offsetA = value
                            if (syncScroll) offsetB = value
                        } else {
                            offsetB = value
                            if (syncScroll) offsetA = value
                        }
                    }
                )
            } else {
                DiffList(current.lines, Modifier.weight(1f))
            }

            OutlinedButton(
                onClick = {
                    val base = nameA.substringBeforeLast('.').ifBlank { "document" }
                    export.launch("${base}_comparison.pdf")
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Export diff report as PDF") }
        }
    }
}

@Composable
private fun DiffList(lines: List<DiffLine>, modifier: Modifier = Modifier) {
    val state = rememberLazyListState()
    LazyColumn(modifier = modifier.fillMaxWidth(), state = state) {
        itemsIndexed(lines) { _, line ->
            val color = when (line.kind) {
                DiffKind.ADDED -> Color(0xFF1B7F4B)
                DiffKind.REMOVED -> Color(0xFFB3261E)
                DiffKind.PAGE -> MaterialTheme.colorScheme.onSurface
                DiffKind.SAME -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val prefix = when (line.kind) {
                DiffKind.ADDED -> "+ "
                DiffKind.REMOVED -> "− "
                else -> ""
            }
            Text(
                text = prefix + line.text,
                color = color,
                style = if (line.kind == DiffKind.PAGE) {
                    MaterialTheme.typography.titleSmall
                } else {
                    MaterialTheme.typography.bodySmall
                },
                fontWeight = if (line.kind == DiffKind.PAGE) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (line.kind == DiffKind.PAGE) 6.dp else 1.dp)
            )
        }
    }
}

@Composable
private fun VisualDiff(
    uriA: Uri?,
    uriB: Uri?,
    pageIndex: Int,
    pageCount: Int,
    split: Float,
    onSplitChange: (Float) -> Unit,
    onPageChange: (Int) -> Unit,
    zoom: Float,
    onZoomChange: (Float) -> Unit,
    syncZoom: Boolean,
    onSyncZoomChange: (Boolean) -> Unit,
    syncScroll: Boolean,
    onSyncScrollChange: (Boolean) -> Unit,
    offsetA: Float,
    offsetB: Float,
    onOffsetChange: (Int, Float) -> Unit
) {
    var sideBySide by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { onPageChange(pageIndex - 1) }, enabled = pageIndex > 0) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous page")
            }
            Text(
                "Page ${pageIndex + 1} of ${maxOf(pageCount, 1)}",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onPageChange(pageIndex + 1) }, enabled = pageIndex < pageCount - 1) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "Next page")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !sideBySide, onClick = { sideBySide = false }, label = { Text("Wipe") })
            FilterChip(selected = sideBySide, onClick = { sideBySide = true }, label = { Text("Side by side") })
        }

        if (sideBySide) {
            Row(
                modifier = Modifier.fillMaxWidth().height(420.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SyncedPage(
                    uri = uriA,
                    pageIndex = pageIndex,
                    label = "PDF A",
                    zoom = zoom,
                    offset = offsetA,
                    onOffsetChange = { onOffsetChange(0, it) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                SyncedPage(
                    uri = uriB,
                    pageIndex = pageIndex,
                    label = "PDF B",
                    zoom = if (syncZoom) zoom else minOf(zoom, 1f),
                    offset = offsetB,
                    onOffsetChange = { onOffsetChange(1, it) },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = syncScroll,
                    onClick = {
                        onSyncScrollChange(!syncScroll)
                        if (!syncScroll) onOffsetChange(1, offsetA)
                    },
                    label = { Text("Sync scroll") }
                )
                FilterChip(
                    selected = syncZoom,
                    onClick = { onSyncZoomChange(!syncZoom) },
                    label = { Text("Sync zoom") }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Zoom", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = zoom,
                    onValueChange = onZoomChange,
                    valueRange = 0.5f..3f,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (!sideBySide) Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.707f)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
        ) {
            DiffPage(uriA, pageIndex, Modifier.fillMaxSize(), null, "PDF A")
            DiffPage(
                uriB, pageIndex,
                Modifier
                    .fillMaxSize()
                    .pointerInput(pageIndex) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            onSplitChange((split + dragAmount / width).coerceIn(0.02f, 0.98f))
                        }
                    },
                split,
                "PDF B"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
            ) {
                Text(
                    "Drag the divider to wipe between A (right) and B (left)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        if (!sideBySide) {
            Text("Divider: ${(split * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(value = split, onValueChange = onSplitChange, valueRange = 0.02f..0.98f)
        }
    }
}

/**
 * One page of the synced side-by-side view: drag anywhere in the pane to scroll both panes, and
 * the shared zoom comes from the parent. Both panes read the same offsets when sync is on.
 */
@Composable
private fun SyncedPage(
    uri: Uri?,
    pageIndex: Int,
    label: String,
    zoom: Float,
    offset: Float,
    onOffsetChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .pointerInput(zoom) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    val height = size.height.toFloat().coerceAtLeast(1f)
                    val step = dragAmount / (height * zoom)
                    onOffsetChange((offset + step).coerceIn(0f, 1f))
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationY = -offset * size.height * zoom
                }
        ) {
            DiffPage(uri, pageIndex, Modifier.fillMaxSize(), null, label)
        }
    }
}

@Composable
private fun DiffPage(
    uri: Uri?,
    pageIndex: Int,
    modifier: Modifier,
    clipFraction: Float?,
    label: String
) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(null, uri, pageIndex) {
        value = null
        if (uri != null) {
            value = withContext(Dispatchers.IO) { renderSinglePage(context, uri, pageIndex, 900) }
        }
    }
    val current = bitmap
    if (current == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (uri != null) CircularProgressIndicator(Modifier.size(20.dp))
            else Icon(Icons.Filled.Description, contentDescription = label, tint = MaterialTheme.colorScheme.outline)
        }
    } else {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = label,
            contentScale = ContentScale.Fit,
            modifier = modifier.drawWithContent {
                if (clipFraction == null) {
                    drawContent()
                } else {
                    clipRect(right = (size.width * clipFraction).coerceAtLeast(1f)) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
        )
    }
}

/** Renders one page of a PDF Uri at [widthPx] pixels wide (white background). */
private fun renderSinglePage(
    context: android.content.Context,
    uri: Uri,
    pageIndex: Int,
    widthPx: Int
): android.graphics.Bitmap? = runCatching {
    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
        android.graphics.pdf.PdfRenderer(pfd).use { renderer ->
            if (renderer.pageCount == 0) return@use null
            renderer.openPage(pageIndex.coerceIn(0, renderer.pageCount - 1)).use { page ->
                val width = widthPx.coerceAtLeast(200)
                val scale = width.toFloat() / page.width
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = android.graphics.Bitmap.createBitmap(
                    width, height, android.graphics.Bitmap.Config.ARGB_8888
                )
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }
}.getOrNull()

@Suppress("unused")
private fun unusedSize(): Size = Size.Zero
