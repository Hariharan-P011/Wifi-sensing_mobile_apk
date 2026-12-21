package com.example.wifisensemobile.heatmap

/**
 * The plain-word signal scale shown in Simple mode (dBm numbers are Advanced and up). One scale for the whole app, built on the
 * thresholds the advice and Diagnose already use: -67 dBm is "good enough for video calls", -70 and below is weak, -80 and below is bad.
 * [bars] is for a 1 to 5 bar icon.
 */
enum class SignalQuality(val label: String, val bars: Int) {
    EXCELLENT("Excellent", 5), GOOD("Good", 4), OK("OK", 3), WEAK("Weak", 2), BAD("Bad", 1);

    companion object {
        const val GOOD_DBM = -67.0
        const val WEAK_DBM = -70.0
        const val BAD_DBM = -80.0
        const val EXCELLENT_DBM = -50.0

        fun of(rssi: Double): SignalQuality = when {
            rssi >= EXCELLENT_DBM -> EXCELLENT
            rssi >= GOOD_DBM -> GOOD
            rssi > WEAK_DBM -> OK
            rssi > BAD_DBM -> WEAK
            else -> BAD
        }
        fun of(rssi: Int): SignalQuality = of(rssi.toDouble())
    }
}

fun signalBand(rssi: Int): String = SignalQuality.of(rssi).label
