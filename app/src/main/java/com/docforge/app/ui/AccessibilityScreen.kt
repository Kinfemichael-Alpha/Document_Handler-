package com.docforge.app.ui

import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.data.AppSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessibilityScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context.applicationContext) }
    var high by remember { mutableStateOf(settings.highContrast) }
    var dys by remember { mutableStateOf(settings.dyslexiaFont) }
    var scale by remember { mutableStateOf(settings.textScale) }
    var cb by remember { mutableStateOf(settings.colorBlindMode) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Accessibility") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = high, onCheckedChange = { high = it; settings.highContrast = it }); Text("High contrast")
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = dys, onCheckedChange = { dys = it; settings.dyslexiaFont = it }); Text("Dyslexia-friendly font")
            }
            Text("Text scale: ${"%.2f".format(scale)}")
            Slider(value = scale, onValueChange = { scale = it; settings.textScale = it }, valueRange = 0.85f..1.5f)
            Text("Color blindness mode")
            listOf("none", "protanopia", "deuteranopia", "tritanopia").forEach { m ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(selected = cb == m, onClick = { cb = m; settings.colorBlindMode = m }); Text(m)
                }
            }
            Text("TalkBack: ensure contentDescription on all controls (see README checklist).", style = MaterialTheme.typography.bodySmall)
        }
    }
}