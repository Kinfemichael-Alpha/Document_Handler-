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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.EmptyState
import com.docforge.app.workflow.ActionRecorder
import com.docforge.app.workflow.Recipe
import com.docforge.app.workflow.RecipeHistoryStore
import com.docforge.app.workflow.RecipeRunRecord
import com.docforge.app.workflow.RecipeRunner
import com.docforge.app.workflow.RecipeStep
import com.docforge.app.workflow.RecipeStepType
import com.docforge.app.workflow.RecipeStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Recipe library: recorded sequences of actions that replay on any document.
 *
 * Recording is started here (or from the viewer menu); every tool call made while recording is
 * captured as a step. A run asks once for the parameters the steps need, then shows progress per
 * step and one save dialog for the result.
 */
@Composable
fun RecipesScreen(onBack: () -> Unit, onHistory: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { RecipeStore(context) }
    val history = remember { RecipeHistoryStore(context) }
    var recipes by remember { mutableStateOf(store.load()) }
    var recordedCount by remember { mutableIntStateOf(0) }
    var recording by remember { mutableStateOf(ActionRecorder.isRecording()) }
    var status by remember { mutableStateOf("") }

    var showSaveRecording by remember { mutableStateOf(false) }
    var recordName by remember { mutableStateOf("") }
    var recordDescription by remember { mutableStateOf("") }

    var editing by remember { mutableStateOf<Recipe?>(null) }
    var runningId by remember { mutableStateOf<String?>(null) }
    var progressText by remember { mutableStateOf("") }
    var progressValue by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var pendingSaveFile by remember { mutableStateOf<java.io.File?>(null) }
    var pendingShareFile by remember { mutableStateOf<java.io.File?>(null) }
    var paramDialogFor by remember { mutableStateOf<Recipe?>(null) }
    var paramValues by remember { mutableStateOf(mapOf<String, String>()) }

    val saveResult = rememberTempFileSaver { ok ->
        status = if (ok) "The result was saved." else "The result was not saved."
    }

    fun refresh() {
        recipes = store.load()
    }

    fun runRecipe(recipe: Recipe, uri: Uri, name: String, params: Map<String, String>) {
        scope.launch {
            runningId = recipe.id
            progressText = "Starting"
            progressValue = 0
            progressTotal = recipe.steps.size
            val started = System.currentTimeMillis()
            val result = withContext(Dispatchers.IO) {
                RecipeRunner(context).run(
                    recipe = recipe,
                    source = uri,
                    sourceName = name,
                    params = params,
                    onStep = { index, total, label ->
                        progressValue = index
                        progressTotal = total
                        progressText = "Step $index of $total: $label"
                    }
                )
            }
            runningId = null
            store.recordRun(recipe)
            history.add(
                RecipeRunRecord(
                    recipeId = recipe.id,
                    recipeName = recipe.name,
                    documentName = name,
                    documentUri = uri.toString(),
                    startedAt = started,
                    durationMs = System.currentTimeMillis() - started,
                    ok = result.success,
                    message = result.steps.joinToString("; ") { "${it.step.type.label}: ${it.message}" }
                )
            )
            refresh()
            val file = result.outputFile
            pendingSaveFile = file
            pendingShareFile = if (result.shareRequested) file else null
            status = result.steps.joinToString("\n") { step ->
                "${step.step.type.label}: ${if (step.ok) "OK" else "failed"} ${step.message}".trim()
            } + "\n" + result.message
        }
    }

    val pickDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val recipe = paramDialogFor
        if (uri != null && recipe != null) {
            val name = documentName(context, uri)
            if (paramValues.isEmpty()) {
                runRecipe(recipe, uri, name, emptyMap())
            } else {
                runRecipe(recipe, uri, name, paramValues)
            }
        }
        paramDialogFor = null
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }
                        .getOrNull().orEmpty()
                }
                val imported = withContext(Dispatchers.IO) { store.importText(text) }
                status = if (imported != null) "Imported \"${imported.name}\"." else "That file is not a recipe."
                refresh()
            }
        }
    }

    var exportTarget by remember { mutableStateOf<Recipe?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val recipe = exportTarget
        if (uri != null && recipe != null) {
            scope.launch {
                val json = withContext(Dispatchers.IO) { store.exportText(recipe) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use {
                        it.write(json.toByteArray(Charsets.UTF_8))
                    }
                }
                status = "Exported ${recipe.name}."
            }
        }
        exportTarget = null
    }

    WfScaffold("Workflow recipes", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WfCard("Record a new recipe") {
                Text(
                    if (recording) "Recording. Every tool action is added as a step."
                    else "Start recording, do the work once, then save it as a recipe.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!recording) {
                        Button(onClick = {
                            ActionRecorder.start()
                            recording = true
                            recordedCount = 0
                            status = "Recording started."
                        }) { Text("Record") }
                    } else {
                        OutlinedButton(onClick = {
                            recordedCount = ActionRecorder.recordedSteps().size
                            showSaveRecording = true
                            recordName = "My recipe"
                        }) { Text("Stop and save ($recordedCount steps)") }
                        TextButton(onClick = {
                            ActionRecorder.cancel()
                            recording = false
                            status = "Recording cancelled."
                        }) { Text("Cancel") }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                    Text("Import JSON")
                }
                OutlinedButton(onClick = onHistory) { Text("Run history") }
            }

            if (status.isNotBlank()) {
                Text(status, style = MaterialTheme.typography.bodySmall)
            }
            if (runningId != null) {
                WfCard("Running") {
                    Text(progressText, style = MaterialTheme.typography.bodySmall)
                    if (progressTotal > 0) {
                        LinearProgressIndicator(
                            progress = { progressValue.toFloat() / progressTotal },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
            }

            if (recipes.isEmpty()) {
                EmptyState(
                    icon = DocForgeIcons.merge,
                    headline = "No recipes yet",
                    body = "A recipe is a recorded chain of steps: compress, watermark, tag, file, share. Record one and replay it on any document."
                )
            }

            recipes.forEach { recipe ->
                WfCard(recipe.name) {
                    if (recipe.description.isNotBlank()) {
                        Text(recipe.description, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "${recipe.steps.size} step(s) · run ${recipe.runCount} time(s) · " +
                            if (recipe.lastRunAt > 0) {
                                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(recipe.lastRunAt))
                            } else {
                                "never run"
                            },
                        style = MaterialTheme.typography.labelSmall
                    )
                    recipe.steps.take(4).forEach { step ->
                        Text("• ${step.summary()}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (recipe.steps.size > 4) {
                        Text("• … ${recipe.steps.size - 4} more", style = MaterialTheme.typography.labelSmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            val needed = recipe.steps.filter { it.type.needsParam.isNotBlank() }
                            paramValues = needed.associate { step ->
                                (step.id + ":" + step.type.needsParam) to step.param(step.type.needsParam)
                            }
                            paramDialogFor = recipe
                            pickDocument.launch(arrayOf("application/pdf"))
                        }) { Text("Run") }
                        TextButton(onClick = { editing = recipe }) { Text("Edit") }
                        TextButton(onClick = { store.duplicate(recipe); refresh() }) { Text("Duplicate") }
                        TextButton(onClick = {
                            exportTarget = recipe
                            exportLauncher.launch(recipe.name.replace(' ', '_') + ".recipe.json")
                        }) { Text("Export") }
                        TextButton(onClick = { store.delete(recipe.id); refresh() }) { Text("Delete") }
                    }
                }
            }
        }
    }

    if (showSaveRecording) {
        AlertDialog(
            onDismissRequest = { showSaveRecording = false },
            title = { Text("Save recipe") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WfField(recordName, { recordName = it }, "Name")
                    WfField(recordDescription, { recordDescription = it }, "Description (optional)")
                    Text(
                        "${ActionRecorder.recordedSteps().size} step(s) recorded.",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val saved = ActionRecorder.stopRecording(context, recordName, recordDescription)
                    recording = false
                    showSaveRecording = false
                    status = if (saved != null) "Saved \"${saved.name}\"." else "Nothing was recorded."
                    refresh()
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSaveRecording = false
                    ActionRecorder.cancel()
                    recording = false
                }) { Text("Discard") }
            }
        )
    }

    if (pendingSaveFile != null) {
        AlertDialog(
            onDismissRequest = { pendingSaveFile = null },
            title = { Text("Recipe finished") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(status, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val file = pendingSaveFile
                    pendingSaveFile = null
                    if (file != null) saveResult(file, "recipe_result.pdf")
                }) { Text("Save copy") }
            },
            dismissButton = {
                Row {
                    if (pendingShareFile != null) {
                        TextButton(onClick = {
                            pendingShareFile?.let { shareFile(context, it) }
                        }) { Text("Share") }
                    }
                    TextButton(onClick = { pendingSaveFile = null; pendingShareFile = null }) { Text("Close") }
                }
            }
        )
    }

    editing?.let { recipe ->
        RecipeEditorDialog(
            recipe = recipe,
            onDismiss = { editing = null },
            onSave = { updated ->
                store.save(updated)
                editing = null
                refresh()
            }
        )
    }
}

/** Step editor: reorder, delete, add steps and edit their parameters. */
@Composable
private fun RecipeEditorDialog(
    recipe: Recipe,
    onDismiss: () -> Unit,
    onSave: (Recipe) -> Unit
) {
    var name by remember { mutableStateOf(recipe.name) }
    var description by remember { mutableStateOf(recipe.description) }
    var steps by remember { mutableStateOf(recipe.steps) }
    var addMenu by remember { mutableStateOf(false) }
    var paramStep by remember { mutableStateOf<RecipeStepType?>(null) }
    var paramValue by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit recipe") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WfField(name, { name = it }, "Name")
                WfField(description, { description = it }, "Description")
                steps.forEachIndexed { index, step ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${index + 1}. ${step.summary()}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(
                            enabled = index > 0,
                            onClick = {
                                val list = steps.toMutableList()
                                val item = list.removeAt(index)
                                list.add(index - 1, item)
                                steps = list
                            }
                        ) { Text("↑") }
                        TextButton(
                            enabled = index < steps.size - 1,
                            onClick = {
                                val list = steps.toMutableList()
                                val item = list.removeAt(index)
                                list.add(index + 1, item)
                                steps = list
                            }
                        ) { Text("↓") }
                        TextButton(onClick = { steps = steps.filterIndexed { i, _ -> i != index } }) { Text("✕") }
                    }
                }
                OutlinedButton(onClick = { addMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Add step")
                }
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    RecipeStepType.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.label) },
                            onClick = {
                                addMenu = false
                                if (type.needsParam.isBlank()) {
                                    steps = steps + RecipeStep(type)
                                } else {
                                    paramStep = type
                                    paramValue = ""
                                }
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(recipe.copy(name = name.ifBlank { "Untitled recipe" }, description = description, steps = steps))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    paramStep?.let { type ->
        AlertDialog(
            onDismissRequest = { paramStep = null },
            title = { Text(type.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(type.help, style = MaterialTheme.typography.bodySmall)
                    WfField(paramValue, { paramValue = it }, type.needsParam)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    steps = steps + RecipeStep(type, mapOf(type.needsParam to paramValue))
                    paramStep = null
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { paramStep = null }) { Text("Cancel") } }
        )
    }
}

/** Every run of every recipe, newest first. */
@Composable
fun RecipeHistoryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { RecipeHistoryStore(context) }
    var records by remember { mutableStateOf(store.load()) }
    WfScaffold("Recipe history", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (records.isEmpty()) {
                Text("No recipe runs yet.")
            }
            records.forEach { record ->
                WfCard(record.recipeName) {
                    Text(
                        "${if (record.ok) "Finished" else "Failed"} · ${record.documentName} · " +
                            "${RecipeHistoryStore.timeLabel(record.startedAt)} · ${record.durationMs / 1000}s",
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (record.message.isNotBlank()) {
                        Text(record.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (records.isNotEmpty()) {
                TextButton(onClick = { store.clear(); records = emptyList() }) { Text("Clear history") }
            }
        }
    }
}
