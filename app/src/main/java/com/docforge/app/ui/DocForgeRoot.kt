package com.docforge.app.ui

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.docforge.app.data.AppSettings
import com.docforge.app.data.ThemeMode

@Composable
fun DocForgeRoot(
    vm: DocumentViewModel = viewModel(),
    incomingUri: Uri? = null,
    startRoute: String? = null,
    incomingSource: String = "open"
) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context.applicationContext) }
    var themeMode by remember { mutableStateOf(settings.themeMode) }
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (dark) darkColorScheme() else lightColorScheme()
    }

    // Errors from any tool land here as a Snackbar instead of a crash dialog.
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(snackbar) {
        AppErrors.messages.collect { message -> snackbar.showSnackbar(message) }
    }

    MaterialTheme(colorScheme = colors) {
        BiometricGate(settings = settings) {
        Box(Modifier.fillMaxSize()) {
            DocForgeNav(
                vm = vm,
                incomingUri = incomingUri,
                startRoute = startRoute,
                incomingSource = incomingSource,
                themeMode = themeMode,
                onThemeChange = { mode ->
                    themeMode = mode
                    settings.themeMode = mode
                }
            )
            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
            )
        }
        }
    }
}
