package com.example.wifisensemobile.signal

import com.example.wifisensemobile.model.WifiNetwork
import kotlin.math.abs

data class SignalReading(
    val average: Double,
    val baseline: Double?,
    val difference: Double?,
    val consecutiveThresholdHits: Int,
    val possibleChange: Boolean,
    val sampleCount: Int
)

class SignalAnalyzer(
    private val windowSize: Int = 5,
    private val thresholdDb: Double = 5.0,
    private val requiredHits: Int = 3
) {
    private val samples = mutableMapOf<String, ArrayDeque<Int>>()
    private val baselines = mutableMapOf<String, Double>()
    private val hitCounts = mutableMapOf<String, Int>()

    fun add(network: WifiNetwork): SignalReading {
        val queue = samples.getOrPut(network.bssid) { ArrayDeque() }
        queue.addLast(network.rssi)
        while (queue.size > windowSize) queue.removeFirst()

        val average = queue.average()
        val baseline = baselines[network.bssid]
        val difference = baseline?.let { average - it }
        val hits = if (difference != null && abs(difference) >= thresholdDb) {
            (hitCounts[network.bssid] ?: 0) + 1
        } else {
            0
        }
        hitCounts[network.bssid] = hits
        return SignalReading(
            average, baseline, difference, hits, hits >= requiredHits, queue.size
        )
    }

    fun setBaseline(currentNetworks: List<WifiNetwork>) {
        currentNetworks.forEach { network ->
            val queue = samples[network.bssid]
            baselines[network.bssid] =
                if (queue.isNullOrEmpty()) network.rssi.toDouble() else queue.average()
            hitCounts[network.bssid] = 0
        }
    }

    fun current(network: WifiNetwork): SignalReading {
        val queue = samples[network.bssid]
        if (queue.isNullOrEmpty()) return add(network)
        val avg = queue.average()
        val baseline = baselines[network.bssid]
        val diff = baseline?.let { avg - it }
        val hits = hitCounts[network.bssid] ?: 0
        return SignalReading(avg, baseline, diff, hits, hits >= requiredHits, queue.size)
    }
}
