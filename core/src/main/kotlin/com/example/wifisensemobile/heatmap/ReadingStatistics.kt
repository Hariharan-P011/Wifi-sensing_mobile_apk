package com.example.wifisensemobile.heatmap

import kotlin.math.abs
import kotlin.math.sqrt

/** Result of reducing several RSSI samples to one reading. [count] is the number of samples kept. */
data class ReadingStats(val median: Double, val stdDev: Double, val count: Int, val rejected: Int) {
    /** True when the spread is too wide to trust this point much (drawn faded). */
    val wide: Boolean get() = count >= 2 && stdDev > ReadingStatistics.WIDE_SPREAD_DB
}

object ReadingStatistics {
    /** Android refreshes the connected link's RSSI about once a second, so samples closer together are duplicates. */
    const val DEFAULT_SAMPLES = 5
    const val SAMPLE_INTERVAL_MS = 1100L
    const val WIDE_SPREAD_DB = 4.0
    private const val MAD_LIMIT = 2.0
    /** RSSI comes in 1 dB steps, so MAD is often 0; floor it so +-1 dB is never an "outlier". */
    private const val MIN_MAD = 1.0
    private const val MIN_KEEP = 3

    fun median(v: List<Double>): Double {
        require(v.isNotEmpty()) { "no samples" }
        val s = v.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
    }

    /** Median of the samples after dropping those further than 2 x MAD from it (keeps at least 3). */
    fun summarize(samples: List<Double>): ReadingStats {
        require(samples.isNotEmpty()) { "no samples" }
        val med = median(samples)
        if (samples.size <= MIN_KEEP) return stats(samples, 0)
        val limit = MAD_LIMIT * maxOf(median(samples.map { abs(it - med) }), MIN_MAD)
        val kept = samples.filter { abs(it - med) <= limit }.let { k ->
            if (k.size >= MIN_KEEP) k else samples.sortedBy { abs(it - med) }.take(MIN_KEEP)
        }
        return stats(kept, samples.size - kept.size)
    }

    private fun stats(kept: List<Double>, rejected: Int): ReadingStats {
        val sd = if (kept.size < 2) 0.0 else {
            val mean = kept.average()
            sqrt(kept.sumOf { (it - mean) * (it - mean) } / (kept.size - 1))
        }
        return ReadingStats(median(kept), sd, kept.size, rejected)
    }
}
