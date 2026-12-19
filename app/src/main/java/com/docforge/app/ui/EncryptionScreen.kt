package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.EncryptionLevel
import com.docforge.app.pdf.EncryptionTools
import com.docforge.app.pdf.PasswordStrength
import com.docforge.app.pdf.PermissionSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sets or removes a user password with PdfBox standard security. Saves through CreateDocument. */
@Composable
fun EncryptionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    val name = rememberDocumentName(uri)
    var mode by remember { mutableStateOf("encrypt") } // "encrypt" or "decrypt"
    var password by remember { mutableStateOf("") }
    var permissions by remember { mutableStateOf(PermissionSet.PRINT_ONLY) }
    var level by remember { mutableStateOf(EncryptionLevel.AES_256) }
    var encrypted by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    val strength = EncryptionTools.passwordStrength(password)

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val source = uri
        if (out != null && source != null) {
            busy = true
            message = ""
            val doEncrypt = mode == "encrypt"
            val pw = password
            val perms = permissions
            val lvl = level
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        if (doEncrypt) EncryptionTools.encrypt(context, source, out, pw, perms, lvl)
                        else EncryptionTools.decrypt(context, source, pw, out)
                    }
                }
                busy = false
                result.fold(
                    onSuccess = {
                        message = if (doEncrypt) "Encrypted copy saved. Keep the password safe." else "Password removed. Unprotected copy saved."
                        password = ""
                    },
                    onFailure = { message = "Failed: ${it.message}" }
                )
            }
        }
    }

    fun pick(picked: Uri) {
        uri = picked
        message = ""
        password = ""
        busy = true
        scope.launch {
            val isEnc = runCatching { withContext(Dispatchers.IO) { EncryptionTools.isEncrypted(context, picked) } }.getOrDefault(false)
            encrypted = isEnc
            busy = false
            mode = if (isEnc) "decrypt" else "encrypt"
        }
    }

    ToolScaffold(title = "Password protection", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uri == null) {
                Text("Choose a PDF to protect with a password or to remove its password.", style = MaterialTheme.typography.bodyMedium)
                PickPdfButton(label = "Choose PDF") { pick(it) }
                return@Column
            }

            Text(name, style = MaterialTheme.typography.titleSmall)
            OutlinedButton(
                onClick = { uri = null; encrypted = null; message = "" },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Choose another PDF") }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == "encrypt",
                    onClick = { mode = "encrypt"; message = "" },
                    label = { Text("Encrypt") }
                )
                FilterChip(
                    selected = mode == "decrypt",
                    onClick = { mode = "decrypt"; message = "" },
                    label = { Text("Remove password") }
                )
            }

            if (encrypted == true && mode == "encrypt") {
                Text(
                    "This PDF is already encrypted. Remove the password first to change its protection.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(if (mode == "encrypt") "New password" else "Current password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            if (mode == "encrypt") {
                val strengthColor = when (strength) {
                    PasswordStrength.WEAK -> MaterialTheme.colorScheme.error
                    PasswordStrength.MEDIUM -> MaterialTheme.colorScheme.tertiary
                    PasswordStrength.STRONG -> MaterialTheme.colorScheme.primary
                }
                Text(
                    if (password.isEmpty()) "Strength: — (use 12+ characters with mixed cases, digits and symbols)"
                    else "Strength: ${strength.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (password.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else strengthColor
                )

                Text("Permissions", style = MaterialTheme.typography.titleMedium)
                PermissionSet.entries.forEach { set ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { permissions = set }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = permissions == set, onClick = { permissions = set })
                        Column {
                            Text(set.label, style = MaterialTheme.typography.bodyLarge)
                            Text(set.detail, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                Text("Encryption level", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EncryptionLevel.entries.forEach { lvl ->
                        FilterChip(
                            selected = level == lvl,
                            onClick = { level = lvl },
                            label = { Text(lvl.label) }
                        )
                    }
                }
                Text(
                    "The document opens with the user password you enter. An owner password is generated randomly and not kept. 256-bit AES needs a modern PDF reader.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    "Enter the password that opens this PDF. The saved copy has no password and no permission limits.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = {
                    val suffix = if (mode == "encrypt") "_protected.pdf" else "_unlocked.pdf"
                    createLauncher.launch(name.removeSuffix(".pdf") + suffix)
                },
                enabled = !busy && password.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when {
                        busy -> "Working…"
                        mode == "encrypt" -> "Encrypt and save"
                        else -> "Remove password and save"
                    }
                )
            }
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
