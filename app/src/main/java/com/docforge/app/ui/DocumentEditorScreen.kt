package com.docforge.app.ui

import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.PdfIo
import com.docforge.app.pdf.TextBlockSpec
import com.docforge.app.pdf.TextPdfWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private data class Block(val kind: String, val text: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentEditorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var blocks by remember { mutableStateOf(mutableListOf(Block("paragraph", ""))) }
    var title by remember { mutableStateOf("Document") }
    var status by remember { mutableStateOf("") }
    val pdfSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        u ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                val doc = PDDocument()
                val specs = blocks.filter { it.text.isNotBlank() }.map { b ->
                    when (b.kind) {
                        "heading" -> TextBlockSpec.heading(b.text)
                        "bullet" -> TextBlockSpec(listOf(com.docforge.app.pdf.TextRunSpec(b.text)), bullet = "•")
                        else -> TextBlockSpec.paragraph(b.text)
                    }
                }
                TextPdfWriter.write(doc, specs.ifEmpty { listOf(TextBlockSpec.paragraph(" ")) }, PDRectangle.A4)
                PdfIo.saveToUri(context, doc, u); doc.close(); status = "PDF saved"
            }
        }
    }
    val mdSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { u ->
        u ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                val md = buildString {
                    blocks.forEach { b ->
                        when (b.kind) {
                            "heading" -> append("## ").append(b.text).append("\n\n")
                            "bullet" -> append("- ").append(b.text).append("\n")
                            else -> append(b.text).append("\n\n")
                        }
                    }
                }
                context.contentResolver.openOutputStream(u)?.use { it.write(md.toByteArray()) }
                status = "Markdown saved"
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Document Editor") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
            blocks.forEachIndexed { i, b ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    var exp by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(exp, { exp = it }) {
                        OutlinedTextField(b.kind, {}, readOnly = true, modifier = Modifier.menuAnchor().width(110.dp))
                        ExposedDropdownMenu(exp, { exp = false }) {
                            listOf("paragraph", "heading", "bullet").forEach { k ->
                                DropdownMenuItem(text = { Text(k) }, onClick = { blocks[i] = b.copy(kind = k); exp = false })
                            }
                        }
                    }
                    OutlinedTextField(b.text, { blocks[i] = b.copy(text = it) }, modifier = Modifier.weight(1f))
                    IconButton(onClick = { blocks.removeAt(i) }) { Text("×") }
                }
            }
            Button(onClick = { blocks.add(Block("paragraph", "")) }) { Text("Add block") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { pdfSaver.launch("document.pdf") }) { Text("Export PDF") }
                Button(onClick = { mdSaver.launch("document.md") }) { Text("Export Markdown") }
            }
            if (status.isNotBlank()) Text(status)
        }
    }
}