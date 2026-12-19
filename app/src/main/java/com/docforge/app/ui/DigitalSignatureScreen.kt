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
import com.docforge.app.pdf.PdfIo
import com.docforge.app.pdf.SignatureCrypto
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DigitalSignatureScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var status by remember { mutableStateOf("") }
    var verifyResult by remember { mutableStateOf(listOf<String>()) }
    var hasKey by remember { mutableStateOf(SignatureCrypto.hasKey()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> uri = u }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        u ?: return@rememberLauncherForActivityResult
        val src = uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                val doc = PDDocument.load(context.contentResolver.openInputStream(src)!!)
                val ok = SignatureCrypto.signDocument(doc, 0, "DocForge signature")
                if (ok) PdfIo.saveToUri(context, doc, u)
                doc.close()
                status = if (ok) "Signed and saved" else "Signing failed"
            }
        }
    }
    val certSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-x509-ca-cert")) { u ->
        u ?: return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                val b = SignatureCrypto.exportCertBytes()
                if (b != null) context.contentResolver.openOutputStream(u)?.use { it.write(b) }
                status = "Certificate exported"
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Digital Signatures") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Key: ${if (hasKey) "ready" else "not generated"}")
            Button(onClick = { hasKey = SignatureCrypto.generateSelfSigned(context) }) { Text("Generate self-signed certificate") }
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) { Text(if (uri == null) "Pick PDF to sign" else "Picked") }
            Button(onClick = { saver.launch("signed.pdf") }, enabled = uri != null && hasKey) { Text("Sign PDF") }
            Button(onClick = { certSaver.launch("docforge.cer") }, enabled = hasKey) { Text("Export public cert (.cer)") }
            Button(onClick = {
                val u = uri ?: return@Button
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val doc = PDDocument.load(context.contentResolver.openInputStream(u)!!)
                        verifyResult = SignatureCrypto.verify(doc)
                        doc.close()
                    }
                }
            }) { Text("Verify signature") }
            verifyResult.forEach { Text(it) }
            if (status.isNotBlank()) Text(status)
        }
    }
}