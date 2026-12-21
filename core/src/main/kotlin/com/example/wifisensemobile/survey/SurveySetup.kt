package com.example.wifisensemobile.survey

import kotlin.math.ceil
import kotlin.math.roundToInt

/** What the survey is for. The preset only picks defaults (how rooms are entered, how many readings); everything stays changeable. */
enum class SurveyPreset(val label: String, val summary: String, val quickRooms: Boolean, val maxRooms: Int?) {
    QUICK_CHECK("Quick check", "One room, about 5 readings. A few minutes.", true, 1),
    WHOLE_HOME("Whole home", "Type your rooms and their sizes. About one reading per 4 m\u00b2.", true, null),
    PRO("Pro survey", "Draw the plan with walls and doors. All map layers, Walk mode or AR.", false, null);

    companion object { val DEFAULT = WHOLE_HOME }
}

/** Quick / Normal / Thorough: how many readings to aim for and how many samples to average per reading (connected-link readings only). */
enum class Accuracy(val label: String, val samples: Int, val factor: Double) {
    QUICK("Quick", 3, 0.6), NORMAL("Normal", 5, 1.0), THOROUGH("Thorough", 8, 1.6);

    companion object { val DEFAULT = NORMAL }
}

object SurveyTargets {
    /** The number of readings to aim for: the preset's base (by area), scaled by the accuracy, never below 5. */
    fun readings(preset: SurveyPreset, accuracy: Accuracy, areaM2: Double): Int {
        val a = areaM2.coerceAtLeast(0.0)
        val base = when (preset) {
            SurveyPreset.QUICK_CHECK -> 5
            SurveyPreset.WHOLE_HOME -> ceil(a / 4.0).toInt().coerceIn(8, 30)
            SurveyPreset.PRO -> ceil(a / 3.0).toInt().coerceIn(12, 40)
        }
        return (base * accuracy.factor).roundToInt().coerceAtLeast(5)
    }
}
