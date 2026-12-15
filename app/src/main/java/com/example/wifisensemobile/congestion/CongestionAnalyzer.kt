package com.example.wifisensemobile.congestion

import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

enum class CongestionLevel(val label: String) {
    LOW("Low"), MODERATE("Moderate"), HIGH("High"), SEVERE("Severe")
}

data class ChannelCongestion(
    val channel: Int,
    val band: Band,
    val centerFreqMhz: Int,
    /** Access points whose occupied spectrum overlaps this channel at all. */
    val overlappingAps: Int,
    /** Access points centred on exactly this channel. */
    val coChannelAps: Int,
    /** Sum of (spectral overlap x signal weight). */
    val load: Double,
    /** 0 (empty) .. 100 (saturated). */
    val score: Int,
    val level: CongestionLevel
)

data class ChannelRecommendation(
    val band: Band,
    val best: ChannelCongestion,
    val current: ChannelCongestion?,
    val message: String
)

data class NetworkRank(
    val network: WifiNetwork,
    val signalScore: Int,
    val channelScore: Int,
    val total: Int
)

/**
 * Estimates how crowded each Wi-Fi channel is from the access points visible in a scan.
 *
 * Method: every AP occupies a slice of spectrum (centre +/- width/2). A candidate 20 MHz channel
 * is "loaded" by an AP in proportion to how much of its 20 MHz slice the AP covers, scaled by how
 * strong the AP is (a -40 dBm neighbour hurts far more than a -90 dBm one). The summed load is
 * squashed to 0..100. This is an overlap heuristic, not measured airtime utilisation.
 */
object CongestionAnalyzer {
    private const val CHANNEL_WIDTH = 20.0

    val channels24: List<Int> = (1..13).toList()
    val channels5: List<Int> = listOf(
        36, 40, 44, 48, 52, 56, 60, 64,
        100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144,
        149, 153, 157, 161, 165
    )

    /** Channels worth recommending: non-overlapping 1/6/11, and non-DFS 5 GHz channels. */
    private val preferred24 = setOf(1, 6, 11)
    private val preferred5 = setOf(36, 40, 44, 48, 149, 153, 157, 161)

    fun channelCenterMhz(band: Band, channel: Int): Int = when (band) {
        Band.GHZ_2_4 -> if (channel == 14) 2484 else 2407 + 5 * channel
        Band.GHZ_5 -> 5000 + 5 * channel
        Band.GHZ_6 -> 5950 + 5 * channel
    }

    fun analyze(
        networks: List<WifiNetwork>,
        band: Band,
        excludeBssids: Set<String> = emptySet()
    ): List<ChannelCongestion> {
        val excluded = excludeBssids.map { it.lowercase() }.toSet()
        val aps = networks.filter { it.band == band && it.bssid.lowercase() !in excluded }
        val list = when (band) {
            Band.GHZ_2_4 -> channels24
            Band.GHZ_5 -> channels5
            Band.GHZ_6 -> emptyList()
        }
        return list.map { ch ->
            val center = channelCenterMhz(band, ch)
            var load = 0.0
            var overlapping = 0
            var co = 0
            for (ap in aps) {
                val overlap = spectralOverlap(ap, center)
                if (overlap <= 0.0) continue
                overlapping++
                if (kotlin.math.abs(ap.centerFreqMhz - center) < 3) co++
                load += overlap * signalWeight(ap.rssi)
            }
            val score = (100.0 * (1.0 - exp(-load / 2.5))).toInt().coerceIn(0, 100)
            ChannelCongestion(ch, band, center, overlapping, co, load, score, levelFor(score))
        }
    }

    /** Fraction (0..1) of the candidate channel's 20 MHz slice that [ap] occupies. */
    fun spectralOverlap(ap: WifiNetwork, candidateCenterMhz: Int): Double {
        val apCenter = if (ap.centerFreqMhz > 0) ap.centerFreqMhz else ap.frequencyMhz
        val apHalf = max(ap.channelWidthMhz, 20) / 2.0
        val lo = max(apCenter - apHalf, candidateCenterMhz - CHANNEL_WIDTH / 2)
        val hi = min(apCenter + apHalf, candidateCenterMhz + CHANNEL_WIDTH / 2)
        return ((hi - lo) / CHANNEL_WIDTH).coerceIn(0.0, 1.0)
    }

    /** -40 dBm or louder = 1.0, -95 dBm = 0.05 (never fully ignored). */
    fun signalWeight(rssi: Int): Double = ((rssi + 95) / 55.0).coerceIn(0.05, 1.0)

    fun levelFor(score: Int): CongestionLevel = when {
        score < 25 -> CongestionLevel.LOW
        score < 50 -> CongestionLevel.MODERATE
        score < 75 -> CongestionLevel.HIGH
        else -> CongestionLevel.SEVERE
    }

    /**
     * Pick the quietest channel for the user's own hotspot.
     * [currentChannel] is the channel the hotspot is on now, if known.
     */
    fun recommend(
        congestion: List<ChannelCongestion>,
        currentChannel: Int? = null
    ): ChannelRecommendation? {
        if (congestion.isEmpty()) return null
        val band = congestion.first().band
        val pref = if (band == Band.GHZ_2_4) preferred24 else preferred5
        val pool = congestion.filter { it.channel in pref }.ifEmpty { congestion }
        val best = pool.minWith(compareBy<ChannelCongestion>({ it.score }, { it.load }, { it.channel }))
        val current = congestion.firstOrNull { it.channel == currentChannel }
        val message = when {
            current == null ->
                "Set your hotspot to channel ${best.channel} (${best.level.label.lowercase()} congestion, " +
                    "${best.overlappingAps} overlapping AP${if (best.overlappingAps == 1) "" else "s"})."
            current.channel == best.channel ->
                "Your hotspot is already on the quietest channel (${best.channel})."
            current.score - best.score < 10 ->
                "Channel ${current.channel} is about as quiet as it gets; moving to ${best.channel} would barely help."
            else ->
                "Move your hotspot from channel ${current.channel} (${current.score}/100) " +
                    "to channel ${best.channel} (${best.score}/100)."
        }
        return ChannelRecommendation(band, best, current, message)
    }

    /**
     * Rank visible networks by "which is best to join": 60% signal strength, 40% quietness of its channel.
     */
    fun rankNetworks(
        networks: List<WifiNetwork>,
        all: Map<Band, List<ChannelCongestion>>
    ): List<NetworkRank> =
        networks.filter { it.ssid.isNotBlank() && it.band != Band.GHZ_6 }.map { n ->
            val chScore = all[n.band]?.firstOrNull { it.channel == n.channel }?.score ?: 50
            val sig = (((n.rssi + 90) / 50.0) * 100).toInt().coerceIn(0, 100)
            NetworkRank(n, sig, 100 - chScore, (0.6 * sig + 0.4 * (100 - chScore)).toInt())
        }.sortedByDescending { it.total }
}
