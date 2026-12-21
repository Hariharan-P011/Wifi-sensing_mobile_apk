package com.example.wifisensemobile.export

import com.example.wifisensemobile.text.plural
import com.example.wifisensemobile.database.DiagnosisEntity
import com.example.wifisensemobile.diagnose.Diagnosis
import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.recommend.Recommendations
import com.example.wifisensemobile.recommend.WeakAreaCause
import com.example.wifisensemobile.ui.hotspotApMap
import com.example.wifisensemobile.viewmodel.SurveyUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportSection(val title: String, val lines: List<String>)

/** The words of the PDF report, as plain data (testable without Android). */
object ReportText {
    fun sections(s: SurveyUiState, anon: Anonymiser, diag: DiagnosisEntity?, now: Long): List<ReportSection> = buildList {
        val grid = s.grid; val hs = s.hotspotPos; val room = s.room
        if (grid == null || hs == null || room == null) { add(ReportSection("No map yet", listOf("Take at least ${HeatmapModel.MIN_POINTS_FOR_MAP} readings first."))); return@buildList }
        val summary = HeatmapModel.summarize(grid, room, hs) { s.plan.contains(it) }
        add(ReportSection("Survey", listOfNotNull(
            "Network: ${anon.ssid(s.hotspotSsid)}" + if (anon.hide) "" else " (${anon.bssid(s.hotspotBssid)})",
            if (anon.hide) "Access point: ${anon.bssid(s.hotspotBssid)} (hashed)" else null,
            "Plan: ${"%.1f".format(room.widthM)} x ${"%.1f".format(room.lengthM)} m, ${plural(s.plan.rooms.size, "room")}, ${plural(s.walls.size, "wall segment")}",
            "Readings: ${s.points.size}",
            "Created: " + SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(now))
        )))
        add(ReportSection("Coverage summary", buildList {
            add("Overall: ${summary.verdict.label}. ${summary.advice}")
            add("Area at -67 dBm or better (video calls): ${summary.pctAbove67}%")
            add("Area at -70 dBm or better (usable): ${summary.pctAbove70}%")
            add("Area at -80 dBm or better (barely): ${summary.pctAbove80}%")
            add("Average ${"%.0f".format(summary.averageRssi)} dBm, strongest ${"%.0f".format(summary.strongestRssi)} dBm")
            s.fit?.let { add(WeakAreaCause.explain(hs, it, summary.weakest, summary.weakestRssi).message) }
                ?: add("Weakest spot: ${"%.0f".format(summary.weakestRssi)} dBm at (${"%.1f".format(summary.weakest.x)}, ${"%.1f".format(summary.weakest.y)}) m")
        }))
        s.fit?.let { f ->
            add(ReportSection("Model", buildList {
                add("Signal at 1 m (P0): ${"%.0f".format(f.p0)} dBm; path-loss exponent ${"%.1f".format(f.exponent)}" + if (f.dataDriven) "" else " (typical value, readings at similar distances)")
                add("Error at the readings (RMSE): ${"%.1f".format(f.rmse)} dB; leave-one-out: ${f.looRmse?.let { "%.1f dB".format(it) } ?: "needs 3+ readings"}")
                f.walls.forEach { add("${it.wall.material.label} wall: ${Math.round(it.loss)} dB" + if (it.hasData) "" else " (typical value, no readings on both sides)") }
            }))
            val rep = Recommendations.build(s.plan, hs, s.hotspotBssid, s.points, f, listOfNotNull(hotspotApMap(s)) + s.apMaps)
            add(ReportSection("Recommendations", buildList {
                rep.placement?.let { add("Position: ${it.message}") }
                if (rep.channels.isEmpty()) add("Channel: no channel data in this survey.") else rep.channels.forEach { add("Channel: ${it.message}") }
                rep.band?.let { add("Band: ${it.message}") }
            }))
        }
        if (diag != null) {
            val findings = Diagnosis.decode(diag.findings)
            add(ReportSection("Latest diagnosis" + (diag.label.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") + ", " + SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(diag.createdAt)),
                findings.flatMap { f -> listOf("${f.title}", "   Cause: ${anon.scrub(f.cause, diag.ssid)}", "   Fix: ${anon.scrub(f.fix, diag.ssid)}").map { anon.scrub(it, diag.ssid) } }
                    .ifEmpty { listOf("No details stored.") }))
        }
        add(ReportSection("About these numbers", listOf(
            "Estimates, not lab measurements: phone signal readings are whole dB with 3-5 dB of noise. Areas far from a reading are modelled.",
            if (anon.hide) "Network addresses are hashed with a one-time salt and names are left out; two reports cannot be matched to each other."
            else "This report contains network names and addresses (BSSIDs), which are location data. Share it only with people you trust."
        )))
    }
}
