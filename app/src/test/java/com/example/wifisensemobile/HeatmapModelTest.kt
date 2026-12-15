package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.CoverageVerdict
import com.example.wifisensemobile.heatmap.HeatColors
import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10

class HeatmapModelTest {
    private val room = Room(10.0, 12.0)
    private val hotspot = Point2(5.0, 1.0)

    private fun ideal(p: Point2, n: Double = 3.0, p0: Double = -35.0) =
        p0 - 10 * n * log10(maxOf(hotspot.distanceTo(p), 0.5))

    private fun pts(vararg xy: Pair<Double, Double>) =
        xy.map { SurveyPoint(it.first, it.second, ideal(Point2(it.first, it.second))) }

    @Test fun fitRecoversExponent() {
        val p = pts(2.0 to 3.0, 8.0 to 6.0, 5.0 to 11.0)
        val fit = HeatmapModel.fit(hotspot, p)
        assertTrue(fit.dataDriven)
        assertEquals(3.0, fit.exponent, 0.05)
        assertEquals(-35.0, fit.p0, 0.5)
    }

    @Test fun fallsBackWhenAllPointsSameDistance() {
        val p = listOf(
            SurveyPoint(2.0, 1.0, -55.0), SurveyPoint(8.0, 1.0, -57.0), SurveyPoint(5.0, 4.0, -56.0)
        )
        val fit = HeatmapModel.fit(hotspot, p)
        // 3 m, 3 m, 3 m: no distance variety, so the default exponent is used
        assertEquals(HeatmapModel.DEFAULT_EXPONENT, fit.exponent, 1e-9)
    }

    @Test fun exponentIsClamped() {
        val p = listOf(SurveyPoint(5.0, 2.0, -80.0), SurveyPoint(5.0, 6.0, -40.0), SurveyPoint(5.0, 10.0, -35.0))
        val fit = HeatmapModel.fit(hotspot, p)   // farther = stronger: nonsense, must be clamped
        assertEquals(HeatmapModel.MIN_EXPONENT, fit.exponent, 1e-9)
    }

    @Test fun mapPassesThroughMeasuredPoints() {
        val p = listOf(SurveyPoint(2.0, 3.0, -52.0), SurveyPoint(8.0, 6.0, -71.0), SurveyPoint(5.0, 11.0, -66.0))
        val fit = HeatmapModel.fit(hotspot, p)
        p.forEach {
            val est = HeatmapModel.estimate(it.pos, room, hotspot, p, fit)
            assertTrue("est=$est want=${it.rssi}", abs(est - it.rssi) < 0.5)
        }
    }

    @Test fun signalFallsWithDistance() {
        val p = pts(2.0 to 3.0, 8.0 to 6.0, 5.0 to 11.0)
        val g = HeatmapModel.grid(room, hotspot, p)
        assertTrue(g.at(g.cols / 2, 0) > g.at(g.cols / 2, g.rows - 1))
        assertTrue(g.values.all { it in -100.0..-20.0 })
    }

    @Test fun gridCoversRoom() {
        val g = HeatmapModel.grid(Room(3.0, 12.0), Point2(1.5, 1.0), listOf(SurveyPoint(1.0, 5.0, -60.0)), 48)
        assertTrue(g.cols * g.cellM >= 3.0 && g.rows * g.cellM >= 12.0)
        assertEquals(48, g.rows)
    }

    @Test fun verdictAndStats() {
        val strong = listOf(SurveyPoint(2.0, 2.0, -42.0), SurveyPoint(8.0, 3.0, -48.0), SurveyPoint(5.0, 5.0, -45.0))
        val small = Room(6.0, 6.0)
        val hs = Point2(3.0, 3.0)
        val s = HeatmapModel.summarize(HeatmapModel.grid(small, hs, strong), small, hs)
        assertEquals(CoverageVerdict.EXCELLENT, s.verdict)
        assertEquals(100, s.pctAbove70)
        assertTrue(s.weakestRssi <= s.averageRssi && s.averageRssi <= s.strongestRssi)

        val weak = listOf(SurveyPoint(2.0, 3.0, -60.0), SurveyPoint(8.0, 6.0, -85.0), SurveyPoint(5.0, 11.0, -88.0))
        val w = HeatmapModel.summarize(HeatmapModel.grid(room, hotspot, weak), room, hotspot)
        assertTrue(w.pctAbove70 < 70)
        assertTrue(w.weakest.y > 6.0)   // the far end is the weak spot
    }

    @Test fun colourRampEndpoints() {
        assertEquals(0xFF2A0A5E.toInt(), HeatColors.argb(-120.0))
        assertEquals(0xFFF4E10B.toInt(), HeatColors.argb(-10.0))
        assertTrue(HeatColors.argb(-65.0) != HeatColors.argb(-55.0))
    }
}
