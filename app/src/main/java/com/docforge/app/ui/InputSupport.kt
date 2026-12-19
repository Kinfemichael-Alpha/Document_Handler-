package com.docforge.app.ui

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Shared pen state. [stylusDown] is true while a stylus (active pen, Bluetooth pen or eraser) is
 * in contact; the annotation layer uses it to ignore palm touches.
 */
object PenState {
    @Volatile var stylusDown: Boolean = false
}

/**
 * Callbacks the active viewer exposes to the keyboard. Only one viewer is on screen at a time,
 * so a single small bus is enough; each viewer clears its own callbacks when it leaves.
 */
object HotkeyBus {
    var onFind: (() -> Unit)? = null
    var onUndo: (() -> Unit)? = null
    var onRedo: (() -> Unit)? = null
    var onBookmark: (() -> Unit)? = null
    var onSave: (() -> Unit)? = null
    /** Arrow page navigation. Returns true when the page changed. */
    var onPageDelta: ((Int) -> Boolean)? = null
    /** Escape: leaves annotate mode or closes an open dialog. Returns true when handled. */
    var onEscape: (() -> Boolean)? = null

    fun clear() {
        onFind = null
        onUndo = null
        onRedo = null
        onBookmark = null
        onSave = null
        onPageDelta = null
        onEscape = null
    }
}

/** What input hardware this device reports. */
data class PenSupport(
    val hasStylus: Boolean,
    val hasBluetoothPen: Boolean,
    val hasMouse: Boolean,
    val hasKeyboard: Boolean
)

/**
 * Reads the input devices Android reports. SOURCE_BLUETOOTH_STYLUS is compared as a raw flag
 * because the constant is not public on every API level the app supports.
 */
fun detectPenSupport(context: Context): PenSupport {
    val manager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
    val devices: List<InputDevice> = runCatching {
        manager?.inputDeviceIds?.toList()?.mapNotNull { id -> manager.getInputDevice(id) }
    }.getOrNull().orEmpty()
    fun has(source: Int): Boolean = devices.any { (it.sources and source) == source }
    return PenSupport(
        hasStylus = has(InputDevice.SOURCE_STYLUS),
        hasBluetoothPen = has(SOURCE_BLUETOOTH_STYLUS),
        hasMouse = has(InputDevice.SOURCE_MOUSE),
        hasKeyboard = devices.any {
            (it.sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD && !it.isVirtual
        }
    )
}

@Composable
fun rememberPenSupport(): PenSupport {
    val context = LocalContext.current
    return remember { detectPenSupport(context) }
}

/** True on a wide window with a hardware keyboard: DeX, Chrome OS desktop mode or a tablet. */
fun isDesktopLike(context: Context, smallestWidthDp: Int): Boolean =
    smallestWidthDp >= 600 && detectPenSupport(context).hasKeyboard

private const val SOURCE_BLUETOOTH_STYLUS = 0x00000402
