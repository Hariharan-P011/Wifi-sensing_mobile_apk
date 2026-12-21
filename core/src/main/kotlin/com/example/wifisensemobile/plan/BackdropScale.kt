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

/**
 * Where the photo sits: its top-left corner at [offset] (plan metres), turned [rotationDeg] clockwise about that corner, at [mPerPx].
 * The plan itself never moves; only this pose changes.
 */
data class BackdropPose(val offset: Point2 = Point2(0.0, 0.0), val rotationDeg: Double = 0.0, val mPerPx: Double = BackdropScale.DEFAULT_M_PER_PX) {
    /** One touch gesture: scale by [zoom], turn by [rotateDeg] clockwise and move by [pan] metres, all about the point [around] (plan metres). */
    fun gesture(around: Point2, zoom: Double, rotateDeg: Double, pan: Point2): BackdropPose {
        val m = (mPerPx * zoom).coerceIn(BackdropScale.MIN_M_PER_PX, BackdropScale.MAX_M_PER_PX)
        val z = m / mPerPx
        val th = Math.toRadians(rotateDeg)
        val dx = offset.x - around.x; val dy = offset.y - around.y
        val x = around.x + z * (dx * Math.cos(th) - dy * Math.sin(th)) + pan.x
        val y = around.y + z * (dx * Math.sin(th) + dy * Math.cos(th)) + pan.y
        var r = (rotationDeg + rotateDeg) % 360.0
        if (r > 180.0) r -= 360.0 else if (r <= -180.0) r += 360.0
        return BackdropPose(Point2(x.coerceIn(-MAX_OFFSET_M, MAX_OFFSET_M), y.coerceIn(-MAX_OFFSET_M, MAX_OFFSET_M)), r, m)
    }

    /** Photo point (metres from its own corner, unrotated) to plan metres. */
    fun toPlan(local: Point2): Point2 {
        val th = Math.toRadians(rotationDeg)
        return Point2(offset.x + local.x * Math.cos(th) - local.y * Math.sin(th), offset.y + local.x * Math.sin(th) + local.y * Math.cos(th))
    }

    private companion object { const val MAX_OFFSET_M = 1000.0 }
}
