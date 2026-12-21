package com.docforge.app.ui.design

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Haptic feedback wrapper. Every screen uses the same feedback for the same action, so the phone
 * "feels" the same everywhere:
 *
 * - primary button tap -> [tap]
 * - save succeeded -> [success]
 * - form error -> [error]
 * - long press -> [longPress]
 * - a long task finished -> [complete]
 */
class Haptics(private val view: View) {

    fun tap() = perform(HapticFeedbackConstants.VIRTUAL_KEY)

    fun success() = perform(HapticFeedbackConstants.CONFIRM)

    fun error() = perform(HapticFeedbackConstants.REJECT)

    fun longPress() = perform(HapticFeedbackConstants.LONG_PRESS)

    fun complete() = perform(HapticFeedbackConstants.CLOCK_TICK)

    private fun perform(constant: Int) {
        runCatching { view.performHapticFeedback(constant) }
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
