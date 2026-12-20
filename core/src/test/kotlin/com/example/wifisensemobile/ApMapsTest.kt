package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.ApMaps
import com.example.wifisensemobile.heatmap.ApReading
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApMapsTest {
    private val room = Room(10.0, 4.0)
    private fun pt(x: Double, vararg aps: ApReading) = SurveyPoint(x, 2.0, -50.0, aps = aps.toList())
    private fun left(rssi: Int) = ApReading("aa:00", "Left", "2.4 GHz", rssi)
    private fun right(rssi: Int) = ApReading("bb:00", "Right", "5 GHz", rssi)

    // AP "Left" is strong at x=1 and weak at x=9; AP "Right" the opposite.
    private val points = listOf(
        pt(1.0, left(-40), right(-80)), pt(9.0, left(-80), right(-40)),
        pt(2.0, left(-45), right(-75)), pt(8.0, left(-75), right(-45))
    )

    @Test fun otherApsExcludeTheHotspot() {
        val maps = ApMaps.others(room, points, "AA:00")
        assertEquals(listOf("bb:00"), maps.map { it.bssid })
    }

    @Test fun apSeenOnceIsSkipped() {
        val one = listOf(pt(1.0, left(-40)), pt(9.0))
        assertTrue(ApMaps.others(room, one, "zz").isEmpty())
    }

    @Test fun interpolationFollowsTheReadings() {
        val g = ApMaps.others(room, points, "zz").first { it.bssid == "aa:00" }.grid
        val nearLeft = g.at((1.0 / g.cellM).toInt(), g.rows / 2)
        val nearRight = g.at((9.0 / g.cellM).toInt(), g.rows / 2)
        assertTrue(nearLeft > nearRight + 20)
    }

    @Test fun bestApPicksTheStrongerSide() {
        val maps = ApMaps.others(room, points, "zz")
        val best = ApMaps.best(maps)!!
        val l = maps.indexOfFirst { it.bssid == "aa:00" }
        val r = maps.indexOfFirst { it.bssid == "bb:00" }
        assertEquals(l, best.apAt((1.0 / best.grid.cellM).toInt(), 5))
        assertEquals(r, best.apAt((9.0 / best.grid.cellM).toInt(), 5))
        assertEquals(100, best.sharePercent(l) + best.sharePercent(r))
        assertNotNull(best.grid.values.maxOrNull())
    }
}
