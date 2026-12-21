package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.plan.QuickRoom
import com.example.wifisensemobile.plan.QuickRooms
import com.example.wifisensemobile.recommend.RoomStatuses
import com.example.wifisensemobile.recommend.RoomVerdict
import com.example.wifisensemobile.survey.Accuracy
import com.example.wifisensemobile.survey.ConfidenceGate
import com.example.wifisensemobile.survey.SurveyPreset
import com.example.wifisensemobile.survey.SurveyTargets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SurveySetupTest {
    @Test fun targetsFollowPresetAreaAndAccuracy() {
        assertEquals(5, SurveyTargets.readings(SurveyPreset.QUICK_CHECK, Accuracy.NORMAL, 20.0))
        assertEquals(5, SurveyTargets.readings(SurveyPreset.QUICK_CHECK, Accuracy.QUICK, 20.0))      // never below 5
        assertEquals(8, SurveyTargets.readings(SurveyPreset.QUICK_CHECK, Accuracy.THOROUGH, 20.0))
        assertEquals(10, SurveyTargets.readings(SurveyPreset.WHOLE_HOME, Accuracy.NORMAL, 40.0))     // ~1 per 4 m2
        assertEquals(8, SurveyTargets.readings(SurveyPreset.WHOLE_HOME, Accuracy.NORMAL, 10.0))      // at least 8
        assertTrue(SurveyTargets.readings(SurveyPreset.PRO, Accuracy.NORMAL, 60.0) > SurveyTargets.readings(SurveyPreset.WHOLE_HOME, Accuracy.NORMAL, 60.0))
        assertTrue(Accuracy.QUICK.samples < Accuracy.NORMAL.samples && Accuracy.NORMAL.samples < Accuracy.THOROUGH.samples)
    }

    private val plan = QuickRooms.toPlan(listOf(QuickRoom("Living", 4.0, 4.0, 0.0, 0.0), QuickRoom("Office", 4.0, 4.0, 4.0, 0.0), QuickRoom("Bed", 4.0, 4.0, 8.0, 0.0)))
    private fun pts(n: Int, rssi: (Int) -> Double, x: (Int) -> Double) = (0 until n).map { SurveyPoint(x(it), 1.0, rssi(it)) }

    @Test fun roughUntilEightReadingsInSixtyPercentOfRooms() {
        val few = ConfidenceGate.assess(plan, pts(5, { -50.0 - it * 3 }, { 1.0 + it * 0.5 }))
        assertTrue(few.rough); assertTrue(few.why().contains("3 more readings"))
        val oneRoom = ConfidenceGate.assess(plan, pts(10, { -50.0 - it * 3 }, { 0.5 + it * 0.3 }))     // all in the first room
        assertTrue(oneRoom.rough); assertTrue(oneRoom.why().contains("1 of 3"))
        val twoRooms = ConfidenceGate.assess(plan, pts(8, { -50.0 - it * 3 }, { 0.5 + it * 0.9 }))      // rooms 1 and 2 (2/3 >= 60%)
        assertFalse(twoRooms.rough); assertEquals("", twoRooms.why())
    }

    @Test fun identicalReadingsAreFlaggedFromFiveReadings() {
        assertTrue(ConfidenceGate.assess(plan, pts(5, { -61.0 - it % 2 * 0.5 }, { 1.0 + it })).nearIdentical)
        assertFalse(ConfidenceGate.assess(plan, pts(4, { -61.0 }, { 1.0 + it })).nearIdentical)              // too few to tell
        assertFalse(ConfidenceGate.assess(plan, pts(6, { -50.0 - it * 3 }, { 1.0 + it })).nearIdentical)
    }

    @Test fun roomStatusIsPerRoomWithStarredFirst() {
        val starred = plan.copy(rooms = plan.rooms.mapIndexed { i, r -> if (i == 2) r.copy(name = "Bedroom", important = true) else r })
        // 12 x 4 m grid, 0.5 m cells: strong in the first room, weak in the third
        val cols = 24; val rows = 8
        val grid = HeatGrid(cols, rows, 0.5, DoubleArray(cols * rows) { i -> if (i % cols < 8) -55.0 else if (i % cols < 16) -66.0 else -78.0 })
        val s = RoomStatuses.of(starred, grid)
        assertEquals(listOf("Bedroom", "Living", "Office"), s.map { it.name })      // starred first
        assertEquals(RoomVerdict.WEAK, s[0].verdict); assertEquals(0, s[0].goodPct)
        assertEquals(RoomVerdict.GOOD, s[1].verdict); assertEquals(RoomVerdict.GOOD, s[2].verdict)
        assertTrue(s[0].labelAt.x > 8.0)
    }
}
