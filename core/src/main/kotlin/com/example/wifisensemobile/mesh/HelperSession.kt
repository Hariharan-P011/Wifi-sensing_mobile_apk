package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.plan.Plan
import java.util.UUID

enum class HelperStatus { IDLE, SEARCHING, CONFIRM_DIGITS, CONNECTING, JOINING, JOINED, CALIBRATING, ENDED }

data class HelperState(
    val status: HelperStatus = HelperStatus.IDLE, val digits: String? = null, val role: Role? = null,
    val plan: Plan? = null, val hotspot: Point2? = null, val bssid: String = "", val ssid: String = "", val sessionId: String? = null,
    val target: Point2? = null, val sent: Int = 0, val unacked: Int = 0, val clockSamples: Int = 0, val clockReady: Boolean = false,
    val preview: MapPreview? = null, val message: String = "", val dropped: Int = 0
)

/** A helper phone's side: joins a host, syncs its clock, reports calibration and sends [Sample]s until the host acks them. */
class HelperSession(
    private val transport: MeshTransport,
    private val deviceId: String,
    private val model: String,
    private val appVersion: String,
    private val clock: () -> Long,
    private val onChange: () -> Unit = {}
) : MeshListener {
    private var codec: Codec? = null
    private var inbound: Inbound? = null
    private var host: String? = null
    private val sync = ClockSync()
    private var st = HelperState()
    private var pingId = 0; private var lastPing: Long? = null
    private var seq = 0L
    private val outbox = LinkedHashMap<String, Pair<Sample, Long>>()
    private var calStart = 0L; private var calEnd = 0L
    private val calReadings = ArrayList<CalSample>()

    val state: HelperState get() = st.copy(unacked = outbox.size, clockSamples = sync.samples, clockReady = sync.ready, dropped = inbound?.totalDropped ?: 0)

    init { transport.listener = this }

    private fun set(f: (HelperState) -> HelperState) { st = f(st); onChange() }

    fun join(p: JoinPayload) {
        codec = Codec(p.secret)
        inbound = Inbound(codec!!) { st.plan?.bounds() }
        set { it.copy(status = HelperStatus.SEARCHING, message = "Looking for the session...") }
        transport.startDiscovery(p.code, model)
    }

    /** The user compared the digits with the host's screen and they match. */
    fun confirmDigits() { host?.let { transport.accept(it); set { s -> s.copy(status = HelperStatus.CONNECTING, message = "Waiting for the host to approve...") } } }

    fun declineDigits() { host?.let { transport.reject(it) }; set { it.copy(status = HelperStatus.ENDED, message = "Digits did not match. Not joined.") } }

    fun leave() {
        host?.let { send(it, Leave("left")); transport.disconnect(it) }
        transport.stop(); secretsGone()
        set { it.copy(status = HelperStatus.ENDED, message = "You left the session.") }
    }

    private fun secretsGone() { codec = null; inbound = null; outbox.clear() }

    /** One reading to send to the host. Position is in plan metres. */
    fun submitSample(x: Double, y: Double, z: Double?, bssid: String, band: String, median: Double, stdDev: Double, count: Int, source: String): Boolean {
        val h = host ?: return false
        if (st.status != HelperStatus.JOINED && st.status != HelperStatus.CALIBRATING) return false
        val now = clock()
        val room = st.plan?.bounds()      // a step walk can drift past the walls: keep the point on the plan
        val cx = room?.let { x.coerceIn(0.0, it.widthM) } ?: x; val cy = room?.let { y.coerceIn(0.0, it.lengthM) } ?: y
        val s = Sample(UUID.randomUUID().toString(), deviceId, ++seq, sync.toHost(now), cx, cy, z, bssid, band, median, stdDev, count, source)
        outbox[s.id] = s to now
        send(h, s); onChange(); return true
    }

    /** Connected RSSI, about once a second, while calibrating (the host says when). */
    fun calibrationReading(rssi: Double) {
        val t = sync.toHost(clock())
        if (st.status == HelperStatus.CALIBRATING && t in calStart..calEnd) calReadings += CalSample(t, rssi)
    }

    fun tick() {
        val h = host ?: return
        val now = clock()
        if (st.status == HelperStatus.JOINED || st.status == HelperStatus.CALIBRATING) {
            if (lastPing == null || now - lastPing!! >= (if (sync.ready) RESYNC_MS else PING_MS)) { lastPing = now; send(h, ClockPing(++pingId, now)) }
            // a resend takes a new sequence number (the host de-duplicates by id), so one that was dropped as out of order is not refused again
            for ((id, e) in outbox.entries.toList()) if (now - e.second >= RESEND_MS) { val again = e.first.copy(seq = ++seq); send(h, again); outbox[id] = again to now }
        }
        if (st.status == HelperStatus.CALIBRATING && sync.toHost(now) >= calEnd) {
            send(h, CalibrationReport(deviceId, model, calReadings.toList()))
            set { it.copy(status = HelperStatus.JOINED, message = "Calibration sent.") }
        }
    }

    // ------------------------------------------------------------ transport events

    override fun onConnectionRequest(peer: String, name: String, digits: String) {
        if (host != null) { transport.reject(peer); return }
        host = peer
        set { it.copy(status = HelperStatus.CONFIRM_DIGITS, digits = digits, message = "Check that $digits is also on the host's screen.") }
    }

    override fun onConnected(peer: String) {
        set { it.copy(status = HelperStatus.JOINING, message = "Joining...") }
        send(peer, JoinRequest(deviceId, model, appVersion))
    }

    override fun onDisconnected(peer: String) {
        if (peer == host && st.status != HelperStatus.ENDED) set { it.copy(status = HelperStatus.ENDED, message = "Disconnected from the host.") }
    }

    override fun onError(text: String) = set { it.copy(message = text) }

    override fun onPayload(peer: String, bytes: ByteArray) {
        if (peer != host) return
        val v = inbound?.receive(peer, bytes, clock()) ?: return
        if (v !is Verdict.Ok) { onChange(); return }
        when (val m = v.msg) {
            is JoinAccepted -> if (st.status == HelperStatus.JOINING) {
                sync.seed(clock(), m.hostTimeMs)     // rough first guess; real pings follow
                set { it.copy(status = HelperStatus.JOINED, role = m.role, plan = m.plan.toPlan(), hotspot = Point2(m.hotspotX, m.hotspotY),
                    bssid = m.bssid, ssid = m.ssid, sessionId = m.sessionId, message = "Joined.") }
            }
            is Reject -> set { it.copy(status = HelperStatus.ENDED, message = m.reason) }
            is ClockPong -> sync.add(m.t0, m.hostTimeMs, clock())
            is CalibrationStart -> if (st.status == HelperStatus.JOINED) {
                calStart = m.startHostTimeMs; calEnd = m.startHostTimeMs + m.durationMs; calReadings.clear()
                set { it.copy(status = HelperStatus.CALIBRATING, message = "Calibrating: keep this phone next to the host's.") }
            }
            is Ack -> { m.ids.forEach { outbox.remove(it) }; set { it.copy(sent = it.sent + m.ids.size) } }
            is RoleChange -> set { it.copy(role = m.role, target = null) }
            is GoHere -> set { it.copy(target = Point2(m.x, m.y)) }
            is MapPreview -> set { it.copy(preview = m) }
            is Leave -> { transport.stop(); secretsGone(); set { it.copy(status = HelperStatus.ENDED, message = "The host ended the session.") } }
            else -> {}
        }
    }

    private fun send(peer: String, m: Msg) { codec?.let { transport.send(peer, it.encode(m)) } }

    companion object {
        const val PING_MS = 300L
        const val RESYNC_MS = 30_000L
        const val RESEND_MS = 6_000L
    }
}
