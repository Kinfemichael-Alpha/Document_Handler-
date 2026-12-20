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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.HeaderFooterSlot
import com.docforge.app.pdf.HeaderFooterSpec
import com.docforge.app.pdf.HeaderFooterTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Header and footer with left/center/right slots and variables. */
@Composable
fun HeaderFooterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var headerLeft by remember { mutableStateOf("") }
    var headerCenter by remember { mutableStateOf("") }
    var headerRight by remember { mutableStateOf("") }
    var footerLeft by remember { mutableStateOf("") }
    var footerCenter by remember { mutableStateOf("{page} / {total}") }
    var footerRight by remember { mutableStateOf("") }
    var size by remember { mutableStateOf(9f) }
    var range by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    val spec = HeaderFooterSpec(
        header = HeaderFooterSlot(headerLeft, headerCenter, headerRight),
        footer = HeaderFooterSlot(footerLeft, footerCenter, footerRight),
        fontSize = size,
        pageRange = range
    )
    val pick = rememberPdfPicker { uri = it; message = "" }
    val save = rememberPdfCreator { out ->
        val source = uri ?: return@rememberPdfCreator
        busy = true
        scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { HeaderFooterTools.apply(context, source, out, spec) } }
            failed = result.isFailure
            message = result.fold({ "Header and footer added." }, { "Failed: ${it.message}" })
            busy = false
        }
    }

    ToolScaffold(title = "Header & footer", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Print a running header and footer on the pages you choose.", style = MaterialTheme.typography.bodyMedium)
            SourcePdfRow(uri = uri, onPick = pick)
            V8SectionLabel("Header")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = headerLeft, onValueChange = { headerLeft = it }, label = { Text("Left") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = headerCenter, onValueChange = { headerCenter = it }, label = { Text("Center") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = headerRight, onValueChange = { headerRight = it }, label = { Text("Right") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            V8SectionLabel("Footer")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = footerLeft, onValueChange = { footerLeft = it }, label = { Text("Left") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = footerCenter, onValueChange = { footerCenter = it }, label = { Text("Center") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = footerRight, onValueChange = { footerRight = it }, label = { Text("Right") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text(
                "Variables: {page} {total} {date} {title} {author} {filename}",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(8f, 9f, 11f, 13f).forEach { value ->
                    FilterChip(selected = size == value, onClick = { size = value }, label = { Text("${value.toInt()} pt") })
                }
            }
            OutlinedTextField(
                value = range,
                onValueChange = { range = it },
                label = { Text("Page range") },
                placeholder = { Text("all pages") },
                singleLine = true
            )
            Text(
                "Preview: ${HeaderFooterTools.expand("${headerLeft} | ${footerCenter}", HeaderFooterTools.variables("doc.pdf", "Title", "Author", 0, 4))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { save("headerfooter_${System.currentTimeMillis()}.pdf") },
                enabled = !busy && uri != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Working…" else "Apply header & footer") }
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
