package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.plan.BackdropPose
import com.example.wifisensemobile.plan.BackdropScale
import com.example.wifisensemobile.plan.EditorState
import com.example.wifisensemobile.plan.PlanTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackdropScaleTest {
    @Test fun tappedTwoMetresThatAreReallyFiveMetresScalesByTwoPointFive() {
        val s = BackdropScale.rescale(0.01, Point2(1.0, 1.0), Point2(3.0, 1.0), 5.0)!!
        assertEquals(0.025, s, 1e-12)
    }

    @Test fun scalingTwiceConvergesOnTheRealDistance() {
        var s = BackdropScale.DEFAULT_M_PER_PX
        val pxA = 100.0; val pxB = 700.0                     // 600 px apart on the photo, really 12 m
        s = BackdropScale.rescale(s, Point2(pxA * s, 0.0), Point2(pxB * s, 0.0), 12.0)!!
        assertEquals(0.02, s, 1e-12)
        assertEquals(12.0, 600 * s, 1e-9)
    }

    @Test fun badInputIsRejected() {
        assertNull(BackdropScale.rescale(0.01, Point2(1.0, 1.0), Point2(1.0, 1.0), 5.0))
        assertNull(BackdropScale.rescale(0.01, Point2(0.0, 0.0), Point2(1.0, 0.0), 0.0))
        assertNull(BackdropScale.rescale(0.01, Point2(0.0, 0.0), Point2(1.0, 0.0), -2.0))
        assertNull(BackdropScale.rescale(0.01, Point2(0.0, 0.0), Point2(1.0, 0.0), Double.NaN))
    }

    @Test fun scaleToolKeepsTwoRawPointsWithoutSnapping() {
        var s = EditorState().withTool(PlanTool.SCALE)
        s = s.tap(Point2(1.234, 2.345), 0.2).tap(Point2(4.0, 2.345), 0.2)
        assertEquals(listOf(Point2(1.234, 2.345), Point2(4.0, 2.345)), s.draft)
        s = s.tap(Point2(9.0, 9.0), 0.2)                       // a third tap starts over
        assertEquals(listOf(Point2(9.0, 9.0)), s.draft)
        assertEquals(true, s.plan.isEmpty)
    }
}

class BackdropPoseTest {
    private fun near(a: Point2, x: Double, y: Double) { org.junit.Assert.assertEquals(x, a.x, 1e-9); org.junit.Assert.assertEquals(y, a.y, 1e-9) }

    @org.junit.Test fun dragMovesAndPlanStaysPut() {
        val p = BackdropPose().gesture(Point2(3.0, 3.0), 1.0, 0.0, Point2(1.5, -2.0))
        near(p.offset, 1.5, -2.0); org.junit.Assert.assertEquals(0.0, p.rotationDeg, 0.0)
    }

    @org.junit.Test fun pinchKeepsThePointUnderTheFingersFixed() {
        val start = BackdropPose(Point2(1.0, 2.0), 0.0, 0.01)
        val local = Point2(4.0, 3.0); val c = start.toPlan(local)
        val after = start.gesture(c, 2.0, 0.0, Point2(0.0, 0.0))
        org.junit.Assert.assertEquals(0.02, after.mPerPx, 1e-12)
        near(after.toPlan(Point2(8.0, 6.0)), c.x, c.y)                   // the same photo spot (twice as far in photo units) is still there
    }

    @org.junit.Test fun rotationAboutAPointKeepsThatPointFixed() {
        val start = BackdropPose(Point2(2.0, 1.0), 10.0, 0.01)
        val c = start.toPlan(Point2(3.0, 1.0))
        val after = start.gesture(c, 1.0, 90.0, Point2(0.0, 0.0))
        org.junit.Assert.assertEquals(100.0, after.rotationDeg, 1e-9)
        near(after.toPlan(Point2(3.0, 1.0)), c.x, c.y)
    }

    @org.junit.Test fun scaleIsClampedAndRotationWrapped() {
        val p = BackdropPose(mPerPx = 0.5).gesture(Point2(0.0, 0.0), 10.0, 200.0, Point2(0.0, 0.0))
        org.junit.Assert.assertEquals(BackdropScale.MAX_M_PER_PX, p.mPerPx, 0.0)
        org.junit.Assert.assertEquals(-160.0, p.rotationDeg, 1e-9)
    }
}
