package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.plan.Obstacle
import com.example.wifisensemobile.plan.Opening
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanRoom
import com.example.wifisensemobile.plan.PointsCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {
    private val lShape = listOf(Point2(0.0, 0.0), Point2(4.0, 0.0), Point2(4.0, 2.0), Point2(2.0, 2.0), Point2(2.0, 4.0), Point2(0.0, 4.0))

    @Test fun polygonAreaOfRectangleAndLShape() {
        assertEquals(12.0, Geometry.polygonArea(Geometry.rect(Point2(0.0, 0.0), Point2(4.0, 3.0))), 1e-9)
        assertEquals(12.0, Geometry.polygonArea(lShape), 1e-9)
        assertEquals(12.0, Geometry.polygonArea(lShape.reversed()), 1e-9)       // winding does not matter
    }

    @Test fun pointInPolygonHandlesConcaveEdgesAndOutside() {
        assertTrue(Geometry.pointInPolygon(Point2(1.0, 1.0), lShape))
        assertTrue(Geometry.pointInPolygon(Point2(1.0, 3.0), lShape))
        assertFalse(Geometry.pointInPolygon(Point2(3.0, 3.0), lShape))           // the notch of the L
        assertFalse(Geometry.pointInPolygon(Point2(-0.5, 1.0), lShape))
        assertTrue(Geometry.pointInPolygon(Point2(0.0, 1.0), lShape))            // on an edge counts as inside
    }

    @Test fun rectangleRoomGivesFourWallsAndBounds() {
        val plan = Plan.rectangle(5.0, 4.0, WallMaterial.BRICK)
        assertEquals(4, plan.derivedWalls().size)
        assertTrue(plan.derivedWalls().all { it.material == WallMaterial.BRICK })
        val b = plan.bounds()!!
        assertEquals(5.0, b.widthM, 0.0); assertEquals(4.0, b.lengthM, 0.0)
    }

    @Test fun sliversBesideADoorAreDropped() {
        // door from x=0.1 to x=3.9 on a 4 m edge leaves two 0.1 m stubs: no walls for them
        val plan = Plan.rectangle(4.0, 3.0).copy(openings = listOf(Opening(Point2(0.1, 0.0), Point2(3.9, 0.0))))
        assertEquals(0, plan.derivedWalls().count { it.y1 == 0.0 && it.y2 == 0.0 })
    }

    @Test fun openingCutsAGapOutOfTheEdge() {
        // 4 m top edge, door from x=1 to x=2: pieces 0..1 and 2..4
        val plan = Plan.rectangle(4.0, 3.0).copy(openings = listOf(Opening(Point2(1.0, 0.0), Point2(2.0, 0.0))))
        val top = plan.derivedWalls().filter { it.y1 == 0.0 && it.y2 == 0.0 }.sortedBy { it.x1 }
        assertEquals(2, top.size)
        assertEquals(1.0, top[0].x2, 1e-9)
        assertEquals(2.0, top[1].x1, 1e-9)
        assertEquals(5, plan.derivedWalls().size)
    }

    @Test fun openingThatCoversTheWholeEdgeRemovesIt() {
        val plan = Plan.rectangle(4.0, 3.0).copy(openings = listOf(Opening(Point2(-0.5, 0.0), Point2(4.5, 0.0))))
        assertEquals(3, plan.derivedWalls().size)
    }

    @Test fun openingNotOnAnEdgeIsIgnored() {
        val plan = Plan.rectangle(4.0, 3.0).copy(openings = listOf(Opening(Point2(1.0, 1.0), Point2(2.0, 1.0))))
        assertEquals(4, plan.derivedWalls().size)
    }

    @Test fun twoOverlappingOpeningsDoNotDoubleCut() {
        val plan = Plan.rectangle(4.0, 3.0).copy(openings = listOf(Opening(Point2(1.0, 0.0), Point2(2.0, 0.0)), Opening(Point2(1.5, 0.0), Point2(3.0, 0.0))))
        val top = plan.derivedWalls().filter { it.y1 == 0.0 && it.y2 == 0.0 }.sortedBy { it.x1 }
        assertEquals(2, top.size)
        assertEquals(3.0, top[1].x1, 1e-9)
    }

    @Test fun sharedEdgeOfTwoRoomsIsOneWall() {
        val a = PlanRoom(Geometry.rect(Point2(0.0, 0.0), Point2(3.0, 3.0)))
        val b = PlanRoom(Geometry.rect(Point2(3.0, 0.0), Point2(6.0, 3.0)))
        assertEquals(7, Plan(rooms = listOf(a, b)).derivedWalls().size)          // 8 edges, one shared
    }

    @Test fun obstacleEdgesBecomeWallsWithTheirMaterialAndFreeWallsAreKept() {
        val plan = Plan.rectangle(5.0, 4.0).copy(
            walls = listOf(Wall(2.0, 0.0, 2.0, 2.0, WallMaterial.CONCRETE)),
            obstacles = listOf(Obstacle(Geometry.rect(Point2(3.0, 1.0), Point2(4.0, 2.0)), WallMaterial.METAL))
        )
        val w = plan.derivedWalls()
        assertEquals(4 + 1 + 4, w.size)
        assertEquals(4, w.count { it.material == WallMaterial.METAL })
        assertEquals(1, w.count { it.material == WallMaterial.CONCRETE })
    }

    @Test fun openingCutsAFreeWallButNotAnObstacle() {
        val plan = Plan(
            walls = listOf(Wall(0.0, 1.0, 4.0, 1.0, WallMaterial.DRYWALL)),
            obstacles = listOf(Obstacle(Geometry.rect(Point2(0.0, 0.0), Point2(1.0, 1.0)), WallMaterial.WOOD)),
            openings = listOf(Opening(Point2(0.0, 1.0), Point2(1.0, 1.0)))
        )
        val w = plan.derivedWalls()
        assertEquals(1, w.count { it.material == WallMaterial.DRYWALL && it.x1 >= 1.0 })
        assertEquals(4, w.count { it.material == WallMaterial.WOOD })
    }

    @Test fun containsAndBoundsOfTwoRooms() {
        val plan = Plan(rooms = listOf(PlanRoom(Geometry.rect(Point2(0.0, 0.0), Point2(3.0, 3.0))), PlanRoom(Geometry.rect(Point2(5.0, 0.0), Point2(8.0, 2.0)))))
        assertTrue(plan.contains(Point2(6.0, 1.0)))
        assertFalse(plan.contains(Point2(4.0, 1.0)))
        assertEquals(8.0, plan.bounds()!!.widthM, 0.0)
        assertEquals(3.0, plan.bounds()!!.lengthM, 0.0)
        assertEquals(null, Plan().bounds())
    }

    @Test fun pointsCodecRoundTrips() {
        val v = listOf(Point2(0.0, 0.5), Point2(3.25, 4.0), Point2(-1.0, 2.0))
        assertEquals(v, PointsCodec.decode(PointsCodec.encode(v)))
        assertNotNull(PointsCodec.decode("garbage;1,2"))
        assertEquals(listOf(Point2(1.0, 2.0)), PointsCodec.decode("garbage;1,2"))
    }
}
