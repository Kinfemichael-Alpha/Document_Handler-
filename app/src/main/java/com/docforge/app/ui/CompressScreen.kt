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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeButton
import com.docforge.app.ui.design.DocForgeCard
import com.docforge.app.ui.design.DocForgeChip
import com.docforge.app.ui.design.DocForgeTheme
import com.docforge.app.ui.design.SectionHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Compress PDF. This is the reference screen for the v10 tool template:
 * header with help, a one-line first-use hint, the form, and one sticky action at the bottom.
 */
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

    ToolScaffold(
        title = "Compress PDF",
        onBack = onBack,
        help = "Compress re-encodes page images at the DPI and JPEG quality you pick. Text and " +
            "vector lines stay sharp. The original file is not touched.",
        hint = "Smaller file, same content. Pick a preset, then save a copy.",
        primaryAction = {
            DocForgeButton(
                text = if (busy) "Compressing…" else "Compress and save",
                onClick = {
                    if (uri == null) {
                        message = "Choose a PDF first."
                    } else {
                        createLauncher.launch(name.removeSuffix(".pdf") + "_compressed.pdf")
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.md)
        ) {
            if (uri == null) {
                Text(
                    "Choose a PDF to make it smaller.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = DocForgeTheme.colors.textSecondary
                )
                PickPdfButton(label = "Choose PDF") { picked ->
                    uri = picked
                    result = null
                    message = ""
                }
                return@Column
            }

            DocForgeCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(Dimens.cardPadding),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        Text(
                            "$effectiveDpi DPI · JPEG $effectiveQuality",
                            style = MaterialTheme.typography.bodySmall,
                            color = DocForgeTheme.colors.textTertiary
                        )
                    }
                    TextButton(onClick = {
                        uri = null
                        result = null
                        message = ""
                    }) { Text("Change") }
                }
            }

            SectionHeader("Preset")
            CompressionTools.presets.forEach { p ->
                val selected = !custom && presetKey == p.key
                DocForgeCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        custom = false
                        presetKey = p.key
                    },
                    raised = selected
                ) {
                    Row(
                        modifier = Modifier.padding(Dimens.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = {
                                custom = false
                                presetKey = p.key
                            }
                        )
                        Column(Modifier.padding(start = Dimens.sm)) {
                            Text(
                                "${p.label} · ${p.dpi} DPI · JPEG ${p.quality}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                p.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = DocForgeTheme.colors.textSecondary
                            )
                        }
                    }
                }
            }

            DocForgeChip(
                label = "Custom",
                selected = custom,
                onClick = { custom = true }
            )
            if (custom) {
                Text(
                    "Image downscale DPI: ${dpi.roundToInt()}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(value = dpi, onValueChange = { dpi = it }, valueRange = 72f..300f)
                Text(
                    "JPEG quality: ${quality.roundToInt()}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 30f..100f)
                Text(
                    "Lower DPI and quality make smaller files. Text and vector graphics stay sharp either way.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DocForgeTheme.colors.textSecondary
                )
            }

            result?.let { r ->
                DocForgeCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(Dimens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(Dimens.xs)
                    ) {
                        Text("Before: ${formatBytes(r.beforeBytes)}", style = MaterialTheme.typography.bodyMedium)
                        Text("After: ${formatBytes(r.afterBytes)}", style = MaterialTheme.typography.bodyMedium)
                        if (r.beforeBytes > 0) {
                            val saved =
                                ((r.beforeBytes - r.afterBytes).toDouble() / r.beforeBytes * 100).roundToInt()
                            Text(
                                if (saved >= 0) "Saved $saved%" else "File grew by ${-saved}%",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (saved >= 0) DocForgeTheme.colors.success
                                else DocForgeTheme.colors.warning
                            )
                        }
                        Text(
                            "${r.imagesReencoded} image(s) re-encoded, " +
                                "${r.unusedImagesRemoved} unused image(s) removed",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (message.isNotEmpty()) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (message.startsWith("Failed")) DocForgeTheme.colors.error
                    else DocForgeTheme.colors.textSecondary
                )
            }
        }
    }
}
