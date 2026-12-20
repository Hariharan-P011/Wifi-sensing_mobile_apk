package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.Point2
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
