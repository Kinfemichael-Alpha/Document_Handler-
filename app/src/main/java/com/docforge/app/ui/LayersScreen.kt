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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.docforge.app.pdf.LayerInfo
import com.docforge.app.pdf.LayerTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** PDF layers (Optional Content Groups): show, hide, rename and save a copy. */
@Composable
fun LayersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var layers by remember { mutableStateOf<List<LayerInfo>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Int?>(null) }
    var renameText by remember { mutableStateOf("") }

    fun load(picked: Uri) {
        uri = picked
        scope.launch {
            busy = true
            val result = runCatching { withContext(Dispatchers.IO) { LayerTools.read(context, picked) } }
            busy = false
            result.fold(
                onSuccess = {
                    layers = it
                    status = if (it.isEmpty()) "This PDF has no layers." else "${it.size} layer(s)."
                },
                onFailure = { status = "Could not read layers: ${it.message}" }
            )
        }
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { out ->
        val source = uri
        if (out != null && source != null) {
            scope.launch {
                busy = true
                val result = runCatching {
                    withContext(Dispatchers.IO) { LayerTools.save(context, source, layers, out) }
                }
                busy = false
                status = result.fold(
                    onSuccess = { "Saved a copy with the new layer settings." },
                    onFailure = { "Could not save: ${it.message}" }
                )
            }
        }
    }

    ToolScaffold(title = "Layers", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PickPdfButton(label = uri?.let { "PDF: ${documentName(context, it)}" } ?: "Pick a PDF") { load(it) }
            if (busy) Text("Working…", style = MaterialTheme.typography.bodySmall)
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
            Button(
                enabled = layers.isNotEmpty(),
                onClick = { saver.launch("layers.pdf") }
            ) { Text("Save copy") }

            layers.forEachIndexed { index, layer ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(layer.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (layer.visible) "Visible by default" else "Hidden by default",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        TextButton(onClick = {
                            renaming = index
                            renameText = layer.name
                        }) { Text("Rename") }
                        Switch(
                            checked = layer.visible,
                            onCheckedChange = { visible ->
                                layers = layers.toMutableList().also {
                                    it[index] = layer.copy(visible = visible)
                                }
                            }
                        )
                    }
                }
                if (index < layers.size - 1) HorizontalDivider()
            }
        }

        val renameIndex = renaming
        if (renameIndex != null) {
            AlertDialog(
                onDismissRequest = { renaming = null },
                title = { Text("Rename layer") },
                text = {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        layers = layers.toMutableList().also {
                            it[renameIndex] = it[renameIndex].copy(name = renameText)
                        }
                        renaming = null
                    }) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
            )
        }
    }
}
