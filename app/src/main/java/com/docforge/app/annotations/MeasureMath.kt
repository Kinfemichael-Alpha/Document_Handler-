package com.docforge.app.annotations

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * What a measurement annotation measures. Stored in the metadata map as "measureKind", so old
 * sidecar files stay readable (an unknown kind falls back to [DISTANCE]).
 */
enum class MeasureKind(val key: String, val label: String, val minPoints: Int) {
    DISTANCE("distance", "Distance", 2),
    AREA("area", "Area", 3),
    ANGLE("angle", "Angle", 3),
    CALIBRATION("calibration", "Calibrate", 2);

    companion object {
        fun fromKey(key: String?): MeasureKind = entries.firstOrNull { it.key == key } ?: DISTANCE
    }
}

/** Dimension line style. "dimKind" in the metadata map. */
enum class DimensionKind(val key: String, val label: String) {
    HORIZONTAL("horizontal", "Horizontal"),
    VERTICAL("vertical", "Vertical"),
    ALIGNED("aligned", "Aligned");

    companion object {
        fun fromKey(key: String?): DimensionKind = entries.firstOrNull { it.key == key } ?: ALIGNED
    }
}

/** Units offered by the measure tool and by dimension labels. */
enum class MeasureUnit(val key: String, val label: String, val perInch: Float, val shortLabel: String) {
    POINTS("pt", "Points", 72f, "pt"),
    MILLIMETERS("mm", "Millimeters", 25.4f, "mm"),
    CENTIMETERS("cm", "Centimeters", 2.54f, "cm"),
    INCHES("in", "Inches", 1f, "in");

    companion object {
        fun fromKey(key: String?): MeasureUnit = entries.firstOrNull { it.key == key } ?: POINTS
    }
}

/**
 * Per-document calibration: how many [unit]s one PDF point (1/72 inch) measures.
 *
 * A pure scale plus its unit, so the user can still switch the display unit later. With the
 * default (1 unit per point, unit = points) every measurement is correct in PDF points without
 * any calibration.
 */
data class Calibration(
    val unitsPerPoint: Float = 1f,
    val unit: MeasureUnit = MeasureUnit.POINTS
) {
    /** Scale is usable only when it is a positive, finite number. */
    val isUsable: Boolean get() = unitsPerPoint > 0f && unitsPerPoint.isFinite()

    /** Converts a length in PDF points into [displayUnit]. */
    fun length(points: Float, displayUnit: MeasureUnit): Float {
        if (!isUsable) return points / 72f * displayUnit.perInch
        val inCalibrated = points * unitsPerPoint
        return inCalibrated * displayUnit.perInch / unit.perInch
    }

    /** Converts an area in square PDF points into [displayUnit] squared. */
    fun area(pointsSquared: Float, displayUnit: MeasureUnit): Float {
        val k = length(1f, displayUnit)
        return pointsSquared * k * k
    }

    companion object {
        /** Builds a calibration from a known real length drawn over [points] PDF points. */
        fun fromKnownLength(knownLength: Float, unit: MeasureUnit, points: Float): Calibration {
            if (points <= 0.01f || knownLength <= 0f) return Calibration()
            return Calibration(knownLength / points, unit)
        }
    }
}

/**
 * Geometry and formatting for the measure tool and for dimension annotations. All input points
 * are normalized to the displayed page (0..1), which is what the annotation layer stores.
 */
object MeasureMath {

    fun toPagePoints(points: List<NormPoint>, widthPt: Float, heightPt: Float): List<Pair<Float, Float>> =
        points.map { it.x * widthPt to it.y * heightPt }

    fun distance(a: Pair<Float, Float>, b: Pair<Float, Float>): Float =
        hypot((b.first - a.first).toDouble(), (b.second - a.second).toDouble()).toFloat()

    fun pathLength(points: List<Pair<Float, Float>>): Float {
        var total = 0f
        for (i in 1 until points.size) total += distance(points[i - 1], points[i])
        return total
    }

    /** Shoelace area of a closed polygon, always positive. */
    fun polygonArea(points: List<Pair<Float, Float>>): Float {
        if (points.size < 3) return 0f
        var sum = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += a.first.toDouble() * b.second - b.first.toDouble() * a.second
        }
        return (abs(sum) / 2.0).toFloat()
    }

    /** Angle at [vertex] in degrees, in the range 0..180. */
    fun angleDegrees(a: Pair<Float, Float>, vertex: Pair<Float, Float>, c: Pair<Float, Float>): Float {
        val ax = a.first - vertex.first
        val ay = a.second - vertex.second
        val cx = c.first - vertex.first
        val cy = c.second - vertex.second
        val na = sqrt(ax * ax + ay * ay)
        val nc = sqrt(cx * cx + cy * cy)
        if (na <= 0.0001f || nc <= 0.0001f) return 0f
        val cos = ((ax * cx + ay * cy) / (na * nc)).coerceIn(-1f, 1f)
        return Math.toDegrees(kotlin.math.acos(cos).toDouble()).toFloat()
    }

    /** Signed angle of the line a->b in degrees, clockwise, screen space. */
    fun lineAngle(a: Pair<Float, Float>, b: Pair<Float, Float>): Float =
        Math.toDegrees(atan2((b.second - a.second).toDouble(), (b.first - a.first).toDouble())).toFloat()

    /**
     * Length of the measured line projected onto its dimension direction. For horizontal and
     * vertical dimensions this is the offset between extension lines, not the drawn length, so a
     * slightly tilted drag still reports the same value an engineering drawing would.
     */
    fun dimensionLength(points: List<Pair<Float, Float>>, kind: DimensionKind): Float {
        if (points.size < 2) return 0f
        val a = points[0]
        val b = points[1]
        return when (kind) {
            DimensionKind.HORIZONTAL -> abs(b.first - a.first)
            DimensionKind.VERTICAL -> abs(b.second - a.second)
            DimensionKind.ALIGNED -> distance(a, b)
        }
    }

    fun formatLength(points: Float, calibration: Calibration, unit: MeasureUnit): String =
        formatNumber(calibration.length(points, unit)) + " " + unit.shortLabel

    fun formatArea(pointsSquared: Float, calibration: Calibration, unit: MeasureUnit): String =
        formatNumber(calibration.area(pointsSquared, unit)) + " " + unit.shortLabel + "²"

    fun formatAngle(degrees: Float): String = formatNumber(degrees) + "°"

    /** The label a measurement annotation shows. Used by the viewer and by the flattener. */
    fun label(
        kind: MeasureKind,
        points: List<NormPoint>,
        widthPt: Float,
        heightPt: Float,
        calibration: Calibration,
        unit: MeasureUnit
    ): String {
        val page = toPagePoints(points, widthPt, heightPt)
        return when (kind) {
            MeasureKind.DISTANCE -> if (page.size >= 2) formatLength(pathLength(page), calibration, unit) else ""
            MeasureKind.AREA -> if (page.size >= 3) formatArea(polygonArea(page), calibration, unit) else ""
            MeasureKind.ANGLE -> if (page.size >= 3) {
                formatAngle(angleDegrees(page[0], page[1], page[2]))
            } else ""
            MeasureKind.CALIBRATION -> if (page.size >= 2) formatLength(distance(page[0], page[1]), calibration, unit) else ""
        }
    }

    /** Two decimals below ten, one above. Never scientific notation. */
    fun formatNumber(value: Float): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        return if (abs(value) < 10f) "%.2f".format(value) else "%.1f".format(value)
    }
}
