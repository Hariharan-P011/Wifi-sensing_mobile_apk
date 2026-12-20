package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.heatmap.WallModel
import com.example.wifisensemobile.heatmap.ResidualKriging
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.log10
import kotlin.math.max

class WallModelTest {
    private val room = Room(10.0, 8.0)
    private val hotspot = Point2(1.0, 4.0)
    private val brick = Wall(4.0, 0.0, 4.0, 8.0, WallMaterial.BRICK)        // prior 8
    private val drywall = Wall(7.0, 0.0, 7.0, 8.0, WallMaterial.DRYWALL)    // prior 3
    private val truth = mapOf(brick to 12.0, drywall to 6.0)

    private fun truthAt(p: Point2, p0: Double, n: Double, walls: Map<Wall, Double>, hs: Point2 = hotspot) =
        p0 - 10 * n * log10(max(hs.distanceTo(p), 0.5)) - walls.entries.sumOf { (w, l) -> if (w.crossedBy(hs, p)) l else 0.0 }

    private fun grid(noise: Double, walls: Map<Wall, Double>, seed: Long = 1) : List<SurveyPoint> {
        val rnd = Random(seed)
        return listOf(1.5, 2.5, 3.5, 5.0, 6.0, 7.5, 8.5, 9.5).flatMap { x ->
            listOf(1.0, 3.0, 5.0, 7.0).map { y ->
                val p = Point2(x, y)
                SurveyPoint(x, y, truthAt(p, -35.0, 3.0, walls) + rnd.nextGaussian() * noise)
            }
        }
    }

    @Test fun recoversWallLossesFromNoisyData() {
        val fit = WallModel.fit(hotspot, grid(1.0, truth), listOf(brick, drywall))
        assertTrue(fit.walls.all { it.hasData })
        assertEquals(12.0, fit.walls[0].loss, 2.0)
        assertEquals(6.0, fit.walls[1].loss, 2.0)
        assertEquals(3.0, fit.exponent, 0.4)
        assertEquals(-35.0, fit.p0, 3.0)
        assertTrue(fit.rmse < 2.0)
    }

    @Test fun wallCrossedByEveryReadingKeepsItsPrior() {
        // hotspot right next to a wall: every line to every reading crosses it, nothing to compare against
        val hs = Point2(0.2, 4.0)
        val w = Wall(0.5, 0.0, 0.5, 8.0, WallMaterial.CONCRETE)
        val pts = grid(0.5, emptyMap()).map { SurveyPoint(it.x, it.y, truthAt(it.pos, -35.0, 3.0, mapOf(w to 20.0), hs)) }
        val fit = WallModel.fit(hs, pts, listOf(w))
        assertFalse(fit.walls[0].hasData)
        assertEquals(WallMaterial.CONCRETE.priorDb, fit.walls[0].loss, 0.0)
    }

    @Test fun wallNobodyCrossesKeepsItsPrior() {
        val corner = Wall(9.0, 7.0, 9.8, 7.0, WallMaterial.METAL)
        val fit = WallModel.fit(hotspot, grid(1.0, truth), listOf(brick, drywall, corner))
        assertFalse(fit.walls[2].hasData)
        assertEquals(20.0, fit.walls[2].loss, 0.0)
    }

    @Test fun lossIsClampedTo25() {
        val pts = grid(0.0, mapOf(brick to 40.0))
        val fit = WallModel.fit(hotspot, pts, listOf(brick))
        assertEquals(25.0, fit.walls[0].loss, 1e-9)
    }

    @Test fun perfectModelHasNearZeroLeaveOneOut() {
        val exact = mapOf(brick to 8.0, drywall to 3.0)              // equal to the priors
        val pts = grid(0.0, exact)
        val m = WallModel.build(room, hotspot, pts, listOf(brick, drywall))
        assertTrue(m.fit.rmse < 0.1)
        assertNotNull(m.fit.looRmse)
        assertTrue("loo ${m.fit.looRmse}", m.fit.looRmse!! < 0.5)
    }

    @Test fun noisyDataGivesLargerLeaveOneOutThanTrainingError() {
        val m = WallModel.build(room, hotspot, grid(3.0, truth), listOf(brick, drywall))
        assertTrue(m.fit.looRmse!! >= m.fit.rmse)
    }

    @Test fun noWallsKeepsTheOldTrendAndKrigingPassesThroughReadings() {
        val pts = grid(1.0, emptyMap())
        val old = HeatmapModel.fit(hotspot, pts)
        val m = WallModel.build(room, hotspot, pts, emptyList())
        assertEquals(old.p0, m.fit.p0, 1e-9); assertEquals(old.exponent, m.fit.exponent, 1e-9)
        val k = ResidualKriging(hotspot, m.fit, pts)
        for (p in pts.take(10)) assertEquals(p.rssi, k.at(p.pos).value, 0.5)
        assertEquals(m.grid.values.size, m.uncertainty!!.values.size)
    }

    @Test fun wallsLowerThePredictionBehindThem() {
        val pts = grid(0.5, truth)
        val m = WallModel.build(room, hotspot, pts, listOf(brick, drywall))
        val before = m.grid.at((3.5 / m.grid.cellM).toInt(), (4.0 / m.grid.cellM).toInt())
        val behind = m.grid.at((8.5 / m.grid.cellM).toInt(), (4.0 / m.grid.cellM).toInt())   // past both walls
        assertTrue(before > behind)
    }
}
