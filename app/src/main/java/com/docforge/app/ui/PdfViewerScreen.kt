package com.docforge.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_ZOOM = 2.5f
private const val MAX_TEXTURE_WIDTH = 2048f
private const val PAGE_ASPECT = 0.707f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(uri: Uri, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val pfd = remember(uri) { runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() }
    val renderer = remember(pfd) { pfd?.let { runCatching { PdfRenderer(it) }.getOrNull() } }

    DisposableEffect(renderer) {
        onDispose {
            renderer?.close()
            pfd?.close()
        }
    }

    BackHandler(onBack = onBack)

    if (renderer == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("This file cannot be opened.", color = MaterialTheme.colorScheme.error)
            }
        }
    } else {
        ViewerContent(renderer = renderer, title = title, onBack = onBack)
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ViewerContent(renderer: PdfRenderer, title: String, onBack: () -> Unit) {
    val screenWidthPx = (LocalConfiguration.current.screenWidthDp * LocalDensity.current.density).toInt()
    val count = renderer.pageCount

    var paged by rememberSaveable { mutableStateOf(false) }
    var rotation by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var renderZoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var showJump by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val pagerState = rememberPagerState(pageCount = { count })
    val scope = rememberCoroutineScope()
    val current = if (paged) pagerState.currentPage else listState.firstVisibleItemIndex

    LaunchedEffect(zoom) {
        if (zoom <= 1f) {
            panX = 0f
            panY = 0f
        }
        delay(200)
        renderZoom = zoom
    }

    LaunchedEffect(paged) {
        if (paged) pagerState.scrollToPage(listState.firstVisibleItemIndex)
        else listState.scrollToItem(pagerState.currentPage)
    }

    val renderScale = min(renderZoom, MAX_TEXTURE_WIDTH / screenWidthPx.toFloat())
    val renderWidth = (screenWidthPx * renderScale).roundToInt()
    val visualScale = zoom / renderScale

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Text("${current + 1} / $count", style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { showJump = true }) {
                        Icon(Icons.Filled.FirstPage, contentDescription = "Jump to page")
                    }
                    IconButton(onClick = { paged = !paged }) {
                        Icon(
                            if (paged) Icons.Filled.ViewAgenda else Icons.Filled.ViewCarousel,
                            contentDescription = "Toggle view mode"
                        )
                    }
                    IconButton(onClick = { rotation = (rotation + 1) % 4 }) {
                        Icon(Icons.Filled.RotateRight, contentDescription = "Rotate")
                    }
                }
            )
        },
        bottomBar = {
            ThumbnailStrip(renderer, count, current, rotation) { index ->
                scope.launch {
                    if (paged) pagerState.animateScrollToPage(index)
                    else listState.animateScrollToItem(index)
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .clipToBounds()
                .pinchToZoom { factor, pan ->
                    val next = (zoom * factor).coerceIn(1f, MAX_ZOOM)
                    if (next > 1f) {
                        panX += pan.x
                        panY += pan.y
                    }
                    zoom = next
                }
                .graphicsLayer {
                    scaleX = visualScale
                    scaleY = visualScale
                    translationX = panX
                    translationY = panY
                }
        ) {
            if (paged) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1
                ) { index ->
                    PdfPage(renderer, index, renderWidth, rotation, ContentScale.Fit, Modifier.fillMaxSize())
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(count) { index ->
                        PdfPage(renderer, index, renderWidth, rotation, ContentScale.FillWidth, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }

    if (showJump) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJump = false },
            title = { Text("Go to page") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toIntOrNull()?.let { page ->
                        val target = (page - 1).coerceIn(0, count - 1)
                        scope.launch {
                            if (paged) pagerState.scrollToPage(target)
                            else listState.scrollToItem(target)
                        }
                    }
                    showJump = false
                }) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { showJump = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ThumbnailStrip(
    renderer: PdfRenderer,
    count: Int,
    current: Int,
    rotation: Int,
    onSelect: (Int) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(count) { index ->
            val selected = index == current
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 80.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(6.dp)
                    )
                    .clickable { onSelect(index) }
            ) {
                PdfPage(renderer, index, 144, rotation, ContentScale.Fit, Modifier.fillMaxSize())
            }
        }
    }
}

private fun Modifier.pinchToZoom(onTransform: (Float, Offset) -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var previous: Offset? = null
            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    val a = pressed[0]
                    val b = pressed[1]
                    val centroid = (a.position + b.position) / 2f
                    val previousDistance = (a.previousPosition - b.previousPosition).getDistance()
                    val distance = (a.position - b.position).getDistance()
                    val factor = if (previousDistance > 0f) distance / previousDistance else 1f
                    val pan = previous?.let { centroid - it } ?: Offset.Zero
                    previous = centroid
                    onTransform(factor, pan)
                    event.changes.forEach { it.consume() }
                } else {
                    previous = null
                }
            } while (event.changes.any { it.pressed })
        }
    }

@Composable
private fun PdfPage(
    renderer: PdfRenderer,
    index: Int,
    widthPx: Int,
    rotation: Int,
    contentScale: ContentScale,
    modifier: Modifier
) {
    val bitmap: Bitmap? by produceState<Bitmap?>(null, renderer, index, widthPx, rotation) {
        value = withContext(Dispatchers.IO) { renderPage(renderer, index, widthPx, rotation) }
    }
    val current = bitmap
    if (current == null) {
        Box(modifier.aspectRatio(PAGE_ASPECT), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = "Page ${index + 1}",
            modifier = modifier,
            contentScale = contentScale
        )
    }
}

private fun renderPage(renderer: PdfRenderer, index: Int, widthPx: Int, rotation: Int): Bitmap =
    synchronized(renderer) {
        renderer.openPage(index).use { page ->
            val scale = widthPx.toFloat() / page.width
            val bitmap = Bitmap.createBitmap(widthPx, (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            if (rotation == 0) bitmap else rotate(bitmap, rotation)
        }
    }

private fun rotate(source: Bitmap, quarterTurns: Int): Bitmap {
    val matrix = Matrix().apply { postRotate(90f * quarterTurns) }
    val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    source.recycle()
    return rotated
}
