package com.example.wifisensemobile.heatmap

/** Colour ramp for the heatmap: purple (-90 dBm) -> blue -> teal -> green -> yellow (-40 dBm). */
object HeatColors {
    const val MIN_DBM = -90.0
    const val MAX_DBM = -40.0

    private val stops: List<Pair<Double, Int>> = listOf(
        -90.0 to 0xFF2A0A5E.toInt(),
        -80.0 to 0xFF1D3F95.toInt(),
        -70.0 to 0xFF0E7C9B.toInt(),
        -60.0 to 0xFF1FA56A.toInt(),
        -50.0 to 0xFF7CCB3B.toInt(),
        -40.0 to 0xFFF4E10B.toInt()
    )

    val gradientColors: List<Int> get() = stops.map { it.second }

    /** ARGB colour for [rssi] dBm. */
    fun argb(rssi: Double): Int {
        val v = rssi.coerceIn(MIN_DBM, MAX_DBM)
        for (i in 0 until stops.size - 1) {
            val (a, ca) = stops[i]
            val (b, cb) = stops[i + 1]
            if (v <= b) return lerp(ca, cb, ((v - a) / (b - a)).toFloat())
        }
        return stops.last().second
    }

    private fun lerp(c1: Int, c2: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val a = (c1 shr shift) and 0xFF
            val b = (c2 shr shift) and 0xFF
            return (a + (b - a) * t).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
