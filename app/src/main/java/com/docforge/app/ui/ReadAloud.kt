package com.docforge.app.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.Bounds
import com.docforge.app.annotations.PageText
import com.docforge.app.annotations.TextBox
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One spoken line: the text, the page it is on and its rectangle in normalized page space. */
data class ReadUnit(
    val pageIndex: Int,
    val text: String,
    val bounds: Bounds
)

/**
 * Turns the text boxes from [PdfTextLayout] into spoken lines.
 *
 * Boxes are sorted top-to-bottom and left-to-right. Boxes whose top edge is within 1.2% of the
 * page height belong to the same line; their rectangles are merged into one highlight box and
 * their words are joined with spaces. This gives one TTS utterance per printed line, so the
 * highlight follows the reading position without needing word timings from the engine.
 */
object ReadUnits {

    private const val LINE_TOLERANCE = 0.012f

    fun build(pages: List<PageText>): List<ReadUnit> = pages.flatMap { page -> pageUnits(page) }

    fun pageUnits(page: PageText): List<ReadUnit> {
        if (page.boxes.isEmpty()) return emptyList()
        val sorted = page.boxes.sortedWith(compareBy({ it.quad.y }, { it.quad.x }))
        val units = ArrayList<ReadUnit>()
        var current = ArrayList<TextBox>()
        var lineY = -1f

        fun flush() {
            if (current.isEmpty()) return
            val text = current.joinToString(" ") { it.text }.trim()
            if (text.isNotBlank()) {
                var x0 = 1f
                var y0 = 1f
                var x1 = 0f
                var y1 = 0f
                current.forEach { box ->
                    val b = box.quad.toBounds()
                    x0 = min(x0, b.x)
                    y0 = min(y0, b.y)
                    x1 = max(x1, b.right)
                    y1 = max(y1, b.bottom)
                }
                units += ReadUnit(
                    pageIndex = page.pageIndex,
                    text = text,
                    bounds = Bounds(x0, y0, (x1 - x0).coerceAtLeast(0.01f), (y1 - y0).coerceAtLeast(0.01f))
                )
            }
            current = ArrayList()
        }

        sorted.forEach { box ->
            val b = box.quad.toBounds()
            if (lineY < 0f) lineY = b.y
            if (abs(b.y - lineY) > LINE_TOLERANCE) {
                flush()
                lineY = b.y
            }
            current += box
        }
        flush()
        return units
    }
}

/**
 * Offline text-to-speech controller.
 *
 * The Android TTS engine is used directly (no network, no cloud voice). On start the engine is
 * asked for an English voice that does not need a network connection; when none is installed the
 * user is told to install an offline English voice, and the engine may still read with the
 * default voice. Each line is one utterance with its index as the utterance id, so onStart gives
 * the exact line to highlight and onDone moves to the next line.
 */
class SpeechReader(context: Context) {

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var pendingStart: (() -> Unit)? = null
    private var units: List<ReadUnit> = emptyList()
    private var index = 0
    private var rate = 1f
    private var pitch = 1f
    private var voiceName = ""

    var ready by mutableStateOf(false)
    var speaking by mutableStateOf(false)
    var paused by mutableStateOf(false)
    var offlineVoice by mutableStateOf(true)

    var onUnit: ((Int) -> Unit)? = null
    var onFinished: (() -> Unit)? = null
    var onProblem: ((String) -> Unit)? = null

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val i = utteranceId?.toIntOrNull() ?: return
            main.post { if (speaking) onUnit?.invoke(i) }
        }

        override fun onDone(utteranceId: String?) {
            advance()
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            advance()
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            advance()
        }
    }

    fun initialize() {
        if (tts != null) return
        tts = TextToSpeech(appContext) { status -> onInit(status) }
    }

    private fun onInit(status: Int) {
        val engine = tts
        if (status != TextToSpeech.SUCCESS || engine == null) {
            onProblem?.invoke("Text to speech is not available on this device.")
            return
        }
        val result = engine.setLanguage(Locale.US)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            onProblem?.invoke("No English speech data. Install an English text-to-speech voice in system settings.")
        }
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val offline = voices.firstOrNull { voice ->
            voice.locale.language == "eng" && !voice.isNetworkConnectionRequired
        }
        offlineVoice = offline != null || voices.isEmpty()
        if (offline != null) runCatching { engine.voice = offline }
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)
        if (voiceName.isNotBlank()) runCatching {
            engine.voices?.firstOrNull { it.name == voiceName }?.let { engine.voice = it }
        }
        engine.setOnUtteranceProgressListener(listener)
        ready = true
        val start = pendingStart
        pendingStart = null
        start?.invoke()
    }

    fun setRate(value: Float) {
        rate = value.coerceIn(0.5f, 2f)
        tts?.setSpeechRate(rate)
    }

    fun setPitch(value: Float) {
        pitch = value.coerceIn(0.5f, 2f)
        tts?.setPitch(pitch)
    }

    fun availableVoices(): List<String> =
        runCatching { tts?.voices?.filter { it.locale.language.startsWith("en") }?.map { it.name }.orEmpty() }.getOrDefault(emptyList())

    /** Name of the voice in use, so a profile can store it. */
    val voiceLabel: String get() = voiceName

    fun setVoice(name: String) {
        voiceName = name
        runCatching { tts?.voices?.firstOrNull { it.name == name }?.let { tts?.voice = it } }
    }

    /** Index of the line reading left off at (for bookmark resume). */
    fun bookmarkIndex(): Int = index

    /** Starts reading [list] from [fromIndex]. */
    fun start(list: List<ReadUnit>, fromIndex: Int) {
        if (list.isEmpty()) {
            onProblem?.invoke("No selectable text on this page. Run OCR first for scanned pages.")
            return
        }
        units = list
        index = fromIndex.coerceIn(0, list.lastIndex)
        speaking = true
        paused = false
        if (ready) speakCurrent() else {
            pendingStart = { speakCurrent() }
            initialize()
        }
    }

    fun pause() {
        if (!speaking || paused) return
        tts?.stop()
        paused = true
    }

    fun resume() {
        if (!speaking || !paused) return
        paused = false
        speakCurrent()
    }

    fun stop() {
        speaking = false
        paused = false
        units = emptyList()
        pendingStart = null
        tts?.stop()
        onUnit?.invoke(-1)
    }

    fun release() {
        speaking = false
        pendingStart = null
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }

    private fun speakCurrent() {
        val engine = tts ?: return
        val unit = units.getOrNull(index)
        if (unit == null) {
            finish()
            return
        }
        onUnit?.invoke(index)
        engine.speak(unit.text, TextToSpeech.QUEUE_FLUSH, null, index.toString())
    }

    private fun advance() {
        main.post {
            if (!speaking || paused) return@post
            index++
            if (index >= units.size) finish() else speakCurrent()
        }
    }

    private fun finish() {
        speaking = false
        paused = false
        onFinished?.invoke()
    }
}

/** Translates a normalized rectangle from unrotated page space into rotated display fractions. */
fun rotatedReadRect(bounds: Bounds, rotation: Int): Bounds {
    val x = bounds.x.coerceIn(0f, 1f)
    val y = bounds.y.coerceIn(0f, 1f)
    val w = bounds.w.coerceIn(0f, 1f - x)
    val h = bounds.h.coerceIn(0f, 1f - y)
    return when (((rotation % 4) + 4) % 4) {
        1 -> Bounds(1f - (y + h), x, h, w)
        2 -> Bounds(1f - (x + w), 1f - (y + h), w, h)
        3 -> Bounds(y, 1f - (x + w), h, w)
        else -> Bounds(x, y, w, h)
    }
}

/** Translucent highlight over the line that is being read. */
@Composable
fun ReadAloudHighlight(
    unit: ReadUnit?,
    pageIndex: Int,
    rotation: Int,
    modifier: Modifier = Modifier
) {
    if (unit == null || unit.pageIndex != pageIndex) return
    val rect = rotatedReadRect(unit.bounds, rotation)
    Canvas(modifier) {
        val left = rect.x * size.width
        val top = rect.y * size.height
        val width = (rect.w * size.width).coerceAtLeast(2f)
        val height = (rect.h * size.height).coerceAtLeast(2f)
        drawRect(
            color = Color(0xFFFFD54F).copy(alpha = 0.42f),
            topLeft = Offset(left, top),
            size = Size(width, height)
        )
    }
}

/** Bottom bar shown while Read Aloud is active: play/pause, stop and speed. */
@Composable
fun ReadAloudBar(
    speaking: Boolean,
    paused: Boolean,
    rate: Float,
    line: String,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRateChange: (Float) -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = { if (paused) onResume() else onPause() }, enabled = speaking) {
                    Icon(
                        if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (paused) "Resume reading" else "Pause reading"
                    )
                }
                IconButton(onClick = onStop) {
                    Icon(Icons.Filled.Stop, contentDescription = "Stop reading")
                }
                Text(
                    text = line.ifBlank { "Starting…" },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Speed", style = MaterialTheme.typography.labelSmall)
                listOf(0.5f, 1f, 1.5f, 2f).forEach { option ->
                    FilterChip(
                        selected = abs(rate - option) < 0.01f,
                        onClick = { onRateChange(option) },
                        label = { Text("${option}×") }
                    )
                }
            }
        }
    }
}
