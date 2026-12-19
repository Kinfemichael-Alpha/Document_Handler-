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
import com.docforge.app.pdf.PrintTools

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var uri by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> uri = u }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Print") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text(if (uri == null) "Pick PDF" else "Picked") }
            Button(onClick = { uri?.let { PrintTools.print(context, it) } }, enabled = uri != null) { Text("Print") }
            Text("Custom layouts (2-up, 4-up, booklet, poster) are planned for v6.1.", style = MaterialTheme.typography.bodySmall)
        }
    }
}