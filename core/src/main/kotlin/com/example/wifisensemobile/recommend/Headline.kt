package com.example.wifisensemobile.recommend

import com.example.wifisensemobile.heatmap.CoverageVerdict

/** The Results headline and the one-line hint in the bar: they must agree with the per-room verdicts below them. */
object Headline {
    /** "Coverage: Good", or "Coverage: Good except Office" when the share-of-area verdict is good but some room is not. */
    fun of(verdict: CoverageVerdict, rooms: List<RoomStatus>): String {
        val bad = rooms.filter { it.verdict != RoomVerdict.GOOD }.sortedByDescending { it.verdict.ordinal }      // Weak first
        val goodOverall = verdict == CoverageVerdict.EXCELLENT || verdict == CoverageVerdict.GOOD
        if (rooms.size <= 1 || bad.isEmpty() || !goodOverall) return "Coverage: ${verdict.label}"
        val except = when (bad.size) {
            1 -> bad[0].name
            2 -> "${bad[0].name} and ${bad[1].name}"
            else -> "${bad.size} rooms"
        }
        return "Coverage: Good except $except"
    }

    /** True when [of] had to qualify the verdict (draw it as a caution, not as good news). */
    fun isQualified(verdict: CoverageVerdict, rooms: List<RoomStatus>) = of(verdict, rooms).contains(" except ")

    fun barHint(rooms: List<RoomStatus>): String = when {
        rooms.size <= 1 -> "Add readings to firm the answer up."
        rooms.any { it.verdict == RoomVerdict.WEAK } -> "Rooms marked Weak need attention. Add readings to firm the answer up."
        rooms.any { it.verdict == RoomVerdict.PARTLY } -> "Rooms marked Partly weak could be better. Add readings to firm the answer up."
        else -> "No room needs attention. Add readings to firm the answer up."
    }
}
