package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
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
import com.docforge.app.pdf.CompressionTools
import com.docforge.app.pdf.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Compresses page images with preset or custom DPI / JPEG quality. Saves through CreateDocument. */
@Composable
fun CompressScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    val name = rememberDocumentName(uri)
    var presetKey by remember { mutableStateOf(CompressionTools.presets[1].key) }
    var custom by remember { mutableStateOf(false) }
    var dpi by remember { mutableStateOf(150f) }
    var quality by remember { mutableStateOf(72f) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<CompressionTools.Result?>(null) }

    val preset = CompressionTools.presets.firstOrNull { it.key == presetKey } ?: CompressionTools.presets[1]
    val effectiveDpi = if (custom) dpi.roundToInt() else preset.dpi
    val effectiveQuality = if (custom) quality.roundToInt() else preset.quality

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val source = uri
        if (out != null && source != null) {
            busy = true
            message = ""
            result = null
            scope.launch {
                val attempted = runCatching {
                    withContext(Dispatchers.IO) {
                        CompressionTools.compress(context, source, out, effectiveDpi, effectiveQuality)
                    }
                }
                busy = false
                attempted.fold(
                    onSuccess = { r ->
                        result = r
                        message = "Compression finished."
                    },
                    onFailure = { message = "Failed: ${it.message}" }
                )
            }
        }
    }

    ToolScaffold(title = "Compress PDF", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uri == null) {
                Text("Choose a PDF to reduce its file size.", style = MaterialTheme.typography.bodyMedium)
                PickPdfButton(label = "Choose PDF") { picked ->
                    uri = picked
                    result = null
                    message = ""
                }
                return@Column
            }

            Text(name, style = MaterialTheme.typography.titleSmall)
            OutlinedButton(
                onClick = { uri = null; result = null; message = "" },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Choose another PDF") }

            Text("Preset", style = MaterialTheme.typography.titleMedium)
            CompressionTools.presets.forEach { p ->
                val selected = !custom && presetKey == p.key
                Card(
                    onClick = { custom = false; presetKey = p.key },
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = { custom = false; presetKey = p.key })
                        Column(Modifier.padding(start = 8.dp)) {
                            Text("${p.label} · ${p.dpi} DPI · JPEG ${p.quality}", style = MaterialTheme.typography.titleSmall)
                            Text(p.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            FilterChip(
                selected = custom,
                onClick = { custom = true },
                label = { Text("Custom") }
            )
            if (custom) {
                Text("Image downscale DPI: ${dpi.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(value = dpi, onValueChange = { dpi = it }, valueRange = 72f..300f)
                Text("JPEG quality: ${quality.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 30f..100f)
                Text(
                    "Lower DPI and quality make smaller files. Text and vector graphics stay sharp either way.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = { createLauncher.launch(name.removeSuffix(".pdf") + "_compressed.pdf") },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Compressing…" else "Compress and save") }

            result?.let { r ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Before: ${formatBytes(r.beforeBytes)}", style = MaterialTheme.typography.bodyMedium)
                        Text("After: ${formatBytes(r.afterBytes)}", style = MaterialTheme.typography.bodyMedium)
                        if (r.beforeBytes > 0) {
                            val saved = ((r.beforeBytes - r.afterBytes).toDouble() / r.beforeBytes * 100).roundToInt()
                            Text(
                                if (saved >= 0) "Saved $saved%" else "File grew by ${-saved}%",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Text(
                            "${r.imagesReencoded} image(s) re-encoded, ${r.unusedImagesRemoved} unused image(s) removed",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
