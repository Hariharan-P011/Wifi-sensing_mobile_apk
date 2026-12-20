package com.example.wifisensemobile.heatmap

import com.example.wifisensemobile.congestion.CongestionAnalyzer
import com.example.wifisensemobile.model.WifiNetwork
import kotlin.math.exp

/**
 * Channel overlap / interference per cell, from the neighbour APs' interpolated maps ([ApMap]) and the surveyed
 * hotspot's primary channel. Same arithmetic as the Networks tab: each neighbour loads the channel by its spectral overlap
 * ([CongestionAnalyzer.spectralOverlap]) times its signal weight at that cell; the sum is squashed to 0..100.
 * The hotspot's own 20 MHz primary channel is the candidate slice (a wide channel is judged by its primary 20 MHz).
 */
object Interference {
    /** Null when the hotspot's channel is unknown or no neighbour overlaps it. */
    fun grid(hotspotFreqMhz: Int, others: List<ApMap>): HeatGrid? {
        if (hotspotFreqMhz <= 0) return null
        val overlapping = others.filter { it.frequencyMhz > 0 }
            .map { it to CongestionAnalyzer.spectralOverlap(WifiNetwork("", it.bssid, 0, it.frequencyMhz, 0, "", it.widthMhz, it.frequencyMhz), hotspotFreqMhz) }
            .filter { it.second > 0.0 }
        if (overlapping.isEmpty()) return null
        val g = overlapping.first().first.grid
        val v = DoubleArray(g.values.size) { i ->
            val load = overlapping.sumOf { (m, ov) -> ov * CongestionAnalyzer.signalWeight(m.grid.values[i].toInt()) }
            100.0 * (1.0 - exp(-load / 2.5))
        }
        return HeatGrid(g.cols, g.rows, g.cellM, v)
    }
}

enum class WifiStandard(val label: String, val maxMcs: Int, val maxWidthMhz: Int) {
    WIFI4("Wi-Fi 4 (n)", 7, 40), WIFI5("Wi-Fi 5 (ac)", 9, 160), WIFI6("Wi-Fi 6 (ax)", 11, 160)
}

/**
 * Expected link speed from RSSI: strongest MCS whose receiver-sensitivity threshold the signal clears, then its PHY rate.
 * Assumptions (shown to the user): 2 spatial streams, short guard interval (0.4 us for n/ac, 0.8 us for ax), minimum
 * sensitivity per MCS from the 802.11 20 MHz table plus 3 dB per doubling of width, no interference. Real throughput is
 * roughly [THROUGHPUT_FACTOR] of the PHY rate.
 */
object LinkSpeed {
    const val STREAMS = 2
    const val THROUGHPUT_FACTOR = 0.6
    private val minRssi20 = intArrayOf(-82, -79, -77, -74, -70, -66, -65, -64, -59, -57, -54, -52)
    /** Coded bits per subcarrier per stream (bits per symbol x code rate). */
    private val bits = doubleArrayOf(0.5, 1.0, 1.5, 2.0, 3.0, 4.0, 4.5, 5.0, 6.0, 20.0 / 3, 7.5, 25.0 / 3)

    private fun widthSteps(widthMhz: Int) = when { widthMhz >= 160 -> 3; widthMhz >= 80 -> 2; widthMhz >= 40 -> 1; else -> 0 }

    private fun dataSubcarriers(std: WifiStandard, widthMhz: Int): Int {
        val i = widthSteps(widthMhz)
        return if (std == WifiStandard.WIFI6) intArrayOf(234, 468, 980, 1960)[i] else intArrayOf(52, 108, 234, 468)[i]
    }

    /** Highest usable MCS index, or null when the signal is below MCS 0. */
    fun mcsFor(rssi: Double, std: WifiStandard, widthMhz: Int): Int? {
        val w = minOf(widthMhz, std.maxWidthMhz)
        return (std.maxMcs downTo 0).firstOrNull { rssi >= minRssi20[it] + 3 * widthSteps(w) }
    }

    fun phyMbps(mcs: Int, std: WifiStandard, widthMhz: Int, streams: Int = STREAMS): Double {
        val w = minOf(widthMhz, std.maxWidthMhz)
        val symbolUs = if (std == WifiStandard.WIFI6) 13.6 else 3.6
        return dataSubcarriers(std, w) * bits[mcs] * streams / symbolUs
    }

    /** 0 when the signal is too weak for any MCS. */
    fun expectedMbps(rssi: Double, std: WifiStandard, widthMhz: Int): Double =
        mcsFor(rssi, std, widthMhz)?.let { phyMbps(it, std, widthMhz) } ?: 0.0

    fun grid(signal: HeatGrid, std: WifiStandard, widthMhz: Int) =
        HeatGrid(signal.cols, signal.rows, signal.cellM, DoubleArray(signal.values.size) { expectedMbps(signal.values[it], std, widthMhz) })
}

/** Height of a reading above the survey start (AR only): below 0.7 m, 0.7-1.4 m, above 1.4 m. */
enum class HeightBand(val label: String) {
    LOW("Low (<0.7 m)"), MID("Middle (0.7-1.4 m)"), HIGH("High (>1.4 m)");

    companion object {
        fun of(z: Double): HeightBand = if (z < 0.7) LOW else if (z <= 1.4) MID else HIGH

        /** Bands that have readings, only when there are at least two (otherwise nothing to compare, the selector stays hidden). */
        fun available(points: List<SurveyPoint>): List<HeightBand> =
            points.mapNotNull { p -> p.z?.let(::of) }.distinct().sorted().takeIf { it.size >= 2 }.orEmpty()

        fun slice(points: List<SurveyPoint>, band: HeightBand) = points.filter { p -> p.z?.let(::of) == band }
    }
}
