package com.docforge.app.ui

import androidx.compose.material3.ExperimentalMaterial3Api

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.PdfIo
import com.docforge.app.pdf.TableTools
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var csv by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> uri = u }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { u ->
        u ?: return@rememberLauncherForActivityResult
        scope.launch { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(u)?.use { it.write(csv.toByteArray()) } } }
    }
    val pdfSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        u ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                val doc = TableTools.csvToPdf(csv)
                PdfIo.saveToUri(context, doc, u)
                doc.close()
                status = "PDF saved"
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Tables") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text(if (uri == null) "Pick PDF" else "Picked") }
            Button(onClick = {
                val u = uri ?: return@Button
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val doc = PDDocument.load(context.contentResolver.openInputStream(u)!!)
                        val tables = TableTools.extractTables(doc, 0)
                        csv = tables.firstOrNull()?.let { TableTools.toCsv(it) } ?: ""
                        doc.close()
                        status = "Extracted ${tables.size} table(s) from page 1"
                    }
                }
            }) { Text("Extract tables (page 1)") }
            OutlinedTextField(csv, { csv = it }, label = { Text("CSV") }, modifier = Modifier.fillMaxWidth().height(200.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { saver.launch("table.csv") }) { Text("Save CSV") }
                Button(onClick = { pdfSaver.launch("table.pdf") }) { Text("CSV → PDF") }
            }
            if (status.isNotBlank()) Text(status)
        }
    }
}