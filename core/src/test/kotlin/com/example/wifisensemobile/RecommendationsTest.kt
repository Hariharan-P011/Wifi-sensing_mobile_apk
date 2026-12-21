package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.ApMap
import com.example.wifisensemobile.heatmap.ApReading
import com.example.wifisensemobile.heatmap.FittedWall
import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanRoom
import com.example.wifisensemobile.recommend.Recommendations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationsTest {
    /** Two 6 x 5 m rooms side by side, a brick wall (10 dB) between them. */
    private val brick = Wall(6.0, 0.0, 6.0, 5.0, WallMaterial.BRICK)
    private val twoRooms = Plan(
        rooms = listOf(
            PlanRoom(listOf(Point2(0.0, 0.0), Point2(6.0, 0.0), Point2(6.0, 5.0), Point2(0.0, 5.0))),
            PlanRoom(listOf(Point2(6.0, 0.0), Point2(12.0, 0.0), Point2(12.0, 5.0), Point2(6.0, 5.0)))
        ), walls = listOf(brick)
    )
    private val fit = WallFit(-38.0, 3.2, true, listOf(FittedWall(brick, 10.0, true)), 1.0)

    @Test fun movingTowardTheMiddleBeatsTheFarCorner() {
        val a = Recommendations.placement(twoRooms, Point2(0.5, 0.5), fit)!!
        assertTrue(a.moved)
        assertTrue("gain ${a.gainPct}", a.gainPct > 0)
        assertTrue("best at ${a.best}", a.best.x in 2.0..9.0)
        assertTrue(a.message.contains("Move the router"))
    }

    @Test fun anAlreadyGoodSpotIsKept() {
        val single = Plan.rectangle(6.0, 5.0)
        val a = Recommendations.placement(single, Point2(3.0, 2.5), WallFit(-38.0, 3.0, true, emptyList(), 1.0))!!
        assertFalse(a.moved); assertEquals(0, a.gainPct); assertEquals(Point2(3.0, 2.5), a.best)
        assertNull(Recommendations.placement(Plan(), Point2(1.0, 1.0), fit))
    }

    @Test fun aSmallGainIsNotWorthAMove() {
        // A nearly central spot: any better cell gains under 5 points of good area, so no move and no "gain" shown.
        val a = Recommendations.placement(Plan.rectangle(6.0, 5.0), Point2(3.5, 2.5), WallFit(-38.0, 3.0, true, emptyList(), 1.0))!!
        assertFalse(a.moved); assertEquals(Point2(3.5, 2.5), a.best); assertTrue(a.message.startsWith("No change needed"))
    }

    private fun ap(bssid: String, freq: Int, rssi: Int, band: String = "2.4 GHz") = ApReading(bssid, "n$bssid", band, rssi, freq)

    @Test fun channelAdviceUsesOnlyApsSeenInTheSurvey() {
        val pts = listOf(
            SurveyPoint(1.0, 1.0, -50.0, aps = listOf(ap("me", 2412, -50), ap("n1", 2412, -55), ap("n2", 2437, -52), ap("f1", 5180, -60, "5 GHz"), ap("f2", 5200, -58, "5 GHz"))),
            SurveyPoint(4.0, 1.0, -60.0, aps = listOf(ap("me", 2412, -60), ap("n1", 2412, -48)))
        )
        val recs = Recommendations.channels(pts, "me").associateBy { it.band }
        assertEquals(11, recs[Band.GHZ_2_4]!!.best.channel)                    // 1 and 6 are taken
        assertEquals(1, recs[Band.GHZ_2_4]!!.current!!.channel)
        val five = recs[Band.GHZ_5]!!.best.channel
        assertTrue("non-DFS 5 GHz channel, got $five", five in listOf(36, 40, 44, 48, 149, 153, 157, 161) && five !in listOf(36, 40))
        assertTrue(Recommendations.channels(listOf(SurveyPoint(0.0, 0.0, -50.0, aps = listOf(ap("x", 0, -50)))), "me").isEmpty())   // old reading, no channel
    }

    private fun map(band: String, v: (Int) -> Double): ApMap {
        val g = HeatGrid(12, 5, 1.0, DoubleArray(60) { v(it % 12) })
        return ApMap("b$band", "Net", band, g, false, 5)
    }

    @Test fun bandAdviceNamesTheWeakBandAndTheWall() {
        val maps = listOf(map("2.4 GHz") { -55.0 }, map("5 GHz") { x -> if (x < 6) -55.0 else -85.0 })
        val a = Recommendations.bandAdvice(twoRooms, maps, fit)!!
        assertEquals(100, a.pct24); assertEquals(50, a.pct5)
        assertTrue(a.message.contains("5 GHz gives a usable signal on 50%") && a.message.contains("brick wall"))
        assertNull(Recommendations.bandAdvice(twoRooms, listOf(map("2.4 GHz") { -55.0 }, map("5 GHz") { -58.0 }), fit))     // similar: no advice
        assertNull(Recommendations.bandAdvice(twoRooms, listOf(map("2.4 GHz") { -55.0 }), fit))                              // one band only
        assertNotNull(Recommendations.bandAdvice(twoRooms, listOf(map("2.4 GHz") { x -> if (x < 6) -55.0 else -85.0 }, map("5 GHz") { -55.0 }), null))
    }
}

class WeakAreaTest {
    private val brick = Wall(6.0, 0.0, 6.0, 5.0, WallMaterial.BRICK)
    private val fit = WallFit(-38.0, 3.2, true, listOf(FittedWall(brick, 25.0, true)), 1.0)

    @Test fun namesTheWallThatCausesTheWeakArea() {
        val w = com.example.wifisensemobile.recommend.WeakAreaCause.explain(Point2(1.0, 2.5), fit, Point2(6.5, 2.5), -80.0)
        assertEquals(1, w.walls.size)
        assertTrue(w.message, w.message.contains("1 brick wall") && w.message.startsWith("Weakest area: around (6.5, 2.5) m (signal: bad)") && w.message.contains("Mainly the walls"))
    }

    @Test fun plainDistanceWhenNoWallIsCrossed() {
        val w = com.example.wifisensemobile.recommend.WeakAreaCause.explain(Point2(1.0, 2.5), fit, Point2(5.5, 4.5), -72.0)
        assertTrue(w.message, w.walls.isEmpty() && w.message.contains("no wall in between"))
    }

    @Test fun plainMessageHasNoNumbersAndNamesTheRoom() {
        val w = com.example.wifisensemobile.recommend.WeakAreaCause.explain(Point2(1.0, 2.5), fit, Point2(6.5, 2.5), -80.0, "Office")
        assertTrue(w.plainMessage, w.plainMessage.startsWith("Weakest spot, in the Office:") && w.plainMessage.contains("a brick wall"))
        assertFalse(w.plainMessage, w.plainMessage.contains("dB") || w.plainMessage.contains("(6.5"))
    }
}
