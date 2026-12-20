package com.example.wifisensemobile.heatmap

import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max

data class Point2(val x: Double, val y: Double) {
    fun distanceTo(o: Point2): Double = hypot(x - o.x, y - o.y)
}

data class Room(val widthM: Double, val lengthM: Double) {
    val diagonal: Double get() = hypot(widthM, lengthM)
}

/**
 * One reading: where the user stood and the median RSSI there. [stdDev] is null when only one
 * sample could be taken (a scan result); [source] is "connected" or "scan".
 */
data class SurveyPoint(
    val x: Double,
    val y: Double,
    val rssi: Double,
    val stdDev: Double? = null,
    val sampleCount: Int = 1,
    val source: String? = null,
    val bssid: String? = null,
    val band: String? = null,
    /** Every AP heard at this point (scan readings only). */
    val aps: List<ApReading> = emptyList(),
    /** Height above the survey start in metres (AR mode); null when unknown. */
    val z: Double? = null,
    /** Phone and session that produced this reading (multi-phone survey); null for the user's own phone. */
    val deviceId: String? = null,
    val sessionId: String? = null
) {
    val pos: Point2 get() = Point2(x, y)
}

/** RSSI(d) = p0 - 10 * exponent * log10(d), d in metres (min 0.5 m). */
data class PathLossFit(val p0: Double, val exponent: Double, val dataDriven: Boolean) {
    fun predict(distanceM: Double): Double = p0 - 10.0 * exponent * log10(max(distanceM, MIN_DISTANCE))
}

data class HeatGrid(
    val cols: Int,
    val rows: Int,
    val cellM: Double,
    /** Row-major RSSI in dBm. */
    val values: DoubleArray
) {
    fun at(col: Int, row: Int): Double = values[row * cols + col]
}

enum class CoverageVerdict(val label: String) {
    EXCELLENT("Excellent"), GOOD("Good"), PATCHY("Patchy"), POOR("Poor")
}

data class CoverageSummary(
    val averageRssi: Double,
    val weakestRssi: Double,
    val weakest: Point2,
    val strongestRssi: Double,
    val pctAbove67: Int,
    val pctAbove70: Int,
    val pctAbove80: Int,
    val verdict: CoverageVerdict,
    val advice: String
)

private const val MIN_DISTANCE = 0.5

/**
 * Builds a coverage map for one room from the hotspot position and a few manual readings.
 *
 * 1. Fit a log-distance path-loss model to the readings (least squares on two parameters).
 *    With too little distance variety the exponent falls back to a typical indoor value (3.0).
 * 2. Add a smooth correction so the map passes through each real reading (walls, furniture and
 *    doors bend the ideal curve): inverse-distance-weighted residuals that fade out far from any point.
 */
object HeatmapModel {
    const val DEFAULT_EXPONENT = 3.0
    const val MIN_EXPONENT = 1.6
    const val MAX_EXPONENT = 5.0
    const val MIN_POINTS_FOR_MAP = 3
    const val FLOOR_RSSI = -100.0
    const val CEIL_RSSI = -20.0

    fun fit(hotspot: Point2, points: List<SurveyPoint>): PathLossFit {
        require(points.isNotEmpty()) { "need at least one reading" }
        val xs = points.map { -10.0 * log10(max(hotspot.distanceTo(it.pos), MIN_DISTANCE)) }
        val ys = points.map { it.rssi }
        val mx = xs.average()
        val my = ys.average()
        val varX = xs.sumOf { (it - mx) * (it - mx) } / xs.size
        val dataDriven = points.size >= 2 && varX > 0.25
        val n = if (dataDriven) {
            val cov = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / xs.size
            (cov / varX).coerceIn(MIN_EXPONENT, MAX_EXPONENT)
        } else DEFAULT_EXPONENT
        val p0 = (my - n * mx).coerceIn(-70.0, -20.0)
        return PathLossFit(p0, n, dataDriven)
    }

    fun estimate(at: Point2, room: Room, hotspot: Point2, points: List<SurveyPoint>, fit: PathLossFit): Double {
        val base = fit.predict(hotspot.distanceTo(at))
        var num = 0.0
        var den = 1.0 / sq(0.35 * room.diagonal)       // pull back to the pure model far from any reading
        for (p in points) {
            val residual = p.rssi - fit.predict(hotspot.distanceTo(p.pos))
            val w = 1.0 / (sq(at.distanceTo(p.pos)) + 0.05)
            num += w * residual
            den += w
        }
        return (base + num / den).coerceIn(FLOOR_RSSI, CEIL_RSSI)
    }

    fun grid(room: Room, hotspot: Point2, points: List<SurveyPoint>, maxCells: Int = 64): HeatGrid {
        val fit = fit(hotspot, points)
        val cell = max(room.widthM, room.lengthM) / maxCells
        val cols = ceil(room.widthM / cell).toInt().coerceAtLeast(1)
        val rows = ceil(room.lengthM / cell).toInt().coerceAtLeast(1)
        val values = DoubleArray(cols * rows)
        for (r in 0 until rows) for (c in 0 until cols) {
            val p = Point2(((c + 0.5) * cell).coerceAtMost(room.widthM), ((r + 0.5) * cell).coerceAtMost(room.lengthM))
            values[r * cols + c] = estimate(p, room, hotspot, points, fit)
        }
        return HeatGrid(cols, rows, cell, values)
    }

    /** [inside] limits the statistics to cells that belong to a room (L-shaped plans have empty corners). */
    fun summarize(grid: HeatGrid, room: Room, hotspot: Point2, inside: (Point2) -> Boolean = { true }): CoverageSummary {
        var sum = 0.0; var weakest = Double.MAX_VALUE; var strongest = -Double.MAX_VALUE
        var weakAt = Point2(0.0, 0.0)
        var a67 = 0; var a70 = 0; var a80 = 0
        var n = 0
        for (r in 0 until grid.rows) for (c in 0 until grid.cols) {
            if (!inside(Point2((c + 0.5) * grid.cellM, (r + 0.5) * grid.cellM))) continue
            n++
            val v = grid.at(c, r)
            sum += v
            if (v < weakest) { weakest = v; weakAt = Point2((c + 0.5) * grid.cellM, (r + 0.5) * grid.cellM) }
            if (v > strongest) strongest = v
            if (v >= -67) a67++
            if (v >= -70) a70++
            if (v >= -80) a80++
        }
        if (n == 0) return summarize(grid, room, hotspot)
        fun pct(x: Int) = Math.round(100.0 * x / n).toInt()
        val p70 = pct(a70)
        val verdict = when {
            p70 >= 90 -> CoverageVerdict.EXCELLENT
            p70 >= 70 -> CoverageVerdict.GOOD
            p70 >= 40 -> CoverageVerdict.PATCHY
            else -> CoverageVerdict.POOR
        }
        val advice = when (verdict) {
            CoverageVerdict.EXCELLENT -> "The whole room is comfortably covered."
            CoverageVerdict.GOOD -> "Most of the room is fine. The weak corner near " +
                "(${"%.1f".format(weakAt.x)}, ${"%.1f".format(weakAt.y)}) m may drop video calls."
            CoverageVerdict.PATCHY -> "Coverage is uneven. Move the hotspot toward the centre of the room " +
                "or away from the wall nearest the weak area."
            CoverageVerdict.POOR -> "Most of the room is weak. Move the hotspot closer to where people " +
                "work, or add an access point / repeater."
        }
        return CoverageSummary(sum / n, weakest, weakAt, strongest, pct(a67), p70, pct(a80), verdict, advice)
    }

    private fun sq(v: Double) = v * v
}
