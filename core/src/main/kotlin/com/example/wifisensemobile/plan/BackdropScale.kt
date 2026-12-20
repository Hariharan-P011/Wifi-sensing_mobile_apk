package com.example.wifisensemobile.plan

import com.example.wifisensemobile.heatmap.Point2

/** Setting the scale of a photo behind the plan. [mPerPx] is metres per image pixel. */
object BackdropScale {
    /** Used until the user sets a scale: a 2000 px photo shows as 20 m, which is in the right range for a floor. */
    const val DEFAULT_M_PER_PX = 0.01
    const val MIN_M_PER_PX = 0.0001
    const val MAX_M_PER_PX = 1.0

    /**
     * The user tapped [a] and [b] (plan metres, drawn with the photo at [currentMPerPx]) and says they are [realM] apart.
     * Returns the corrected metres-per-pixel, or null when the taps coincide or the distance is not positive.
     */
    fun rescale(currentMPerPx: Double, a: Point2, b: Point2, realM: Double): Double? {
        val drawn = a.distanceTo(b)
        if (drawn < 1e-6 || !(realM > 0.0) || realM.isInfinite()) return null
        return (currentMPerPx * realM / drawn).coerceIn(MIN_M_PER_PX, MAX_M_PER_PX)
    }
}
