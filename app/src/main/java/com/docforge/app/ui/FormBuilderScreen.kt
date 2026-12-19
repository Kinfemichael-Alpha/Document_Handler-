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
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.FormTools
import com.docforge.app.pdf.PdfIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormBuilderScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var fields by remember { mutableStateOf(mutableListOf<Pair<String, String>>()) }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("text") }
    var status by remember { mutableStateOf("") }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        u ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                val doc = FormTools.createForm(fields.toList())
                PdfIo.saveToUri(context, doc, u)
                doc.close()
                status = "Saved"
            }
        }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Form Builder") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Field name") }, modifier = Modifier.weight(1f))
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded, { expanded = it }) {
                    OutlinedTextField(type, {}, readOnly = true, label = { Text("Type") }, modifier = Modifier.menuAnchor().width(120.dp))
                    ExposedDropdownMenu(expanded, { expanded = false }) {
                        listOf("text", "checkbox", "dropdown").forEach { t ->
                            DropdownMenuItem(text = { Text(t) }, onClick = { type = t; expanded = false })
                        }
                    }
                }
            }
            Button(onClick = { if (name.isNotBlank()) { fields.add(name to type); name = "" } }) { Text("Add field") }
            fields.forEach { (n, t) -> Text("$n ($t)") }
            Button(onClick = { saver.launch("form.pdf") }, enabled = fields.isNotEmpty()) { Text("Save form") }
            if (status.isNotBlank()) Text(status)
        }
    }
}