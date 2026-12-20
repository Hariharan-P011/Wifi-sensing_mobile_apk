package com.example.wifisensemobile.heatmap

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Semivariogram: gamma(h) = nugget + (sill - nugget) * shape(h / range), gamma(0) = 0.
 * Exponential or spherical; [range] is where the curve (practically) reaches the sill.
 */
data class Variogram(val nugget: Double, val sill: Double, val range: Double, val spherical: Boolean = false) {
    fun gamma(h: Double): Double {
        if (h <= 0.0) return 0.0
        val u = h / range
        val shape = if (spherical) (if (u >= 1.0) 1.0 else 1.5 * u - 0.5 * u * u * u) else 1.0 - exp(-3.0 * u)
        return nugget + (sill - nugget) * shape
    }

    companion object {
        const val MIN_POINTS_TO_FIT = 6
        private const val MIN_SILL = 1.0

        /** Used with few readings: residuals of a few dB that decorrelate over about 3 m. */
        fun default(variance: Double = 9.0) = Variogram(0.0, max(variance, 4.0), 3.0)

        /** Empirical semivariogram (equal-width bins of pair distances), then a small grid search over model, range, sill and nugget. */
        fun fit(pts: List<Pair<Point2, Double>>): Variogram {
            val n = pts.size
            val mean = if (n == 0) 0.0 else pts.sumOf { it.second } / n
            val variance = if (n < 2) 9.0 else pts.sumOf { (it.second - mean) * (it.second - mean) } / (n - 1)
            if (n < MIN_POINTS_TO_FIT) return default(variance)
            var maxD = 0.0
            for (i in 0 until n) for (j in i + 1 until n) maxD = max(maxD, pts[i].first.distanceTo(pts[j].first))
            if (maxD < 0.5) return default(variance)
            val bins = 8
            val w = maxD / 2 / bins                        // up to half the largest distance, the usual rule
            val sum = DoubleArray(bins); val cnt = IntArray(bins)
            for (i in 0 until n) for (j in i + 1 until n) {
                val b = (pts[i].first.distanceTo(pts[j].first) / w).toInt()
                if (b >= bins) continue
                val d = pts[i].second - pts[j].second
                sum[b] += 0.5 * d * d; cnt[b]++
            }
            val usable = (0 until bins).filter { cnt[it] >= 3 }
            if (usable.size < 3) return default(variance)
            var best: Variogram? = null; var bestErr = Double.MAX_VALUE
            val v = max(variance, MIN_SILL)
            for (spherical in listOf(false, true)) for (rf in listOf(0.15, 0.25, 0.4, 0.6, 0.8, 1.0, 1.5, 2.5)) for (sf in listOf(0.5, 0.75, 1.0, 1.5, 2.0)) for (nf in listOf(0.0, 0.1, 0.25, 0.5)) {
                val cand = Variogram(nf * v * sf, v * sf, max(0.5, maxD * rf), spherical)
                val err = usable.sumOf { b -> val d = sum[b] / cnt[b] - cand.gamma((b + 0.5) * w); cnt[b] * d * d }
                if (err < bestErr) { bestErr = err; best = cand }
            }
            return best ?: default(variance)
        }
    }
}

/** Kriging result at one spot: [value] and its standard deviation [sd] (same unit as the values). */
data class KrigEstimate(val value: Double, val sd: Double)

/**
 * Ordinary kriging. The weights solve the usual (n+1) system once (inverted up front), so each cell then costs n^2.
 * It interpolates exactly at the data points, and the variance is 0 there and grows with distance to about the sill.
 * Points closer than 5 cm are merged (averaged) so the system stays solvable.
 */
class OrdinaryKriging(points: List<Point2>, values: List<Double>, val variogram: Variogram) {
    private val xs: List<Point2>
    private val zs: DoubleArray
    private val inv: Array<DoubleArray>?

    init {
        val merged = ArrayList<Point2>(); val sums = ArrayList<Double>(); val counts = ArrayList<Int>()
        for (i in points.indices) {
            val k = merged.indexOfFirst { it.distanceTo(points[i]) < 0.05 }
            if (k < 0) { merged += points[i]; sums += values[i]; counts += 1 } else { sums[k] = sums[k] + values[i]; counts[k] = counts[k] + 1 }
        }
        xs = merged
        zs = DoubleArray(merged.size) { sums[it] / counts[it] }
        val n = xs.size
        inv = if (n == 0) null else {
            val m = Array(n + 1) { DoubleArray(n + 1) }
            for (i in 0 until n) { for (j in 0 until n) m[i][j] = variogram.gamma(xs[i].distanceTo(xs[j])); m[i][n] = 1.0; m[n][i] = 1.0 }
            invert(m)
        }
    }

    fun at(p: Point2): KrigEstimate {
        val n = xs.size
        val inv = inv ?: return KrigEstimate(0.0, sqrt(variogram.sill))
        val k = DoubleArray(n + 1) { if (it < n) variogram.gamma(xs[it].distanceTo(p)) else 1.0 }
        var est = 0.0; var variance = 0.0
        for (i in 0..n) {
            var w = 0.0
            for (j in 0..n) w += inv[i][j] * k[j]
            if (i < n) { est += w * zs[i]; variance += w * k[i] } else variance += w     // w for i == n is the Lagrange multiplier
        }
        return KrigEstimate(est, sqrt(max(0.0, variance)))
    }

    /** Gauss-Jordan with partial pivoting; a tiny ridge on the diagonal keeps near-duplicate points from blowing up. */
    private fun invert(m: Array<DoubleArray>): Array<DoubleArray> {
        val n = m.size
        val a = Array(n) { r -> DoubleArray(2 * n) { c -> if (c < n) m[r][c] + (if (r == c && r < n - 1) 1e-9 else 0.0) else if (c - n == r) 1.0 else 0.0 } }
        for (col in 0 until n) {
            val piv = (col until n).maxBy { abs(a[it][col]) }
            val t = a[col]; a[col] = a[piv]; a[piv] = t
            val d = a[col][col].let { if (abs(it) < 1e-12) 1e-12 else it }
            for (c in 0 until 2 * n) a[col][c] /= d
            for (r in 0 until n) if (r != col) {
                val f = a[r][col]
                if (f != 0.0) for (c in 0 until 2 * n) a[r][c] -= f * a[col][c]
            }
        }
        return Array(n) { r -> DoubleArray(n) { c -> a[r][n + c] } }
    }
}

/**
 * The wall-aware trend plus kriged residuals: estimate(at) = WallFit.predict(hotspot, at) + OrdinaryKriging(residuals).
 * Walls enter through the trend, so a reading on the far side of a wall shifts the whole far side, not the near side.
 */
class ResidualKriging(val hotspot: Point2, val fit: WallFit, points: List<SurveyPoint>, extra: List<Point2> = emptyList(), variogram: Variogram? = null) {
    private val residuals = points.map { it.pos to it.rssi - fit.predict(hotspot, it.pos) }
    val variogram: Variogram = variogram ?: Variogram.fit(residuals)
    private val kriging = OrdinaryKriging(residuals.map { it.first } + extra, residuals.map { it.second } + extra.map { 0.0 }, this.variogram)

    fun at(p: Point2): KrigEstimate {
        val k = kriging.at(p)
        return KrigEstimate((fit.predict(hotspot, p) + k.value).coerceIn(HeatmapModel.FLOOR_RSSI, HeatmapModel.CEIL_RSSI), k.sd)
    }
}
