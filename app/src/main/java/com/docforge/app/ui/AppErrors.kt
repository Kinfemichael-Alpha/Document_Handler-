package com.docforge.app.ui

import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * One place for user-facing errors.
 *
 * Compose has no error boundary, so a failure inside a coroutine cannot be caught by a parent
 * composable. Instead every tool call runs inside `runCatching` and reports its error here; the
 * root composable collects this flow and shows a Snackbar. Failures that escape everything else
 * still hit the crash guard, which logs the stack trace before the normal handler runs.
 */
object AppErrors {

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun report(message: String) {
        _messages.tryEmit(message)
    }

    fun report(error: Throwable) {
        Log.e(TAG, "Tool error", error)
        _messages.tryEmit(error.message ?: "Something went wrong.")
    }

    /** Runs [block] and reports any failure; returns null on failure. */
    fun <T> guard(block: () -> T): T? = try {
        block()
    } catch (t: Throwable) {
        report(t)
        null
    }

    /** Makes sure an unexpected crash leaves a log line before the system handles it. */
    fun installCrashGuard() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e(TAG, "Uncaught exception on ${thread.name}", throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    private const val TAG = "DocForge"
}
