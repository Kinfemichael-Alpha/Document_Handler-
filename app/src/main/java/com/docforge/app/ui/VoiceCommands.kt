package com.docforge.app.ui

import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** What a spoken command means. */
sealed class VoiceAction {
    data class GoToPage(val index: Int) : VoiceAction()
    data class PageDelta(val value: Int) : VoiceAction()
    data object ZoomIn : VoiceAction()
    data object ZoomOut : VoiceAction()
    data object FitPage : VoiceAction()
    data object Highlight : VoiceAction()
    data object Compress : VoiceAction()
    data object Share : VoiceAction()
    data object Undo : VoiceAction()
    data object Redo : VoiceAction()
    data object ReadAloud : VoiceAction()
    data object OpenLast : VoiceAction()
    data class RunRecipe(val name: String) : VoiceAction()
    data class Unknown(val text: String) : VoiceAction()
}

/**
 * Maps a recognized sentence to an action. Matching is a few string checks, so it works fully
 * offline and never guesses at things the viewer cannot do.
 */
object VoiceCommands {

    fun parse(text: String, recipes: List<String> = emptyList()): VoiceAction {
        val command = text.lowercase().trim()
        if (command.isBlank()) return VoiceAction.Unknown(text)
        if (command.contains("next page") || command == "next") return VoiceAction.PageDelta(1)
        if (command.contains("previous page") || command.contains("back a page")) return VoiceAction.PageDelta(-1)
        Regex("\\bpage\\s+(\\d{1,4})\\b").find(command)?.let { match ->
            match.groupValues.getOrNull(1)?.toIntOrNull()?.let { return VoiceAction.GoToPage(it - 1) }
        }
        if (command.contains("zoom in")) return VoiceAction.ZoomIn
        if (command.contains("zoom out")) return VoiceAction.ZoomOut
        if (command.contains("fit page") || command.contains("fit to page")) return VoiceAction.FitPage
        if (command.contains("highlight")) return VoiceAction.Highlight
        if (command.contains("compress")) return VoiceAction.Compress
        if (command.contains("share")) return VoiceAction.Share
        if (command.contains("undo")) return VoiceAction.Undo
        if (command.contains("redo")) return VoiceAction.Redo
        if (command.contains("read aloud") || command.contains("read this")) return VoiceAction.ReadAloud
        if (command.contains("open last")) return VoiceAction.OpenLast
        if (command.startsWith("run ")) {
            val spoken = command.removePrefix("run ").trim()
            val match = recipes.firstOrNull { it.equals(spoken, ignoreCase = true) }
                ?: recipes.firstOrNull { spoken.isNotBlank() && it.lowercase().contains(spoken) }
            return if (match != null) VoiceAction.RunRecipe(match) else VoiceAction.Unknown(text)
        }
        return VoiceAction.Unknown(text)
    }
}

/**
 * Offline voice input. The recognized sentence is shown before it runs, so a misheard word is
 * never executed. Uses the device speech engine; no audio is recorded or sent anywhere.
 */
@Composable
fun VoiceCommandDialog(onCommand: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val available = remember { SpeechRecognizer.isRecognitionAvailable(context) }
    var listening by remember { mutableStateOf(false) }
    var recognized by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
        listening = false
    }

    AlertDialog(
        onDismissRequest = { stop(); onDismiss() },
        title = { Text("Voice command") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!available) {
                    Text(
                        "No speech recognizer is available on this device. Install an offline recognition engine in system settings to use voice commands.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Text(
                        if (listening) "Listening…" else "Tap Start and say a command, for example \"next page\" or \"compress\".",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (error.isNotBlank()) {
                    Text(error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                if (recognized.isNotBlank()) {
                    Text("Heard: \"$recognized\"", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            if (recognized.isNotBlank()) {
                TextButton(onClick = {
                    val command = recognized
                    stop()
                    onDismiss()
                    onCommand(command)
                }) { Text("Run") }
            } else if (available) {
                TextButton(onClick = {
                    if (listening) {
                        stop()
                        return@TextButton
                    }
                    error = ""
                    recognized = ""
                    val engine = SpeechRecognizer.createSpeechRecognizer(context)
                    recognizer = engine
                    engine.setRecognitionListener(object : android.speech.RecognitionListener {
                        override fun onResults(results: android.os.Bundle?) {
                            recognized = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull().orEmpty()
                            listening = false
                        }

                        override fun onError(code: Int) {
                            listening = false
                            error = "Nothing was recognized. Try again."
                        }

                        override fun onReadyForSpeech(params: android.os.Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() { listening = false }
                        override fun onPartialResults(partialResults: android.os.Bundle?) {}
                        override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                    })
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    }
                    engine.startListening(intent)
                    listening = true
                }) { Text(if (listening) "Stop" else "Start") }
            } else {
                TextButton(onClick = { onDismiss() }) { Text("Close") }
            }
        },
        dismissButton = {
            Row(Modifier.fillMaxWidth()) {
                if (recognized.isNotBlank()) {
                    TextButton(onClick = { recognized = "" }) { Text("Again") }
                }
                TextButton(onClick = { stop(); onDismiss() }) { Text("Cancel") }
            }
        }
    )
}
