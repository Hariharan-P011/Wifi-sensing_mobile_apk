package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.ReadingStatistics
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import java.util.Base64
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * NTP-style offset of the host's clock from ours. Each ping/pong gives one estimate; the one with the smallest round trip
 * is the least distorted by queueing, so it wins. Needs [MIN_SAMPLES] before it is trusted.
 */
class ClockSync {
    private var bestRtt = Long.MAX_VALUE
    private var offset = 0.0
    var samples = 0; private set
    val ready: Boolean get() = samples >= MIN_SAMPLES
    /** Add to a local time to get host time. */
    val offsetMs: Double get() = offset

    /** [t0] local send time, [hostTime] the host's clock when it answered, [t3] local receive time. */
    fun add(t0: Long, hostTime: Long, t3: Long) {
        val rtt = t3 - t0
        if (rtt < 0) return
        samples++
        if (rtt < bestRtt) { bestRtt = rtt; offset = hostTime - (t0 + t3) / 2.0 }
    }

    /** A first guess from one one-way time (no round trip known); replaced by the first real ping. */
    fun seed(local: Long, hostTime: Long) { if (samples == 0) offset = (hostTime - local).toDouble() }

    fun toHost(local: Long): Long = (local + offset).toLong()

    companion object { const val MIN_SAMPLES = 5 }
}

data class CalibrationResult(val offsetDb: Double, val buckets: Int, val spreadDb: Double)

/** Per-device dB offset against the host: both phones sampled the same AP side by side. */
object Calibration {
    const val BUCKET_MS = 1000L
    const val MIN_BUCKETS = 5

    private fun perBucket(s: List<CalSample>) = s.groupBy { it.hostTimeMs / BUCKET_MS }.mapValues { ReadingStatistics.median(it.value.map { v -> v.rssi }) }

    /** median(device - host) over one-second windows both phones have; null when fewer than [MIN_BUCKETS] windows overlap. */
    fun offset(host: List<CalSample>, device: List<CalSample>): CalibrationResult? {
        val h = perBucket(host); val d = perBucket(device)
        val diffs = d.keys.intersect(h.keys).map { d.getValue(it) - h.getValue(it) }
        if (diffs.size < MIN_BUCKETS) return null
        val med = ReadingStatistics.median(diffs)
        return CalibrationResult(med, diffs.size, ReadingStatistics.median(diffs.map { kotlin.math.abs(it - med) }))
    }
}

/** Offsets remembered per phone model, so a phone of a known model starts with a sensible guess (measured offsets replace it). */
class CalibrationBook(initial: Map<String, Double> = emptyMap()) {
    private val offsets = HashMap(initial)
    fun prior(model: String): Double? = offsets[model]
    fun record(model: String, offsetDb: Double) { offsets[model] = offsetDb }
    fun snapshot(): Map<String, Double> = offsets.toMap()
}

data class AnchorSeries(val deviceId: String, val pos: Point2, val count: Int, val min: Double, val median: Double, val max: Double) {
    /** Signal at a fixed spot that swings more than 6 dB (people, doors, interference). */
    val fluctuating: Boolean get() = max - min > Merge.FLUCTUATING_DB
}

data class MergeResult(val points: List<SurveyPoint>, val anchors: List<AnchorSeries>, val duplicates: Int)

/** Turns every received [Sample] into survey points. Raw samples are kept by the host, so redoing the calibration re-corrects everything. */
object Merge {
    const val CLUSTER_M = 0.5
    const val FLUCTUATING_DB = 6.0

    /** The wire form ("5") back to the survey's label ("5 GHz"). */
    private fun bandLabel(b: String) = if (b.isBlank()) null else "$b GHz"

    fun merge(samples: List<Sample>, offsetDb: (String) -> Double, isAnchor: (String) -> Boolean, sessionId: String?): MergeResult {
        val unique = samples.distinctBy { it.id }
        val dup = samples.size - unique.size
        val points = ArrayList<SurveyPoint>(); val anchors = ArrayList<AnchorSeries>()
        val (anch, roam) = unique.partition { isAnchor(it.deviceId) }

        // anchors: one time series per device and 0.5 m cell
        for (g in anch.groupBy { Triple(it.deviceId, (it.x / CLUSTER_M).roundToInt(), (it.y / CLUSTER_M).roundToInt()) }.values) {
            val v = g.map { it.rssiMedian - offsetDb(it.deviceId) }
            val med = ReadingStatistics.median(v)
            val pos = Point2(g.map { it.x }.average(), g.map { it.y }.average())
            anchors += AnchorSeries(g[0].deviceId, pos, g.size, v.min(), med, v.max())
            val sd = if (v.size < 2) 0.0 else sqrt(v.sumOf { (it - v.average()) * (it - v.average()) } / (v.size - 1))
            points += SurveyPoint(pos.x, pos.y, med, sd, g.sumOf { it.sampleCount }, g[0].source, g[0].bssid.ifBlank { null }, bandLabel(g[0].band),
                deviceId = g[0].deviceId, sessionId = sessionId)
        }

        // roamers: greedy clusters within 0.5 m, readings weighted by 1 / (stdDev^2 + 1)
        val clusters = ArrayList<MutableList<Sample>>()
        for (s in roam) {
            val c = clusters.firstOrNull { cl -> cl.any { Point2(it.x, it.y).distanceTo(Point2(s.x, s.y)) <= CLUSTER_M } }
            if (c != null) c += s else clusters += mutableListOf(s)
        }
        for (c in clusters) {
            val w = c.map { 1.0 / (it.stdDev * it.stdDev + 1.0) }
            val sw = w.sum()
            val vals = c.map { it.rssiMedian - offsetDb(it.deviceId) }
            val mean = vals.indices.sumOf { w[it] * vals[it] } / sw
            val between = vals.indices.sumOf { w[it] * (vals[it] - mean) * (vals[it] - mean) } / sw
            val within = c.indices.sumOf { w[it] * c[it].stdDev * c[it].stdDev } / sw
            val best = c[w.indices.maxByOrNull { w[it] }!!]
            val z = c.mapNotNull { it.z }.let { if (it.isEmpty()) null else it.average() }
            points += SurveyPoint(
                c.indices.sumOf { w[it] * c[it].x } / sw, c.indices.sumOf { w[it] * c[it].y } / sw, mean, sqrt(between + within), c.sumOf { it.sampleCount },
                best.source, best.bssid.ifBlank { null }, bandLabel(best.band), z = z, deviceId = best.deviceId, sessionId = sessionId
            )
        }
        return MergeResult(points, anchors, dup)
    }
}

/** The host's map in coarse form for helpers: one byte per cell, see [MapPreview]. */
object PreviewMap {
    private const val MAX_CELLS = 32

    fun build(room: Room, hotspot: Point2, points: List<SurveyPoint>): MapPreview? {
        if (points.size < HeatmapModel.MIN_POINTS_FOR_MAP) return null
        val g = HeatmapModel.grid(room, hotspot, points, MAX_CELLS)
        val b = ByteArray(g.values.size) { (min(120.0, max(0.0, g.values[it] + 120.0))).roundToInt().toByte() }
        return MapPreview(g.cols, g.rows, g.cellM, Base64.getEncoder().encodeToString(b))
    }

    /** Row-major dBm, null where there is no value. */
    fun values(p: MapPreview): List<Double?> = Base64.getDecoder().decode(p.data).map { val v = it.toInt() and 255; if (v > 120) null else v - 120.0 }
}
