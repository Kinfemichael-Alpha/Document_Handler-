package com.docforge.app.workflow

import android.content.Context
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Gestures that can run a command. */
enum class GestureKey(val key: String, val label: String, val help: String) {
    TWO_DOWN("two_down", "Two-finger swipe down", "Swipe two fingers down"),
    TWO_UP("two_up", "Two-finger swipe up", "Swipe two fingers up"),
    THREE_TAP("three_tap", "Three-finger tap", "Tap with three fingers"),
    THREE_LEFT("three_left", "Three-finger swipe left", "Swipe three fingers left"),
    THREE_RIGHT("three_right", "Three-finger swipe right", "Swipe three fingers right"),
    DRAW_S("draw_s", "Draw the letter S", "Draw an S with one finger in gesture mode"),
    DRAW_X("draw_x", "Draw the letter X", "Draw an X with one finger in gesture mode");

    companion object {
        fun fromKey(key: String?): GestureKey? = entries.firstOrNull { it.key == key }
    }
}

/** Everything a gesture can run. The list matches the command palette actions. */
enum class GestureAction(val key: String, val label: String) {
    COMPRESS("compress", "Compress the current document"),
    RUN_LAST_RECIPE("run_recipe", "Run the last recipe"),
    COMMAND_PALETTE("palette", "Open the command palette"),
    PREV_TAB("prev_tab", "Previous tab"),
    NEXT_TAB("next_tab", "Next tab"),
    CLOSE_TAB("close_tab", "Close the tab"),
    STAMP_REVIEW("stamp_review", "Stamp \"Review\""),
    OPEN_INBOX("inbox", "Open the Inbox"),
    OPEN_RECIPES("recipes", "Open recipes"),
    NONE("none", "Do nothing");

    companion object {
        fun fromKey(key: String?): GestureAction = entries.firstOrNull { it.key == key } ?: NONE
    }
}

/** Gesture bindings and sensitivity, in app-private preferences. */
class GestureStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("docforge_gestures", Context.MODE_PRIVATE)

    fun actionFor(gesture: GestureKey): GestureAction =
        GestureAction.fromKey(prefs.getString("g:" + gesture.key, defaultFor(gesture).key))

    fun setAction(gesture: GestureKey, action: GestureAction) {
        prefs.edit().putString("g:" + gesture.key, action.key).apply()
    }

    /** 0.4 (loose) to 1.0 (strict). Higher means the shape must match better. */
    var sensitivity: Float
        get() = prefs.getFloat("sensitivity", 0.7f).coerceIn(0.4f, 1f)
        set(value) = prefs.edit().putFloat("sensitivity", value.coerceIn(0.4f, 1f)).apply()

    fun reset() {
        prefs.edit().clear().apply()
    }

    private fun defaultFor(gesture: GestureKey): GestureAction = when (gesture) {
        GestureKey.TWO_DOWN -> GestureAction.COMPRESS
        GestureKey.TWO_UP -> GestureAction.RUN_LAST_RECIPE
        GestureKey.THREE_TAP -> GestureAction.COMMAND_PALETTE
        GestureKey.THREE_LEFT -> GestureAction.PREV_TAB
        GestureKey.THREE_RIGHT -> GestureAction.NEXT_TAB
        GestureKey.DRAW_S -> GestureAction.STAMP_REVIEW
        GestureKey.DRAW_X -> GestureAction.CLOSE_TAB
    }
}

/**
 * Shape matching for drawn gestures.
 *
 * The drawn path is resampled to a fixed number of points and scaled to a unit box, so a small or
 * large drawing matches equally. The distance to each template is the mean point distance; the
 * closest template wins when it is under the threshold from the sensitivity setting. The multi
 * finger gestures do not use this: their direction is enough.
 */
object GestureMatcher {

    private const val SAMPLES = 16

    private val S_TEMPLATE = listOf(
        0.85f to 0.12f, 0.62f to 0.05f, 0.40f to 0.08f, 0.24f to 0.20f,
        0.20f to 0.34f, 0.34f to 0.45f, 0.55f to 0.50f, 0.72f to 0.58f,
        0.80f to 0.70f, 0.70f to 0.84f, 0.52f to 0.92f, 0.32f to 0.94f, 0.16f to 0.86f
    )

    fun match(points: List<Pair<Float, Float>>, sensitivity: Float): GestureKey? {
        if (points.size < 6) return null
        val normalized = normalize(resample(points, SAMPLES)) ?: return null
        val threshold = 0.42f - 0.22f * sensitivity.coerceIn(0.4f, 1f)

        val sDistance = distance(normalized, resample(S_TEMPLATE, SAMPLES))
        val reversedS = distance(normalized, resample(S_TEMPLATE.reversed(), SAMPLES))
        val bestS = min(sDistance, reversedS)

        val xScore = crossScore(normalized)

        return when {
            xScore < threshold && xScore <= bestS -> GestureKey.DRAW_X
            bestS < threshold -> GestureKey.DRAW_S
            else -> null
        }
    }

    /** Distance from the X template: an X crosses itself in the middle and reaches all corners. */
    private fun crossScore(points: List<Pair<Float, Float>>): Float {
        val xs = points.map { it.first }
        val ys = points.map { it.second }
        val width = (xs.maxOrNull() ?: 0f) - (xs.minOrNull() ?: 0f)
        val height = (ys.maxOrNull() ?: 0f) - (ys.minOrNull() ?: 0f)
        if (width < 0.5f || height < 0.5f) return 1f
        val start = points.first()
        val end = points.last()
        val oppositeCorners = abs(start.first - end.first) > 0.5f && abs(start.second - end.second) > 0.5f
        val middle = points.count { abs(it.first - 0.5f) < 0.25f && abs(it.second - 0.5f) < 0.25f }
        val coversDiagonals = points.count { abs(it.first - it.second) < 0.2f } > 2 &&
            points.count { abs(it.first - (1f - it.second)) < 0.2f } > 2
        return when {
            !oppositeCorners || middle == 0 -> 1f
            coversDiagonals -> 0.12f
            else -> 0.3f
        }
    }

    private fun normalize(points: List<Pair<Float, Float>>): List<Pair<Float, Float>>? {
        val xs = points.map { it.first }
        val ys = points.map { it.second }
        val minX = xs.minOrNull() ?: return null
        val maxX = xs.maxOrNull() ?: return null
        val minY = ys.minOrNull() ?: return null
        val maxY = ys.maxOrNull() ?: return null
        val w = max(maxX - minX, 1e-3f)
        val h = max(maxY - minY, 1e-3f)
        return points.map { ((it.first - minX) / w) to ((it.second - minY) / h) }
    }

    private fun distance(a: List<Pair<Float, Float>>, b: List<Pair<Float, Float>>): Float {
        val count = min(a.size, b.size)
        if (count == 0) return 1f
        var total = 0f
        for (index in 0 until count) {
            total += hypot(a[index].first - b[index].first, a[index].second - b[index].second)
        }
        return total / count
    }

    /** Resamples a polyline to [count] points spaced evenly along its length. */
    fun resample(points: List<Pair<Float, Float>>, count: Int = SAMPLES): List<Pair<Float, Float>> {
        if (points.size < 2) return points
        val lengths = ArrayList<Float>(points.size)
        var total = 0f
        for (index in 1 until points.size) {
            total += hypot(points[index].first - points[index - 1].first, points[index].second - points[index - 1].second)
            lengths += total
        }
        if (total <= 1e-4f) return List(count) { points.first() }
        val out = ArrayList<Pair<Float, Float>>(count)
        val step = total / (count - 1)
        var target = 0f
        var index = 1
        out += points.first()
        while (out.size < count) {
            target += step
            while (index < lengths.size && lengths[index - 1] < target) index++
            if (index >= points.size) {
                out += points.last()
                continue
            }
            val previousLength = if (index - 1 == 0) 0f else lengths[index - 2]
            val segmentLength = (lengths[index - 1] - previousLength).coerceAtLeast(1e-5f)
            val t = ((target - previousLength) / segmentLength).coerceIn(0f, 1f)
            val from = points[index - 1]
            val to = points[index]
            out += (from.first + (to.first - from.first) * t) to (from.second + (to.second - from.second) * t)
        }
        return out
    }
}
