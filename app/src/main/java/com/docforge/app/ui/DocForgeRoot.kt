package com.docforge.app.ui

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.docforge.app.data.AppSettings
import com.docforge.app.data.ThemeMode

@Composable
fun DocForgeRoot(vm: DocumentViewModel = viewModel(), incomingUri: Uri? = null) {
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
    MaterialTheme(colorScheme = colors) {
        DocForgeNav(
            vm = vm,
            incomingUri = incomingUri,
            themeMode = themeMode,
            onThemeChange = { mode ->
                themeMode = mode
                settings.themeMode = mode
            }
        )
    }
}
