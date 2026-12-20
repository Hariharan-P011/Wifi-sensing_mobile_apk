package com.example.wifisensemobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wifisensemobile.data.SavedSurvey
import com.example.wifisensemobile.data.ScanRepository
import com.example.wifisensemobile.data.ScanUiState
import com.example.wifisensemobile.data.SurveyRepository
import com.example.wifisensemobile.data.formatMetres
import com.example.wifisensemobile.heatmap.ApMap
import com.example.wifisensemobile.heatmap.ApMaps
import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.heatmap.WallModel
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.model.WifiNetwork
import android.os.SystemClock
import com.example.wifisensemobile.positioning.MemoryPositioningPrefs
import com.example.wifisensemobile.positioning.MotionEvent
import com.example.wifisensemobile.positioning.MotionSensors
import com.example.wifisensemobile.positioning.NoMotionSensors
import com.example.wifisensemobile.positioning.StepSample
import com.example.wifisensemobile.positioning.StepWalk
import com.example.wifisensemobile.positioning.Waypoint
import com.example.wifisensemobile.positioning.PositionMode
import com.example.wifisensemobile.positioning.PositioningPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val LAYER_HOTSPOT = "hotspot"
const val LAYER_BEST = "best"

enum class SurveyStage { ROOM, HOTSPOT, MEASURE }

/** Steps mode, as drawn: the paths and counters of the current walk. */
data class StepsUiState(
    val walking: Boolean = false,
    /** Tapped on the plan, not yet confirmed with "I'm here". */
    val pending: Point2? = null,
    val rawPath: List<Point2> = emptyList(),
    val correctedPath: List<Point2> = emptyList(),
    /** Raw dead reckoning since the last waypoint; its last point is where the app thinks you are. */
    val livePath: List<Point2> = emptyList(),
    val steps: Int = 0,
    val waitingReadings: Int = 0,
    val stepLengthM: Double = StepWalk.DEFAULT_STEP_M
)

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
    val fit: WallFit? = null,
    /** Interpolated maps of the other APs heard during the walk (scan readings only). */
    val apMaps: List<ApMap> = emptyList(),
    /** Which map is drawn: [LAYER_HOTSPOT], [LAYER_BEST] or a BSSID from [apMaps]. */
    val layer: String = LAYER_HOTSPOT,
    val bandFilter: String? = null,
    val fieldError: String? = null,
    val walls: List<Wall> = emptyList(),
    /** Add-wall mode: two taps on the plan, then a material. */
    val wallMode: Boolean = false,
    val wallStart: Point2? = null,
    val wallEnd: Point2? = null,
    val mode: PositionMode = PositionMode.TAPS,
    val arAvailable: Boolean = false,
    /** The "hold the phone the same way" tip, shown until dismissed once. */
    val showTip: Boolean = false,
    val stepsUi: StepsUiState = StepsUiState()
)

/** The Map tab: room survey wizard, measuring, and saved surveys. */
class MapViewModel(
    private val scans: ScanRepository,
    private val surveys: SurveyRepository,
    private val prefs: PositioningPrefs = MemoryPositioningPrefs(),
    private val arAvailable: Boolean = false,
    private val sensors: MotionSensors = NoMotionSensors,
    private val clock: () -> Long = SystemClock::elapsedRealtime
) : ViewModel() {
    val scan: StateFlow<ScanUiState> = scans.state

    private fun freshSurvey() = SurveyUiState(
        mode = prefs.mode?.takeIf { it != PositionMode.AR || arAvailable } ?: if (arAvailable) PositionMode.AR else PositionMode.STEPS,
        arAvailable = arAvailable, showTip = !prefs.tipSeen
    )

    private val _survey = MutableStateFlow(freshSurvey())
    val survey: StateFlow<SurveyUiState> = _survey.asStateFlow()

    val savedSurveys: StateFlow<List<SavedSurvey>> =
        surveys.saved.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---------------------------------------------------------------- room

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

    // ---------------------------------------------------------------- hotspot

    fun placeHotspot(pos: Point2) = _survey.update { it.copy(hotspotPos = pos) }

    fun chooseHotspotNetwork(n: WifiNetwork) {
        _survey.update { it.copy(hotspotSsid = n.ssid, hotspotBssid = n.bssid) }
        scans.setMyHotspot(n.bssid)
    }

    fun confirmHotspot() {
        val s = _survey.value
        if (s.hotspotPos == null || s.hotspotBssid.isBlank()) return
        _survey.update { it.copy(stage = SurveyStage.MEASURE, points = emptyList(), grid = null, fit = null, apMaps = emptyList(), layer = LAYER_HOTSPOT, savedSurveyId = null,
            message = "Stand somewhere in the room and tap that spot on the plan.") }
    }

    fun backTo(stage: SurveyStage) { stopWalk(); _survey.update { it.copy(stage = stage, message = "") } }

    // ---------------------------------------------------------------- walls

    /** A tap on the plan: a wall corner in add-wall mode, otherwise a reading. */
    fun tapPlan(pos: Point2) {
        val s = _survey.value
        if (!s.wallMode) {
            if (s.mode == PositionMode.STEPS) _survey.update { it.copy(stepsUi = it.stepsUi.copy(pending = pos)) } else measureAt(pos)
            return
        }
        _survey.update {
            if (it.wallStart == null || it.wallEnd != null) it.copy(wallStart = pos, wallEnd = null, message = "Tap the other end of the wall.")
            else it.copy(wallEnd = pos, message = "Pick the wall material.")
        }
    }

    fun toggleWallMode() = _survey.update {
        it.copy(wallMode = !it.wallMode, wallStart = null, wallEnd = null,
            message = if (!it.wallMode) "Tap one end of the wall on the plan." else "")
    }

    fun addWall(material: WallMaterial) {
        val s = _survey.value
        val a = s.wallStart ?: return
        val b = s.wallEnd ?: return
        val walls = s.walls + Wall(a.x, a.y, b.x, b.y, material)
        _survey.update { it.copy(walls = walls, wallStart = null, wallEnd = null, message = "Wall added. Tap to add another, or press Done.").remodel() }
        viewModelScope.launch { persist() }
    }

    fun cancelWall() = _survey.update { it.copy(wallStart = null, wallEnd = null, message = "") }

    fun deleteLastWall() {
        _survey.update { it.copy(walls = it.walls.dropLast(1), message = "Removed the last wall.").remodel() }
        viewModelScope.launch { persist() }
    }

    // ---------------------------------------------------------------- measuring

    /** Reads the hotspot's signal at [pos] (see [ScanRepository.readHotspotRssi]) and saves the survey. */
    fun measureAt(pos: Point2) {
        val s = _survey.value
        if (s.measuring || s.room == null || s.hotspotBssid.isBlank()) return
        if (!scans.hasPermission()) { _survey.update { it.copy(message = "Grant location permission first (tap Scan on the Networks tab).") }; return }
        _survey.update { it.copy(measuring = true, message = "Measuring at (${formatMetres(pos.x)}, ${formatMetres(pos.y)}) m. Hold still...") }
        viewModelScope.launch {
            val rssi = scans.readHotspotRssi(s.hotspotBssid)
            if (rssi == null) {
                _survey.update { it.copy(measuring = false,
                    message = "Could not see ${s.hotspotSsid.ifBlank { "the hotspot" }} from here. Is it on, and is Location enabled?") }
                return@launch
            }
            val p = rssi.point.copy(x = pos.x, y = pos.y)
            val spread = p.stdDev?.let { " ±${"%.1f".format(it)}" }.orEmpty()
            _survey.update {
                val pts = it.points + p
                it.copy(measuring = false, points = pts,
                    message = "Done: ${"%.1f".format(p.rssi)}$spread dBm at (${formatMetres(pos.x)}, ${formatMetres(pos.y)}) m. ${rssi.note}" +
                        if (pts.size < HeatmapModel.MIN_POINTS_FOR_MAP) " ${HeatmapModel.MIN_POINTS_FOR_MAP - pts.size} more to build the map." else "").remodel()
            }
            persist()
        }
    }

    // ---------------------------------------------------------------- steps mode

    private var walk: StepWalk<SurveyPoint>? = null

    private fun publishWalk(pending: Point2? = _survey.value.stepsUi.pending) {
        val w = walk
        _survey.update {
            it.copy(stepsUi = if (w == null) StepsUiState(pending = pending) else StepsUiState(
                walking = true, pending = pending, rawPath = w.rawPath.toList(), correctedPath = w.correctedPath.toList(),
                livePath = w.livePath(), steps = w.stepCount, waitingReadings = w.pendingCount, stepLengthM = w.stepLengthM))
        }
    }

    /** "I'm here" at the tapped spot: the first one starts the walk, later ones close a segment and place its readings. */
    fun confirmWaypoint() {
        val s = _survey.value
        val at = s.stepsUi.pending ?: run { _survey.update { it.copy(message = "Tap the plan where you are standing first.") }; return }
        if (s.measuring) return
        val w = walk
        val now = clock()
        if (w == null) {
            if (!sensors.available) { _survey.update { it.copy(message = "This phone has no motion sensors for Steps mode. Use Taps.") }; return }
            walk = StepWalk(Waypoint(at, now))
            sensors.start(::onMotion)
            _survey.update { it.copy(message = "Walk to the next spot. Stop and wait a moment at each place you want a reading.") }
            publishWalk(null)
            return
        }
        val placed = w.close(Waypoint(at, now))
        val pts = placed.map { it.item.copy(x = it.pos.x, y = it.pos.y) }
        _survey.update {
            it.copy(points = it.points + pts, message = "Waypoint set. ${pts.size} reading(s) placed on your corrected path.").remodel()
        }
        publishWalk(null)
        viewModelScope.launch { persist() }
    }

    /** Ends the walk. Readings after the last waypoint have no end point to correct them, so they are dropped. */
    fun stopWalk() {
        val w = walk ?: return
        sensors.stop()
        val dropped = w.pendingCount
        walk = null
        _survey.update {
            it.copy(stepsUi = StepsUiState(), message = if (dropped > 0) "Walk ended. $dropped reading(s) after the last waypoint were dropped." else "Walk ended.")
        }
    }

    private fun onMotion(e: MotionEvent) {
        val w = walk ?: return
        when (e) {
            is MotionEvent.Step -> { w.onStep(StepSample(e.timeMs, e.headingRad)); publishWalk() }
            is MotionEvent.Still -> {
                val s = _survey.value
                if (s.measuring || s.wallMode || s.hotspotBssid.isBlank()) return
                if (!scans.hasPermission()) { _survey.update { it.copy(message = "Grant location permission first (tap Scan on the Networks tab).") }; return }
                _survey.update { it.copy(measuring = true, message = "Standing still: measuring. Hold still...") }
                viewModelScope.launch {
                    val rssi = scans.readHotspotRssi(s.hotspotBssid)
                    if (rssi == null) {
                        _survey.update { it.copy(measuring = false, message = "Could not see ${s.hotspotSsid.ifBlank { "the hotspot" }} from here.") }
                        return@launch
                    }
                    if (walk === w) w.addReading(e.timeMs, rssi.point)
                    _survey.update { it.copy(measuring = false, message = "Reading taken (${"%.0f".format(rssi.point.rssi)} dBm). It is placed when you tap the next waypoint. ${rssi.note}") }
                    publishWalk()
                }
            }
        }
    }

    override fun onCleared() { sensors.stop() }

    fun deleteLast() {
        _survey.update { val p = it.points.dropLast(1); it.copy(points = p, message = "Removed the last reading.").remodel() }
        viewModelScope.launch { persist() }
    }

    fun resetWalk() {
        _survey.update { it.copy(points = emptyList(), message = "Walk reset. Tap a spot to start again.").remodel() }
        viewModelScope.launch { persist() }
    }

    fun selectLayer(layer: String) = _survey.update { it.copy(layer = layer) }

    fun setBandFilter(band: String?) = _survey.update { it.copy(bandFilter = band) }

    fun setShowValues(v: Boolean) = _survey.update { it.copy(showValues = v) }

    fun newSurvey() { stopWalk(); _survey.value = freshSurvey() }

    fun setMode(mode: PositionMode) {
        if (mode == PositionMode.AR && !arAvailable) return
        prefs.mode = mode
        if (mode != PositionMode.STEPS) stopWalk()
        _survey.update { it.copy(mode = mode, message = "") }
    }

    fun say(text: String) = _survey.update { it.copy(message = text) }

    fun dismissTip() { prefs.tipSeen = true; _survey.update { it.copy(showTip = false) } }

    /** Rebuilds the coverage map and its fit from the current readings and walls. */
    private fun SurveyUiState.remodel(): SurveyUiState {
        val r = room
        val hs = hotspotPos
        if (r == null || hs == null) return copy(grid = null, fit = null, apMaps = emptyList())
        val others = ApMaps.others(r, points, hotspotBssid)
        val layer = if (layer == LAYER_HOTSPOT || layer == LAYER_BEST || others.any { it.bssid == layer }) layer else LAYER_HOTSPOT
        if (points.size < HeatmapModel.MIN_POINTS_FOR_MAP) return copy(grid = null, fit = null, apMaps = others, layer = layer)
        val m = WallModel.build(r, hs, points, walls)
        return copy(grid = m.grid, fit = m.fit, apMaps = others, layer = layer)
    }

    // ---------------------------------------------------------------- storage

    private suspend fun persist() {
        val s = _survey.value
        val room = s.room ?: return
        val hs = s.hotspotPos ?: return
        val id = surveys.save(s.savedSurveyId, room, hs, s.hotspotSsid, s.hotspotBssid, s.points, s.walls)
        if (s.savedSurveyId == null) _survey.update { it.copy(savedSurveyId = id) }
    }

    fun loadSurvey(id: Long) = viewModelScope.launch {
        val sv = surveys.load(id) ?: return@launch
        stopWalk()
        _survey.value = freshSurvey().copy(
            stage = SurveyStage.MEASURE, widthText = formatMetres(sv.room.widthM), lengthText = formatMetres(sv.room.lengthM),
            room = sv.room, hotspotPos = sv.hotspotPos, hotspotSsid = sv.hotspotSsid, hotspotBssid = sv.hotspotBssid,
            points = sv.points, walls = sv.walls, savedSurveyId = id,
            message = "Loaded ${sv.name}. Tap the plan to add more readings."
        ).remodel()
        scans.setMyHotspot(sv.hotspotBssid)
    }

    fun deleteSurvey(id: Long) = viewModelScope.launch {
        surveys.delete(id)
        if (_survey.value.savedSurveyId == id) { stopWalk(); _survey.value = freshSurvey() }
    }
}
