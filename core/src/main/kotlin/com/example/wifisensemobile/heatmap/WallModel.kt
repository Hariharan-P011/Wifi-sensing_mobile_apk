package com.example.wifisensemobile.heatmap

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** A wall with its fitted loss. [hasData] is false when no reading was taken on both sides, so [loss] is just the prior. */
data class FittedWall(val wall: Wall, val loss: Double, val hasData: Boolean)

/** An obstacle with its attenuation in dB per metre inside it. [hasData] is false when [dbPerM] is just the material prior. */
data class FittedVolume(val volume: Volume, val dbPerM: Double, val hasData: Boolean) {
    fun loss(from: Point2, to: Point2): Double =
        volume.pass(from, to).let { if (it.chordM > 0.0 || it.edges > 0) Volume.SURFACE_DB * it.edges + dbPerM * it.chordM else 0.0 }
}

/**
 * RSSI(at) = p0 - 10 * exponent * log10(max(d, 0.5)) - sum of the losses of the walls the line hotspot -> at crosses.
 * [rmse] is the model's error at the measured points; [looRmse] is the leave-one-out error of the whole map
 * (model + residual interpolation), null with fewer than 3 readings.
 */
data class WallFit(
    val p0: Double,
    val exponent: Double,
    val dataDriven: Boolean,
    val walls: List<FittedWall>,
    val rmse: Double,
    val looRmse: Double? = null,
    val volumes: List<FittedVolume> = emptyList()
) {
    fun predict(hotspot: Point2, at: Point2): Double =
        p0 - 10.0 * exponent * log10(max(hotspot.distanceTo(at), MIN_DIST)) -
            walls.sumOf { if (it.wall.crossedBy(hotspot, at)) it.loss else 0.0 } -
            volumes.sumOf { it.loss(hotspot, at) }

    private companion object { const val MIN_DIST = 0.5 }
}

/** [uncertainty] is the kriging standard deviation (dB) per cell, on the same grid as [grid]. */
data class MapModel(val grid: HeatGrid, val fit: WallFit, val uncertainty: HeatGrid? = null)

/**
 * Wall-aware version of [HeatmapModel]. With no walls or obstacles it reproduces the old model exactly. With walls it fits
 * p0, the exponent and each wall's loss (and each obstacle's dB per metre, only from [MIN_POINTS_FOR_DB_PER_M] readings on)
 * by regularised least squares (exponent pulled toward 3.0, each loss toward
 * its material prior), clamps them (exponent 1.6-5, loss 0-25 dB) and refits with the clamped values fixed.
 * A wall that is not crossed by some readings and missed by others cannot be measured, so it keeps its prior.
 */
object WallModel {
    const val MAX_LOSS = 25.0
    const val LOO_WEAK_DB = 6.0
    private const val EXPONENT_PRIOR_WEIGHT = 10.0
    private const val LOSS_PRIOR_WEIGHT = 0.5
    private const val VOLUME_PRIOR_WEIGHT = 0.1            // dB/m, whose regressor (metres inside) is about 0.5, so weaker than a wall's
    private const val MAX_DB_PER_M = 120.0
    private const val MIN_CHORD_M = 0.02                   // shorter than this inside counts as "not through" the obstacle
    const val MIN_POINTS_FOR_DB_PER_M = 10

    fun fit(hotspot: Point2, points: List<SurveyPoint>, walls: List<Wall>, volumes: List<Volume> = emptyList()): WallFit {
        require(points.isNotEmpty()) { "need at least one reading" }
        if (walls.isEmpty() && volumes.isEmpty()) {
            val f = HeatmapModel.fit(hotspot, points)
            return finish(hotspot, points, WallFit(f.p0, f.exponent, f.dataDriven, emptyList(), 0.0))
        }
        val a = points.map { 10.0 * log10(max(hotspot.distanceTo(it.pos), 0.5)) }
        // One unknown per wall (loss in dB, regressor 1 when crossed) and per obstacle (dB/m, regressor = metres inside).
        val nW = walls.size
        val terms = nW + volumes.size
        val reg = Array(terms) { DoubleArray(points.size) }
        val surface = DoubleArray(points.size)                 // known edge losses of obstacles
        for (i in points.indices) {
            walls.forEachIndexed { w, wall -> if (wall.crossedBy(hotspot, points[i].pos)) reg[w][i] = 1.0 }
            volumes.forEachIndexed { v, vol -> vol.pass(hotspot, points[i].pos).let { reg[nW + v][i] = it.chordM; surface[i] += Volume.SURFACE_DB * it.edges } }
        }
        fun inside(j: Int, i: Int) = reg[j][i] > (if (j < nW) 0.0 else MIN_CHORD_M)
        // dB/m of an obstacle is refined only with enough readings; fewer keep the material prior.
        val hasData = (0 until terms).map { j -> points.indices.any { inside(j, it) } && points.indices.any { !inside(j, it) } && (j < nW || points.size >= MIN_POINTS_FOR_DB_PER_M) }
        val priors = walls.map { it.material.priorDb } + volumes.map { it.material.obstacleDbPerM }
        val maxes = List(nW) { MAX_LOSS } + List(volumes.size) { MAX_DB_PER_M }
        val weights = List(nW) { LOSS_PRIOR_WEIGHT } + List(volumes.size) { VOLUME_PRIOR_WEIGHT }
        val loss = priors.toMutableList()
        val fixed = BooleanArray(terms) { !hasData[it] }
        var nFixed: Double? = null
        var n = HeatmapModel.DEFAULT_EXPONENT
        var p0 = 0.0
        for (iter in 0..terms + 1) {
            val free = (0 until terms).filter { !fixed[it] }
            val cols = 1 + (if (nFixed == null) 1 else 0) + free.size
            val ata = Array(cols) { DoubleArray(cols) }
            val atb = DoubleArray(cols)
            for (i in points.indices) {
                var t = points[i].rssi + surface[i]
                nFixed?.let { t += it * a[i] }
                for (j in 0 until terms) if (fixed[j]) t += loss[j] * reg[j][i]
                val x = DoubleArray(cols)
                var c = 0
                x[c++] = 1.0
                if (nFixed == null) x[c++] = -a[i]
                for (j in free) x[c++] = -reg[j][i]
                for (r in 0 until cols) { atb[r] += x[r] * t; for (q in 0 until cols) ata[r][q] += x[r] * x[q] }
            }
            var c = 1
            if (nFixed == null) { ata[c][c] += EXPONENT_PRIOR_WEIGHT; atb[c] += EXPONENT_PRIOR_WEIGHT * HeatmapModel.DEFAULT_EXPONENT; c++ }
            for (j in free) { ata[c][c] += weights[j]; atb[c] += weights[j] * priors[j]; c++ }
            val theta = solve(ata, atb)
            p0 = theta[0]
            c = 1
            n = if (nFixed == null) theta[c++] else nFixed
            for (j in free) loss[j] = theta[c++]
            var changed = false
            if (nFixed == null && n !in HeatmapModel.MIN_EXPONENT..HeatmapModel.MAX_EXPONENT) {
                n = n.coerceIn(HeatmapModel.MIN_EXPONENT, HeatmapModel.MAX_EXPONENT); nFixed = n; changed = true
            }
            for (j in free) if (loss[j] !in 0.0..maxes[j]) { loss[j] = loss[j].coerceIn(0.0, maxes[j]); fixed[j] = true; changed = true }
            if (!changed) break
        }
        val dataDriven = points.size >= 2 && a.average().let { m -> a.sumOf { (it - m) * (it - m) } / a.size > 0.25 }
        val fitted = walls.indices.map { FittedWall(walls[it], loss[it], hasData[it]) }
        val fittedVolumes = volumes.indices.map { FittedVolume(volumes[it], loss[nW + it], hasData[nW + it]) }
        return finish(hotspot, points, WallFit(p0.coerceIn(-70.0, -20.0), n, dataDriven, fitted, 0.0, volumes = fittedVolumes))
    }

    private fun finish(hotspot: Point2, points: List<SurveyPoint>, f: WallFit): WallFit {
        val rmse = sqrt(points.sumOf { val e = it.rssi - f.predict(hotspot, it.pos); e * e } / points.size)
        return f.copy(rmse = rmse)
    }

    fun estimate(at: Point2, room: Room, hotspot: Point2, points: List<SurveyPoint>, fit: WallFit): Double {
        val base = fit.predict(hotspot, at)
        var num = 0.0
        var den = 1.0 / sq(0.35 * room.diagonal)       // pull back to the pure model far from any reading
        for (p in points) {
            val w = 1.0 / (sq(at.distanceTo(p.pos)) + 0.05)
            num += w * (p.rssi - fit.predict(hotspot, p.pos))
            den += w
        }
        return (base + num / den).coerceIn(HeatmapModel.FLOOR_RSSI, HeatmapModel.CEIL_RSSI)
    }

    /**
     * Leave-one-out error of the map: refit without each reading and predict it (wall fit + kriged residuals).
     * Null with fewer than 3 readings. With many readings a spread-out subset of 40 is held out in turn, to keep this fast.
     */
    fun leaveOneOutRmse(room: Room, hotspot: Point2, points: List<SurveyPoint>, walls: List<Wall>, volumes: List<Volume> = emptyList()): Double? {
        if (points.size < 3) return null
        val step = maxOf(1, points.size / 40)
        val held = points.indices.filter { it % step == 0 }
        var sum = 0.0
        for (i in held) {
            val rest = points.filterIndexed { j, _ -> j != i }
            val e = points[i].rssi - ResidualKriging(hotspot, fit(hotspot, rest, walls, volumes), rest).at(points[i].pos).value
            sum += e * e
        }
        return sqrt(sum / held.size)
    }

    fun build(room: Room, hotspot: Point2, points: List<SurveyPoint>, walls: List<Wall>, maxCells: Int = 64, volumes: List<Volume> = emptyList()): MapModel {
        val fit = fit(hotspot, points, walls, volumes).copy(looRmse = leaveOneOutRmse(room, hotspot, points, walls, volumes))
        val krig = ResidualKriging(hotspot, fit, points)
        val cell = max(room.widthM, room.lengthM) / maxCells
        val cols = ceil(room.widthM / cell).toInt().coerceAtLeast(1)
        val rows = ceil(room.lengthM / cell).toInt().coerceAtLeast(1)
        val values = DoubleArray(cols * rows)
        val sds = DoubleArray(cols * rows)
        for (r in 0 until rows) for (c in 0 until cols) {
            val p = Point2(((c + 0.5) * cell).coerceAtMost(room.widthM), ((r + 0.5) * cell).coerceAtMost(room.lengthM))
            val e = krig.at(p)
            values[r * cols + c] = e.value; sds[r * cols + c] = e.sd
        }
        return MapModel(HeatGrid(cols, rows, cell, values), fit, HeatGrid(cols, rows, cell, sds))
    }

    /** Gaussian elimination with partial pivoting; the ridge terms keep the system well-posed. */
    private fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray {
        val n = b.size
        for (col in 0 until n) {
            val piv = (col until n).maxBy { abs(a[it][col]) }
            a[col] = a[piv].also { a[piv] = a[col] }
            b[col] = b[piv].also { b[piv] = b[col] }
            if (abs(a[col][col]) < 1e-12) continue
            for (r in col + 1 until n) {
                val f = a[r][col] / a[col][col]
                for (q in col until n) a[r][q] -= f * a[col][q]
                b[r] -= f * b[col]
            }
        }
        val x = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var s = b[r]
            for (q in r + 1 until n) s -= a[r][q] * x[q]
            x[r] = if (abs(a[r][r]) < 1e-12) 0.0 else s / a[r][r]
        }
        return x
    }

    private fun sq(v: Double) = v * v
}
