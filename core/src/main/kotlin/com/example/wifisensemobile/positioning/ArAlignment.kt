package com.example.wifisensemobile.positioning

import com.example.wifisensemobile.heatmap.Point2
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Rigid map (rotation + translation, scale 1: AR is metric) from the AR floor plane to plan coordinates.
 * AR points are (x, z) of the ARCore world frame (y up). Seen from above that frame has the same handedness
 * as the plan (x right, y down), so no mirroring is needed.
 */
class ArAlignment private constructor(
    private val cosA: Double, private val sinA: Double, private val tx: Double, private val ty: Double,
    /** AR distance between the two alignment points divided by the plan distance. */
    val scaleRatio: Double
) {
    /** True when the measured walk differs from the plan distance by more than [WARN_RATIO]: the plan size or a tapped point is probably wrong. */
    val needsWarning: Boolean get() = abs(scaleRatio - 1.0) > WARN_RATIO

    fun apply(p: Point2) = Point2(cosA * p.x - sinA * p.y + tx, sinA * p.x + cosA * p.y + ty)

    companion object {
        const val WARN_RATIO = 0.15
        const val MIN_SEPARATION_M = 1.0

        /** Null when the two points are closer than [MIN_SEPARATION_M] in AR or on the plan (direction would be noise). */
        fun fromPairs(arA: Point2, arB: Point2, planA: Point2, planB: Point2): ArAlignment? {
            val arD = arA.distanceTo(arB)
            val planD = planA.distanceTo(planB)
            if (arD < MIN_SEPARATION_M || planD < MIN_SEPARATION_M) return null
            val theta = atan2(planB.y - planA.y, planB.x - planA.x) - atan2(arB.y - arA.y, arB.x - arA.x)
            val c = cos(theta)
            val s = sin(theta)
            // translate so the midpoints coincide: splits the error between both points
            val amx = (arA.x + arB.x) / 2; val amy = (arA.y + arB.y) / 2
            val pmx = (planA.x + planB.x) / 2; val pmy = (planA.y + planB.y) / 2
            return ArAlignment(c, s, pmx - (c * amx - s * amy), pmy - (s * amx + c * amy), arD / planD)
        }
    }
}
