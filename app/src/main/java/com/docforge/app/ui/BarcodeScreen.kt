package com.docforge.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.BarcodeContent
import com.docforge.app.pdf.BarcodeContentType
import com.docforge.app.pdf.BarcodeTools
import com.docforge.app.pdf.PdfIo
import com.google.zxing.BarcodeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Barcode and QR generation. Besides plain text, the content can be a URL, contact card, Wi-Fi
 * network, email, SMS, location or calendar event, and the code can be stamped on a PDF page.
 */
@Composable
fun BarcodeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf(BarcodeContentType.TEXT) }
    var fields by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var format by remember { mutableStateOf(BarcodeFormat.QR_CODE) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var decoded by remember { mutableStateOf<String?>(null) }
    var pdf by remember { mutableStateOf<Uri?>(null) }
    var page by remember { mutableStateOf("1") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val payload = BarcodeContent.build(type, fields)
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        decoded = bmp?.let { BarcodeTools.decode(it) }
    }
    val pickPdf = rememberPdfPicker { pdf = it }
    val save = rememberPdfCreator { out ->
        val source = pdf ?: return@rememberPdfCreator
        val image = bitmap ?: BarcodeTools.generate(payload, format)
        if (image == null) {
            message = "Cannot build the code"
            busy = false
            return@rememberPdfCreator
        }
        busy = true
        message = ""
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    PdfIo.open(context, source).use { doc ->
                        val index = ((page.toIntOrNull() ?: 1) - 1).coerceIn(0, doc.numberOfPages - 1)
                        BarcodeTools.stamp(doc, index, image, 0.68f, 0.8f, 0.22f)
                        PdfIo.saveToUri(context, doc, out, "barcode")
                    }
                }
            }
            busy = false
            message = result.fold({ "Code stamped on page $page." }, { "Failed: ${it.message}" })
        }
    }

    ToolScaffold(title = "Barcode & QR", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            V8SectionLabel("Content type")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BarcodeContentType.entries.take(4).forEach { option ->
                    FilterChip(selected = type == option, onClick = { type = option }, label = { Text(option.label) })
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BarcodeContentType.entries.drop(4).forEach { option ->
                    FilterChip(selected = type == option, onClick = { type = option }, label = { Text(option.label) })
                }
            }
            BarcodeContent.fieldsFor(type).forEach { field ->
                OutlinedTextField(
                    value = fields[field].orEmpty(),
                    onValueChange = { value -> fields = fields + (field to value) },
                    label = { Text(BarcodeContent.labelFor(field)) },
                    minLines = if (field == "body" || field == "message" || field == "address") 2 else 1,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = format == BarcodeFormat.QR_CODE, onClick = { format = BarcodeFormat.QR_CODE }, label = { Text("QR") })
                FilterChip(selected = format == BarcodeFormat.CODE_128, onClick = { format = BarcodeFormat.CODE_128 }, label = { Text("Code128") })
                FilterChip(selected = format == BarcodeFormat.EAN_13, onClick = { format = BarcodeFormat.EAN_13 }, label = { Text("EAN-13") })
            }
            Button(onClick = { bitmap = BarcodeTools.generate(payload, format) }, enabled = payload.isNotBlank()) {
                Text("Generate")
            }
            bitmap?.let { Image(it.asImageBitmap(), contentDescription = "Code", modifier = Modifier.size(180.dp)) }
            if (payload.isNotBlank()) {
                Text(payload, style = MaterialTheme.typography.bodySmall, maxLines = 4)
            }

            HorizontalDivider()
            V8SectionLabel("Stamp on a PDF")
            SourcePdfRow(uri = pdf, onPick = pickPdf)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = page,
                    onValueChange = { page = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("Page") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { save("barcode_${System.currentTimeMillis()}.pdf") },
                    enabled = !busy && pdf != null && payload.isNotBlank()
                ) { Text(if (busy) "Working…" else "Stamp") }
            }
            if (message.isNotEmpty()) {
                Text(message, style = MaterialTheme.typography.bodySmall)
            }

            HorizontalDivider()
            OutlinedButton(onClick = { pickImage.launch("image/*") }) { Text("Scan a code from an image") }
            decoded?.let { Text("Decoded: $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}
