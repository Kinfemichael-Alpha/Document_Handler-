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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.docforge.app.workflow.AutoFolderRule
import com.docforge.app.workflow.AutoFolderRuleStore
import com.docforge.app.workflow.AutoNamer
import com.docforge.app.workflow.BatchRenamer
import com.docforge.app.workflow.NamePatterns
import com.docforge.app.workflow.NameSuggestion
import com.docforge.app.workflow.NamingTemplate
import com.docforge.app.workflow.NamingTemplateStore
import com.docforge.app.workflow.RuleAction
import com.docforge.app.workflow.RuleCondition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Auto-naming and organization: content-based file names, batch rename with a preview, and
 * folder rules that file documents as they arrive.
 */
@Composable
fun AutoNamingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val templateStore = remember { NamingTemplateStore(context) }
    val ruleStore = remember { AutoFolderRuleStore(context) }
    var pattern by remember { mutableStateOf(NamePatterns.DEFAULT) }
    var templates by remember { mutableStateOf(templateStore.all()) }
    var suggestion by remember { mutableStateOf<NameSuggestion?>(null) }
    var suggestFor by remember { mutableStateOf<Uri?>(null) }
    var batchDocs by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var preview by remember { mutableStateOf(listOf<BatchRenamer.Preview>()) }
    var status by remember { mutableStateOf("") }
    var rules by remember { mutableStateOf(ruleStore.load()) }
    var showRule by remember { mutableStateOf(false) }
    var ruleCondition by remember { mutableStateOf(RuleCondition.NAME_CONTAINS) }
    var ruleConditionValue by remember { mutableStateOf("") }
    var ruleAction by remember { mutableStateOf(RuleAction.MOVE_TO_FOLDER) }
    var ruleActionValue by remember { mutableStateOf("") }
    var conditionMenu by remember { mutableStateOf(false) }
    var actionMenu by remember { mutableStateOf(false) }
    var showNewTemplate by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("") }
    var templatePattern by remember { mutableStateOf(NamePatterns.DEFAULT) }

    val saveCopy = rememberTempFileSaver()

    val pickForSuggestion = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            suggestFor = uri
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    AutoNamer.suggest(context, uri, documentName(context, uri), pattern)
                }
                suggestion = result
            }
        }
    }

    val pickBatch = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        batchDocs = uris.map { it.toString() to documentName(context, it) }
        preview = BatchRenamer.preview(batchDocs, pattern)
    }

    val saveSuggested = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val file = suggestFor?.let { source ->
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val input = context.contentResolver.openInputStream(source) ?: return@runCatching false
                        val sink = uri?.let { context.contentResolver.openOutputStream(it, "wt") }
                            ?: return@runCatching false
                        input.use { src -> sink.use { dst -> src.copyTo(dst) } }
                        true
                    }.getOrDefault(false)
                }
                status = if (ok) "Saved the copy with the new name." else "The copy was not saved."
            }
        }
    }

    WfScaffold("Auto-naming and filing", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WfCard("Name a document from its content") {
                Text(
                    "The app reads the top of the document, detects the type, the first date and a name, then builds the file name.",
                    style = MaterialTheme.typography.bodySmall
                )
                WfField(pattern, { pattern = it }, "Pattern")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { pickForSuggestion.launch(arrayOf("application/pdf")) }) { Text("Choose PDF") }
                }
                suggestion?.let { proposal ->
                    Text("Suggested name: ${proposal.name}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Type: ${proposal.type} · Date: ${proposal.date} · Entity: ${proposal.entity}" +
                            if (!proposal.usedText) " · no text layer found" else "",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            val uri = suggestFor ?: return@TextButton
                            val ok = BatchRenamer.rename(context, uri, proposal.name)
                            status = if (ok) "Renamed to ${proposal.name}." else "This provider does not allow renaming. Save a copy instead."
                        }) { Text("Rename") }
                        TextButton(onClick = { saveSuggested.launch(proposal.name) }) { Text("Save copy as…") }
                    }
                }
            }

            WfCard("Pattern variables") {
                NamePatterns.tokens.forEach { (token, meaning) ->
                    Text("$token — $meaning", style = MaterialTheme.typography.bodySmall)
                }
            }

            WfCard("Naming templates") {
                templates.forEach { template ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(template.name, style = MaterialTheme.typography.bodySmall)
                            Text(template.pattern, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = {
                            pattern = template.pattern
                            preview = BatchRenamer.preview(batchDocs, pattern)
                        }) { Text("Use") }
                        if (template.id !in NamingTemplate.builtIn.map { it.id }) {
                            TextButton(onClick = {
                                templateStore.delete(template.id)
                                templates = templateStore.all()
                            }) { Text("✕") }
                        }
                    }
                }
                TextButton(onClick = { showNewTemplate = true; templateName = ""; templatePattern = pattern }) {
                    Text("Save the current pattern")
                }
            }

            WfCard("Batch rename") {
                OutlinedButton(onClick = { pickBatch.launch(arrayOf("application/pdf")) }) {
                    Text("Choose documents (${batchDocs.size})")
                }
                TextButton(enabled = batchDocs.isNotEmpty(), onClick = {
                    preview = BatchRenamer.preview(batchDocs, pattern)
                }) { Text("Preview") }
                preview.forEach { item ->
                    val changed = item.oldName != item.newName
                    Text(
                        if (changed) "${item.oldName} → ${item.newName}" else "${item.oldName} (no change)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = preview.isNotEmpty(), onClick = {
                        scope.launch {
                            val results = withContext(Dispatchers.IO) {
                                preview.map { item ->
                                    BatchRenamer.rename(context, Uri.parse(item.uri), item.newName)
                                }
                            }
                            status = "${results.count { it }} of ${results.size} renamed. A provider that does not allow renaming leaves the name unchanged."
                            preview = emptyList()
                        }
                    }) { Text("Apply names") }
                    if (preview.isNotEmpty()) {
                        TextButton(onClick = { preview = emptyList() }) { Text("Clear preview") }
                    }
                }
            }

            WfCard("Auto-folder rules") {
                Text(
                    "When a document matches a rule it is filed automatically. Rules apply when a document enters the Inbox and when it is edited.",
                    style = MaterialTheme.typography.bodySmall
                )
                rules.forEachIndexed { index, rule ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rule.summary(), style = MaterialTheme.typography.bodySmall)
                            Text("Priority ${index + 1}", style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = {
                                ruleStore.upsert(rule.copy(enabled = it))
                                rules = ruleStore.load()
                            }
                        )
                        TextButton(onClick = { ruleStore.move(index, index - 1); rules = ruleStore.load() }) { Text("↑") }
                        TextButton(onClick = { ruleStore.move(index, index + 1); rules = ruleStore.load() }) { Text("↓") }
                        TextButton(onClick = { ruleStore.delete(rule.id); rules = ruleStore.load() }) { Text("✕") }
                    }
                }
                OutlinedButton(onClick = { showRule = true }) { Text("Add rule") }
            }

            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (showNewTemplate) {
        AlertDialog(
            onDismissRequest = { showNewTemplate = false },
            title = { Text("Save naming template") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WfField(templateName, { templateName = it }, "Template name")
                    WfField(templatePattern, { templatePattern = it }, "Pattern")
                }
            },
            confirmButton = {
                TextButton(enabled = templateName.isNotBlank(), onClick = {
                    templateStore.add(NamingTemplate("", templateName, templatePattern))
                    templates = templateStore.all()
                    showNewTemplate = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showNewTemplate = false }) { Text("Cancel") } }
        )
    }

    if (showRule) {
        AlertDialog(
            onDismissRequest = { showRule = false },
            title = { Text("New rule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { conditionMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(ruleCondition.label)
                    }
                    DropdownMenu(expanded = conditionMenu, onDismissRequest = { conditionMenu = false }) {
                        RuleCondition.entries.forEach { condition ->
                            DropdownMenuItem(
                                text = { Text(condition.label) },
                                onClick = { ruleCondition = condition; conditionMenu = false }
                            )
                        }
                    }
                    WfField(ruleConditionValue, { ruleConditionValue = it }, "Condition value")
                    OutlinedButton(onClick = { actionMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(ruleAction.label)
                    }
                    DropdownMenu(expanded = actionMenu, onDismissRequest = { actionMenu = false }) {
                        RuleAction.entries.forEach { action ->
                            DropdownMenuItem(
                                text = { Text(action.label) },
                                onClick = { ruleAction = action; actionMenu = false }
                            )
                        }
                    }
                    WfField(ruleActionValue, { ruleActionValue = it }, "Action value (folder, tag, bundle or recipe id)")
                }
            },
            confirmButton = {
                TextButton(enabled = ruleConditionValue.isNotBlank() && ruleActionValue.isNotBlank(), onClick = {
                    ruleStore.upsert(
                        AutoFolderRule(
                            condition = ruleCondition,
                            conditionValue = ruleConditionValue.trim(),
                            action = ruleAction,
                            actionValue = ruleActionValue.trim()
                        )
                    )
                    rules = ruleStore.load()
                    showRule = false
                    ruleConditionValue = ""
                    ruleActionValue = ""
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showRule = false }) { Text("Cancel") } }
        )
    }
}
