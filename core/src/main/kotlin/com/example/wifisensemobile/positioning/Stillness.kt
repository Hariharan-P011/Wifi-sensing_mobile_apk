package com.example.wifisensemobile.positioning

/**
 * Fires once when the phone has stood still for [holdMs] (no steps, low accelerometer variance), and again only
 * after it has moved. Feed it accelerometer magnitude (m/s^2) via [onAccel] and steps via [onStep].
 */
class StillnessTracker(private val holdMs: Long = HOLD_MS, private val windowMs: Long = 500, private val varianceLimit: Double = 0.15) {
    private val window = ArrayDeque<Pair<Long, Double>>()
    private var lastStepMs = Long.MIN_VALUE / 2
    private var stillSince: Long? = null
    private var fired = false

    fun onStep(timeMs: Long) { lastStepMs = timeMs; stillSince = null; fired = false }

    /** Returns true at the moment stillness has lasted long enough. */
    fun onAccel(timeMs: Long, magnitude: Double): Boolean {
        window += timeMs to magnitude
        while (window.first().first < timeMs - windowMs) window.removeFirst()
        val mean = window.sumOf { it.second } / window.size
        val variance = window.sumOf { (it.second - mean) * (it.second - mean) } / window.size
        val moving = timeMs - lastStepMs < STEP_QUIET_MS || (window.size > 2 && variance > varianceLimit)
        if (moving) { stillSince = null; fired = false; return false }
        val since = stillSince ?: timeMs.also { stillSince = it }
        if (!fired && timeMs - since >= holdMs) { fired = true; return true }
        return false
    }

    /** For sources that report speed instead (AR pose): still when [speedMps] is below [limit]. */
    fun onSpeed(timeMs: Long, speedMps: Double, limit: Double = AR_SPEED_LIMIT): Boolean {
        if (speedMps >= limit) { stillSince = null; fired = false; return false }
        val since = stillSince ?: timeMs.also { stillSince = it }
        if (!fired && timeMs - since >= holdMs) { fired = true; return true }
        return false
    }

    fun reset() { window.clear(); stillSince = null; fired = false }

    companion object {
        const val HOLD_MS = 1500L
        const val STEP_QUIET_MS = 1000L
        const val AR_SPEED_LIMIT = 0.1
    }
}

/** Fallback step detector for phones without TYPE_STEP_DETECTOR: a rise of the accelerometer magnitude through [high]. */
class PeakStepDetector(private val high: Double = 11.0, private val low: Double = 10.2, private val minIntervalMs: Long = 300) {
    private var armed = true
    private var lastMs = Long.MIN_VALUE / 2

    fun onAccel(timeMs: Long, magnitude: Double): Boolean {
        if (magnitude < low) armed = true
        if (armed && magnitude > high && timeMs - lastMs >= minIntervalMs) { armed = false; lastMs = timeMs; return true }
        return false
    }
}
