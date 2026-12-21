package com.docforge.app.ui.design

import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Motion tokens. Durations are short on purpose: the app must feel quick, not animated.
 */
object Motion {
    const val screenTransitionMs = 200
    const val bottomSheetMs = 250
    const val buttonPressMs = 100
    const val listStaggerMs = 20
    const val snackbarMs = 3000
}

/**
 * True when the system animation scale is not zero. Every transition checks this, so a user who
 * turns animations off in Android settings gets instant screens.
 */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) != 0f
        }.getOrDefault(true)
    }
}

/**
 * Fades and lifts an item in when a list appears. Each item waits [index] * 20 ms, which gives
 * the stagger without a heavy animation framework.
 */
@Composable
fun Modifier.listEntry(index: Int): Modifier {
    val enabled = rememberAnimationsEnabled()
    var shown by remember { mutableStateOf(!enabled) }
    LaunchedEffect(enabled) {
        if (enabled) {
            delay((index.coerceIn(0, 12) * Motion.listStaggerMs).toLong())
            shown = true
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(Motion.screenTransitionMs),
        label = "listEntryAlpha"
    )
    val offset by animateFloatAsState(
        targetValue = if (shown) 0f else 12f,
        animationSpec = tween(Motion.screenTransitionMs),
        label = "listEntryOffset"
    )
    return this.graphicsLayer {
        this.alpha = alpha
        translationY = offset
    }
}
