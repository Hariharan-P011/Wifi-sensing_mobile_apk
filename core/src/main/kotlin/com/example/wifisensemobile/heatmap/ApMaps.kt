package com.example.wifisensemobile.heatmap

import kotlin.math.ceil
import kotlin.math.max

/** One access point heard at one survey point. [band] is a label such as "5 GHz". */
data class ApReading(
    val bssid: String, val ssid: String, val band: String, val rssi: Int,
    /** Centre of the AP's primary channel and its occupied width; 0 / 20 on readings saved before v7. */
    val frequencyMhz: Int = 0, val widthMhz: Int = 20
)

/** A coverage map for one AP. [modelled] is true only for the surveyed hotspot (its position is known). */
data class ApMap(val bssid: String, val ssid: String, val band: String, val grid: HeatGrid, val modelled: Boolean, val readings: Int, val frequencyMhz: Int = 0, val widthMhz: Int = 20) {
    val name: String get() = ssid.ifBlank { "(hidden)" } + " " + band
}

/** Per cell: the strongest RSSI over all APs and which AP (index into [maps]) gave it. */
data class BestApGrid(val grid: HeatGrid, val apIndex: IntArray, val maps: List<ApMap>) {
    fun apAt(col: Int, row: Int): Int = apIndex[row * grid.cols + col]
    /** Percent of the room where map [i] is the strongest. */
    fun sharePercent(i: Int): Int = Math.round(100.0 * apIndex.count { it == i } / apIndex.size).toInt()
}

/**
 * Maps for APs other than the surveyed hotspot. Their positions are unknown, so there is no path-loss fit:
 * each cell is the inverse-distance-weighted average of that AP's readings. Indicative only.
 */
object ApMaps {
    const val MAX_OTHER_APS = 8
    const val MIN_READINGS = 2

    fun dims(room: Room, maxCells: Int): Triple<Double, Int, Int> {
        val cell = max(room.widthM, room.lengthM) / maxCells
        return Triple(cell, ceil(room.widthM / cell).toInt().coerceAtLeast(1), ceil(room.lengthM / cell).toInt().coerceAtLeast(1))
    }

    fun idwGrid(room: Room, readings: List<Pair<Point2, Double>>, maxCells: Int = 64): HeatGrid {
        val (cell, cols, rows) = dims(room, maxCells)
        val values = DoubleArray(cols * rows)
        for (r in 0 until rows) for (c in 0 until cols) {
            val at = Point2(((c + 0.5) * cell).coerceAtMost(room.widthM), ((r + 0.5) * cell).coerceAtMost(room.lengthM))
            var num = 0.0; var den = 0.0
            for ((p, v) in readings) { val d = at.distanceTo(p); val w = 1.0 / (d * d + 0.05); num += w * v; den += w }
            values[r * cols + c] = (num / den).coerceIn(HeatmapModel.FLOOR_RSSI, HeatmapModel.CEIL_RSSI)
        }
        return HeatGrid(cols, rows, cell, values)
    }

    /** Interpolated maps of the other APs seen at 2+ points, most-seen first, at most [MAX_OTHER_APS]. */
    fun others(room: Room, points: List<SurveyPoint>, hotspotBssid: String, maxCells: Int = 64): List<ApMap> {
        val seen = points.flatMap { p -> p.aps.map { p.pos to it } }
            .filter { !it.second.bssid.equals(hotspotBssid, true) }
            .groupBy { it.second.bssid.lowercase() }
            .filterValues { it.size >= MIN_READINGS }
        return seen.values
            .sortedWith(compareByDescending<List<Pair<Point2, ApReading>>> { it.size }.thenByDescending { l -> l.sumOf { it.second.rssi } })
            .take(MAX_OTHER_APS)
            .map { l ->
                val first = l.first().second
                ApMap(first.bssid, first.ssid, first.band, idwGrid(room, l.map { it.first to it.second.rssi.toDouble() }, maxCells), false, l.size,
                    l.maxOf { it.second.frequencyMhz }, first.widthMhz)
            }
    }

    /** Strongest-AP map over [maps], which must share one grid size. Null for an empty list. */
    fun best(maps: List<ApMap>): BestApGrid? {
        if (maps.isEmpty()) return null
        val g = maps.first().grid
        val values = DoubleArray(g.values.size)
        val idx = IntArray(g.values.size)
        for (i in values.indices) {
            var bestI = 0
            for (m in maps.indices) if (maps[m].grid.values[i] > maps[bestI].grid.values[i]) bestI = m
            idx[i] = bestI; values[i] = maps[bestI].grid.values[i]
        }
        return BestApGrid(HeatGrid(g.cols, g.rows, g.cellM, values), idx, maps)
    }
}
