package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.plan.Guidance
import com.example.wifisensemobile.plan.Obstacle
import com.example.wifisensemobile.plan.Opening
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanRoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceTest {
    private val room = Plan.rectangle(10.0, 4.0)

    @Test fun nextSpotIsTheFarthestCellFromAllReadings() {
        val spot = Guidance.nextSpot(room, listOf(Point2(1.0, 2.0), Point2(5.0, 2.0)), Point2(0.5, 2.0))!!
        assertTrue(spot.x > 8.5)                                          // the empty right end
        val none = Guidance.nextSpot(room, emptyList(), Point2(0.5, 2.0))!!
        assertTrue(none.x > 9.0)                                          // no readings yet: far from the hotspot
        assertNull(Guidance.nextSpot(Plan(), emptyList(), null))
    }

    @Test fun nextSpotSkipsCellsOutsideRoomsAndInsideObstacles() {
        val l = Plan(rooms = listOf(PlanRoom(listOf(Point2(0.0, 0.0), Point2(4.0, 0.0), Point2(4.0, 2.0), Point2(2.0, 2.0), Point2(2.0, 4.0), Point2(0.0, 4.0)))))
        val s = Guidance.nextSpot(l, listOf(Point2(0.5, 0.5)), null)!!
        assertTrue(l.contains(s))                                         // never the empty notch of the L
        val boxed = room.copy(obstacles = listOf(Obstacle(Geometry.rect(Point2(8.5, 0.0), Point2(10.0, 4.0)))))
        val t = Guidance.nextSpot(boxed, listOf(Point2(1.0, 2.0)), null)!!
        assertTrue(t.x < 8.5)                                             // the far end is a cabinet: stand next to it instead
    }

    @Test fun nextSpotHandlesTwoRooms() {
        val two = Plan(rooms = listOf(PlanRoom(Geometry.rect(Point2(0.0, 0.0), Point2(4.0, 4.0))), PlanRoom(Geometry.rect(Point2(4.0, 0.0), Point2(8.0, 4.0)))))
        val s = Guidance.nextSpot(two, listOf(Point2(1.0, 1.0), Point2(2.0, 3.0)), Point2(1.0, 2.0))!!
        assertTrue(s.x > 6.0)                                             // the second room is unmeasured
    }

    private val split = Plan.rectangle(10.0, 4.0).copy(walls = listOf(Wall(5.0, 0.0, 5.0, 4.0, WallMaterial.BRICK)))

    @Test fun wallWithReadingsOnOneSideGetsAHintOnTheOtherSide() {
        val hs = Point2(1.0, 2.0)
        val h = Guidance.wallHint(split, hs, listOf(Point2(2.0, 1.0), Point2(3.0, 3.0), Point2(4.0, 2.0)))!!
        assertEquals(WallMaterial.BRICK, h.wall.material)
        assertTrue(h.at.x > 5.0)                                          // beyond the brick wall
    }

    @Test fun noHintOnceBothSidesHaveReadingsOrWhenOnlyOuterWallsRemain() {
        val hs = Point2(1.0, 2.0)
        assertNull(Guidance.wallHint(split, hs, listOf(Point2(2.0, 1.0), Point2(7.0, 3.0))))
        assertNull(Guidance.wallHint(room, hs, listOf(Point2(2.0, 1.0))))   // outer walls have nothing beyond them
        assertNull(Guidance.wallHint(split, hs, emptyList()))
    }

    @Test fun aDoorGapDoesNotCountAsAWallButTheRestOfTheWallDoes() {
        val withDoor = split.copy(openings = listOf(Opening(Point2(5.0, 1.0), Point2(5.0, 3.0))))
        val pieces = withDoor.derivedWalls().filter { it.x1 == 5.0 && it.x2 == 5.0 }
        assertEquals(2, pieces.size)
        assertNotNull(Guidance.wallHint(withDoor, Point2(1.0, 0.2), listOf(Point2(2.0, 0.5))))  // 1 m piece 0..1 qualifies
    }
}
