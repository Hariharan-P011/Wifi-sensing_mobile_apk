package com.example.wifisensemobile.recommend

import com.example.wifisensemobile.heatmap.FittedWall
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.WallFit
import kotlin.math.log10
import kotlin.math.max

/** The weakest spot of the map and why it is weak, split into distance loss and wall loss under the fitted model. */
data class WeakArea(val at: Point2, val rssi: Double, val distanceM: Double, val distanceLossDb: Double, val walls: List<FittedWall>, val message: String, val plainMessage: String = message)

object WeakAreaCause {
    /** [at] and [rssi] come from the coverage summary (weakest cell). The cause is read from the fitted model, not the readings. */
    fun explain(hotspot: Point2, fit: WallFit, at: Point2, rssi: Double, placeName: String? = null): WeakArea {
        val d = hotspot.distanceTo(at)
        val distLoss = 10.0 * fit.exponent * log10(max(d, 0.5)) - 10.0 * fit.exponent * log10(1.0)
        val crossed = fit.walls.filter { it.wall.crossedBy(hotspot, at) }
        val wallLoss = crossed.sumOf { it.loss }
        val where = "(${"%.1f".format(at.x)}, ${"%.1f".format(at.y)}) m"
        val kinds = crossed.groupBy { it.wall.material.label.lowercase() }.map { (m, l) -> "${l.size} $m wall${if (l.size > 1) "s" else ""}" }.joinToString(", ")
        val cause = when {
            crossed.isEmpty() -> "It is ${"%.1f".format(d)} m from the router with no wall in between, so distance alone costs about ${Math.round(distLoss)} dB."
            wallLoss >= distLoss -> "Mainly the walls in between ($kinds, about ${Math.round(wallLoss)} dB); distance (${"%.1f".format(d)} m) adds about ${Math.round(distLoss)} dB."
            else -> "Mostly distance (${"%.1f".format(d)} m, about ${Math.round(distLoss)} dB), plus $kinds (about ${Math.round(wallLoss)} dB)."
        }
        val kindsPlain = crossed.groupBy { it.wall.material.label.lowercase() }.map { (m, l) -> if (l.size == 1) "a $m wall" else "${l.size} $m walls" }.joinToString(" and ")
        val plainCause = when {
            crossed.isEmpty() -> "it is far from the router, with no wall in between."
            wallLoss >= distLoss -> "mostly the walls in between ($kindsPlain)."
            else -> "mostly distance, plus $kindsPlain."
        }
        val plain = "Weakest spot${placeName?.let { ", in the $it" }.orEmpty()}: $plainCause"
        return WeakArea(at, rssi, d, distLoss, crossed, "Weakest area: around $where (signal: ${com.example.wifisensemobile.heatmap.SignalQuality.of(rssi).label.lowercase()}). $cause", plain)
    }
}
