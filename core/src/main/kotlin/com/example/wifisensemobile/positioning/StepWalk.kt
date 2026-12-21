package com.example.wifisensemobile.positioning

import com.example.wifisensemobile.heatmap.Point2

/** A reading [item] taken at [timeMs], now placed at [pos]. */
data class Placed<T>(val item: T, val pos: Point2, val timeMs: Long)

/**
 * One walk in Steps mode: waypoint, steps and readings, waypoint, ... Each closed segment is corrected
 * (similarity; shift when it has fewer than [PathCorrection.MIN_STEPS_FOR_SIMILARITY] steps) and the
 * readings taken in it are placed on the corrected path. The step length learnt from a segment carries on to the next.
 */
class StepWalk<T>(start: Waypoint, stepLengthM: Double = DEFAULT_STEP_M) {
    var stepLengthM = stepLengthM
        private set
    private var segStart = start
    private val steps = ArrayList<StepSample>()
    private val pending = ArrayList<Pair<Long, T>>()
    private val raw = ArrayList<Point2>()
    private val corrected = arrayListOf(start.pos)

    val stepCount: Int get() = steps.size
    val pendingCount: Int get() = pending.size
    /** Faint line: raw dead reckoning of every closed segment. */
    val rawPath: List<Point2> get() = raw
    /** Solid line: the corrected path of the closed segments, ending at the last waypoint. */
    val correctedPath: List<Point2> get() = corrected
    /** Raw dead reckoning of the segment in progress (starts at the last waypoint). */
    fun livePath(): List<Point2> = PathCorrection.integrate(segStart, steps, stepLengthM).map { it.pos }
    val livePosition: Point2 get() = livePath().last()

    fun onStep(s: StepSample) { steps += s }

    fun addReading(timeMs: Long, item: T) { pending += timeMs to item }

    /** Closes the segment at [end]: returns the segment's readings at their corrected places. */
    fun close(end: Waypoint): List<Placed<T>> {
        val rawSeg = PathCorrection.integrate(segStart, steps, stepLengthM)
        val variant = if (steps.size >= PathCorrection.MIN_STEPS_FOR_SIMILARITY) CorrectionVariant.SIMILARITY else CorrectionVariant.SHIFT
        val fixed = PathCorrection.correct(rawSeg, segStart, end, variant)
        if (variant == CorrectionVariant.SIMILARITY && PathCorrection.similarityUsable(rawSeg, segStart, end)) {   // a rejected fit must not teach the step length
            PathCorrection.scaleOf(rawSeg, segStart, end)?.let { stepLengthM = (stepLengthM * it).coerceIn(MIN_STEP_M, MAX_STEP_M) }
        }
        val placed = pending.map { (t, item) -> Placed(item, PathCorrection.placeAt(fixed, t), t) }
        raw += rawSeg.map { it.pos }
        corrected += fixed.drop(1).map { it.pos }
        segStart = end
        steps.clear()
        pending.clear()
        return placed
    }

    companion object {
        const val DEFAULT_STEP_M = 0.7
        const val MIN_STEP_M = 0.3
        const val MAX_STEP_M = 1.2
    }
}
