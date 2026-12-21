package com.example.wifisensemobile.survey

import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.plan.Plan

/**
 * How far the result can be trusted. It is a "rough estimate" until there are [MIN_READINGS] readings and at least
 * [MIN_ROOM_SHARE] of the rooms have one. [nearIdentical] flags readings that barely differ (the phone probably did not move).
 */
data class Confidence(val readings: Int, val rooms: Int, val roomsWithReadings: Int, val spreadDb: Double) {
    val rough: Boolean get() = readings < ConfidenceGate.MIN_READINGS || (rooms > 0 && roomsWithReadings < ConfidenceGate.MIN_ROOM_SHARE * rooms - 1e-9)
    val nearIdentical: Boolean get() = readings >= ConfidenceGate.SAME_MIN_READINGS && spreadDb < ConfidenceGate.SAME_SPREAD_DB

    /** One plain line for what is missing; empty when the result is not rough. */
    fun why(): String {
        if (!rough) return ""
        val parts = ArrayList<String>()
        if (readings < ConfidenceGate.MIN_READINGS) parts += "${ConfidenceGate.MIN_READINGS - readings} more ${if (ConfidenceGate.MIN_READINGS - readings == 1) "reading" else "readings"}"
        if (rooms > 0 && roomsWithReadings < ConfidenceGate.MIN_ROOM_SHARE * rooms - 1e-9) parts += "readings in more rooms ($roomsWithReadings of $rooms have one)"
        return "Add " + parts.joinToString(" and ") + " for a firmer answer."
    }
}

object ConfidenceGate {
    const val MIN_READINGS = 8
    const val MIN_ROOM_SHARE = 0.6
    const val SAME_MIN_READINGS = 5
    const val SAME_SPREAD_DB = 2.0

    fun assess(plan: Plan, points: List<SurveyPoint>): Confidence {
        val with = plan.rooms.count { r -> points.any { Geometry.pointInPolygon(it.pos, r.vertices) } }
        val spread = if (points.isEmpty()) 0.0 else points.maxOf { it.rssi } - points.minOf { it.rssi }
        return Confidence(points.size, plan.rooms.size, with, spread)
    }
}
