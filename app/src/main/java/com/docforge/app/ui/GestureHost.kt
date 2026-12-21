package com.docforge.app.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.docforge.app.workflow.GestureKey
import kotlin.math.abs

/**
 * Listens for the multi-finger gestures without taking events from the screens below.
 *
 * The numbers are deliberately small: a two-finger swipe of 90 dp is enough, and a three-finger
 * tap may drift 60 dp. A gesture needs at least two fingers, so normal scrolling is never eaten.
 */
fun Modifier.multiFingerGestures(onGesture: (GestureKey) -> Unit): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var maxPointers = 1
        val startPositions = HashMap<androidx.compose.ui.input.pointer.PointerId, Offset>()
        startPositions[down.id] = down.position
        var lastPositions = HashMap<androidx.compose.ui.input.pointer.PointerId, Offset>()
        var finished = false
        while (!finished) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) {
                finished = true
                break
            }
            maxPointers = maxOf(maxPointers, pressed.size)
            pressed.forEach { change ->
                startPositions.putIfAbsent(change.id, change.position)
                lastPositions[change.id] = change.position
            }
        }
        if (maxPointers < 2 || startPositions.isEmpty()) return@awaitEachGesture
        val ids = startPositions.keys.take(maxPointers)
        val start = average(ids.mapNotNull { startPositions[it] })
        val end = average(ids.mapNotNull { lastPositions[it] })
        if (start == null || end == null) return@awaitEachGesture
        val dx = end.x - start.x
        val dy = end.y - start.y
        val distance = kotlin.math.hypot(dx, dy)
        when {
            maxPointers >= 3 && distance < TAP_DRIFT -> onGesture(GestureKey.THREE_TAP)
            maxPointers == 2 && abs(dy) > SWIPE_DISTANCE && abs(dy) > abs(dx) ->
                onGesture(if (dy > 0) GestureKey.TWO_DOWN else GestureKey.TWO_UP)
            maxPointers >= 3 && abs(dx) > SWIPE_DISTANCE && abs(dx) > abs(dy) ->
                onGesture(if (dx < 0) GestureKey.THREE_LEFT else GestureKey.THREE_RIGHT)
        }
    }
}

private fun average(points: List<Offset>): Offset? {
    if (points.isEmpty()) return null
    return Offset(points.sumOf { it.x.toDouble() }.toFloat() / points.size, points.sumOf { it.y.toDouble() }.toFloat() / points.size)
}

private const val SWIPE_DISTANCE = 140f
private const val TAP_DRIFT = 80f
