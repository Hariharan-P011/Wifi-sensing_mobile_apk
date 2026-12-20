package com.example.wifisensemobile.positioning

import android.content.Context
import com.google.ar.core.ArCoreApk

enum class ArTracking(val problem: String?) {
    TRACKING(null),
    LOST_LIGHT("Tracking lost: too dark. Add light."),
    LOST_MOTION("Tracking lost: slow down."),
    LOST_FEATURES("Tracking lost: point the camera at textured surfaces, not a blank wall."),
    LOST("Tracking lost: slow down and move to a brighter spot.")
}

/** Phone position in the ARCore world frame (metres, y up) at [timeMs] (SystemClock.elapsedRealtime scale). */
data class ArFrame(val timeMs: Long, val x: Double, val y: Double, val z: Double, val tracking: ArTracking)

object ArSupport {
    /** True when ARCore can run on this phone (installed, or installable from Google Play). Never throws. */
    fun isSupported(context: Context): Boolean =
        runCatching { ArCoreApk.getInstance().checkAvailability(context.applicationContext).isSupported }.getOrDefault(false)
}
