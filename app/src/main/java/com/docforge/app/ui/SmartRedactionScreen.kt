package com.docforge.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.docforge.app.data.RedactionPatternStore
import com.docforge.app.pdf.RedactionPattern
import com.docforge.app.pdf.SmartRedaction
import com.docforge.app.pdf.SensitiveFinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Smart redaction: find sensitive values with regex patterns, review every hit, then redact the
 * chosen ones with the v3 pipeline.
 */
@Composable
fun SmartRedactionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { RedactionPatternStore(context.applicationContext) }
    val bundled = remember { SmartRedaction.bundledPatterns(context) }
    var custom by remember { mutableStateOf(store.custom()) }
    val patterns = bundled + custom

    var uri by remember { mutableStateOf<Uri?>(null) }
    var enabled by remember {
        mutableStateOf(store.enabled().ifEmpty { bundled.map { it.id }.toSet() })
    }
    var findings by remember { mutableStateOf<List<SensitiveFinding>>(emptyList()) }
    var excluded by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }

    val pick = rememberPdfPicker { uri = it; findings = emptyList(); excluded = emptySet(); message = "" }
    val save = rememberPdfCreator { out ->
        val chosen = findings.filterIndexed { index, _ -> index !in excluded }
        busy = true
        message = ""
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { SmartRedaction.redact(context, uri!!, chosen, out) }
            }
            result.fold(
                onSuccess = { r ->
                    store.recordFound(uri.toString(), SmartRedaction.tagValue(chosen))
                    failed = false
                    message = "Redacted ${r.redactedCharacters} character(s) on ${r.redactedPages} page(s). " +
                        "Removed ${r.removedImages} image(s)."
                },
                onFailure = { failed = true; message = "Redaction failed: ${it.message}" }
            )
            busy = false
        }
    }

    ToolScaffold(title = "Smart redaction", onBack = onBack) { padding ->
        if (showEditor) {
            CustomPatternDialog(
                onDismiss = { showEditor = false },
                onSave = { pattern ->
                    store.add(pattern)
                    custom = store.custom()
                    enabled = enabled + pattern.id
                    showEditor = false
                }
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                    Text("Find private data in a PDF, review each hit, then remove it for good.", style = MaterialTheme.typography.bodyMedium)
                    SourcePdfRow(uri = uri, onPick = pick)
                }
            }
            item { V8SectionLabel("Patterns") }
            items(patterns, key = { it.id }) { pattern ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = pattern.id in enabled,
                        onCheckedChange = { checked ->
                            enabled = if (checked) enabled + pattern.id else enabled - pattern.id
                            store.setEnabled(enabled)
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pattern.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "e.g. ${pattern.example}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (pattern.custom) {
                        TextButton(onClick = { store.remove(pattern.id); custom = store.custom(); enabled = enabled - pattern.id }) {
                            Text("Delete")
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showEditor = true }) { Text("New pattern") }
                    Button(
                        onClick = {
                            val source = uri ?: return@Button
                            busy = true
                            message = ""
                            failed = false
                            scope.launch {
                                val result = runCatching {
                                    withContext(Dispatchers.IO) {
                                        SmartRedaction.detect(context, source, patterns, enabled)
                                    }
                                }
                                result.fold(
                                    onSuccess = {
                                        findings = it
                                        excluded = emptySet()
                                        store.recordFound(source.toString(), SmartRedaction.tagValue(it))
                                        message = SmartRedaction.summary(it)
                                    },
                                    onFailure = { failed = true; message = "Scan failed: ${it.message}" }
                                )
                                busy = false
                            }
                        },
                        enabled = !busy && uri != null && enabled.isNotEmpty()
                    ) { Text(if (busy) "Scanning…" else "Find sensitive data") }
                }
            }
            if (message.isNotEmpty()) {
                item {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (findings.isNotEmpty()) {
                item { HorizontalDivider(); V8SectionLabel("Findings") }
                items(findings.size) { index ->
                    val finding = findings[index]
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = index !in excluded,
                            onCheckedChange = { checked ->
                                excluded = if (checked) excluded - index else excluded + index
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(finding.preview, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                            Text(
                                "p. ${finding.pageIndex + 1} · ${finding.patternName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                item {
                    Button(
                        onClick = {
                            val chosen = findings.filterIndexed { index, _ -> index !in excluded }
                            save("redacted_${System.currentTimeMillis()}.pdf")
                        },
                        enabled = !busy && excluded.size < findings.size
                    ) { Text("Redact selected (${findings.size - excluded.size})") }
                }
                item {
                    Text(
                        "Redaction removes the text and the pixels under each box, then verifies the page text no longer contains it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 24.dp)
                    )
                }
            }
        }
    }
}

/** Name, regex, test string and a live match count. */
@Composable
private fun CustomPatternDialog(onDismiss: () -> Unit, onSave: (RedactionPattern) -> Unit) {
    var name by remember { mutableStateOf("") }
    var regex by remember { mutableStateOf("") }
    var test by remember { mutableStateOf("") }
    val compiled = remember(regex) { runCatching { Regex(regex) }.getOrNull() }
    val matches = remember(compiled, test) {
        if (compiled == null || test.isBlank()) emptyList() else compiled.findAll(test).map { it.value }.toList()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New pattern") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = regex, onValueChange = { regex = it }, label = { Text("Regex") }, textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                OutlinedTextField(value = test, onValueChange = { test = it }, label = { Text("Test text") })
                Text(
                    when {
                        regex.isBlank() -> "Type a pattern."
                        compiled == null -> "That regex is not valid."
                        test.isBlank() -> "Type sample text to test it."
                        matches.isEmpty() -> "No match in the sample."
                        else -> "${matches.size} match(es): ${matches.take(3).joinToString(", ")}"
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val pattern = RedactionPattern(
                        id = "custom_" + UUID.randomUUID().toString().take(8),
                        name = name.ifBlank { "Custom" },
                        regex = regex,
                        example = matches.firstOrNull().orEmpty(),
                        custom = true
                    )
                    onSave(pattern)
                },
                enabled = name.isNotBlank() && compiled != null
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
