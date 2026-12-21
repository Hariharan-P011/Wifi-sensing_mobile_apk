package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.Room
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class DropReason { OVERSIZE, BAD_VERSION, BAD_TYPE, BAD_MAC, MALFORMED, OUT_OF_RANGE, NON_INCREASING_SEQ, RATE_LIMIT, WRONG_SENDER, UNEXPECTED }

/** Result of reading one wire message. [msg] is set for a drop only when the body was parsed (sequence drops), so the host can still ack a known id. */
sealed interface Verdict {
    data class Ok(val msg: Msg) : Verdict
    data class Dropped(val reason: DropReason, val msg: Msg? = null) : Verdict
}

/**
 * Wire format: version(1) | type(1) | HMAC-SHA256(32) over version+type+body | body (JSON, UTF-8).
 * The MAC is checked before the body is parsed. The key is the 128-bit session secret from the QR code.
 */
class Codec(secret: ByteArray) {
    private val key = SecretKeySpec(secret.copyOf(), "HmacSHA256")
    private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

    private fun mac(data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(key); doFinal(data) }

    fun encode(m: Msg): ByteArray {
        val (tag, body) = when (m) {
            is JoinRequest -> 1 to json.encodeToString(JoinRequest.serializer(), m)
            is JoinAccepted -> 2 to json.encodeToString(JoinAccepted.serializer(), m)
            is Reject -> 3 to json.encodeToString(Reject.serializer(), m)
            is ClockPing -> 4 to json.encodeToString(ClockPing.serializer(), m)
            is ClockPong -> 5 to json.encodeToString(ClockPong.serializer(), m)
            is CalibrationStart -> 6 to json.encodeToString(CalibrationStart.serializer(), m)
            is CalibrationReport -> 7 to json.encodeToString(CalibrationReport.serializer(), m)
            is Sample -> 8 to json.encodeToString(Sample.serializer(), m)
            is Ack -> 9 to json.encodeToString(Ack.serializer(), m)
            is RoleChange -> 10 to json.encodeToString(RoleChange.serializer(), m)
            is GoHere -> 11 to json.encodeToString(GoHere.serializer(), m)
            is MapPreview -> 12 to json.encodeToString(MapPreview.serializer(), m)
            is Leave -> 13 to json.encodeToString(Leave.serializer(), m)
        }
        val head = byteArrayOf(PROTOCOL_VERSION.toByte(), tag.toByte())
        val bytes = body.toByteArray(Charsets.UTF_8)
        return head + mac(head + bytes) + bytes
    }

    /** Size, version, MAC, then parse. Range and sequence checks are the [Inbound]'s job. */
    fun decode(data: ByteArray): Verdict {
        if (data.size > MAX_PREVIEW_BYTES + HEADER) return Verdict.Dropped(DropReason.OVERSIZE)
        if (data.size < HEADER) return Verdict.Dropped(DropReason.MALFORMED)
        if (data[0].toInt() != PROTOCOL_VERSION) return Verdict.Dropped(DropReason.BAD_VERSION)
        val tag = data[1].toInt()
        if (tag !in 1..13) return Verdict.Dropped(DropReason.BAD_TYPE)
        if (data.size - HEADER > if (tag == 12) MAX_PREVIEW_BYTES else MAX_BYTES) return Verdict.Dropped(DropReason.OVERSIZE)
        val body = data.copyOfRange(HEADER, data.size)
        val expected = mac(data.copyOfRange(0, 2) + body)
        if (!MessageDigest.isEqual(expected, data.copyOfRange(2, HEADER))) return Verdict.Dropped(DropReason.BAD_MAC)
        val s = String(body, Charsets.UTF_8)
        return try {
            Verdict.Ok(when (tag) {
                1 -> json.decodeFromString(JoinRequest.serializer(), s)
                2 -> json.decodeFromString(JoinAccepted.serializer(), s)
                3 -> json.decodeFromString(Reject.serializer(), s)
                4 -> json.decodeFromString(ClockPing.serializer(), s)
                5 -> json.decodeFromString(ClockPong.serializer(), s)
                6 -> json.decodeFromString(CalibrationStart.serializer(), s)
                7 -> json.decodeFromString(CalibrationReport.serializer(), s)
                8 -> json.decodeFromString(Sample.serializer(), s)
                9 -> json.decodeFromString(Ack.serializer(), s)
                10 -> json.decodeFromString(RoleChange.serializer(), s)
                11 -> json.decodeFromString(GoHere.serializer(), s)
                12 -> json.decodeFromString(MapPreview.serializer(), s)
                else -> json.decodeFromString(Leave.serializer(), s)
            })
        } catch (e: IllegalArgumentException) {      // SerializationException is one
            Verdict.Dropped(DropReason.MALFORMED)
        }
    }

    companion object {
        const val HEADER = 34
        const val MAX_BYTES = 64 * 1024
        const val MAX_PREVIEW_BYTES = 256 * 1024
    }
}

/**
 * Everything a phone does with bytes from one peer before it believes them: decode (size, version, MAC), rate limit,
 * range checks, per-device sequence. Anything refused is dropped and counted in [dropped]. [bounds] is the plan's survey area.
 */
class Inbound(private val codec: Codec, private val bounds: () -> Room?) {
    val dropped = HashMap<DropReason, Int>()
    val totalDropped: Int get() = dropped.values.sum()
    private val lastSeq = HashMap<Pair<String, String>, Long>()

    /** A device (re)joined: its sequence numbers start again from the beginning. */
    fun resetSeq(deviceId: String) { lastSeq.keys.removeAll { it.second == deviceId } }
    private val recent = HashMap<String, ArrayDeque<Long>>()

    private fun drop(r: DropReason, msg: Msg? = null): Verdict { dropped.merge(r, 1, Int::plus); return Verdict.Dropped(r, msg) }

    fun receive(peer: String, bytes: ByteArray, nowMs: Long): Verdict {
        val q = recent.getOrPut(peer) { ArrayDeque() }
        while (q.isNotEmpty() && nowMs - q.first() >= 1000) q.removeFirst()
        if (q.size >= MAX_PER_SECOND) return drop(DropReason.RATE_LIMIT)
        q.addLast(nowMs)
        val v = codec.decode(bytes)
        if (v is Verdict.Dropped) return drop(v.reason)
        val msg = (v as Verdict.Ok).msg
        if (!Validate.inRange(msg, bounds())) return drop(DropReason.OUT_OF_RANGE, msg)
        if (msg is Sample) {
            val key = peer to msg.deviceId        // per sender: another phone claiming this deviceId cannot move its counter
            val last = lastSeq[key]
            if (last != null && msg.seq <= last) return drop(DropReason.NON_INCREASING_SEQ, msg)
            lastSeq[key] = msg.seq
        }
        return v
    }

    companion object { const val MAX_PER_SECOND = 20 }
}

object Validate {
    private val ID = Regex("[A-Za-z0-9_-]{1,64}")
    private val UUID = Regex("[0-9a-fA-F-]{8,36}")
    private val BSSID = Regex("[0-9A-Fa-f:]{0,17}")
    private val BANDS = setOf("2.4", "5", "6", "")
    private val SOURCES = setOf("connected", "scan")
    private const val SLACK = 0.5

    private fun finite(vararg d: Double) = d.all { it.isFinite() }
    private fun text(s: String, max: Int = 64) = s.length <= max
    private fun rssi(d: Double) = d.isFinite() && d in -120.0..0.0
    private fun inside(x: Double, y: Double, b: Room?) =
        finite(x, y) && (if (b == null) x in -SLACK..500.0 && y in -SLACK..500.0 else x in -SLACK..b.widthM + SLACK && y in -SLACK..b.lengthM + SLACK)

    /** Range check of one decoded message. [bounds] is the survey area (null before the plan is known). */
    fun inRange(m: Msg, bounds: Room?): Boolean = when (m) {
        is JoinRequest -> ID.matches(m.deviceId) && text(m.model) && text(m.appVersion, 32)
        is JoinAccepted -> UUID.matches(m.sessionId) && planOk(m.plan) && finite(m.hotspotX, m.hotspotY) &&
            m.hotspotX in 0.0..500.0 && m.hotspotY in 0.0..500.0 && BSSID.matches(m.bssid) && text(m.ssid, 32) && m.hostTimeMs >= 0
        is Reject -> text(m.reason, 200)
        is ClockPing -> m.t0 >= 0
        is ClockPong -> m.t0 >= 0 && m.hostTimeMs >= 0
        is CalibrationStart -> m.startHostTimeMs >= 0 && m.durationMs in 1_000..120_000
        is CalibrationReport -> ID.matches(m.deviceId) && text(m.model) && m.samples.size <= 300 && m.samples.all { it.hostTimeMs >= 0 && rssi(it.rssi) }
        is Sample -> UUID.matches(m.id) && ID.matches(m.deviceId) && m.seq >= 0 && m.hostTimeMs >= 0 && inside(m.x, m.y, bounds) &&
            (m.z == null || (m.z.isFinite() && m.z in -10.0..50.0)) && BSSID.matches(m.bssid) && m.band in BANDS && rssi(m.rssiMedian) &&
            m.stdDev.isFinite() && m.stdDev in 0.0..30.0 && m.sampleCount in 1..50 && m.source in SOURCES
        is Ack -> m.ids.size <= 200 && m.ids.all { UUID.matches(it) }
        is RoleChange -> true
        is GoHere -> inside(m.x, m.y, bounds)
        is MapPreview -> m.cols in 1..128 && m.rows in 1..128 && m.cellM.isFinite() && m.cellM in 0.05..50.0 && base64Size(m.data) == m.cols * m.rows
        is Leave -> text(m.reason, 200)
    }

    private fun base64Size(s: String): Int = try { Base64.getDecoder().decode(s).size } catch (e: IllegalArgumentException) { -1 }

    private fun planOk(p: PlanDto): Boolean {
        fun shapeOk(s: ShapeDto) = s.pts.size in 6..400 && s.pts.size % 2 == 0 && s.pts.all { it.isFinite() && it in 0.0..500.0 } && text(s.material)
        return p.rooms.size in 1..50 && p.rooms.all(::shapeOk) && p.obstacles.size <= 200 && p.obstacles.all(::shapeOk) &&
            p.walls.size <= 500 && p.walls.all { listOf(it.x1, it.y1, it.x2, it.y2).all { v -> v.isFinite() && v in 0.0..500.0 } && text(it.material) } &&
            p.openings.size <= 500 && p.openings.all { o -> o.size == 4 && o.all { v -> v.isFinite() && v in 0.0..500.0 } }
    }

    fun newSecret(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }
}
