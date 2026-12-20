package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.CertificateInfo
import com.docforge.app.pdf.CertificateInspector
import com.docforge.app.pdf.PdfIo
import com.docforge.app.pdf.SignatureCrypto
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Signing and verification. Verification shows the certificate chain with the signer, the
 * issuer, the validity window and a status for each certificate.
 */
@Composable
fun DigitalSignatureScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var status by remember { mutableStateOf("") }
    var verifyResult by remember { mutableStateOf(listOf<String>()) }
    var chain by remember { mutableStateOf<List<CertificateInfo>>(emptyList()) }
    var expanded by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var hasKey by remember { mutableStateOf(SignatureCrypto.hasKey()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        uri = u
        chain = emptyList()
        verifyResult = emptyList()
    }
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
                val bytes = SignatureCrypto.exportCertBytes()
                if (bytes != null) context.contentResolver.openOutputStream(u)?.use { it.write(bytes) }
                status = "Certificate exported"
            }
        }
    }

    ToolScaffold(title = "Digital signatures", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Key: ${if (hasKey) "ready" else "not generated"}. Signing uses a self-signed X.509 key in the Android keystore; nothing leaves the device.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = { hasKey = SignatureCrypto.generateSelfSigned(context) }) {
                Text("Generate self-signed certificate")
            }
            SourcePdfRow(uri = uri, onPick = { picker.launch(arrayOf("application/pdf")) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { saver.launch("signed.pdf") }, enabled = uri != null && hasKey) { Text("Sign PDF") }
                OutlinedButton(onClick = { certSaver.launch("docforge.cer") }, enabled = hasKey) {
                    Text("Export cert")
                }
            }
            OutlinedButton(
                onClick = {
                    val picked = uri ?: return@OutlinedButton
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val messages = runCatching {
                                val doc = PDDocument.load(context.contentResolver.openInputStream(picked)!!)
                                try {
                                    SignatureCrypto.verify(doc)
                                } finally {
                                    doc.close()
                                }
                            }.getOrDefault(listOf("Cannot read signatures"))
                            val found = CertificateInspector.chain(context, picked)
                            messages to found
                        }
                        verifyResult = result.first
                        chain = result.second
                        if (chain.isEmpty()) status = "No certificates found in this file."
                    }
                },
                enabled = uri != null
            ) { Text("Verify signature and inspect chain") }

            verifyResult.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (chain.isNotEmpty()) {
                HorizontalDivider()
                V8SectionLabel("Certificate chain")
                chain.forEachIndexed { index, certificate ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${index + 1}. ${certificate.subjectCommonName}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "Issuer: ${certificate.issuerCommonName} · ${certificate.status}",
                            style = MaterialTheme.typography.bodySmall,
                            color = when (certificate.status) {
                                "Valid", "Self-signed" -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.error
                            }
                        )
                        Text(
                            "Valid ${CertificateInspector.formatDate(certificate.notBefore)} → " +
                                CertificateInspector.formatDate(certificate.notAfter),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(certificate.keyAlgorithm, style = MaterialTheme.typography.bodySmall)
                        if (index in expanded) {
                            Text(
                                "Subject: ${certificate.subject}\n" +
                                    "Issuer: ${certificate.issuer}\n" +
                                    "Serial: ${certificate.serialNumber}\n" +
                                    "Signature: ${certificate.signatureAlgorithm}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                            )
                        }
                        TextButton(onClick = {
                            expanded = if (index in expanded) expanded - index else expanded + index
                        }) { Text(if (index in expanded) "Hide fields" else "Inspect") }
                    }
                }
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }
}
