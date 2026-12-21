package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.EditorState
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.QuickRoom
import com.example.wifisensemobile.plan.QuickRooms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickRoomsTest {
    private fun layout(vararg r: Triple<String, Double, Double>): List<QuickRoom> =
        r.fold(emptyList()) { acc, (n, w, l) -> QuickRooms.add(acc, n, w, l)!! }

    @Test fun roomsSitSideBySideAndWrapToANewRow() {
        val rooms = layout(Triple("A", 4.0, 3.0), Triple("B", 4.0, 5.0), Triple("C", 3.0, 3.0), Triple("D", 4.0, 3.0))
        assertEquals(listOf(0.0, 4.0, 8.0), rooms.take(3).map { it.x })
        assertTrue(rooms.take(3).all { it.y == 0.0 })
        assertEquals(0.0, rooms[3].x, 0.0)            // 8 + 3 + 4 would pass 12 m: new row
        assertEquals(5.0, rooms[3].y, 0.0)            // below the tallest room of the first row
    }

    @Test fun invalidSizesAreRefused() {
        assertNull(QuickRooms.add(emptyList(), "x", 0.5, 4.0))
        assertNull(QuickRooms.add(emptyList(), "x", 4.0, Double.NaN))
    }

    @Test fun planHasOneWallBetweenNeighboursOfDifferentSize() {
        val plan = QuickRooms.toPlan(layout(Triple("A", 4.0, 3.0), Triple("B", 3.0, 5.0)))
        val walls = plan.derivedWalls()
        val between = walls.filter { it.a.x == 4.0 && it.b.x == 4.0 }
        assertEquals(2, between.size)                                  // 0..3 shared by both rooms, 3..5 only B edge
        assertEquals(2.0, between.minOf { it.a.distanceTo(it.b) }, 1e-9)
        assertEquals(5.0, between.sumOf { it.a.distanceTo(it.b) }, 1e-9)   // no overlap: counted once
        assertTrue(plan.isInterior(between.first { it.a.distanceTo(it.b) == 3.0 }))
        assertFalse(plan.isInterior(Wall(0.0, 0.0, 4.0, 0.0, WallMaterial.DRYWALL)))
    }

    @Test fun roomsKeepNameAndStarAndRoundTripThroughPlan() {
        val rooms = QuickRooms.add(emptyList(), "Office", 3.0, 4.0, important = true)!!
        val plan = QuickRooms.toPlan(rooms)
        assertEquals("Office", plan.rooms[0].name); assertTrue(plan.rooms[0].important)
        assertEquals(rooms, QuickRooms.fromPlan(plan))
        assertNull(QuickRooms.fromPlan(Plan(rooms = listOf(com.example.wifisensemobile.plan.PlanRoom(listOf(Point2(0.0, 0.0), Point2(4.0, 0.0), Point2(4.0, 2.0), Point2(2.0, 2.0), Point2(2.0, 4.0), Point2(0.0, 4.0)))))))   // an L is not a quick room
    }

    @Test fun moveSnapsToANeighbourAndRefusesOverlap() {
        val rooms = layout(Triple("A", 4.0, 3.0), Triple("B", 3.0, 3.0))
        val snapped = QuickRooms.move(rooms, 1, 4.2, 3.1)            // B moved just below-right of A: sticks to A's right edge x=4
        assertEquals(4.0, snapped[1].x, 1e-9)
        assertEquals(3.0, snapped[1].y, 1e-9)                          // and to A's bottom edge
        assertEquals(rooms, QuickRooms.move(rooms, 1, 1.0, 1.0))      // onto A: refused
        assertEquals(0.0, QuickRooms.move(layout(Triple("A", 4.0, 3.0)), 0, -3.0, -3.0)[0].x, 0.0)   // never negative
    }

    @Test fun editorNamesAndStarsARoomAsOneUndoStep() {
        val e = EditorState().loaded(QuickRooms.toPlan(layout(Triple("A", 4.0, 3.0))))
        val named = e.withRoomName(0, "  Bedroom  ").withRoomImportant(0, true)
        assertEquals("Bedroom", named.plan.rooms[0].name); assertTrue(named.plan.rooms[0].important)
        assertEquals("A", named.undo().undo().plan.rooms[0].name)
        assertNotNull(named.withRoomName(5, "x"))                     // out of range: unchanged
    }
}
