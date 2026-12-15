package com.example.wifisensemobile.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.wifisensemobile.congestion.ChannelCongestion
import com.example.wifisensemobile.congestion.ChannelRecommendation
import com.example.wifisensemobile.congestion.CongestionAnalyzer
import com.example.wifisensemobile.congestion.NetworkRank
import com.example.wifisensemobile.database.SurveyEntity
import com.example.wifisensemobile.database.SurveyPointEntity
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.database.WifiScanEntity
import com.example.wifisensemobile.drone.DroneDetector
import com.example.wifisensemobile.drone.DroneFinding
import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.signal.SignalAnalyzer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the Networks and Drone tabs show. */
data class ScanUiState(
    val networks: List<WifiNetwork> = emptyList(),
    val smoothedRssi: Map<String, Double> = emptyMap(),
    val status: String = "Tap Scan to discover nearby Wi-Fi access points.",
    val lastUpdated: String = "Not scanned yet",
    val myHotspotBssid: String? = null,
    val congestion: Map<Band, List<ChannelCongestion>> = emptyMap(),
    val recommendations: Map<Band, ChannelRecommendation> = emptyMap(),
    val ranking: List<NetworkRank> = emptyList(),
    val droneFindings: List<DroneFinding> = emptyList(),
    val autoScan: Boolean = false,
    val supports5Ghz: Boolean = true
) {
    val myHotspot: WifiNetwork? get() = networks.firstOrNull { it.bssid.equals(myHotspotBssid, true) }
}

enum class SurveyStage { ROOM, HOTSPOT, MEASURE }

data class SurveyUiState(
    val stage: SurveyStage = SurveyStage.ROOM,
    val widthText: String = "",
    val lengthText: String = "",
    val room: Room? = null,
    val hotspotPos: Point2? = null,
    val hotspotSsid: String = "",
    val hotspotBssid: String = "",
    val points: List<SurveyPoint> = emptyList(),
    val measuring: Boolean = false,
    val message: String = "",
    val savedSurveyId: Long? = null,
    val showValues: Boolean = true,
    val grid: HeatGrid? = null,
    val fieldError: String? = null
)

data class SavedSurvey(val id: Long, val name: String, val widthM: Double, val lengthM: Double, val points: Int)

class WifiSenseViewModel(app: Application) : AndroidViewModel(app) {
    private val scanner = WifiScanner(app)
    private val db = WifiDatabase.getInstance(app)
    private val signalAnalyzer = SignalAnalyzer()
    private val droneDetector = DroneDetector()

    private val _scan = MutableStateFlow(ScanUiState(supports5Ghz = scanner.supports5Ghz))
    val scan: StateFlow<ScanUiState> = _scan.asStateFlow()

    private val _survey = MutableStateFlow(SurveyUiState())
    val survey: StateFlow<SurveyUiState> = _survey.asStateFlow()

    val savedSurveys: StateFlow<List<SavedSurvey>> =
        combine(db.surveyDao().observeSurveys(), db.surveyDao().observePointCounts()) { surveys, counts ->
            val byId = counts.associate { it.surveyId to it.count }
            surveys.map { SavedSurvey(it.id, it.name, it.widthM, it.lengthM, byId[it.id] ?: 0) }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Fires after every scan broadcast; used by survey measurement to wait for fresh results. */
    private val scanTicks = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)

    private var autoJob: Job? = null

    init {
        viewModelScope.launch {
            scanner.updates().collect { update ->
                publish(if (update.fresh) "Fresh scan results received." else "Android returned cached or throttled results.")
                scanTicks.tryEmit(update.fresh)
            }
        }
        viewModelScope.launch { db.wifiScanDao().deleteOlderThan(System.currentTimeMillis() - 7L * 24 * 3600 * 1000) }
        if (hasPermission()) publish("Showing the latest results Android has cached. Tap Scan for a fresh one.")
    }

    // ---------------------------------------------------------------- scanning

    fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        getApplication(), Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    private fun locationEnabled(): Boolean {
        if (Build.VERSION.SDK_INT < 28) return true
        val lm = getApplication<Application>().getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
        return lm.isLocationEnabled
    }

    fun onPermissionDenied() = _scan.update { it.copy(status = "Location permission is required to read Wi-Fi scan results.") }

    fun scanNow() {
        if (!hasPermission()) { onPermissionDenied(); return }
        if (!locationEnabled()) {
            _scan.update { it.copy(status = "Turn on Location services, then scan again.") }
            return
        }
        val started = scanner.requestScan()
        _scan.update {
            it.copy(status = if (started) "Scan requested. Waiting for Android results..."
            else "Scan throttled by Android (about 4 per 2 minutes). Showing the latest results.")
        }
        publish(_scan.value.status)
    }

    fun setAutoScan(on: Boolean) {
        _scan.update { it.copy(autoScan = on) }
        autoJob?.cancel()
        if (on) autoJob = viewModelScope.launch {
            while (true) { scanNow(); delay(AUTO_SCAN_MS) }
        }
    }

    fun setMyHotspot(bssid: String?) {
        _scan.update { it.copy(myHotspotBssid = bssid) }
        publish(_scan.value.status)
    }

    private fun publish(message: String) {
        val found = scanner.readLatestResults()
        val mine = _scan.value.myHotspotBssid
        val exclude = setOfNotNull(mine)
        val congestion = buildMap<Band, List<ChannelCongestion>> {
            put(Band.GHZ_2_4, CongestionAnalyzer.analyze(found, Band.GHZ_2_4, exclude))
            put(Band.GHZ_5, CongestionAnalyzer.analyze(found, Band.GHZ_5, exclude))
        }
        val myNet = found.firstOrNull { it.bssid.equals(mine, true) }
        val recs = buildMap<Band, ChannelRecommendation> {
            congestion.forEach { (band, list) ->
                val current = myNet?.takeIf { it.band == band }?.channel
                CongestionAnalyzer.recommend(list, current)?.let { put(band, it) }
            }
        }
        val smoothed = found.associate { it.bssid to signalAnalyzer.add(it).average }
        _scan.update {
            it.copy(
                networks = found,
                smoothedRssi = smoothed,
                status = message,
                lastUpdated = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
                congestion = congestion,
                recommendations = recs,
                ranking = CongestionAnalyzer.rankNetworks(found.filter { n -> !n.bssid.equals(mine, true) }, congestion),
                droneFindings = droneDetector.evaluate(found)
            )
        }
        if (found.isNotEmpty()) viewModelScope.launch {
            val now = System.currentTimeMillis()
            db.wifiScanDao().insertAll(found.map { n ->
                WifiScanEntity(0, n.ssid, n.bssid, n.rssi, n.frequencyMhz, n.channel, n.capabilities, now)
            })
        }
    }

    // ---------------------------------------------------------------- survey: room

    fun setRoomText(width: String? = null, length: String? = null) =
        _survey.update { it.copy(widthText = width ?: it.widthText, lengthText = length ?: it.lengthText, fieldError = null) }

    fun confirmRoom() {
        val w = _survey.value.widthText.replace(',', '.').toDoubleOrNull()
        val l = _survey.value.lengthText.replace(',', '.').toDoubleOrNull()
        if (w == null || l == null || w !in 1.0..200.0 || l !in 1.0..200.0) {
            _survey.update { it.copy(fieldError = "Enter both sizes in metres, between 1 and 200.") }
            return
        }
        _survey.update { it.copy(room = Room(w, l), stage = SurveyStage.HOTSPOT, fieldError = null, message = "") }
    }

    // ---------------------------------------------------------------- survey: hotspot

    fun placeHotspot(pos: Point2) = _survey.update { it.copy(hotspotPos = pos) }

    fun chooseHotspotNetwork(n: WifiNetwork) {
        _survey.update { it.copy(hotspotSsid = n.ssid, hotspotBssid = n.bssid) }
        setMyHotspot(n.bssid)
    }

    fun confirmHotspot() {
        val s = _survey.value
        if (s.hotspotPos == null || s.hotspotBssid.isBlank()) return
        _survey.update { it.copy(stage = SurveyStage.MEASURE, points = emptyList(), grid = null, savedSurveyId = null,
            message = "Stand somewhere in the room and tap that spot on the plan.") }
    }

    fun backTo(stage: SurveyStage) = _survey.update { it.copy(stage = stage, message = "") }

    // ---------------------------------------------------------------- survey: measuring

    /**
     * Reads the hotspot's signal at [pos]. Preferred source is the live connection RSSI (several
     * samples, unthrottled) when the phone is joined to the hotspot. Otherwise a Wi-Fi scan is
     * requested and its result for the hotspot BSSID is used.
     */
    fun measureAt(pos: Point2) {
        val s = _survey.value
        if (s.measuring || s.room == null || s.hotspotBssid.isBlank()) return
        if (!hasPermission()) { _survey.update { it.copy(message = "Grant location permission first (tap Scan on the Networks tab).") }; return }
        _survey.update { it.copy(measuring = true, message = "Measuring at (${fmt(pos.x)}, ${fmt(pos.y)}) m. Hold still...") }
        viewModelScope.launch {
            val rssi = readHotspotRssi(s.hotspotBssid)
            if (rssi == null) {
                _survey.update { it.copy(measuring = false,
                    message = "Could not see ${s.hotspotSsid.ifBlank { "the hotspot" }} from here. Is it on, and is Location enabled?") }
                return@launch
            }
            val (value, note) = rssi
            _survey.update {
                val pts = it.points + SurveyPoint(pos.x, pos.y, value)
                it.copy(measuring = false, points = pts, grid = gridFor(it, pts),
                    message = "Done: ${"%.1f".format(value)} dBm at (${fmt(pos.x)}, ${fmt(pos.y)}) m. $note" +
                        if (pts.size < HeatmapModel.MIN_POINTS_FOR_MAP) " ${HeatmapModel.MIN_POINTS_FOR_MAP - pts.size} more to build the map." else "")
            }
            persist()
        }
    }

    private suspend fun readHotspotRssi(bssid: String): Pair<Double, String>? {
        val connected = scanner.connectedAp()
        if (connected != null && connected.bssid.equals(bssid, true)) {
            val samples = ArrayList<Int>()
            repeat(6) {
                scanner.connectedAp()?.takeIf { c -> c.bssid.equals(bssid, true) }?.let { c -> samples += c.rssi }
                delay(350)
            }
            if (samples.isNotEmpty()) return samples.average() to "(live link, ${samples.size} samples)"
        }
        // Subscribe BEFORE asking for the scan so the broadcast cannot be missed.
        val wait = viewModelScope.async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(SCAN_WAIT_MS) { scanTicks.first() }
        }
        scanner.requestScan()
        val fresh = wait.await()
        val hit = scanner.readLatestResults().firstOrNull { it.bssid.equals(bssid, true) } ?: return null
        val note = when (fresh) {
            true -> "(fresh scan)"
            false -> "(Android reused cached results, so this may lag a little)"
            null -> "(scan timed out, using cached results)"
        }
        return hit.rssi.toDouble() to note
    }

    fun deleteLast() {
        _survey.update { val p = it.points.dropLast(1); it.copy(points = p, grid = gridFor(it, p), message = "Removed the last reading.") }
        viewModelScope.launch { persist() }
    }

    fun resetWalk() {
        _survey.update { it.copy(points = emptyList(), grid = null, message = "Walk reset. Tap a spot to start again.") }
        viewModelScope.launch { persist() }
    }

    fun setShowValues(v: Boolean) = _survey.update { it.copy(showValues = v) }

    fun newSurvey() { _survey.value = SurveyUiState() }

    private fun gridFor(s: SurveyUiState, pts: List<SurveyPoint>): HeatGrid? {
        val room = s.room ?: return null
        val hs = s.hotspotPos ?: return null
        return if (pts.size >= HeatmapModel.MIN_POINTS_FOR_MAP) HeatmapModel.grid(room, hs, pts) else null
    }

    // ---------------------------------------------------------------- survey: storage

    private suspend fun persist() {
        val s = _survey.value
        val room = s.room ?: return
        val hs = s.hotspotPos ?: return
        val dao = db.surveyDao()
        db.withTransaction {
            val id = s.savedSurveyId ?: dao.insertSurvey(
                SurveyEntity(
                    name = "Room ${fmt(room.widthM)} x ${fmt(room.lengthM)} m, " +
                        SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date()),
                    widthM = room.widthM, lengthM = room.lengthM, hotspotX = hs.x, hotspotY = hs.y,
                    hotspotSsid = s.hotspotSsid, hotspotBssid = s.hotspotBssid, createdAt = System.currentTimeMillis()
                )
            )
            dao.deletePoints(id)
            dao.insertPoints(s.points.map { SurveyPointEntity(surveyId = id, x = it.x, y = it.y, rssi = it.rssi, recordedAt = System.currentTimeMillis()) })
            if (s.savedSurveyId == null) _survey.update { it.copy(savedSurveyId = id) }
        }
    }

    fun loadSurvey(id: Long) = viewModelScope.launch {
        val sv = db.surveyDao().survey(id) ?: return@launch
        val pts = db.surveyDao().points(id).map { SurveyPoint(it.x, it.y, it.rssi) }
        val room = Room(sv.widthM, sv.lengthM)
        val hs = Point2(sv.hotspotX, sv.hotspotY)
        _survey.value = SurveyUiState(
            stage = SurveyStage.MEASURE, widthText = fmt(sv.widthM), lengthText = fmt(sv.lengthM), room = room,
            hotspotPos = hs, hotspotSsid = sv.hotspotSsid, hotspotBssid = sv.hotspotBssid, points = pts,
            savedSurveyId = id, grid = if (pts.size >= HeatmapModel.MIN_POINTS_FOR_MAP) HeatmapModel.grid(room, hs, pts) else null,
            message = "Loaded ${sv.name}. Tap the plan to add more readings."
        )
        setMyHotspot(sv.hotspotBssid)
    }

    fun deleteSurvey(id: Long) = viewModelScope.launch {
        db.withTransaction { db.surveyDao().deletePoints(id); db.surveyDao().deleteSurvey(id) }
        if (_survey.value.savedSurveyId == id) _survey.value = SurveyUiState()
    }

    private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v)

    companion object {
        private const val AUTO_SCAN_MS = 30_000L   // Android allows ~4 foreground scans / 2 min
        private const val SCAN_WAIT_MS = 8_000L
    }
}
