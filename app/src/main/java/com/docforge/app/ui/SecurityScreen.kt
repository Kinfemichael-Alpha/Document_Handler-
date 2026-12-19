package com.docforge.app.ui

import androidx.compose.material3.ExperimentalMaterial3Api

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.docforge.app.pdf.SecurityTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var status by remember { mutableStateOf("") }
    var uri by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> uri = u }
    var biometricEnabled by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Security") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Biometric lock", style = MaterialTheme.typography.titleMedium)
            Button(onClick = {
                val bm = BiometricManager.from(context)
                val can = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                status = if (can == BiometricManager.BIOMETRIC_SUCCESS) "Biometric available" else "Not available: $can"
            }) { Text("Check biometric availability") }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = biometricEnabled, onCheckedChange = { biometricEnabled = it }); Text("Enable biometric lock (opt-in)")
            }
            Button(onClick = {
                val executor = ContextCompat.getMainExecutor(context)
                val prompt = BiometricPrompt(activity!!, executor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { status = "Unlocked" }
                    override fun onAuthenticationError(code: Int, msg: CharSequence) { status = "Error: $msg" }
                })
                val info = BiometricPrompt.PromptInfo.Builder().setTitle("DocForge").setSubtitle("Unlock").setNegativeButtonText("Cancel").build()
                prompt.authenticate(info)
            }, enabled = activity != null) { Text("Test biometric prompt") }

            Divider()
            Text("Tampering detection", style = MaterialTheme.typography.titleMedium)
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text(if (uri == null) "Pick PDF" else "Picked") }
            Button(onClick = {
                val u = uri ?: return@Button
                kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(u)?.use { it.readBytes() } ?: return@launch
                    val tampered = SecurityTools.looksTampered(bytes)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        status = if (tampered) "Warning: possible tampering" else "No obvious tampering"
                    }
                }
            }) { Text("Check tampering") }

            Divider()
            Text("Secure delete (app-private files only)", style = MaterialTheme.typography.titleMedium)
            Text("Use the file manager to delete; secure overwrite applies to app-private files.", style = MaterialTheme.typography.bodySmall)
            if (status.isNotBlank()) Text(status)
        }
    }
}