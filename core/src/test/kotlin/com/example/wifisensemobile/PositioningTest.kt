package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.positioning.ArAlignment
import com.example.wifisensemobile.positioning.CorrectionVariant
import com.example.wifisensemobile.positioning.PathCorrection
import com.example.wifisensemobile.positioning.PeakStepDetector
import com.example.wifisensemobile.positioning.StepSample
import com.example.wifisensemobile.positioning.StepWalk
import com.example.wifisensemobile.positioning.StillnessTracker
import com.example.wifisensemobile.positioning.Waypoint
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PositioningTest {
    private fun <T : Any> assertNotNull(v: T?): T = v ?: throw AssertionError("was null")
    private val origin = Waypoint(Point2(0.0, 0.0), 0)
    private fun near(a: Point2, b: Point2, tol: Double = 1e-9) {
        assertEquals("x", b.x, a.x, tol); assertEquals("y", b.y, a.y, tol)
    }
    private fun steps(n: Int, heading: Double, from: Int = 0) = (1..n).map { StepSample((from + it) * 1000L, heading) }

    @Test fun integrateWalksAlongHeading() {
        val p = PathCorrection.integrate(origin, steps(3, PI / 2), 0.5)
        assertEquals(4, p.size)
        near(p.last().pos, Point2(0.0, 1.5))
    }

    @Test fun wrongStepLengthEndsOnWaypointAfterCorrection() {
        // true step 0.8 m, assumed 0.64 m (20% short): 10 steps end at 8 m
        val b = Waypoint(Point2(8.0, 0.0), 11_000)
        val raw = PathCorrection.integrate(origin, steps(10, 0.0), 0.64)
        near(raw.last().pos, Point2(6.4, 0.0))
        for (v in CorrectionVariant.entries) {
            val fixed = PathCorrection.correct(raw, origin, b, v)
            near(fixed.last().pos, b.pos)
            near(fixed.first().pos, origin.pos)
            near(fixed[5].pos, Point2(4.0, 0.0))   // evenly spread
        }
    }

    // true path: 5 steps along +x then 5 along +y, 0.7 m each
    private val truth = steps(5, 0.0) + steps(5, PI / 2, from = 5)
    private val bias = 15.0 * PI / 180
    private val biased = truth.map { it.copy(headingRad = it.headingRad + bias) }
    private val trueEnd = Waypoint(PathCorrection.integrate(origin, truth, 0.7).last().pos, 11_000)

    @Test fun similarityFullyCorrectsConstantHeadingBias() {
        val raw = PathCorrection.integrate(origin, biased, 0.7)
        val fixed = PathCorrection.correct(raw, origin, trueEnd, CorrectionVariant.SIMILARITY)
        PathCorrection.integrate(origin, truth, 0.7).zip(fixed).forEach { (t, f) -> near(f.pos, t.pos) }
    }

    @Test fun shiftFixesEndPointButLeavesRotationError() {
        val raw = PathCorrection.integrate(origin, biased, 0.7)
        val fixed = PathCorrection.correct(raw, origin, trueEnd, CorrectionVariant.SHIFT)
        near(fixed.last().pos, trueEnd.pos)
        val corner = PathCorrection.integrate(origin, truth, 0.7)[5].pos
        assertTrue("corner should still be off", fixed[5].pos.distanceTo(corner) > 0.3)
    }

    @Test fun readingsArePlacedInTimeOrderAlongThePath() {
        val b = Waypoint(Point2(8.0, 0.0), 11_000)
        val fixed = PathCorrection.correct(PathCorrection.integrate(origin, steps(10, 0.0), 0.64), origin, b, CorrectionVariant.SIMILARITY)
        val xs = listOf(500L, 2500L, 5500L, 9500L, 10_800L).map { PathCorrection.placeAt(fixed, it).x }
        assertEquals(xs.sorted(), xs)
        assertEquals(0.4, xs[0], 1e-9)
        assertEquals(2.0, xs[1], 1e-9)
        assertEquals(8.0, xs[4], 1e-9)             // after the last step: at the waypoint
        assertEquals(0.0, PathCorrection.placeAt(fixed, -5).x, 1e-9)
    }

    @Test fun degenerateSegmentsDoNotBlowUp() {
        val b = Waypoint(Point2(3.0, 1.0), 5_000)
        val none = PathCorrection.correct(PathCorrection.integrate(origin, emptyList(), 0.7), origin, b, CorrectionVariant.SIMILARITY)
        near(none.last().pos, b.pos)
        // steps that cancel out: zero-length raw segment falls back to shift
        val loop = PathCorrection.integrate(origin, steps(1, 0.0) + steps(1, PI, from = 1), 0.7)
        near(PathCorrection.correct(loop, origin, b, CorrectionVariant.SIMILARITY).last().pos, b.pos)
    }

    @Test fun loopsAndOutOfScaleSegmentsFallBackToShiftAndKeepStepLength() {
        // out and back: walked 6 m, net 0 -> not usable; the end still lands on B and step length is not learnt
        val walk = StepWalk<Unit>(origin)
        (steps(5, 0.0) + steps(5, PI, from = 5) + steps(1, 1.0, from = 10)).forEach(walk::onStep)
        val b = Waypoint(Point2(0.2, 0.3), 12_000)
        walk.close(b); near(walk.correctedPath.last(), b.pos)
        assertEquals(StepWalk.DEFAULT_STEP_M, walk.stepLengthM, 1e-9)
        // 10 steps x 0.7 = 7 m raw but B only 1.5 m away: scale 0.21 is outside 0.5..2
        val raw = PathCorrection.integrate(origin, steps(10, 0.0), 0.7)
        assertFalse(PathCorrection.similarityUsable(raw, origin, Waypoint(Point2(1.5, 0.0), 10_000)))
        assertTrue(PathCorrection.similarityUsable(raw, origin, Waypoint(Point2(6.0, 0.0), 10_000)))
    }

    @Test fun stepWalkPlacesReadingsAndCarriesLearntStepLength() {
        val walk = StepWalk<String>(origin, stepLengthM = 0.64)
        steps(10, 0.0).forEach(walk::onStep)
        walk.addReading(5_000, "mid")
        assertEquals(1, walk.pendingCount)
        val placed = walk.close(Waypoint(Point2(8.0, 0.0), 11_000))
        near(placed.single().pos, Point2(4.0, 0.0))
        assertEquals(0.8, walk.stepLengthM, 1e-9)
        near(walk.correctedPath.last(), Point2(8.0, 0.0))
        assertEquals(0, walk.pendingCount)
        // next segment starts at the waypoint, with the learnt step length
        steps(5, 0.0, from = 11).forEach(walk::onStep)
        near(walk.livePosition, Point2(12.0, 0.0))
    }

    @Test fun shortSegmentUsesShiftNotSimilarity() {
        val walk = StepWalk<Unit>(origin)
        steps(2, 0.0).forEach(walk::onStep)
        walk.close(Waypoint(Point2(3.0, 0.0), 3_000))
        assertEquals(StepWalk.DEFAULT_STEP_M, walk.stepLengthM, 1e-9)   // not rescaled
        near(walk.correctedPath.last(), Point2(3.0, 0.0))
    }

    // ------------------------------------------------------------ AR alignment

    @Test fun arAlignmentRecoversRotationAndTranslation() {
        // plan: hotspot (1,1), second point (5,4). AR frame rotated 90 degrees and offset.
        val planA = Point2(1.0, 1.0); val planB = Point2(5.0, 4.0)
        fun toAr(p: Point2) = Point2(10.0 - (p.y - 1.0), -2.0 + (p.x - 1.0)) // rotate by -90 deg about planA, then offset
        val al = assertNotNull(ArAlignment.fromPairs(toAr(planA), toAr(planB), planA, planB))
        near(al.apply(toAr(planA)), planA)
        near(al.apply(toAr(planB)), planB)
        near(al.apply(toAr(Point2(3.0, 2.0))), Point2(3.0, 2.0))
        assertEquals(1.0, al.scaleRatio, 1e-9)
        assertFalse(al.needsWarning)
    }

    @Test fun arAlignmentWarnsWhenDistancesDisagree() {
        val al = assertNotNull(ArAlignment.fromPairs(Point2(0.0, 0.0), Point2(4.0, 0.0), Point2(0.0, 0.0), Point2(5.0, 0.0)))
        assertEquals(0.8, al.scaleRatio, 1e-9)
        assertTrue(al.needsWarning)
        assertFalse(assertNotNull(ArAlignment.fromPairs(Point2(0.0, 0.0), Point2(4.4, 0.0), Point2(0.0, 0.0), Point2(5.0, 0.0))).needsWarning)
    }

    @Test fun arAlignmentRefusesPointsTooClose() {
        assertNull(ArAlignment.fromPairs(Point2(0.0, 0.0), Point2(0.5, 0.0), Point2(0.0, 0.0), Point2(3.0, 0.0)))
    }

    // ------------------------------------------------------------ stillness and steps

    @Test fun stillnessFiresOnceAfterHoldThenAgainAfterMotion() {
        val t = StillnessTracker()
        var fires = 0
        var now = 0L
        fun still(ms: Long) { val end = now + ms; while (now < end) { if (t.onAccel(now, 9.81)) fires++; now += 20 } }
        fun shake(ms: Long) { val end = now + ms; var i = 0; while (now < end) { if (t.onAccel(now, 9.81 + if (i++ % 2 == 0) 3.0 else -3.0)) fires++; now += 20 } }
        still(1200); assertEquals(0, fires)
        still(600); assertEquals(1, fires)
        still(3000); assertEquals(1, fires)         // no repeat while standing
        shake(1000); still(2500); assertEquals(2, fires)
    }

    @Test fun stepEventResetsStillness() {
        val t = StillnessTracker()
        var fired = false
        for (ms in 0L..1400L step 20) fired = fired or t.onAccel(ms, 9.81)
        t.onStep(1400)
        for (ms in 1420L..2300L step 20) fired = fired or t.onAccel(ms, 9.81)
        assertFalse(fired)
    }

    @Test fun arSpeedStillness() {
        val t = StillnessTracker()
        assertFalse(t.onSpeed(0, 0.05)); assertFalse(t.onSpeed(1000, 0.05))
        assertTrue(t.onSpeed(1500, 0.05)); assertFalse(t.onSpeed(2000, 0.05))
        assertFalse(t.onSpeed(2100, 0.5)); assertFalse(t.onSpeed(2200, 0.05)); assertTrue(t.onSpeed(3700, 0.05))
    }

    @Test fun peakDetectorCountsStepsOfASine() {
        val d = PeakStepDetector()
        var n = 0
        // 2 steps per second for 5 s, amplitude 3 m/s^2 around gravity
        for (ms in 0L until 5000L step 10) if (d.onAccel(ms, 9.81 + 3.0 * sin(2 * PI * 2.0 * ms / 1000.0))) n++
        assertTrue("counted $n", n in 9..10)
    }
}
