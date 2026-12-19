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
import com.docforge.app.data.DocumentRepository
import com.docforge.app.pdf.PdfIo
import com.docforge.app.pdf.TextReplaceTools
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FindReplaceScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> uri = u }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        u ?: return@rememberLauncherForActivityResult
        val src = uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                val doc = PDDocument.load(context.contentResolver.openInputStream(src)!!)
                val n = TextReplaceTools.replaceAll(doc, query, replacement)
                PdfIo.saveToUri(context, doc, u)
                doc.close()
                status = "Replaced in $n page(s)"
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Find & Replace") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text(if (uri == null) "Pick PDF" else "Picked") }
            OutlinedTextField(query, { query = it }, label = { Text("Find") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(replacement, { replacement = it }, label = { Text("Replace with") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val u = uri ?: return@Button
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val doc = PDDocument.load(context.contentResolver.openInputStream(u)!!)
                        val m = TextReplaceTools.find(doc, query)
                        matches = m.size
                        doc.close()
                    }
                }
            }) { Text("Count matches") }
            Text("Matches: $matches")
            Button(onClick = { saver.launch("replaced.pdf") }, enabled = uri != null && query.isNotBlank()) { Text("Save replaced") }
            if (status.isNotBlank()) Text(status)
        }
    }
}