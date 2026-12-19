package com.docforge.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.data.SearchIndex
import com.docforge.app.smart.DuplicateDetector
import com.docforge.app.smart.DuplicateGroup
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        busy = true
        scope.launch {
            val docs = SearchIndex.get(context).dao().all()
            // ensure vectors exist
            com.docforge.app.smart.TfIdfEngine.buildVectors(context, docs)
            groups = DuplicateDetector.detect(context, docs)
            busy = false
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Duplicates") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp)) {
            if (busy) Text("Scanning…")
            groups.forEach { g ->
                Card(Modifier.fillMaxSize().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${g.kind} (${(g.score * 100).toInt()}%)", style = MaterialTheme.typography.titleSmall)
                        g.docs.forEach { d -> Text(d.name, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (!busy && groups.isEmpty()) Text("No duplicates found.")
        }
    }
}