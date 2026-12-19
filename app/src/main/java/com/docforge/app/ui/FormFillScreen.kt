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
import com.docforge.app.pdf.FormTools
import com.docforge.app.pdf.PdfIo
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormFillScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var fields by remember { mutableStateOf(listOf<com.docforge.app.pdf.FormFieldInfo>()) }
    var values by remember { mutableStateOf(mapOf<String, String>()) }
    var flatten by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        uri = u
        if (u != null) scope.launch {
            withContext(Dispatchers.IO) {
                val doc = PDDocument.load(context.contentResolver.openInputStream(u)!!)
                fields = FormTools.fields(doc)
                values = fields.associate { it.name to it.value }
                doc.close()
            }
        }
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        u ?: return@rememberLauncherForActivityResult
        val src = uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                val doc = PDDocument.load(context.contentResolver.openInputStream(src)!!)
                values.forEach { (k, v) -> FormTools.setValue(doc, k, v) }
                if (flatten) FormTools.flatten(doc)
                PdfIo.saveToUri(context, doc, u)
                doc.close()
                status = "Saved"
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Fill Form") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text(if (uri == null) "Pick PDF" else "Picked") }
            fields.forEach { f ->
                when (f.type) {
                    "checkbox" -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = values[f.name] == "true", onCheckedChange = { values = values + (f.name to it.toString()) })
                        Text(f.name)
                    }
                    else -> OutlinedTextField(values[f.name] ?: "", { values = values + (f.name to it) }, label = { Text(f.name) }, modifier = Modifier.fillMaxWidth())
                }
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = flatten, onCheckedChange = { flatten = it }); Text("Flatten after fill")
            }
            Button(onClick = { saver.launch("filled.pdf") }, enabled = uri != null) { Text("Save filled PDF") }
            if (status.isNotBlank()) Text(status)
        }
    }
}