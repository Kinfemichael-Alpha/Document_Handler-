package com.docforge.app.ui

import android.net.Uri
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.viewmodel.compose.viewModel
import com.docforge.app.data.AppSettings
import com.docforge.app.data.ThemeMode
import com.docforge.app.ui.design.DocForgeSnackbarHost
import com.docforge.app.ui.design.DocForgeTheme

/**
 * The app root: theme, onboarding, biometric gate, navigation and the snackbar host.
 *
 * The theme reads the v6 accessibility settings, so text size, high contrast and the dyslexia
 * font apply to every screen from one place. A settings change bumps [settingsVersion], which
 * rebuilds the theme without restarting the app.
 */
@Composable
fun DocForgeRoot(
    vm: DocumentViewModel = viewModel(),
    incomingUri: Uri? = null,
    startRoute: String? = null,
    incomingSource: String = "open"
) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context.applicationContext) }
    var settingsVersion by remember { mutableIntStateOf(0) }
    var themeMode by remember { mutableStateOf(settings.themeMode) }
    var showOnboarding by remember { mutableStateOf(!settings.onboardingDone) }
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val accessibility = remember(settingsVersion) {
        Triple(settings.highContrast, settings.textScale, settings.dyslexiaFont)
    }
    val fontFamily: FontFamily? = if (accessibility.third) {
        rememberDocFonts(context).entries.firstOrNull {
            it.key.contains("dyslex", ignoreCase = true)
        }?.value
    } else {
        null
    }

    // Errors from any tool land here as a Snackbar instead of a crash dialog.
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    LaunchedEffect(snackbar) {
        AppErrors.messages.collect { message -> snackbar.showSnackbar(message) }
    }

    DocForgeTheme(
        darkTheme = dark,
        highContrast = accessibility.first,
        textScale = accessibility.second,
        fontFamily = fontFamily
    ) {
        BiometricGate(settings = settings) {
            Box(Modifier.fillMaxSize()) {
                if (showOnboarding) {
                    OnboardingScreen(onDone = { showOnboarding = false })
                } else {
                    DocForgeNav(
                        vm = vm,
                        incomingUri = incomingUri,
                        startRoute = startRoute,
                        incomingSource = incomingSource,
                        themeMode = themeMode,
                        onThemeChange = { mode ->
                            themeMode = mode
                            settings.themeMode = mode
                        },
                        onShowTutorial = { showOnboarding = true },
                        onSettingsChanged = { settingsVersion++ }
                    )
                }
                DocForgeSnackbarHost(snackbar)
            }
        }
    }
}
