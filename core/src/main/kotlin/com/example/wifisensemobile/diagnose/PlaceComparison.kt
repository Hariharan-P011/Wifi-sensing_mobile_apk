package com.example.wifisensemobile.diagnose

import com.example.wifisensemobile.heatmap.SignalQuality

/** One saved Diagnose run, reduced to what comparing places needs. [rssi] is null for runs saved before the numbers were kept. */
data class PlaceCheck(val label: String, val at: Long, val rssi: Double?, val severity: Int)

/** All checks done at one place. [verdict] is the word for the newest check there; [latestAt] orders the groups. */
data class PlaceGroup(val name: String, val checks: List<PlaceCheck>, val verdict: String, val latestAt: Long)

/**
 * Groups Diagnose history by the place label the user typed ("Office", "Living room"), so rooms can be compared:
 * "Office: Weak (2 checks) · Living room: Good". Labels match ignoring case and surrounding spaces; blank labels form "No place named".
 */
object PlaceComparison {
    const val UNNAMED = "No place named"

    /** Newest group first. The verdict comes from the newest check: its signal word, or (old runs without a number) its worst finding. */
    fun group(checks: List<PlaceCheck>): List<PlaceGroup> =
        checks.groupBy { it.label.trim().lowercase() }.values.map { list ->
            val sorted = list.sortedByDescending { it.at }
            val newest = sorted.first()
            PlaceGroup(newest.label.trim().ifBlank { UNNAMED }, sorted, verdictOf(newest), newest.at)
        }.sortedByDescending { it.latestAt }

    fun verdictOf(c: PlaceCheck): String = c.rssi?.let { SignalQuality.of(it).label } ?: when (c.severity) { 0 -> "Good"; 1 -> "OK"; 2 -> "Weak"; else -> "Bad" }

    /** "Office: Weak (2 checks) · Living room: Good". */
    fun summary(groups: List<PlaceGroup>): String = groups.joinToString(" · ") { title(it) }

    /** One group's heading: "Office: Weak (2 checks)", or "Kitchen: Good" for a single check. */
    fun title(g: PlaceGroup): String = "${g.name}: ${g.verdict}" + if (g.checks.size > 1) " (${g.checks.size} checks)" else ""
}
