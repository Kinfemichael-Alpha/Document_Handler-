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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.AutomationTools

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var folder by remember { mutableStateOf<Uri?>(null) }
    var action by remember { mutableStateOf("compress") }
    var status by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> folder = u }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Automation") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Watch folder (offline)", style = MaterialTheme.typography.titleMedium)
            Button(onClick = { picker.launch(null) }) { Text(if (folder == null) "Pick folder" else "Picked") }
            OutlinedTextField(action, { action = it }, label = { Text("Action (compress/watermark/ocr/encrypt)") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val f = folder ?: return@Button
                AutomationTools.scheduleWatch(context, f.toString(), action)
                status = "Watch scheduled"
            }) { Text("Schedule watch") }
            Button(onClick = {
                val f = folder ?: return@Button
                AutomationTools.scheduleDaily(context, 8, f.toString())
                status = "Daily task scheduled"
            }) { Text("Schedule daily (8am)") }
            Button(onClick = { AutomationTools.cancelAll(context); status = "Cancelled" }) { Text("Cancel all") }
            Text("Rules: if filename contains 'invoice' → compress + tag 'finance' (managed here).", style = MaterialTheme.typography.bodySmall)
            if (status.isNotBlank()) Text(status)
        }
    }
}