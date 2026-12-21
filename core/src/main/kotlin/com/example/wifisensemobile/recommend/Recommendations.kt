package com.example.wifisensemobile.recommend

import com.example.wifisensemobile.congestion.ChannelRecommendation
import com.example.wifisensemobile.congestion.CongestionAnalyzer
import com.example.wifisensemobile.heatmap.ApMap
import com.example.wifisensemobile.heatmap.ApMaps
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.model.frequencyToChannel
import com.example.wifisensemobile.plan.Guidance
import com.example.wifisensemobile.plan.Plan

/** Coverage of a candidate AP position, simulated with the fitted model: % of the plan at or above -67 dBm and the mean RSSI. */
data class Coverage(val pctAbove67: Int, val meanRssi: Double)

/** [best] equals the current position when nothing on the grid does better. */
data class PlacementAdvice(val current: Coverage, val best: Point2, val bestCoverage: Coverage, val moved: Boolean) {
    val gainPct: Int get() = bestCoverage.pctAbove67 - current.pctAbove67
    val message: String get() = if (!moved) "No change needed: moving the access point would not help noticeably (${current.pctAbove67}% of the area at -67 dBm or better)."
    else "Move the access point to about (${"%.1f".format(best.x)}, ${"%.1f".format(best.y)}) m: predicted ${bestCoverage.pctAbove67}% of the area at -67 dBm or better, up from ${current.pctAbove67}%."
}

data class BandAdvice(val pct24: Int, val pct5: Int, val message: String)

data class Report(val placement: PlacementAdvice?, val channels: List<ChannelRecommendation>, val band: BandAdvice?)

object Recommendations {
    private const val EVAL_M = 0.5
    private const val CANDIDATE_STEP = 2          // every second 0.5 m standing cell = a 1 m candidate grid
    private const val GOOD_DBM = -67.0
    private const val BAND_GAP_PCT = 15
    /** A move is only worth recommending when it lifts the good-area share by at least this many points. */
    const val MIN_GAIN_PCT = 5
    private const val BAND_DBM = -70.0

    internal fun cellsOf(plan: Plan): List<Point2> {
        val b = plan.bounds() ?: return emptyList()
        val out = ArrayList<Point2>()
        var y = EVAL_M / 2
        while (y < b.lengthM) { var x = EVAL_M / 2; while (x < b.widthM) { Point2(x, y).let { if (plan.contains(it)) out += it }; x += EVAL_M }; y += EVAL_M }
        return out
    }

    private fun coverage(fit: WallFit, at: Point2, cells: List<Point2>): Coverage {
        var good = 0; var sum = 0.0
        for (c in cells) { val v = fit.predict(at, c); sum += v; if (v >= GOOD_DBM) good++ }
        return Coverage(Math.round(100.0 * good / cells.size).toInt(), sum / cells.size)
    }

    /**
     * Simulates the surveyed AP at candidate positions (a 1 m grid inside rooms, outside obstacles) with the fitted path-loss
     * exponent, P0 and wall losses, and scores each by the share of the plan at or above -67 dBm (mean RSSI breaks ties).
     * Compared with the current position under the same model (so the gain is model against model, not model against readings).
     */
    fun placement(plan: Plan, hotspot: Point2, fit: WallFit): PlacementAdvice? {
        val cells = cellsOf(plan).ifEmpty { return null }
        val current = coverage(fit, hotspot, cells)
        val candidates = Guidance.standingCells(plan).filter { p ->
            (p.x / Guidance.CELL_M).toInt() % CANDIDATE_STEP == 0 && (p.y / Guidance.CELL_M).toInt() % CANDIDATE_STEP == 0
        }
        var best = hotspot; var bestCov = current
        for (c in candidates) {
            val cov = coverage(fit, c, cells)
            if (cov.pctAbove67 > bestCov.pctAbove67 || (cov.pctAbove67 == bestCov.pctAbove67 && cov.meanRssi > bestCov.meanRssi + 0.05)) { best = c; bestCov = cov }
        }
        val moved = best != hotspot && bestCov.pctAbove67 - current.pctAbove67 >= MIN_GAIN_PCT
        return if (moved) PlacementAdvice(current, best, bestCov, true) else PlacementAdvice(current, hotspot, current, false)
    }

    /**
     * Best 2.4 GHz (1/6/11) and 5 GHz (non-DFS first) channel, from the APs heard during this survey only (strongest reading of each).
     * Readings saved before the channel was recorded have no frequency and are skipped; with none left the list is empty.
     */
    fun channels(points: List<SurveyPoint>, hotspotBssid: String): List<ChannelRecommendation> {
        val seen = points.flatMap { it.aps }.filter { it.frequencyMhz > 0 }.groupBy { it.bssid.lowercase() }
            .map { (_, l) -> l.maxBy { it.rssi } }
        if (seen.isEmpty()) return emptyList()
        val nets = seen.map { WifiNetwork(it.ssid, it.bssid, it.rssi, it.frequencyMhz, frequencyToChannel(it.frequencyMhz), "", it.widthMhz, it.frequencyMhz) }
        val mine = nets.firstOrNull { it.bssid.equals(hotspotBssid, true) }
        return listOf(Band.GHZ_2_4, Band.GHZ_5).mapNotNull { band ->
            CongestionAnalyzer.recommend(CongestionAnalyzer.analyze(nets, band, setOfNotNull(mine?.bssid)), mine?.takeIf { it.band == band }?.channel)
        }
    }

    /**
     * Compares what the best AP heard in each band covers (share of the plan at -70 dBm or better) and, when one band is
     * clearly weaker, says where to use which. Null when only one band was heard or the bands are within 15 points.
     */
    fun bandAdvice(plan: Plan, maps: List<ApMap>, fit: WallFit?): BandAdvice? {
        fun pct(label: String): Int? {
            val best = ApMaps.best(maps.filter { it.band == label }) ?: return null
            val g = best.grid
            var n = 0; var ok = 0
            for (r in 0 until g.rows) for (c in 0 until g.cols) {
                if (!plan.contains(Point2((c + 0.5) * g.cellM, (r + 0.5) * g.cellM))) continue
                n++; if (g.at(c, r) >= BAND_DBM) ok++
            }
            return if (n == 0) null else Math.round(100.0 * ok / n).toInt()
        }
        val p24 = pct(Band.GHZ_2_4.label) ?: return null
        val p5 = pct(Band.GHZ_5.label) ?: return null
        if (kotlin.math.abs(p24 - p5) < BAND_GAP_PCT) return null
        val wall = fit?.walls?.filter { it.hasData }?.maxByOrNull { it.loss }?.takeIf { it.loss >= 6.0 }
        val why = wall?.let { " The ${it.wall.material.label.lowercase()} wall costs about ${Math.round(it.loss)} dB, and 5 GHz loses more than 2.4 GHz through walls." }.orEmpty()
        val msg = if (p5 < p24) "5 GHz reaches ${p5}% of the area at -70 dBm or better, 2.4 GHz reaches ${p24}%. Use 2.4 GHz in the far part of the plan, or add a 5 GHz access point there.$why"
        else "2.4 GHz reaches ${p24}% of the area at -70 dBm or better, 5 GHz reaches ${p5}%. Prefer 5 GHz where it is strong: it is usually faster and less crowded."
        return BandAdvice(p24, p5, msg)
    }

    fun build(plan: Plan, hotspot: Point2, hotspotBssid: String, points: List<SurveyPoint>, fit: WallFit, maps: List<ApMap>) =
        Report(placement(plan, hotspot, fit), channels(points, hotspotBssid), bandAdvice(plan, maps, fit))
}
