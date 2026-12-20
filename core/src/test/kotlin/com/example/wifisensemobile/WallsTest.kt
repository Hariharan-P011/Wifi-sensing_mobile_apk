package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallsTest {
    private val wall = Wall(5.0, 0.0, 5.0, 4.0, WallMaterial.BRICK)

    @Test fun lineAcrossWallCrosses() = assertTrue(wall.crossedBy(Point2(1.0, 2.0), Point2(8.0, 3.0)))
    @Test fun lineOnOneSideDoesNot() = assertFalse(wall.crossedBy(Point2(1.0, 2.0), Point2(4.0, 3.0)))
    @Test fun lineBeyondWallEndDoesNot() = assertFalse(wall.crossedBy(Point2(1.0, 6.0), Point2(8.0, 6.5)))
    @Test fun lineEndingOnWallDoesNotCount() = assertFalse(wall.crossedBy(Point2(1.0, 2.0), Point2(5.0, 2.0)))
    @Test fun priorsAreOrdered() {
        assertTrue(WallMaterial.GLASS.priorDb < WallMaterial.DRYWALL.priorDb)
        assertTrue(WallMaterial.CONCRETE.priorDb < WallMaterial.METAL.priorDb)
        assertEquals(WallMaterial.DRYWALL, WallMaterial.parse("nonsense"))
    }
}
