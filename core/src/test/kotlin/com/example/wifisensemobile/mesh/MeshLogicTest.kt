package com.example.wifisensemobile.mesh

import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import java.util.UUID

class MeshLogicTest {
    @Test fun clockSyncUsesTheMinimumRoundTrip() {
        val sync = ClockSync()
        val trueOffset = 5_000L                     // host clock = local + 5000
        // (outbound ms, inbound ms): the symmetric 10/10 exchange is the one to trust
        val legs = listOf(80 to 20, 25 to 90, 10 to 10, 60 to 60, 40 to 15, 100 to 100)
        var local = 1_000L
        for ((i, l) in legs.withIndex()) {
            val t0 = local; val hostTime = t0 + l.first + trueOffset; val t3 = t0 + l.first + l.second
            sync.add(t0, hostTime, t3); local += 1000
            assertEquals(i + 1 >= ClockSync.MIN_SAMPLES, sync.ready)
        }
        assertEquals(trueOffset.toDouble(), sync.offsetMs, 1.0)
        assertEquals(10_000L + trueOffset, sync.toHost(10_000))
    }

    private fun series(from: Long, n: Int, f: (Int) -> Double) = (0 until n).map { CalSample(from + it * 1000L + 100, f(it)) }

    @Test fun calibrationRecoversTheOffsetFromTimeAlignedSamples() {
        val rnd = Random(3)
        val host = series(10_000, 30) { -50.0 + rnd.nextGaussian() * 2 }
        val dev = host.map { CalSample(it.hostTimeMs + 300, it.rssi + 4.0 + rnd.nextGaussian() * 1.5) }   // same second, +4 dB
        val r = Calibration.offset(host, dev)!!
        assertEquals(4.0, r.offsetDb, 1.0)
        assertTrue(r.buckets >= 28)
    }

    @Test fun calibrationIgnoresSamplesThatDoNotOverlapInTime() {
        val host = series(10_000, 30) { -50.0 }
        assertNull(Calibration.offset(host, series(100_000, 30) { -40.0 }))
        assertNull(Calibration.offset(host, series(10_000, 4) { -40.0 }))        // too few seconds
    }

    @Test fun bookRemembersPerModel() {
        val b = CalibrationBook(); assertNull(b.prior("Pixel 8")); b.record("Pixel 8", -3.5)
        assertEquals(-3.5, CalibrationBook(b.snapshot()).prior("Pixel 8")!!, 0.0)
    }

    private fun s(dev: String, x: Double, y: Double, rssi: Double, sd: Double = 1.0, id: String = UUID.randomUUID().toString(), t: Long = 0) =
        Sample(id, dev, 0, t, x, y, null, "aa:bb", "5", rssi, sd, 5, "connected")

    @Test fun mergeDropsDuplicateIdsAndAppliesOffsets() {
        val dupe = s("a", 1.0, 1.0, -60.0, id = "11111111-1111")
        val m = Merge.merge(listOf(dupe, dupe, s("b", 4.0, 4.0, -50.0)), { if (it == "b") 5.0 else 0.0 }, { false }, "sess")
        assertEquals(1, m.duplicates)
        assertEquals(2, m.points.size)
        assertEquals(-55.0, m.points.first { it.x > 3 }.rssi, 1e-9)       // b reads 5 dB hot: -50 - 5
        assertTrue(m.points.all { it.sessionId == "sess" && it.deviceId != null })
    }

    @Test fun precisePhoneOutweighsNoisyOneAtTheSameSpot() {
        val m = Merge.merge(listOf(s("a", 2.0, 2.0, -60.0, sd = 0.5), s("b", 2.1, 2.0, -70.0, sd = 8.0)), { 0.0 }, { false }, null)
        assertEquals(1, m.points.size)
        // weights 1/1.25 = 0.8 and 1/65: the mean sits very near the precise reading
        assertEquals(-60.0, m.points[0].rssi, 0.2)
        assertTrue(m.points[0].stdDev!! > 0.5)
    }

    @Test fun anchorSeriesReportsSpreadAndFlagsFluctuation() {
        val steady = (0..9).map { s("anchor1", 1.0, 1.0, -55.0 + (it % 3) - 1) }                 // 2 dB spread
        val swingy = (0..9).map { s("anchor2", 5.0, 2.0, -50.0 - it * 1.5) }                      // 13.5 dB spread
        val m = Merge.merge(steady + swingy, { 0.0 }, { it.startsWith("anchor") }, null)
        assertEquals(2, m.points.size)
        val a1 = m.anchors.first { it.deviceId == "anchor1" }; val a2 = m.anchors.first { it.deviceId == "anchor2" }
        assertEquals(-55.0, a1.median, 0.01); assertEquals(-56.0, a1.min, 0.01); assertEquals(-54.0, a1.max, 0.01)
        assertFalse(a1.fluctuating); assertTrue(a2.fluctuating)
    }

    @Test fun chunkerSplitsAndReassembles() {
        val data = ByteArray(100_000) { (it * 7).toByte() }
        val chunks = Chunker.split(5, data, 30_000)
        assertTrue(chunks.all { it.size <= 30_000 })
        val r = Chunker.Reassembler()
        val out = chunks.reversed().map { r.add(it) }.filterNotNull()          // out of order is fine
        assertEquals(1, out.size); assertArrayEquals(data, out[0])
        assertNull(Chunker.Reassembler(maxBytes = 1000).add(Chunker.split(1, ByteArray(5000), 30_000)[0]))
    }
}
