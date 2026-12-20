package com.example.wifisensemobile.export

import androidx.compose.ui.graphics.toArgb
import com.example.wifisensemobile.heatmap.HeatColors
import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.heatmap.Interference
import com.example.wifisensemobile.heatmap.LinkSpeed
import com.example.wifisensemobile.ui.hotspotApMap
import com.example.wifisensemobile.ui.interferenceColor
import com.example.wifisensemobile.ui.speedColor
import com.example.wifisensemobile.ui.uncertaintyColor
import com.example.wifisensemobile.viewmodel.LAYER_HOTSPOT
import com.example.wifisensemobile.viewmodel.LAYER_INTERFERENCE
import com.example.wifisensemobile.viewmodel.LAYER_SPEED
import com.example.wifisensemobile.viewmodel.LAYER_UNCERTAINTY
import com.example.wifisensemobile.viewmodel.SurveyUiState

/** One map layer as the report draws it: cells, their colours, and a three-label legend. */
class LayerSpec(
    val id: String, val title: String, val grid: HeatGrid, val color: (Int, Int) -> Int,
    val legendColors: List<Int>, val low: String, val mid: String, val high: String, val note: String
)

/** Layers a report can contain for this survey, in menu order (id to label). The best-AP layer is on screen only. */
fun availableLayers(s: SurveyUiState): List<Pair<String, String>> = buildList {
    if (s.grid == null) return@buildList
    add(LAYER_HOTSPOT to "Signal strength")
    s.uncertainty?.let { add(LAYER_UNCERTAINTY to "Uncertainty") }
    if (Interference.grid(s.hotspotFreq, s.apMaps) != null) add(LAYER_INTERFERENCE to "Channel interference")
    add(LAYER_SPEED to "Expected link speed")
}

fun layerSpec(s: SurveyUiState, id: String): LayerSpec? {
    val grid = s.grid ?: return null
    return when (id) {
        LAYER_UNCERTAINTY -> s.uncertainty?.let { g ->
            LayerSpec(id, "Uncertainty of the estimate", g, { c, r -> uncertaintyColor(g.at(c, r)).toArgb() },
                listOf(uncertaintyColor(0.0), uncertaintyColor(3.0), uncertaintyColor(6.0)).map { it.toArgb() }, "0 dB (measured)", "±3", "±6+ dB (guess)",
                "One standard deviation of the kriging estimate. Zero at the readings, larger away from them.")
        }
        LAYER_INTERFERENCE -> Interference.grid(s.hotspotFreq, s.apMaps)?.let { g ->
            LayerSpec(id, "Channel interference", g, { c, r -> interferenceColor(g.at(c, r)).toArgb() },
                listOf(0.0, 50.0, 100.0).map { interferenceColor(it).toArgb() }, "0 clear", "50", "100 crowded",
                "Overlap of the other access points' channels with the hotspot's channel, weighted by their signal at each spot. Interpolated from the readings.")
        }
        LAYER_SPEED -> {
            val g = LinkSpeed.grid(grid, s.speedStandard, s.speedWidthMhz)
            val top = LinkSpeed.phyMbps(s.speedStandard.maxMcs, s.speedStandard, s.speedWidthMhz)
            LayerSpec(id, "Expected link speed (${s.speedStandard.label}, ${s.speedWidthMhz} MHz)", g, { c, r -> speedColor(g.at(c, r), top).toArgb() },
                listOf(0.0, top / 2, top).map { speedColor(it, top).toArgb() }, "no link", "${(top / 2).toInt()}", "${top.toInt()} Mbps",
                "From the signal alone: 2 spatial streams, short guard interval, no interference. Real downloads are about ${(LinkSpeed.THROUGHPUT_FACTOR * 100).toInt()}% of this.")
        }
        else -> LayerSpec(LAYER_HOTSPOT, "Signal strength", grid, { c, r -> HeatColors.argb(grid.at(c, r)) },
            HeatColors.gradientColors, "-90 dBm weak", "-65", "-40 dBm strong", "Estimated signal of the surveyed access point: wall-aware model plus kriged residuals.")
    }
}

internal fun hotspotBand(s: SurveyUiState): String = hotspotApMap(s)?.band.orEmpty()
