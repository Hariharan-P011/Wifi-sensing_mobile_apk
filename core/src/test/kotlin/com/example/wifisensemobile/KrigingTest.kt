package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.OrdinaryKriging
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.ResidualKriging
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.Variogram
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.heatmap.WallModel
import com.example.wifisensemobile.plan.Guidance
import com.example.wifisensemobile.plan.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class KrigingTest {
    private val field = { p: Point2 -> 3.0 * sin(p.x / 2.0) + 2.0 * sin(p.y / 2.5) }
    private val spots = (0 until 5).flatMap { i -> (0 until 5).map { j -> Point2(0.5 + i * 2.0 + (j % 2) * 0.3, 0.5 + j * 2.0) } }

    @Test fun exactAtDataPointsWithZeroVariance() {
        val k = OrdinaryKriging(spots, spots.map(field), Variogram(0.0, 9.0, 4.0))
        for (p in spots) { val e = k.at(p); assertEquals(field(p), e.value, 1e-4); assertTrue(e.sd < 0.01) }
        val nuggetOnly = OrdinaryKriging(spots, spots.map(field), Variogram(2.0, 9.0, 4.0))   // a nugget does not break exactness
        assertEquals(field(spots[3]), nuggetOnly.at(spots[3]).value, 1e-4)
    }

    @Test fun varianceGrowsWithDistance() {
        val k = OrdinaryKriging(listOf(Point2(0.0, 0.0)), listOf(0.0), Variogram(0.0, 9.0, 4.0))
        val sds = listOf(0.0, 0.5, 1.0, 2.0, 4.0, 8.0).map { k.at(Point2(it, 0.0)).sd }
        for (i in 1 until sds.size) assertTrue("sd must not fall: $sds", sds[i] >= sds[i - 1])
        assertTrue(sds.last() > 2.5)
    }

    @Test fun matchesASmoothFieldBetweenPoints() {
        val data = spots.map { it to field(it) }
        val v = Variogram.fit(data)
        val k = OrdinaryKriging(spots, spots.map(field), v)
        val probes = listOf(Point2(3.1, 4.4), Point2(5.9, 2.2), Point2(7.7, 7.3), Point2(1.2, 8.6))
        for (p in probes) assertEquals(field(p), k.at(p).value, 1.2)
    }

    @Test fun fewPointsFallBackToDefaultVariogram() {
        val v = Variogram.fit(listOf(Point2(0.0, 0.0) to 1.0, Point2(2.0, 0.0) to -1.0))
        assertEquals(3.0, v.range, 0.0); assertTrue(v.sill >= 4.0)
        assertEquals(0.0, OrdinaryKriging(emptyList(), emptyList(), v).at(Point2(1.0, 1.0)).value, 0.0)
    }

    @Test fun duplicatePointsDoNotBreakTheSystem() {
        val k = OrdinaryKriging(listOf(Point2(1.0, 1.0), Point2(1.0, 1.0), Point2(4.0, 1.0)), listOf(1.0, 3.0, 5.0), Variogram.default())
        assertEquals(2.0, k.at(Point2(1.0, 1.0)).value, 1e-3)
    }

    @Test fun wallTrendCarriesTheStepAcrossTheWall() {
        val hotspot = Point2(1.0, 3.0)
        val wall = Wall(5.0, 0.0, 5.0, 6.0, WallMaterial.BRICK)
        val truth = { p: Point2 -> -30.0 - 30.0 * Math.log10(maxOf(hotspot.distanceTo(p), 0.5)) - (if (p.x > 5.0) 10.0 else 0.0) }
        val pts = listOf(Point2(2.0, 1.0), Point2(3.0, 5.0), Point2(4.0, 3.0), Point2(6.0, 1.0), Point2(7.0, 4.0), Point2(8.5, 2.0), Point2(2.5, 3.0), Point2(7.5, 5.5))
            .map { SurveyPoint(it.x, it.y, truth(it)) }
        val fit = WallModel.fit(hotspot, pts, listOf(wall))
        val k = ResidualKriging(hotspot, fit, pts)
        for (p in listOf(Point2(4.5, 2.0), Point2(5.5, 2.0), Point2(6.5, 3.0))) assertTrue("at $p", abs(k.at(p).value - truth(p)) < 3.0)
    }

    @Test fun nextSpotIsWhereTheMapIsLeastCertain() {
        val plan = Plan.rectangle(10.0, 10.0)
        val hotspot = Point2(1.0, 1.0)
        val pts = listOf(Point2(1.5, 1.5), Point2(2.0, 5.0), Point2(5.0, 1.5), Point2(5.0, 5.0)).map { SurveyPoint(it.x, it.y, -50.0 - 3 * it.distanceTo(hotspot)) }
        val next = Guidance.nextSpotByUncertainty(plan, hotspot, pts)!!
        assertTrue("far corner expected, got $next", next.x > 7.0 && next.y > 7.0)
        assertTrue(Guidance.nextSpotByUncertainty(plan, hotspot, pts.take(2)) == null)       // too few readings: caller falls back
        val other = Guidance.nextSpotByUncertainty(plan, hotspot, pts, extra = listOf(next))!!
        assertTrue(other.distanceTo(next) > 2.0)
    }
}
