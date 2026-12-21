package com.example.wifisensemobile.positioning

import com.example.wifisensemobile.heatmap.Point2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A known place on the plan at a known time (the user tapped it and said "I'm here"). */
data class Waypoint(val pos: Point2, val timeMs: Long)

/**
 * One detected step. [headingRad] is the walking direction in the plan frame: direction
 * (cos h, sin h), so 0 = +x (right) and PI/2 = +y (down the page). The sensor's own zero is arbitrary;
 * the similarity correction removes a constant offset.
 */
data class StepSample(val timeMs: Long, val headingRad: Double)

data class PathPoint(val pos: Point2, val timeMs: Long)

enum class CorrectionVariant { SHIFT, SIMILARITY }

/** Dead reckoning from steps, corrected between two known waypoints. */
object PathCorrection {
    /** A segment needs this many steps for the similarity variant; fewer is too little to fit a rotation. */
    const val MIN_STEPS_FOR_SIMILARITY = 3

    /** Raw path: the start, then one point per step ([stepLengthM] along its heading). */
    fun integrate(start: Waypoint, steps: List<StepSample>, stepLengthM: Double): List<PathPoint> {
        var x = start.pos.x
        var y = start.pos.y
        val out = ArrayList<PathPoint>(steps.size + 1)
        out += PathPoint(start.pos, start.timeMs)
        for (s in steps) {
            x += stepLengthM * cos(s.headingRad)
            y += stepLengthM * sin(s.headingRad)
            out += PathPoint(Point2(x, y), s.timeMs)
        }
        return out
    }

    /**
     * Corrects [raw] (which starts at [a]) so its end lands exactly on [b].
     * SHIFT: the end-point error is spread linearly by time along the segment (rotation error stays).
     * SIMILARITY: the segment is scaled and rotated about its start so start and end map onto [a] and [b]
     * (fixes heading drift and step length). Falls back to SHIFT if the raw segment has no length.
     */
    fun correct(raw: List<PathPoint>, a: Waypoint, b: Waypoint, variant: CorrectionVariant): List<PathPoint> {
        if (raw.size < 2) return listOf(PathPoint(a.pos, a.timeMs), PathPoint(b.pos, b.timeMs))
        val start = raw.first()
        val end = raw.last()
        if (variant == CorrectionVariant.SIMILARITY && similarityUsable(raw, a, b)) {
            val ux = end.pos.x - start.pos.x
            val uy = end.pos.y - start.pos.y
            val vx = b.pos.x - a.pos.x
            val vy = b.pos.y - a.pos.y
            val uu = ux * ux + uy * uy
            if (uu > 1e-12) {
                // s = v / u as complex numbers
                val sr = (vx * ux + vy * uy) / uu
                val si = (vy * ux - vx * uy) / uu
                return raw.map {
                    val px = it.pos.x - start.pos.x
                    val py = it.pos.y - start.pos.y
                    PathPoint(Point2(a.pos.x + sr * px - si * py, a.pos.y + si * px + sr * py), it.timeMs)
                }
            }
        }
        val errX = b.pos.x - end.pos.x
        val errY = b.pos.y - end.pos.y
        val span = (end.timeMs - start.timeMs).toDouble()
        return raw.mapIndexed { i, p ->
            val f = if (span > 0) (p.timeMs - start.timeMs) / span else i.toDouble() / (raw.size - 1)
            PathPoint(Point2(p.pos.x + errX * f, p.pos.y + errY * f), p.timeMs)
        }
    }

    /**
     * A similarity fit is only trustworthy when the raw segment really went somewhere: net displacement of at least 1 m and at least
     * 0.4 of the walked length (a loop or A to about A gives an arbitrary rotation and scale), and a resulting scale of 0.5 to 2.
     */
    fun similarityUsable(raw: List<PathPoint>, a: Waypoint, b: Waypoint): Boolean {
        if (raw.size < 2) return false
        val net = hypot(raw.last().pos.x - raw.first().pos.x, raw.last().pos.y - raw.first().pos.y)
        val walked = raw.zipWithNext().sumOf { (p, q) -> p.pos.distanceTo(q.pos) }
        val scale = a.pos.distanceTo(b.pos) / net
        return net >= 1.0 && net >= 0.4 * walked && scale in 0.5..2.0
    }

    /** Ratio by which similarity scaled the raw segment (corrected length / raw length); null if the raw segment was empty. */
    fun scaleOf(raw: List<PathPoint>, a: Waypoint, b: Waypoint): Double? {
        if (raw.size < 2) return null
        val rawLen = hypot(raw.last().pos.x - raw.first().pos.x, raw.last().pos.y - raw.first().pos.y)
        return if (rawLen > 1e-9) a.pos.distanceTo(b.pos) / rawLen else null
    }

    /** Position on [path] at [timeMs] (linear between points, clamped to the ends). [path] is ordered by time. */
    fun placeAt(path: List<PathPoint>, timeMs: Long): Point2 {
        if (timeMs <= path.first().timeMs) return path.first().pos
        if (timeMs >= path.last().timeMs) return path.last().pos
        val i = path.indexOfLast { it.timeMs <= timeMs }
        val p = path[i]
        val q = path[i + 1]
        val span = (q.timeMs - p.timeMs).toDouble()
        val f = if (span > 0) (timeMs - p.timeMs) / span else 0.0
        return Point2(p.pos.x + (q.pos.x - p.pos.x) * f, p.pos.y + (q.pos.y - p.pos.y) * f)
    }
}
