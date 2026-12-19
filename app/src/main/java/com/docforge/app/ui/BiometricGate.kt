package com.docforge.app.ui

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.docforge.app.data.AppSettings

@Composable
fun BiometricGate(settings: AppSettings, content: @Composable () -> Unit) {
    if (!settings.biometricEnabled) {
        content()
        return
    }
    var unlocked by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    fun prompt() {
        if (activity == null) {
            status = "Biometric not available"
            return
        }
        val manager = BiometricManager.from(context)
        val can = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) {
            status = when (can) {
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No biometric hardware"
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Biometric hardware unavailable"
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "No biometrics enrolled"
                else -> "Biometric unavailable"
            }
            return
        }
        val executor = ContextCompat.getMainExecutor(context)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlocked = true
                settings.lastUnlockTimeMs = System.currentTimeMillis()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                status = errString.toString()
            }
            override fun onAuthenticationFailed() {
                status = "Try again"
            }
        }
        val prompt = BiometricPrompt(activity, executor, callback)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock DocForge")
            .setSubtitle("Use fingerprint or face")
            .setNegativeButtonText("Cancel")
            .build()
        prompt.authenticate(info)
    }

    if (unlocked) {
        // timeout handling
        val timeoutMs = settings.biometricTimeoutMinutes * 60_000L
        if (timeoutMs > 0 && System.currentTimeMillis() - settings.lastUnlockTimeMs > timeoutMs) {
            unlocked = false
        }
    }

    if (unlocked) {
        content()
    } else {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("DocForge is locked", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { prompt() }) { Text("Unlock") }
        }
        LaunchedEffect(Unit) { prompt() }
    }
}