package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.sqrt

class MeshSessionTest {
    private fun joined(w: SimWorld, vararg offs: Double): List<SimWorld.Phone> {
        val ps = offs.mapIndexed { i, o -> w.Phone("p${i + 1}", o, skewMs = 1000L * (i + 1) * 37) }
        w.net.runFor(6_000)
        return ps
    }

    private fun calibrate(w: SimWorld) { w.host.startCalibration(); w.net.runFor(45_000) }

    @Test fun approveJoinsAndRolesChange() {
        val w = SimWorld(); val (a, b) = joined(w, 0.0, 0.0)
        assertEquals(HelperStatus.JOINED, a.session.state.status)
        assertEquals(setOf(PeerStatus.ACTIVE), w.host.state().peers.map { it.status }.toSet())
        assertEquals(Role.ROAMER, a.session.state.role)
        w.host.setRole(w.peerFor(b).peer, Role.ANCHOR); w.net.runFor(1_000)
        assertEquals(Role.ANCHOR, b.session.state.role); assertEquals(Role.ROAMER, a.session.state.role)
        assertEquals(10.0, a.session.state.plan!!.bounds()!!.widthM, 0.0)
        assertTrue(a.session.state.clockReady)
    }

    @Test fun nobodyJoinsWithoutApproval() {
        val w = SimWorld(autoApprove = false)
        val p = w.Phone("p1", 0.0, 0)
        w.net.runFor(5_000)
        assertEquals(PeerStatus.PENDING, w.host.state().peers.single().status)
        assertEquals(HelperStatus.CONNECTING, p.session.state.status)
        assertEquals(1, w.host.state().peers.size)
        assertFalse(p.sendAt(1.0, 1.0)); assertEquals(0, w.host.state().totalSamples)
        w.host.reject(w.host.state().peers.single().peer); w.net.runFor(1_000)
        assertEquals(HelperStatus.ENDED, p.session.state.status)
    }

    @Test fun helperWithoutTheSecretNeverGetsIn() {
        val w = SimWorld()
        val bad = w.Phone("evil", 0.0, 0, join = JoinPayload(w.payload.code, ByteArray(9) { 1 }))
        w.net.runFor(5_000)
        assertTrue(w.host.state().peers.none { it.status == PeerStatus.ACTIVE })
        assertTrue((w.host.droppedByReason[DropReason.BAD_MAC] ?: 0) >= 1)
        assertNotEquals(HelperStatus.JOINED, bad.session.state.status)
    }

    @Test fun unknownCodeSaysSo() {
        val w = SimWorld(); val p = w.Phone("p1", 0.0, 0, join = JoinPayload("ZZZZ", w.payload.seed))
        w.net.runFor(2_000)
        assertEquals(HelperStatus.SEARCHING, p.session.state.status)
        assertTrue(p.session.state.message.contains("No session"))
    }

    @Test fun samplesAreAckedStoredOnceAndReplaysDropped() {
        val w = SimWorld(); val (a) = joined(w, 0.0)
        var last: ByteArray? = null
        a.transport.tap = { _, b -> last = b }
        assertTrue(a.sendAt(2.0, 2.0)); w.net.runFor(1_000)
        assertEquals(1, w.host.state().totalSamples)
        assertEquals(0, a.session.state.unacked); assertEquals(1, a.session.state.sent)
        a.transport.inject("host", last!!); w.net.runFor(1_000)        // a captured packet sent again
        assertEquals(1, w.host.state().totalSamples)
        assertEquals(1, w.host.droppedByReason[DropReason.NON_INCREASING_SEQ])
        assertEquals(1, w.host.state().points.size)
    }

    @Test fun anotherDevicesSamplesUnderMyPeerAreRefused() {
        val w = SimWorld(); val (a) = joined(w, 0.0)
        val codec = Codec(w.payload.secret)
        val forged = Sample(java.util.UUID.randomUUID().toString(), "someone-else", 1, 0, 2.0, 2.0, null, "", "5", -50.0, 1.0, 5, "scan")
        a.transport.inject("host", codec.encode(forged)); w.net.runFor(1_000)
        assertEquals(0, w.host.state().totalSamples)
        assertEquals(1, w.host.droppedByReason[DropReason.WRONG_SENDER])
    }

    @Test fun outOfRangeSamplesAreAckedSoTheyAreNotResentAndStepDriftIsClamped() {
        val w = SimWorld(); val (a) = joined(w, 0.0)
        val codec = Codec(w.payload.secret)
        val acks = ArrayList<Msg>()
        w.hostTransport.tap = { _, b -> (codec.decode(b) as? Verdict.Ok)?.msg?.let { if (it is Ack) acks += it } }
        val far = Sample(java.util.UUID.randomUUID().toString(), "p1", 99, 0, 80.0, 2.0, null, "", "5", -50.0, 1.0, 5, "scan")
        a.transport.inject("host", codec.encode(far)); w.net.runFor(1_000)
        assertEquals(0, w.host.state().totalSamples)
        assertEquals(listOf(far.id), acks.flatMap { (it as Ack).ids })
        assertTrue(a.sendAt(80.0, -3.0)); w.net.runFor(1_000)               // drifted past the walls: clamped onto the plan, accepted
        assertEquals(1, w.host.state().totalSamples); assertEquals(0, a.session.state.unacked)
    }

    @Test fun aLostSampleIsResentAndStoredOnce() {
        val w = SimWorld(); val (a) = joined(w, 0.0)
        a.transport.dropOutgoing = 1
        a.sendAt(2.0, 2.0); a.sendAt(3.0, 3.0); w.net.runFor(1_000)       // the first never arrives
        assertEquals(1, w.host.state().totalSamples); assertEquals(1, a.session.state.unacked)
        w.net.runFor(10_000)                                              // resent with a new sequence number
        assertEquals(2, w.host.state().totalSamples); assertEquals(0, a.session.state.unacked)
    }

    @Test fun calibrationMeasuresEachPhonesOffsetAndCorrectsTheMerge() {
        val w = SimWorld(); val (a, b) = joined(w, 6.0, -5.0)
        calibrate(w)
        assertEquals(Phase.LIVE, w.host.state().phase)
        assertEquals(6.0, w.peerFor(a).offsetDb!!, 1.0); assertEquals(-5.0, w.peerFor(b).offsetDb!!, 1.0)
        assertEquals(OffsetKind.MEASURED, w.peerFor(a).offsetKind)
        assertEquals(6.0, w.book.prior("Model-p1")!!, 1.0)
        a.sendAt(5.0, 5.0); w.net.runFor(1_000)
        assertEquals(w.truth(5.0, 5.0), w.host.state().points.single().rssi, 3.0)
    }

    @Test fun redoingCalibrationReplacesTheOffsets() {
        val w = SimWorld(); val (a) = joined(w, 3.0)
        calibrate(w); val first = w.peerFor(a).offsetDb!!
        calibrate(w); assertEquals(first, w.peerFor(a).offsetDb!!, 1.0)
        assertEquals(Phase.LIVE, w.host.state().phase)
    }

    @Test fun aKnownModelStartsWithItsRememberedOffset() {
        val w = SimWorld(); w.book.record("Model-p1", 4.5)
        joined(w, 4.5)
        assertEquals(OffsetKind.PRIOR, w.host.state().peers.single().offsetKind)
        assertEquals(4.5, w.host.state().peers.single().offsetDb!!, 0.0)
    }

    @Test fun roamersGetDifferentTargetsAndNewOnesWhenReached() {
        val w = SimWorld(); joined(w, 0.0, 0.0, 0.0); calibrate(w)
        w.net.runFor(2_000)
        val t = w.host.state().peers.map { it.target }
        assertTrue(t.all { it != null })
        for (i in t.indices) for (j in i + 1 until t.size) assertTrue(t[i]!!.distanceTo(t[j]!!) >= 1.0)
        val p1 = w.phones[0]; val first = p1.session.state.target!!
        p1.sendAt(first.x, first.y); w.net.runFor(2_000)
        assertNotEquals(first, p1.session.state.target)
        assertTrue(p1.session.state.preview != null || w.host.state().points.size < 3)
    }

    private fun rmse(points: List<SurveyPoint>, w: SimWorld, held: List<Point2>): Double {
        val room = Room(10.0, 8.0); val fit = HeatmapModel.fit(w.hotspot, points)
        return sqrt(held.sumOf { val e = HeatmapModel.estimate(it, room, w.hotspot, points, fit) - w.truth(it.x, it.y); e * e } / held.size)
    }

    private fun positions(n: Int, seed: Long) = Random(seed).let { r -> (1..n).map { Point2(0.3 + r.nextDouble() * 9.4, 0.3 + r.nextDouble() * 7.4) } }

    @Test fun calibratedMeshIsAsGoodAsOnePhoneAndUncalibratedIsWorse() {
        val offsets = doubleArrayOf(6.0, -5.0, 3.5)
        var single = 0.0; var cal = 0.0; var uncal = 0.0
        val seeds = 1L..4L
        for (seed in seeds) {
            val pos = positions(30, seed * 100); val held = positions(40, seed * 100 + 1)
            // one phone, all 30 readings (its offset is the reference, 0)
            val one = SimWorld(seed); val rnd = Random(seed)
            single += rmse(pos.map { SurveyPoint(it.x, it.y, one.truth(it.x, it.y) + rnd.nextGaussian() * 1.5, 1.5, 5) }, one, held)
            for (calibrated in listOf(true, false)) {
                val w = SimWorld(seed)
                val ps = joined(w, *offsets)
                if (calibrated) calibrate(w)
                pos.forEachIndexed { i, p -> ps[i % 3].sendAt(p.x, p.y); if (i % 3 == 2) w.net.runFor(200) }      // under 20 messages a second per phone
                w.net.runFor(3_000)
                assertEquals(30, w.host.state().totalSamples)
                val r = rmse(w.host.state().points, w, held)
                if (calibrated) cal += r else uncal += r
            }
        }
        val n = seeds.count()
        println("RMSE single=${single / n} calibrated=${cal / n} uncalibrated=${uncal / n}")
        assertTrue("calibrated ${cal / n} vs single ${single / n}", cal / n <= single / n + 0.5)
        assertTrue("uncalibrated ${uncal / n} vs calibrated ${cal / n}", uncal / n >= cal / n + 1.0)
    }

    @Test fun threeRoamersFinishInAboutAThirdOfTheTime() {
        fun secondsTo(readings: Int, roamers: Int): Long {
            val w = SimWorld(5); val ps = joined(w, *DoubleArray(roamers)); calibrate(w)
            val t0 = w.net.now
            for (p in ps) w.net.every(10_000) { p.session.state.target?.let { p.sendAt(it.x, it.y) } }      // a reading every 10 s of walking
            w.net.runUntil(t0 + 600_000) { w.host.state().totalSamples >= readings }
            return (w.net.now - t0) / 1000
        }
        val one = secondsTo(24, 1); val three = secondsTo(24, 3)
        println("24 readings: 1 roamer ${one}s, 3 roamers ${three}s")
        assertTrue("$three vs $one", three.toDouble() / one in 0.28..0.40)
    }

    @Test fun stoppingEndsTheHelpers() {
        val w = SimWorld(); val (a) = joined(w, 0.0)
        w.host.stop(); w.net.runFor(1_000)
        assertEquals(HelperStatus.ENDED, a.session.state.status)
        assertEquals(Phase.STOPPED, w.host.state().phase)
    }

    @Test fun helperLeavingIsRecorded() {
        val w = SimWorld(); val (a) = joined(w, 0.0)
        a.sendAt(1.0, 1.0); w.net.runFor(500)
        a.session.leave(); w.net.runFor(1_000)
        assertEquals(PeerStatus.LEFT, w.host.state().peers.single().status)
        assertEquals(1, w.host.state().totalSamples)         // what it sent stays
    }
}
