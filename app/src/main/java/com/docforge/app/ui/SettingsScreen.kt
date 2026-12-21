package com.docforge.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.docforge.app.data.AppSettings
import com.docforge.app.data.ThemeMode
import com.docforge.app.ui.design.Dimens
import com.docforge.app.ui.design.DocForgeIcons
import com.docforge.app.ui.design.DocForgeRow
import com.docforge.app.ui.design.DocForgeTheme
import com.docforge.app.ui.design.DocForgeTopBar
import com.docforge.app.ui.design.SettingsSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Settings (v10): a grouped list with four sections and a short label per row.
 *
 * Theme, text size, high contrast and the dyslexia font apply to the whole app. The rows that
 * belong to another screen open that screen, so no setting moved out of reach.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    onOpenRoute: (String) -> Unit,
    onShowTutorial: () -> Unit,
    onSettingsChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var showTheme by remember { mutableStateOf(false) }
    var confirmCache by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val cacheSize by produceState(0L, lifecycleOwner, message) {
        value = withContext(Dispatchers.IO) { dirSize(context.cacheDir) }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            DocForgeTopBar(title = "Settings", onBack = onBack)
            LazyColumn(
                contentPadding = PaddingValues(Dimens.screenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.md),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    SettingsSection("Appearance") {
                        DocForgeRow(
                            title = "Theme",
                            icon = DocForgeIcons.appearance,
                            trailing = themeMode.label,
                            onClick = { showTheme = true }
                        )
                        DocForgeRow(
                            title = "Text size",
                            trailing = when {
                                settings.textScale > 1.15f -> "Large"
                                settings.textScale < 0.95f -> "Small"
                                else -> "Normal"
                            },
                            onClick = {
                                val next = when {
                                    settings.textScale < 0.95f -> 1f
                                    settings.textScale < 1.15f -> 1.25f
                                    else -> 0.9f
                                }
                                settings.textScale = next
                                onSettingsChanged()
                                message = "Text size saved."
                            }
                        )
                        DocForgeRow(
                            title = "High contrast",
                            subtitle = "Stronger text and divider colours",
                            trailing = if (settings.highContrast) "On" else "Off",
                            onClick = {
                                settings.highContrast = !settings.highContrast
                                onSettingsChanged()
                            }
                        )
                        DocForgeRow(
                            title = "Dyslexia-friendly font",
                            trailing = if (settings.dyslexiaFont) "On" else "Off",
                            onClick = {
                                settings.dyslexiaFont = !settings.dyslexiaFont
                                onSettingsChanged()
                            }
                        )
                        DocForgeRow(
                            title = "Show tutorial again",
                            onClick = onShowTutorial
                        )
                    }
                }
                item {
                    SettingsSection("Reading") {
                        DocForgeRow(
                            title = "Reading stats",
                            subtitle = "Pages read and time spent",
                            onClick = { onOpenRoute(Routes.STATS) }
                        )
                        DocForgeRow(
                            title = "Reading list",
                            onClick = { onOpenRoute(Routes.READING_LIST) }
                        )
                    }
                }
                item {
                    SettingsSection("Smart features") {
                        DocForgeRow(
                            title = "Suggestions",
                            subtitle = "Quiet hints, never on their own",
                            onClick = { onOpenRoute(Routes.SUGGESTIONS) }
                        )
                        DocForgeRow(
                            title = "Auto-naming",
                            onClick = { onOpenRoute(Routes.AUTONAMING) }
                        )
                        DocForgeRow(
                            title = "What the app learned",
                            onClick = { onOpenRoute(Routes.SUGGESTIONS) }
                        )
                        DocForgeRow(
                            title = "Workflow settings",
                            onClick = { onOpenRoute(Routes.WORKFLOW_SETTINGS) }
                        )
                    }
                }
                item {
                    SettingsSection("Privacy") {
                        DocForgeRow(
                            title = "Biometric lock",
                            subtitle = "Ask for your fingerprint when the app opens",
                            trailing = if (settings.biometricEnabled) "On" else "Off",
                            onClick = { onOpenRoute(Routes.SECURITY) }
                        )
                        DocForgeRow(
                            title = "Secure delete",
                            onClick = { onOpenRoute(Routes.SECURITY) }
                        )
                        DocForgeRow(
                            title = "Reset first-use hints",
                            onClick = {
                                settings.resetHints()
                                message = "Hints will show again."
                            }
                        )
                    }
                }
                item {
                    SettingsSection("Storage") {
                        DocForgeRow(
                            title = "Storage usage",
                            subtitle = formatSize(cacheSize),
                            onClick = { message = "Cache is ${formatSize(cacheSize)}." }
                        )
                        DocForgeRow(
                            title = "Clear cache",
                            onClick = { confirmCache = true }
                        )
                    }
                }
                item {
                    SettingsSection("About") {
                        DocForgeRow(title = "Version", trailing = "10.0.0")
                        DocForgeRow(
                            title = "Privacy",
                            onClick = { onOpenRoute(Routes.ABOUT) }
                        )
                        DocForgeRow(
                            title = "Open source licenses",
                            onClick = { onOpenRoute(Routes.ABOUT) }
                        )
                        DocForgeRow(
                            title = "User guide",
                            onClick = { onOpenRoute(Routes.HELP) }
                        )
                    }
                }
                if (message.isNotBlank()) {
                    item {
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = DocForgeTheme.colors.textTertiary
                        )
                    }
                }
            }
        }
    }

    if (showTheme) {
        AlertDialog(
            onDismissRequest = { showTheme = false },
            title = { Text("Theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        DocForgeRow(
                            title = mode.label,
                            trailing = if (themeMode == mode) "Selected" else null,
                            onClick = {
                                onThemeChange(mode)
                                showTheme = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTheme = false }) { Text("Close") }
            }
        )
    }

    if (confirmCache) {
        AlertDialog(
            onDismissRequest = { confirmCache = false },
            title = { Text("Clear cache?") },
            text = { Text("Temporary files are removed. Your documents stay.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                        }
                        message = "Cache cleared."
                    }
                    confirmCache = false
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmCache = false }) { Text("Cancel") }
            }
        )
    }
}

private fun dirSize(dir: File): Long =
    runCatching { dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)

private fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> "0 KB"
    bytes < 1024L * 1024L -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024f * 1024f))
}

/** Kept for callers that only need the switch row pattern. */
@Composable
fun SettingsSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    DocForgeRow(
        title = title,
        trailing = null,
        onClick = { onChange(!checked) }
    )
}
