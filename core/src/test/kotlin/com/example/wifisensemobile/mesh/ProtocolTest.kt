package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.plan.Plan
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64
import java.util.UUID

class ProtocolTest {
    private val secret = ByteArray(16) { it.toByte() }
    private val codec = Codec(secret)
    private val room = Room(6.0, 4.0)
    private fun inbound() = Inbound(codec) { room }
    private fun sample(seq: Long, x: Double = 2.0, rssi: Double = -55.0, sd: Double = 1.5, n: Int = 5, id: String = UUID.randomUUID().toString()) =
        Sample(id, "dev-1", seq, 1000, x, 1.0, null, "aa:bb:cc:dd:ee:ff", "5", rssi, sd, n, "connected")
    private fun recv(i: Inbound, m: Msg, t: Long = 0) = i.receive("p", codec.encode(m), t)
    private fun assertDrop(r: DropReason, v: Verdict) { assertTrue("$v", v is Verdict.Dropped && v.reason == r) }

    @Test fun everyMessageRoundTrips() {
        val plan = PlanDto.of(Plan.rectangle(6.0, 4.0))
        val all = listOf(
            JoinRequest("dev-1", "Pixel 8", "2.0"), JoinAccepted(UUID.randomUUID().toString(), Role.ROAMER, plan, 1.0, 1.0, "aa:bb:cc:dd:ee:ff", "Home", 5),
            Reject("no"), ClockPing(1, 5), ClockPong(1, 5, 9), CalibrationStart(10, 30_000),
            CalibrationReport("dev-1", "Pixel 8", listOf(CalSample(1, -50.0))), sample(1), Ack(listOf(UUID.randomUUID().toString())),
            RoleChange(Role.ANCHOR), GoHere(1.0, 2.0), MapPreview(2, 1, 1.0, Base64.getEncoder().encodeToString(byteArrayOf(10, -1))), Leave("bye")
        )
        val inb = inbound()
        for ((i, m) in all.withIndex()) assertEquals(m, (recv(inb, m, i * 100L) as Verdict.Ok).msg)
        assertEquals(0, inb.totalDropped)
    }

    @Test fun planSurvivesTheWire() {
        val p = Plan.rectangle(6.0, 4.0)
        assertEquals(p, PlanDto.of(p).toPlan())
    }

    @Test fun badMacIsDroppedBeforeParsing() {
        val inb = inbound()
        val b = codec.encode(sample(1)); b[b.size - 3] = (b[b.size - 3] + 1).toByte()
        assertDrop(DropReason.BAD_MAC, inb.receive("p", b, 0))
        assertDrop(DropReason.BAD_MAC, inb.receive("p", Codec(ByteArray(16) { 9 }).encode(sample(1)), 100))
        assertEquals(2, inb.dropped[DropReason.BAD_MAC])
    }

    @Test fun signedButUnparseableBodyIsMalformed() {
        val head = byteArrayOf(1, 8)
        val body = "{not json".toByteArray()
        val mac = javax.crypto.Mac.getInstance("HmacSHA256").apply { init(javax.crypto.spec.SecretKeySpec(secret, "HmacSHA256")) }.doFinal(head + body)
        assertDrop(DropReason.MALFORMED, inbound().receive("p", head + mac + body, 0))
    }

    @Test fun unknownVersionAndTypeAreDropped() {
        val inb = inbound()
        val b = codec.encode(Leave()); b[0] = 2
        assertDrop(DropReason.BAD_VERSION, inb.receive("p", b, 0))
        val c = codec.encode(Leave()); c[1] = 99
        assertDrop(DropReason.BAD_TYPE, inb.receive("p", c, 100))
    }

    @Test fun oversizeIsDropped() {
        val inb = inbound()
        assertDrop(DropReason.OVERSIZE, inb.receive("p", ByteArray(Codec.MAX_BYTES + Codec.HEADER + 1).also { it[0] = 1; it[1] = 8 }, 0))
        assertDrop(DropReason.OVERSIZE, inb.receive("p", ByteArray(Codec.MAX_PREVIEW_BYTES + Codec.HEADER + 1), 100))
        assertDrop(DropReason.OVERSIZE, recv(inb, Leave("x".repeat(70_000)), 200))     // 64 KB cap for ordinary messages
    }

    @Test fun outOfRangeValuesAreDropped() {
        val inb = inbound()
        var t = 0L
        fun bad(m: Msg) = assertDrop(DropReason.OUT_OF_RANGE, recv(inb, m, t.also { t += 100 }))
        bad(sample(1, rssi = 5.0)); bad(sample(2, rssi = -121.0))
        bad(sample(3, x = 7.0)); bad(sample(4, x = -0.6))          // plan is 6 m wide, +-0.5 m allowed
        bad(sample(5, sd = 31.0)); bad(sample(6, sd = -1.0))
        bad(sample(7, n = 0)); bad(sample(8, n = 51))
        bad(sample(9).copy(band = "7")); bad(sample(10).copy(source = "x")); bad(sample(11).copy(id = "not an id!"))
        bad(GoHere(100.0, 1.0)); bad(CalibrationReport("d", "m", listOf(CalSample(1, 10.0))))
        bad(MapPreview(2, 2, 1.0, Base64.getEncoder().encodeToString(ByteArray(3))))
        assertTrue(recv(inb, sample(12, x = 6.4)) is Verdict.Ok)    // inside the 0.5 m slack
    }

    @Test fun sequenceMustIncreasePerDevice() {
        val inb = inbound()
        assertTrue(recv(inb, sample(5), 0) is Verdict.Ok)
        assertDrop(DropReason.NON_INCREASING_SEQ, recv(inb, sample(5), 100))
        assertDrop(DropReason.NON_INCREASING_SEQ, recv(inb, sample(4), 200))
        assertTrue(recv(inb, sample(6), 300) is Verdict.Ok)
        assertTrue(recv(inb, sample(1).copy(deviceId = "dev-2"), 400) is Verdict.Ok)   // another device has its own counter
        val d = recv(inb, sample(6), 500) as Verdict.Dropped
        assertNotNull(d.msg)                                                            // the host can still ack a known id
    }

    @Test fun rejoinRestartsSequenceAndAnotherPeerCannotPoisonIt() {
        val inb = inbound()
        assertTrue(inb.receive("p", codec.encode(sample(5)), 0) is Verdict.Ok)
        inb.receive("q", codec.encode(sample(900)), 100)                                // peer q claims dev-1: its own counter only
        assertTrue(inb.receive("p", codec.encode(sample(6)), 200) is Verdict.Ok)
        inb.resetSeq("dev-1")                                                           // dev-1 rejoined: counting starts over
        assertTrue(inb.receive("p", codec.encode(sample(1)), 300) is Verdict.Ok)
    }

    @Test fun moreThanTwentyMessagesPerSecondPerPeerAreDropped() {
        val inb = inbound()
        repeat(20) { assertTrue(recv(inb, Leave(), it * 10L) is Verdict.Ok) }
        assertDrop(DropReason.RATE_LIMIT, recv(inb, Leave(), 250))
        assertTrue(inb.receive("other", codec.encode(Leave()), 250) is Verdict.Ok)       // per peer
        assertTrue(recv(inb, Leave(), 1100) is Verdict.Ok)                                // window slides
        assertEquals(1, inb.dropped[DropReason.RATE_LIMIT])
    }

    @Test fun joinPayloadRoundTripsByQrAndByWords() {
        val p = JoinPayload.create()
        val q = JoinPayload.fromQr(p.toQr())!!
        assertEquals(p.code, q.code); assertArrayEquals(p.secret, q.secret)
        val w = JoinPayload.fromTyped(p.code.lowercase(), p.words().uppercase().replace(" ", "  "))!!
        assertArrayEquals(p.secret, w.secret)                      // QR and typed words end with the same 128-bit key
        assertEquals(16, p.secret.size); assertEquals(6, p.words().split(" ").size)
        assertFalse(p.secret.copyOf(9).contentEquals(p.seed))      // the key is stretched, not the seed itself
        assertNotEquals(JoinPayload(p.code, p.seed).secret.toList(), JoinPayload("ZZZZ", p.seed).secret.toList())   // salt = code
        assertNull(JoinPayload.fromQr("wsm2:ABCD:short")); assertNull(JoinPayload.fromQr("wsm1:ABCD:AAAAAAAAAAAA"))
        assertNull(JoinPayload.fromTyped("ABCD", "baba baba")); assertNull(JoinPayload.fromTyped("AB", p.words()))
        assertNotEquals(JoinPayload.create().toQr(), JoinPayload.create().toQr())
    }

    @Test fun pbkdf2MatchesKnownVectorsAndJoinTakesUnderASecond() {
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        assertEquals("120fb6cffcf8b32c43e7225256c4f837", hex(Pbkdf2.hmacSha256("password".toByteArray(), "salt".toByteArray(), 1, 16)))
        assertEquals("ae4d0c95af6b46d32d0adff928f06dd0", hex(Pbkdf2.hmacSha256("password".toByteArray(), "salt".toByteArray(), 2, 16)))
        val p = JoinPayload.create(); val t0 = System.nanoTime(); p.secret
        println("PBKDF2 join key: ${(System.nanoTime() - t0) / 1_000_000} ms on this JVM")
        assertTrue((System.nanoTime() - t0) < 1_000_000_000L)
    }

    @Test fun planWithHugeCoordinatesIsRefused() {
        val bad = PlanDto(listOf(ShapeDto(listOf(0.0, 0.0, 1e9, 0.0, 1.0, 1.0), "DRYWALL")), emptyList(), emptyList(), emptyList())
        val m = JoinAccepted(UUID.randomUUID().toString(), Role.ROAMER, bad, 1.0, 1.0, "", "", 0)
        assertDrop(DropReason.OUT_OF_RANGE, Inbound(codec) { null }.receive("p", codec.encode(m), 0))
    }
}
