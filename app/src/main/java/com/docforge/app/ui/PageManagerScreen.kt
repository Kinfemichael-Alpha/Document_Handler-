package com.docforge.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.docforge.app.pdf.BlankPageSize
import com.docforge.app.pdf.PageTools
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Page manager: reorderable grid of page thumbnails with multi-select actions (delete, rotate,
 * duplicate, insert blank, extract, reverse, save). All edits happen on a working copy loaded
 * from the picked PDF; the original file is never changed. Unsaved edits are discarded on back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var uri by remember { mutableStateOf<Uri?>(null) }
    val name = rememberDocumentName(uri)
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    val docState by produceState<PDDocument?>(null, uri) {
        val picked = uri
        value = null
        if (picked != null) {
            value = withContext(Dispatchers.IO) { runCatching { PageTools.open(context, picked) }.getOrNull() }
        }
    }
    DisposableEffect(docState) {
        onDispose { runCatching { docState?.close() } }
    }
    val doc = docState

    if (uri == null) {
        ToolScaffold(title = "Page manager", onBack = onBack) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Choose a PDF to rotate, reorder, duplicate, delete or insert pages. Changes are saved to a new file.",
                    style = MaterialTheme.typography.bodyMedium
                )
                PickPdfButton(label = "Choose PDF") { picked ->
                    message = ""
                    loading = true
                    uri = picked
                }
            }
        }
        return
    }

    if (doc == null) {
        ToolScaffold(title = "Page manager", onBack = onBack) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (loading) CircularProgressIndicator() else Text("Cannot open this PDF.")
            }
        }
        return
    }
    PageManagerContent(context = context, doc = doc, name = name, onBack = onBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageManagerContent(context: Context, doc: PDDocument, name: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val density = LocalDensity.current
    val spacingPx = with(density) { 8.dp.toPx() }
    val padPx = with(density) { 8.dp.toPx() }

    var version by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var showBlankDialog by remember { mutableStateOf(false) }
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }
    var cellWidth by remember { mutableFloatStateOf(1f) }
    var cellHeight by remember { mutableFloatStateOf(1f) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    fun notify(textValue: String) {
        scope.launch { snackbar.showSnackbar(textValue) }
    }

    fun afterChange(clearSelection: Boolean = true) {
        if (clearSelection) selected = emptySet()
        dragFrom = -1
        dragOffset = Offset.Zero
        version++
    }

    // Rendered page thumbnails for the current working document.
    val thumbs by produceState<List<Bitmap?>>(emptyList(), doc, version) {
        value = withContext(Dispatchers.IO) { renderPageThumbnails(context, doc) }
    }

    val baseName = name.removeSuffix(".pdf").ifBlank { "document" }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out != null) {
            busy = true
            scope.launch {
                val result = runCatching { withContext(Dispatchers.IO) { PageTools.save(context, doc, out) } }
                busy = false
                if (result.isSuccess) notify("Saved ${doc.numberOfPages} page(s)") else notify("Save failed: ${result.exceptionOrNull()?.message}")
            }
        }
    }
    val extractLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out != null) {
            val pages = selected.sorted().toList()
            busy = true
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) { PageTools.extract(context, doc, pages, out) }
                }
                busy = false
                if (result.isSuccess) notify("Extracted ${pages.size} page(s)") else notify("Extract failed: ${result.exceptionOrNull()?.message}")
            }
        }
    }

    fun targetAt(pointerInGrid: Offset, count: Int): Int {
        val col = ((pointerInGrid.x - padPx + spacingPx / 2f) / (cellWidth + spacingPx)).toInt().coerceIn(0, 2)
        val row = ((pointerInGrid.y - padPx + spacingPx / 2f) / (cellHeight + spacingPx)).toInt().coerceAtLeast(0)
        return (row * 3 + col).coerceIn(0, count - 1)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Pages · $name", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { saveLauncher.launch("${baseName}_pages.pdf") },
                        enabled = !busy
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save a copy")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(
                        when {
                            dragFrom >= 0 -> "Dragging page ${dragFrom + 1}…"
                            selected.isEmpty() -> "Long-press a page to select or drag to reorder"
                            else -> "${selected.size} selected"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hasSelection = selected.isNotEmpty()
                        IconButton(onClick = {
                            PageTools.delete(doc, selected)
                            afterChange()
                        }, enabled = hasSelection && !busy) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete selected")
                        }
                        IconButton(onClick = {
                            selected.forEach { doc.pages.get(it).let { page -> PageTools.rotate(page, true) } }
                            afterChange()
                        }, enabled = hasSelection && !busy) {
                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate clockwise")
                        }
                        IconButton(onClick = {
                            selected.forEach { doc.pages.get(it).let { page -> PageTools.rotate(page, false) } }
                            afterChange()
                        }, enabled = hasSelection && !busy) {
                            Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Rotate counter-clockwise")
                        }
                        IconButton(onClick = {
                            selected.sortedDescending().forEach { index -> PageTools.duplicate(doc, index) }
                            afterChange()
                        }, enabled = hasSelection && !busy) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate selected")
                        }
                        IconButton(onClick = { showBlankDialog = true }, enabled = !busy) {
                            Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = "Insert blank page after")
                        }
                        IconButton(onClick = {
                            extractLauncher.launch("${baseName}_extracted.pdf")
                        }, enabled = hasSelection && !busy) {
                            Icon(Icons.Filled.FileCopy, contentDescription = "Extract selected pages")
                        }
                        IconButton(onClick = {
                            PageTools.reverse(doc)
                            afterChange()
                        }, enabled = doc.numberOfPages > 1 && !busy) {
                            Icon(Icons.Filled.SwapVert, contentDescription = "Reverse page order")
                        }
                        IconButton(onClick = {
                            selected = if (selected.size == doc.numberOfPages) emptySet() else (0 until doc.numberOfPages).toSet()
                        }, enabled = !busy) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = if (selected.size == doc.numberOfPages) "Clear selection" else "Select all",
                                tint = if (selected.size == doc.numberOfPages) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (busy) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            val count = doc.numberOfPages
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .onGloballyPositioned { gridOrigin = it.positionInRoot() },
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(count) { index ->
                    val isSelected = index in selected
                    val isDragging = index == dragFrom
                    var tileRoot by remember(index) { mutableStateOf(Offset.Zero) }
                    val selectionMode = selected.isNotEmpty()

                    Column(
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationX = if (isDragging) dragOffset.x else 0f
                                translationY = if (isDragging) dragOffset.y else 0f
                                scaleX = if (isDragging) 1.06f else 1f
                                scaleY = if (isDragging) 1.06f else 1f
                                shadowElevation = if (isDragging) 12f else 0f
                            }
                            .onGloballyPositioned { coords ->
                                if (index == 0 || cellWidth <= 1f) {
                                    cellWidth = coords.size.width.toFloat().coerceAtLeast(1f)
                                    cellHeight = coords.size.height.toFloat().coerceAtLeast(1f)
                                }
                                tileRoot = coords.positionInRoot()
                            }
                            .pointerInput(index, count, selectionMode) {
                                detectTapGestures(
                                    onTap = {
                                        if (selectionMode) {
                                            selected = if (index in selected) selected - index else selected + index
                                        } else {
                                            selected = setOf(index)
                                        }
                                    },
                                    onLongPress = {
                                        if (index !in selected) selected = selected + index
                                    }
                                )
                            }
                            .pointerInput(index, count) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        if (index !in selected) selected = selected + index
                                        dragFrom = index
                                        dragOffset = Offset.Zero
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffset += dragAmount
                                        val from = dragFrom
                                        if (from >= 0 && from < doc.numberOfPages) {
                                            val pointerInGrid = tileRoot + change.position - gridOrigin
                                            val target = targetAt(pointerInGrid, doc.numberOfPages)
                                            if (target != from) {
                                                PageTools.move(doc, from, target)
                                                dragFrom = target
                                                selected = setOf(target)
                                                version++
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        dragFrom = -1
                                        dragOffset = Offset.Zero
                                        version++
                                    },
                                    onDragCancel = {
                                        dragFrom = -1
                                        dragOffset = Offset.Zero
                                        version++
                                    }
                                )
                            }
                            .padding(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.72f)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(8.dp)
                                )
                        ) {
                            val thumb = thumbs.getOrNull(index)
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = "Page ${index + 1}",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            ) {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                                    Text(
                                        "${index + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp)
                                )
                            }
                        }
                        Text(
                            "Page ${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }

    if (showBlankDialog) {
        AlertDialog(
            onDismissRequest = { showBlankDialog = false },
            title = { Text("Insert blank page") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("The blank page is inserted after the selected page (or after the last page when nothing is selected).")
                    BlankPageSize.entries.forEach { size ->
                        TextButton(onClick = {
                            val after = selected.maxOrNull() ?: (doc.numberOfPages - 1)
                            PageTools.insertBlank(doc, after, size)
                            showBlankDialog = false
                            afterChange()
                        }) { Text(size.label) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlankDialog = false }) { Text("Cancel") }
            }
        )
    }
}

/** Saves the working document to a temp file, renders every page thumbnail and deletes the temp file. */
private fun renderPageThumbnails(context: Context, doc: PDDocument): List<Bitmap?> {
    val temp = File(context.cacheDir, "pages_thumbs_${System.nanoTime()}.pdf")
    try {
        doc.save(temp)
        return ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                (0 until renderer.pageCount).map { index ->
                    runCatching {
                        renderer.openPage(index).use { page ->
                            val width = 200
                            val scale = width.toFloat() / page.width.coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(width, (page.height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        }
                    }.getOrNull()
                }
            }
        }
    } catch (e: Exception) {
        return emptyList()
    } finally {
        temp.delete()
    }
}
