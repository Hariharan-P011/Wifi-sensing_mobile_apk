package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.plan.Guidance
import com.example.wifisensemobile.plan.Plan

enum class PeerStatus { PENDING, APPROVED, ACTIVE, REJECTED, LEFT }
enum class OffsetKind { NONE, PRIOR, MEASURED }
enum class Phase { LOBBY, CALIBRATING, LIVE, STOPPED }

data class PeerView(
    val peer: String, val deviceId: String?, val model: String, val digits: String, val status: PeerStatus, val role: Role,
    val lastSeenMs: Long, val sampleCount: Int, val offsetDb: Double?, val offsetKind: OffsetKind, val position: Point2?, val target: Point2?
)

data class HostState(
    val phase: Phase, val code: String, val peers: List<PeerView>,
    /** Host-clock end of the running calibration (null when none). */
    val calibrationEndMs: Long?, val calibrationNote: String,
    val points: List<SurveyPoint>, val anchors: List<AnchorSeries>, val totalSamples: Int, val dropped: Int, val sessionId: String = ""
)

/**
 * The host phone's side of a session: owns the plan, the clock and the final map. Everything arrives through [Inbound]
 * (signed, validated, rate limited); [tick] must be called about twice a second.
 */
class HostSession(
    private val transport: MeshTransport,
    private val payload: JoinPayload,
    private val plan: Plan,
    private val hotspot: Point2,
    private val hotspotBssid: String,
    private val hotspotSsid: String,
    val sessionId: String,
    private val clock: () -> Long,
    private val book: CalibrationBook = CalibrationBook(),
    private val onChange: () -> Unit = {}
) : MeshListener {
    private class Peer(val id: String, var name: String, val digits: String) {
        var status = PeerStatus.PENDING; var deviceId: String? = null; var model = name; var role = Role.ROAMER
        var lastSeen = 0L; var samples = 0; var pos: Point2? = null; var target: Point2? = null
        var offset: Double? = null; var kind = OffsetKind.NONE
    }

    private val codec = Codec(payload.secret)
    private val bounds = plan.bounds()
    private val inbound = Inbound(codec) { bounds }
    private val peers = LinkedHashMap<String, Peer>()
    private val samples = ArrayList<Sample>()
    private val knownIds = HashSet<String>()
    private var phase = Phase.LOBBY
    private var calStart = 0L; private var calEnd = 0L; private var calNote = ""
    private val calHost = ArrayList<CalSample>()
    private val calReports = HashMap<String, List<CalSample>>()
    private var hostPoints: List<Point2> = emptyList()
    private var lastPreview = 0L
    private var merged: MergeResult? = null

    init { transport.listener = this }

    fun start() { transport.startAdvertising(payload.code, "WSM-${payload.code}") }

    // ------------------------------------------------------------ host actions

    fun approve(peer: String) {
        val p = peers[peer] ?: return
        if (p.status != PeerStatus.PENDING) return
        if (peers.values.count { it.status == PeerStatus.APPROVED || it.status == PeerStatus.ACTIVE } >= MAX_HELPERS) { reject(peer); return }
        p.status = PeerStatus.APPROVED
        transport.accept(peer); onChange()
    }

    fun reject(peer: String) {
        val p = peers[peer] ?: return
        if (p.status == PeerStatus.PENDING) transport.reject(peer) else transport.disconnect(peer)
        p.status = PeerStatus.REJECTED; onChange()
    }

    fun setRole(peer: String, role: Role) {
        val p = peers[peer]?.takeIf { it.status == PeerStatus.ACTIVE } ?: return
        p.role = role; p.target = null; merged = null
        send(peer, RoleChange(role)); onChange()
    }

    /** The host's own phone reports its connected RSSI during calibration (host clock). */
    fun hostCalibrationReading(rssi: Double) {
        val t = clock()
        if (phase == Phase.CALIBRATING && t in calStart..calEnd) calHost += CalSample(t, rssi)
    }

    /** Readings the host took itself; used only to place the next "go here" targets. */
    fun setHostReadings(points: List<Point2>) { hostPoints = points }

    fun startCalibration(durationMs: Long = CALIBRATION_MS) {
        val active = peers.values.filter { it.status == PeerStatus.ACTIVE }
        if (active.isEmpty()) { calNote = "Nobody has joined yet."; onChange(); return }
        val now = clock()
        phase = Phase.CALIBRATING; calStart = now + START_DELAY_MS; calEnd = calStart + durationMs
        calHost.clear(); calReports.clear(); calNote = ""
        for (p in active) send(p.id, CalibrationStart(calStart, durationMs))
        onChange()
    }

    fun stop() {
        for (p in peers.values.filter { it.status == PeerStatus.ACTIVE }) send(p.id, Leave("host stopped"))
        phase = Phase.STOPPED
        transport.stop(); onChange()
    }

    fun state(): HostState {
        val m = mergedNow()
        return HostState(phase, payload.code, peers.values.map {
            PeerView(it.id, it.deviceId, it.model, it.digits, it.status, it.role, it.lastSeen, it.samples, it.offset, it.kind, it.pos, it.target)
        }, if (phase == Phase.CALIBRATING) calEnd else null, calNote, m.points, m.anchors, samples.size, inbound.totalDropped, sessionId)
    }

    /** Offsets per phone model, for the app to remember. */
    fun calibrationOffsets(): Map<String, Double> = book.snapshot()

    val droppedByReason: Map<DropReason, Int> get() = inbound.dropped.toMap()

    // ------------------------------------------------------------ periodic work

    fun tick() {
        val now = clock()
        var changed = false
        if (phase == Phase.CALIBRATING) {
            val expected = peers.values.filter { it.status == PeerStatus.ACTIVE }.mapNotNull { it.deviceId }
            val all = expected.all { it in calReports }
            if ((now >= calEnd + REPORT_WAIT_MS && all) || now >= calEnd + REPORT_TIMEOUT_MS) { finishCalibration(); changed = true }
        }
        if (phase == Phase.LIVE) {
            changed = assignTargets() || changed
            if (now - lastPreview >= PREVIEW_EVERY_MS) {
                lastPreview = now
                val pv = bounds?.let { PreviewMap.build(it, hotspot, mergedNow().points) }
                if (pv != null) peers.values.filter { it.status == PeerStatus.ACTIVE }.forEach { send(it.id, pv) }
            }
        }
        if (changed) onChange()
    }

    private fun finishCalibration() {
        val failed = ArrayList<String>()
        for (p in peers.values.filter { it.status == PeerStatus.ACTIVE }) {
            val r = calReports[p.deviceId]?.let { Calibration.offset(calHost, it) }
            if (r != null) { p.offset = r.offsetDb; p.kind = OffsetKind.MEASURED; book.record(p.model, r.offsetDb) }
            else failed += p.model
        }
        merged = null
        calNote = if (failed.isEmpty()) "" else "No usable calibration from ${failed.joinToString()}; keep the phones side by side and redo."
        phase = Phase.LIVE
    }

    /** Roamers get the cell farthest from every reading and from the other roamers' targets; a new one once the old one is reached. */
    private fun assignTargets(): Boolean {
        var changed = false
        val pts = mergedNow().points
        val all = pts.map { it.pos } + hostPoints
        for (p in peers.values.filter { it.status == PeerStatus.ACTIVE && it.role == Role.ROAMER }) {
            val reached = p.target != null && p.pos?.let { it.distanceTo(p.target!!) <= REACHED_M } == true
            if (p.target != null && !reached) continue
            val others = peers.values.filter { it !== p && it.status == PeerStatus.ACTIVE }.mapNotNull { it.target }
            val next = Guidance.nextSpotByUncertainty(plan, hotspot, pts, hostPoints + others) ?: Guidance.nextSpot(plan, all + others, hotspot) ?: continue
            p.target = next; send(p.id, GoHere(next.x, next.y)); changed = true
        }
        return changed
    }

    private fun mergedNow(): MergeResult = merged ?: Merge.merge(
        samples, { d -> peers.values.firstOrNull { it.deviceId == d }?.offset ?: 0.0 },
        { d -> peers.values.firstOrNull { it.deviceId == d }?.role == Role.ANCHOR }, sessionId
    ).also { merged = it }

    // ------------------------------------------------------------ transport events

    override fun onConnectionRequest(peer: String, name: String, digits: String) {
        if (phase == Phase.STOPPED) { transport.reject(peer); return }
        if (peers.values.count { it.status == PeerStatus.PENDING } >= MAX_PENDING) { transport.reject(peer); return }
        peers[peer] = Peer(peer, name.take(40), digits); onChange()
    }

    override fun onConnected(peer: String) { peers[peer]?.lastSeen = clock(); onChange() }

    override fun onDisconnected(peer: String) {
        val p = peers[peer] ?: return
        if (p.status != PeerStatus.REJECTED) p.status = PeerStatus.LEFT
        p.target = null; onChange()
    }

    override fun onError(text: String) { calNote = text; onChange() }

    override fun onPayload(peer: String, bytes: ByteArray) {
        val p = peers[peer] ?: return
        when (val v = inbound.receive(peer, bytes, clock())) {
            is Verdict.Dropped -> {
                // a re-sent sample we already hold, or one refused as out of range (it would never be accepted): tell the sender so it stops resending
                (v.msg as? Sample)?.let { if (it.deviceId == p.deviceId && (it.id in knownIds || v.reason == DropReason.OUT_OF_RANGE)) send(peer, Ack(listOf(it.id))) }
            }
            is Verdict.Ok -> { p.lastSeen = clock(); handle(p, v.msg); onChange() }
        }
    }

    private fun handle(p: Peer, m: Msg) {
        if (p.status == PeerStatus.APPROVED && m is JoinRequest) { join(p, m); return }
        if (p.status != PeerStatus.ACTIVE) { inbound.dropped.merge(DropReason.UNEXPECTED, 1, Int::plus); return }
        when (m) {
            is ClockPing -> send(p.id, ClockPong(m.id, m.t0, clock()))
            is Sample -> {
                if (m.deviceId != p.deviceId) { inbound.dropped.merge(DropReason.WRONG_SENDER, 1, Int::plus); return }
                if (knownIds.add(m.id)) { samples += m; p.samples++; p.pos = Point2(m.x, m.y); merged = null }
                send(p.id, Ack(listOf(m.id)))
            }
            is CalibrationReport -> if (m.deviceId == p.deviceId && phase == Phase.CALIBRATING) calReports[m.deviceId] = m.samples
            is Leave -> { p.status = PeerStatus.LEFT; p.target = null; transport.disconnect(p.id) }
            else -> inbound.dropped.merge(DropReason.UNEXPECTED, 1, Int::plus)
        }
    }

    private fun join(p: Peer, m: JoinRequest) {
        if (peers.values.any { it !== p && it.deviceId == m.deviceId && it.status == PeerStatus.ACTIVE }) {
            send(p.id, Reject("This device is already in the session.")); p.status = PeerStatus.REJECTED; transport.disconnect(p.id); return
        }
        inbound.resetSeq(m.deviceId)
        p.deviceId = m.deviceId; p.model = m.model; p.status = PeerStatus.ACTIVE
        book.prior(m.model)?.let { p.offset = it; p.kind = OffsetKind.PRIOR }
        send(p.id, JoinAccepted(sessionId, p.role, PlanDto.of(plan), hotspot.x, hotspot.y, hotspotBssid, hotspotSsid, clock()))
    }

    private fun send(peer: String, m: Msg) = transport.send(peer, codec.encode(m))

    companion object {
        const val MAX_HELPERS = 6
        const val MAX_PENDING = 8
        const val CALIBRATION_MS = 30_000L
        const val START_DELAY_MS = 2_000L
        const val REPORT_WAIT_MS = 500L
        const val REPORT_TIMEOUT_MS = 8_000L
        const val PREVIEW_EVERY_MS = 5_000L
        const val REACHED_M = 1.0
    }
}
