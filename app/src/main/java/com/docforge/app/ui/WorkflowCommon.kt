package com.docforge.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.docforge.app.workflow.Suggestion
import java.io.File

/** Scaffold shared by the v9 workflow screens. */
@Composable
fun WfScaffold(title: String, onBack: (() -> Unit)?, content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit) {
    ToolScaffold(title = title, onBack = onBack, content = content)
}

/** A titled card used to group controls. */
@Composable
fun WfCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!title.isNullOrBlank()) {
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            content()
        }
    }
}

/** One line of text with a button on the right. */
@Composable
fun WfLine(text: String, action: String? = null, enabled: Boolean = true, onAction: () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
        if (action != null) {
            TextButton(onClick = onAction, enabled = enabled) { Text(action) }
        }
    }
}

/** A single-line text field with a label. */
@Composable
fun WfField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = modifier.fillMaxWidth()
    )
}

/** Copies a finished file to a destination the user picked. */
fun copyFileToUri(context: Context, file: File, target: Uri): Boolean = runCatching {
    val sink = context.contentResolver.openOutputStream(target, "wt") ?: return false
    sink.use { out -> file.inputStream().use { it.copyTo(out) } }
    true
}.getOrDefault(false)

/** Shares a file from app storage through the framework FileProvider. */
fun shareFile(context: Context, file: File, mime: String = "application/pdf") {
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share"))
    }
}

/**
 * Saves a finished cache file. The returned lambda is given the file and a suggested name; the
 * system picker opens and the bytes are copied to the chosen place.
 */
@Composable
fun rememberTempFileSaver(onSaved: (Boolean) -> Unit = {}): (File, String) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<Pair<File, String>?>(null) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val item = pending
        pending = null
        if (uri != null && item != null) {
            onSaved(copyFileToUri(context, item.first, uri))
        }
    }
    return { file, name ->
        pending = file to name
        launcher.launch(name)
    }
}

/**
 * The quiet suggestion bar: one line of text with Accept, Dismiss and Never for this type.
 * It sits at the bottom of a screen and never covers content.
 */
@Composable
fun SuggestionBar(
    suggestion: Suggestion,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
    onNever: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(suggestion.text, style = MaterialTheme.typography.bodySmall)
            if (suggestion.detail.isNotBlank()) {
                Text(
                    suggestion.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
        TextButton(onClick = onAccept) { Text("Accept") }
        TextButton(onClick = onDismiss) { Text("Not now") }
        TextButton(onClick = onNever) { Text("Never") }
    }
}
