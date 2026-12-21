package com.example.wifisensemobile.positioning

import android.content.Context

/** How a survey reading gets its place on the plan. */
enum class PositionMode(val label: String) { AR("AR"), STEPS("Walk mode (beta)"), TAPS("Taps") }

/** App-wide positioning settings (mode is app-wide, not per survey: that would need a Room migration). */
interface PositioningPrefs {
    var mode: PositionMode?
    var tipSeen: Boolean
}

class MemoryPositioningPrefs : PositioningPrefs {
    override var mode: PositionMode? = null
    override var tipSeen = false
}

class SharedPositioningPrefs(context: Context) : PositioningPrefs {
    private val p = context.applicationContext.getSharedPreferences("positioning", Context.MODE_PRIVATE)
    override var mode: PositionMode?
        get() = p.getString("mode", null)?.let { s -> PositionMode.entries.firstOrNull { it.name == s } }
        set(v) = p.edit().putString("mode", v?.name).apply()
    override var tipSeen: Boolean
        get() = p.getBoolean("tipSeen", false)
        set(v) = p.edit().putBoolean("tipSeen", v).apply()
}
