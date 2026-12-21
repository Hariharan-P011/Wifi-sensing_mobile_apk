package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.CoverageVerdict
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.recommend.Headline
import com.example.wifisensemobile.recommend.RoomStatus
import com.example.wifisensemobile.recommend.RoomVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadlineTest {
    private fun room(name: String, v: RoomVerdict) = RoomStatus(0, name, false, 50, v, Point2(0.0, 0.0))

    @Test fun plainHeadlineWhenEveryRoomIsGood() {
        val rooms = listOf(room("Office", RoomVerdict.GOOD), room("Kitchen", RoomVerdict.GOOD))
        assertEquals("Coverage: Good", Headline.of(CoverageVerdict.GOOD, rooms))
        assertFalse(Headline.isQualified(CoverageVerdict.GOOD, rooms))
    }

    @Test fun goodOverallButAWeakRoomIsNotCalledGood() {
        val rooms = listOf(room("Living room", RoomVerdict.GOOD), room("Office", RoomVerdict.WEAK))
        assertEquals("Coverage: Good except Office", Headline.of(CoverageVerdict.GOOD, rooms))
        assertEquals("Coverage: Good except Office", Headline.of(CoverageVerdict.EXCELLENT, rooms))
        assertTrue(Headline.isQualified(CoverageVerdict.GOOD, rooms))
    }

    @Test fun partlyWeakRoomsCountAndTheWeakestComeFirst() {
        val rooms = listOf(room("Hall", RoomVerdict.PARTLY), room("Office", RoomVerdict.WEAK), room("Bed", RoomVerdict.GOOD))
        assertEquals("Coverage: Good except Office and Hall", Headline.of(CoverageVerdict.GOOD, rooms))
        val many = listOf(room("A", RoomVerdict.WEAK), room("B", RoomVerdict.WEAK), room("C", RoomVerdict.PARTLY))
        assertEquals("Coverage: Good except 3 rooms", Headline.of(CoverageVerdict.GOOD, many))
    }

    @Test fun badOverallVerdictAndSingleRoomsAreLeftAlone() {
        val rooms = listOf(room("Office", RoomVerdict.WEAK), room("Kitchen", RoomVerdict.GOOD))
        assertEquals("Coverage: Patchy", Headline.of(CoverageVerdict.PATCHY, rooms))
        assertEquals("Coverage: Good", Headline.of(CoverageVerdict.GOOD, listOf(room("Room 1", RoomVerdict.WEAK))))
    }

    @Test fun barHintOnlyMentionsWeakWhenSomeRoomIsWeak() {
        assertTrue(Headline.barHint(listOf(room("A", RoomVerdict.WEAK), room("B", RoomVerdict.GOOD))).startsWith("Rooms marked Weak"))
        assertTrue(Headline.barHint(listOf(room("A", RoomVerdict.PARTLY), room("B", RoomVerdict.GOOD))).startsWith("Rooms marked Partly weak"))
        val ok = Headline.barHint(listOf(room("A", RoomVerdict.GOOD), room("B", RoomVerdict.GOOD)))
        assertFalse(ok, ok.contains("Weak"))
    }
}
