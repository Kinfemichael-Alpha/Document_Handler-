package com.docforge.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.NumberPosition
import com.docforge.app.pdf.NumberSpec
import com.docforge.app.pdf.NumberStyle
import com.docforge.app.pdf.PageNumberTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Page numbers with a style, a start value and an optional custom format. */
@Composable
fun PageNumbersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var style by remember { mutableStateOf(NumberStyle.ARABIC) }
    var start by remember { mutableStateOf("1") }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("") }
    var position by remember { mutableStateOf(NumberPosition.BOTTOM_CENTER) }
    var range by remember { mutableStateOf("") }
    var size by remember { mutableFloatStateOf(11f) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    val spec = NumberSpec(
        style = style,
        startAt = start.toIntOrNull() ?: 1,
        format = format,
        prefix = prefix,
        suffix = suffix,
        fontSize = size,
        position = position,
        pageRange = range
    )
    val pick = rememberPdfPicker { uri = it; message = "" }
    val save = rememberPdfCreator { out ->
        val source = uri ?: return@rememberPdfCreator
        busy = true
        scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { PageNumberTools.add(context, source, out, spec) } }
            failed = result.isFailure
            message = result.fold({ "Page numbers added." }, { "Failed: ${it.message}" })
            busy = false
        }
    }

    ToolScaffold(title = "Page numbers", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Print a page number on each page in the style you choose.", style = MaterialTheme.typography.bodyMedium)
            SourcePdfRow(uri = uri, onPick = pick)
            V8SectionLabel("Style")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberStyle.entries.forEach { option ->
                    FilterChip(selected = style == option, onClick = { style = option }, label = { Text(option.label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = start,
                    onValueChange = { start = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("Start at") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = range,
                    onValueChange = { range = it },
                    label = { Text("Page range") },
                    placeholder = { Text("all") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Prefix") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = suffix, onValueChange = { suffix = it }, label = { Text("Suffix") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(
                value = format,
                onValueChange = { format = it },
                label = { Text("Custom format") },
                placeholder = { Text("{prefix} page {page} of {total}") },
                supportingText = { Text("Variables: {page}, {total}, {prefix}, {suffix}. Leave empty to use the style.") },
                singleLine = true
            )
            V8SectionLabel("Position")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberPosition.entries.forEach { option ->
                    FilterChip(selected = position == option, onClick = { position = option }, label = { Text(option.label) })
                }
            }
            V8SectionLabel("Size")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(9f, 11f, 13f, 16f).forEach { value ->
                    FilterChip(selected = size == value, onClick = { size = value }, label = { Text("${value.toInt()} pt") })
                }
            }
            Text(
                "Preview: ${PageNumberTools.label(spec, 0, 3, listOf(0, 1, 2))}",
                style = MaterialTheme.typography.bodyMedium
            )
            Button(
                onClick = { save("numbered_${System.currentTimeMillis()}.pdf") },
                enabled = !busy && uri != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Working…" else "Add page numbers") }
            if (message.isNotEmpty()) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
