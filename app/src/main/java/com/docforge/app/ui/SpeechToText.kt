package com.docforge.app.ui

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*

@Composable
fun SpeechToTextDialog(onResult: (String) -> Unit, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var available by remember { mutableStateOf(SpeechRecognizer.isRecognitionAvailable(context)) }
    var listening by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    AlertDialog(
        onDismissRequest = { recognizer?.destroy(); onDismiss() },
        title = { Text("Speech to text (offline)") },
        text = {
            if (!available) {
                Text("Offline speech recognition is not available on this device. Install an offline recognition engine in system settings, or type the note manually.")
            } else {
                Text(if (listening) "Listening…" else "Tap start to dictate. Audio never leaves the device.")
            }
        },
        confirmButton = {
            if (available) TextButton(onClick = {
                if (listening) { recognizer?.stopListening(); listening = false; return@TextButton }
                recognizer = SpeechRecognizer.createSpeechRecognizer(context)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                recognizer?.setRecognitionListener(object : android.speech.RecognitionListener {
                    override fun onResults(results: android.os.Bundle?) {
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        onResult(text); listening = false
                    }
                    override fun onError(error: Int) { listening = false }
                    override fun onReadyForSpeech(params: android.os.Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: android.os.Bundle?) {}
                    override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
                })
                recognizer?.startListening(intent)
                listening = true
            }) { Text(if (listening) "Stop" else "Start") }
        },
        dismissButton = { TextButton(onClick = { recognizer?.destroy(); onDismiss() }) { Text("Close") } }
    )
}