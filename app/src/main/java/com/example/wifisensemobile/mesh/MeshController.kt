package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.plan.Plan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/** Where per-model calibration offsets are remembered between sessions (not a secret). */
interface CalibrationStore {
    fun load(): Map<String, Double>
    fun save(offsets: Map<String, Double>)
}

object NoCalibrationStore : CalibrationStore {
    override fun load() = emptyMap<String, Double>()
    override fun save(offsets: Map<String, Double>) {}
}

/**
 * Runs at most one multi-phone session for the whole app (host or helper) and survives screen changes; the foreground
 * service only keeps the process alive. Secrets live in this object and its sessions only while the session runs.
 * No Android classes here: the radio, clock and signal readers are passed in, so tests drive it with the simulated transport.
 */
class MeshController(
    private val scope: CoroutineScope,
    private val transportFactory: () -> MeshTransport,
    private val clock: () -> Long,
    /** Current connected-link RSSI when the phone is joined to [bssid], else null. */
    private val connectedRssi: (String) -> Double?,
    /** One full reading of the surveyed AP at the current spot (position left at the origin). */
    private val measure: suspend (String) -> SurveyPoint?,
    private val store: CalibrationStore,
    private val deviceId: String,
    private val model: String,
    private val appVersion: String,
    /** True while a session is running: starts or stops the foreground service. */
    private val onActive: (Boolean) -> Unit = {}
) {
    private val _host = MutableStateFlow<HostState?>(null)
    val host: StateFlow<HostState?> = _host.asStateFlow()
    private val _helper = MutableStateFlow<HelperState?>(null)
    val helper: StateFlow<HelperState?> = _helper.asStateFlow()
    private val _payload = MutableStateFlow<JoinPayload?>(null)
    /** The host's QR / typed code. Null when not hosting. */
    val payload: StateFlow<JoinPayload?> = _payload.asStateFlow()
    private val _anchorAt = MutableStateFlow<Point2?>(null)
    val anchorAt: StateFlow<Point2?> = _anchorAt.asStateFlow()

    private var hostSession: HostSession? = null
    private var helperSession: HelperSession? = null
    private var transport: MeshTransport? = null
    private val jobs = ArrayList<Job>()

    val active: Boolean get() = hostSession != null || helperSession != null

    // ------------------------------------------------------------ host

    fun startHost(plan: Plan, hotspot: Point2, bssid: String, ssid: String) {
        if (active) return
        val p = JoinPayload.create()
        val t = transportFactory()
        var s: HostSession? = null
        s = HostSession(t, p, plan, hotspot, bssid, ssid, UUID.randomUUID().toString(), clock, CalibrationBook(store.load())) { s?.let { _host.value = it.state() } }
        hostSession = s; transport = t; _payload.value = p
        s.start(); _host.value = s.state(); onActive(true)
        jobs += scope.launch { var last = Phase.LOBBY; while (isActive) { s.tick(); val st = s.state(); _host.value = st
            if (st.phase == Phase.LIVE && last != Phase.LIVE) store.save(s.calibrationOffsets()); last = st.phase; delay(TICK_MS) } }
        jobs += scope.launch { while (isActive) { if (_host.value?.phase == Phase.CALIBRATING) connectedRssi(bssid)?.let { s.hostCalibrationReading(it) }; delay(1000) } }
    }

    fun approve(peer: String) = hostSession?.approve(peer)
    fun rejectPeer(peer: String) = hostSession?.reject(peer)
    fun setRole(peer: String, role: Role) = hostSession?.setRole(peer, role)
    fun startCalibration() = hostSession?.startCalibration()
    /** The host's own readings, so "go here" targets avoid places already measured. */
    fun setHostReadings(points: List<Point2>) = hostSession?.setHostReadings(points)

    // ------------------------------------------------------------ helper

    fun join(p: JoinPayload) {
        if (active) return
        val t = transportFactory()
        var s: HelperSession? = null
        s = HelperSession(t, deviceId, model, appVersion, clock) { s?.let { _helper.value = it.state; if (it.state.status == HelperStatus.ENDED && helperSession === it) end() } }   // ended by itself (reject, host left, link lost): free the service, keep the final state shown
        helperSession = s; transport = t
        s.join(p); _helper.value = s.state; onActive(true)
        jobs += scope.launch { while (isActive) { s.tick(); _helper.value = s.state; delay(TICK_MS) } }
        jobs += scope.launch { while (isActive) { if (s.state.status == HelperStatus.CALIBRATING) connectedRssi(s.state.bssid)?.let { s.calibrationReading(it) }; delay(1000) } }
        jobs += scope.launch { while (isActive) {                    // an anchor measures its spot over and over
            val at = _anchorAt.value; val st = s.state
            if (st.role == Role.ANCHOR && at != null && st.status == HelperStatus.JOINED) measure(st.bssid)?.let { submit(it.copy(x = at.x, y = at.y)) }
            delay(ANCHOR_PAUSE_MS) } }
    }

    fun confirmDigits() = helperSession?.confirmDigits()
    fun declineDigits() { helperSession?.declineDigits(); end() }
    fun setAnchorPosition(p: Point2?) { _anchorAt.value = p }

    /** A reading taken by this helper phone (any positioning mode) goes to the host. */
    fun submit(p: SurveyPoint) {
        val s = helperSession ?: return
        val st = s.state
        val band = p.band?.substringBefore(' ').orEmpty().takeIf { it in setOf("2.4", "5", "6") } ?: ""
        s.submitSample(p.x, p.y, p.z, (p.bssid ?: st.bssid).lowercase(), band, p.rssi.coerceIn(-120.0, 0.0), (p.stdDev ?: 0.0).coerceIn(0.0, 30.0),
            p.sampleCount.coerceIn(1, 50), if (p.source == "scan") "scan" else "connected")
    }

    // ------------------------------------------------------------ both

    /** Stop (host) or Leave (helper). Everything secret is dropped. */
    fun stop() {
        hostSession?.let { it.stop(); _host.value = it.state() }
        helperSession?.let { it.leave(); _helper.value = it.state }
        end()
    }

    /** Clears the session after the final state has been published (the UI keeps showing "ended" until [dismiss]). */
    private fun end() {
        if (!active) return
        jobs.forEach { it.cancel() }; jobs.clear()
        transport?.stop(); transport = null
        hostSession = null; helperSession = null; _payload.value = null; _anchorAt.value = null
        onActive(false)
    }

    /** Hides the finished session's last screen. */
    fun dismiss() { _host.value = null; _helper.value = null }

    private companion object {
        const val TICK_MS = 500L
        const val ANCHOR_PAUSE_MS = 2_000L
    }
}

/** Calibration offsets per model as "model=dB;..." in SharedPreferences. */
class PrefsCalibrationStore(private val prefs: android.content.SharedPreferences) : CalibrationStore {
    override fun load(): Map<String, Double> = prefs.getString("offsets", "").orEmpty().split(";").mapNotNull {
        val i = it.lastIndexOf('='); if (i <= 0) null else it.substring(0, i) to (it.substring(i + 1).toDoubleOrNull() ?: return@mapNotNull null)
    }.toMap()

    override fun save(offsets: Map<String, Double>) {
        prefs.edit().putString("offsets", offsets.entries.joinToString(";") { "${it.key.replace(';', ' ').replace('=', ' ')}=${it.value}" }).apply()
    }
}
