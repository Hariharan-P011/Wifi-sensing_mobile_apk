package com.example.wifisensemobile.viewmodel

import com.example.wifisensemobile.text.plural
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wifisensemobile.data.SavedSurvey
import com.example.wifisensemobile.data.ScanRepository
import com.example.wifisensemobile.data.ScanUiState
import com.example.wifisensemobile.data.SurveyRepository
import com.example.wifisensemobile.data.formatMetres
import com.example.wifisensemobile.heatmap.ApMap
import com.example.wifisensemobile.heatmap.ApMaps
import com.example.wifisensemobile.recommend.Action
import com.example.wifisensemobile.recommend.AdviceFacts
import com.example.wifisensemobile.recommend.Advisor
import com.example.wifisensemobile.recommend.DiagnoseFacts
import com.example.wifisensemobile.database.DiagnosisDao
import com.example.wifisensemobile.recommend.Recommendations
import com.example.wifisensemobile.recommend.RuleAdvisor
import com.example.wifisensemobile.ui.hotspotApMap
import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.HeightBand
import com.example.wifisensemobile.heatmap.WifiStandard
import com.example.wifisensemobile.data.Backdrop
import com.example.wifisensemobile.data.BackdropFiles
import com.example.wifisensemobile.data.NoBackdropFiles
import com.example.wifisensemobile.plan.BackdropPose
import com.example.wifisensemobile.plan.BackdropScale
import com.example.wifisensemobile.plan.PlanTool
import com.example.wifisensemobile.plan.QuickRoom
import com.example.wifisensemobile.plan.QuickRooms
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.survey.Accuracy
import com.example.wifisensemobile.survey.SurveyPreset
import com.example.wifisensemobile.survey.SurveyTargets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.wifisensemobile.plan.EditorState
import com.example.wifisensemobile.plan.Guidance
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.heatmap.WallModel
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.model.WifiNetwork
import android.os.SystemClock
import com.example.wifisensemobile.positioning.ArAlignment
import com.example.wifisensemobile.positioning.ArFrame
import com.example.wifisensemobile.positioning.ArTracking
import com.example.wifisensemobile.positioning.StillnessTracker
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import com.example.wifisensemobile.mesh.HelperStatus
import com.example.wifisensemobile.mesh.HelperState
import com.example.wifisensemobile.mesh.HostState
import com.example.wifisensemobile.mesh.MeshController
import com.example.wifisensemobile.mesh.PeerStatus
import com.example.wifisensemobile.mesh.Phase
import com.example.wifisensemobile.mesh.Role as MeshRole

const val LAYER_HOTSPOT = "hotspot"
const val LAYER_BEST = "best"
const val LAYER_UNCERTAINTY = "uncertainty"
const val LAYER_INTERFERENCE = "interference"
const val LAYER_SPEED = "speed"
const val LAYER_PROBLEMS = "problems"

enum class SurveyStage { PLAN, HOTSPOT, MEASURE, RESULTS }

enum class ArStage { IDLE, AT_HOTSPOT, SECOND, TRACKING }

/** AR mode, as drawn: alignment progress, live position and tracking health. */
data class ArUiState(
    val stage: ArStage = ArStage.IDLE,
    /** Second alignment point tapped on the plan, not yet confirmed. */
    val pending: Point2? = null,
    val live: Point2? = null,
    val tracking: ArTracking = ArTracking.TRACKING,
    /** Set when the AR walk and the plan disagree by more than 15%. */
    val warning: String? = null,
    /** Height above the hotspot pose, metres. */
    val heightM: Double? = null
)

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
    val stage: SurveyStage = SurveyStage.PLAN,
    /** The plan editor's state while drawing. Becomes [plan] when the step is confirmed. */
    val editor: EditorState = EditorState(),
    /** What the survey is for (picks defaults only) and how thorough the readings are. */
    val preset: SurveyPreset = SurveyPreset.DEFAULT,
    val accuracy: Accuracy = Accuracy.DEFAULT,
    /** The plan step shows the typed-rooms editor (true) or the drawing tools (false). */
    val quickMode: Boolean = SurveyPreset.DEFAULT.quickRooms,
    /** The router spot and network the current readings were taken with; going Back and Next again keeps the readings only if they are unchanged. */
    val hotspotAtReadings: Pair<Point2, String>? = null,
    /** Photo behind the plan (private file, scale, opacity); null when none. */
    val backdrop: Backdrop? = null,
    /** Align mode: gestures on the editor canvas move, scale and rotate the photo instead of editing the plan. */
    val aligningPhoto: Boolean = false,
    /** The plan was opened from the Measure step: confirming goes back there and keeps the readings. */
    val planReturn: Boolean = false,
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
    /** Kriging standard deviation (dB) per cell, same grid as [grid]. */
    val uncertainty: HeatGrid? = null,
    /** Ranked advice (best first) from the [Advisor]; computed off the main thread once the model exists, empty before. */
    val advice: List<Action> = emptyList(),
    /** "Can your router be moved?" / "Can you run a cable between rooms?" for this survey; null = not answered (the question is shown). */
    val routerMovable: Boolean? = null,
    val cablePossible: Boolean? = null,
    /** The newest Diagnose run on the surveyed network, as facts for the advice (null when there is none). */
    val diagnose: DiagnoseFacts? = null,
    /** "Stand here next": the standing cell where the map is least certain (farthest-from-readings until 3 readings exist). */
    val nextSpot: Point2? = null,
    /** The hotspot's primary channel centre and width (0 = unknown); the interference layer needs it. */
    val hotspotFreqMhz: Int = 0,
    val hotspotWidthMhz: Int = 20,
    /** Link-speed layer settings: Wi-Fi generation and channel width the phone is assumed to use. */
    val speedStandard: WifiStandard = WifiStandard.WIFI5,
    val speedWidthMhz: Int = 80,
    /** Results shows only readings from this height band (AR surveys); null = all. */
    val heightBand: HeightBand? = null,
    /** Interpolated maps of the other APs heard during the walk (scan readings only). */
    val apMaps: List<ApMap> = emptyList(),
    /** Which map is drawn: [LAYER_HOTSPOT], [LAYER_BEST] or a BSSID from [apMaps]. */
    val layer: String = LAYER_HOTSPOT,
    val bandFilter: String? = null,
    val fieldError: String? = null,
    /** The floor plan: rooms, free walls, obstacles, openings. [room] is its bounding area. */
    val plan: Plan = Plan(),
    val mode: PositionMode = PositionMode.TAPS,
    val arAvailable: Boolean = false,
    /** The "hold the phone the same way" tip, shown until dismissed once. */
    val showTip: Boolean = false,
    val stepsUi: StepsUiState = StepsUiState(),
    val arUi: ArUiState = ArUiState(),
    /** This phone is a helper in someone else's session: the plan is the host's, readings go to the host, nothing is saved here. */
    val meshHelper: Boolean = false,
    /** The host's "go here" spot for this helper. */
    val meshTarget: Point2? = null,
    /** One line about the session for the banner ("2 phones connected", "Calibrating..."); empty when none. */
    val meshInfo: String = "",
    /** This phone hosts a running session. */
    val meshHosting: Boolean = false
) {
    /** The rooms being edited as typed rooms; null when the plan has a shape quick rooms cannot show (then it must be drawn). */
    val quickRooms: List<QuickRoom>? get() = if (editor.plan.isEmpty) emptyList() else QuickRooms.fromPlan(editor.plan)

    /** How many readings to aim for: from the preset, the accuracy and the size of the plan. */
    val targetReadings: Int get() = SurveyTargets.readings(preset, accuracy, (if (stage == SurveyStage.PLAN) editor.plan else plan).rooms.sumOf { Geometry.polygonArea(it.vertices) })

    /** Every wall the signal model sees: room edges, free walls and obstacle edges, openings cut out. */
    val walls: List<Wall> get() = plan.derivedWalls()

    /** The hotspot's channel: chosen network, else the first reading that heard it with a channel. */
    val hotspotFreq: Int get() = hotspotFreqMhz.takeIf { it > 0 }
        ?: points.flatMap { it.aps }.firstOrNull { it.bssid.equals(hotspotBssid, true) && it.frequencyMhz > 0 }?.frequencyMhz ?: 0
}

/** Can the survey be at [target] now? Plan always; Router once the plan has a room; Measure once the router spot and network are chosen; Results once the map exists. */
fun SurveyUiState.reachable(target: SurveyStage): Boolean = when (target) {
    SurveyStage.PLAN -> true
    SurveyStage.HOTSPOT -> editor.plan.bounds()?.let { it.widthM >= 1.0 && it.lengthM >= 1.0 } == true
    SurveyStage.MEASURE -> reachable(SurveyStage.HOTSPOT) && hotspotPos != null && hotspotBssid.isNotBlank()
    SurveyStage.RESULTS -> reachable(SurveyStage.MEASURE) && grid != null
}

/** The Map tab: room survey wizard, measuring, and saved surveys. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MapViewModel(
    private val scans: ScanRepository,
    private val surveys: SurveyRepository,
    private val prefs: PositioningPrefs = MemoryPositioningPrefs(),
    private val arAvailable: Boolean = false,
    private val sensors: MotionSensors = NoMotionSensors,
    private val backdrops: BackdropFiles = NoBackdropFiles,
    private val mesh: MeshController? = null,
    /** Where the heatmap model (leave-one-out fits, kriging) is computed; tests pass an immediate one. */
    private val modelDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default,
    private val advisor: Advisor = RuleAdvisor(),
    private val diagnoses: DiagnosisDao? = null,
    private val clock: () -> Long = SystemClock::elapsedRealtime
) : ViewModel() {
    val scan: StateFlow<ScanUiState> = scans.state

    private fun freshSurvey() = SurveyUiState(
        mode = prefs.mode?.takeIf { it != PositionMode.AR || arAvailable } ?: if (arAvailable) PositionMode.AR else PositionMode.TAPS,
        arAvailable = arAvailable, showTip = !prefs.tipSeen
    )

    private val _survey = MutableStateFlow(freshSurvey())
    val survey: StateFlow<SurveyUiState> = _survey.asStateFlow()

    val savedSurveys: StateFlow<List<SavedSurvey>> =
        surveys.saved.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---------------------------------------------------------------- multi-phone session

    private var lastMeshPoints: List<SurveyPoint> = emptyList()

    /** What the heatmap model depends on; null while there is too little to build one. */
    private data class ModelInput(val room: Room, val hotspot: Point2, val points: List<SurveyPoint>, val plan: Plan)

    private fun SurveyUiState.modelInput(): ModelInput? {
        val r = room ?: return null
        val hs = hotspotPos ?: return null
        val band = heightBand?.takeIf { it in HeightBand.available(points) }
        val pts = band?.let { HeightBand.slice(points, it) } ?: points
        return if (pts.size < HeatmapModel.MIN_POINTS_FOR_MAP) null else ModelInput(r, hs, pts, plan)
    }

    init {
        // Heavy fit off the main thread, latest inputs only: an older run is cancelled when the readings change again.
        viewModelScope.launch(modelDispatcher) {
            _survey.map { it.modelInput() }.distinctUntilChanged().collectLatest { inp ->
                inp ?: return@collectLatest
                val m = WallModel.build(inp.room, inp.hotspot, inp.points, inp.plan.modelWalls(), volumes = inp.plan.volumes())
                _survey.update { cur -> if (cur.modelInput() == inp) cur.copy(grid = m.grid, fit = m.fit, uncertainty = m.uncertainty) else cur }
            }
        }
        // Advice (settings, move, extender...) from the fitted model, off the main thread like the fit; latest inputs only.
        viewModelScope.launch(modelDispatcher) {
            _survey.map { listOf(it.fit, it.plan, it.hotspotPos, it.points, it.apMaps, it.hotspotBssid, it.routerMovable, it.cablePossible, it.diagnose) }.distinctUntilChanged().collectLatest {
                val cur = _survey.value
                val f = cur.fit; val hs = cur.hotspotPos
                val advice = if (f == null || hs == null) emptyList() else advisor.advise(AdviceFacts(
                    cur.plan, hs, f, Recommendations.channels(cur.points, cur.hotspotBssid),
                    Recommendations.bandAdvice(cur.plan, listOfNotNull(hotspotApMap(cur)) + cur.apMaps, f),
                    cur.diagnose, cur.routerMovable, cur.cablePossible,
                    cur.plan.rooms.withIndex().mapNotNull { (i, r) -> r.name?.let { i to it } }.toMap(),
                    cur.plan.rooms.withIndex().filter { it.value.important }.map { it.index }.toSet()))
                _survey.update { if (it.advice == advice) it else it.copy(advice = advice) }
            }
        }
        // The newest Diagnose run on the surveyed network feeds the advice ("internet down although Wi-Fi is fine").
        diagnoses?.let { dao ->
            viewModelScope.launch {
                _survey.map { it.hotspotSsid }.distinctUntilChanged()
                    .flatMapLatest { ssid -> if (ssid.isBlank()) flowOf(null) else dao.observeLatestFor(ssid) }
                    .collect { d ->
                        val facts = d?.takeIf { it.rssi != null }?.let { DiagnoseFacts(it.rssi!!.toInt(), it.linkMbps, it.routerAvgMs, it.routerLossPct, it.internetOk) }
                        _survey.update { if (it.diagnose == facts) it else it.copy(diagnose = facts) }
                    }
            }
        }
        mesh?.let { m ->
            viewModelScope.launch { m.host.collect(::onHost) }
            viewModelScope.launch { m.helper.collect(::onHelper) }
        }
    }

    /** Host side: the merged helper readings replace this session's earlier ones in the survey. */
    internal fun onHost(h: HostState?) {
        if (h == null) { _survey.update { it.copy(meshHosting = false, meshInfo = "") }; return }
        val running = h.phase != Phase.STOPPED
        val phones = h.peers.count { it.status == PeerStatus.ACTIVE }
        val info = if (running) "Session ${h.code}: ${plural(phones, "phone")} connected, ${plural(h.totalSamples, "reading")} received." else "Session ended. ${plural(h.totalSamples, "reading")} kept in this survey."
        val changed = h.points != lastMeshPoints
        lastMeshPoints = h.points
        _survey.update { s ->
            val next = s.copy(meshHosting = running, meshInfo = info)
            if (changed && s.room != null && s.hotspotPos != null) next.copy(points = s.points.filter { it.sessionId != h.sessionId } + h.points).remodel() else next
        }
        if (changed) viewModelScope.launch { persist() }
    }

    /** Helper side: the first time the host's plan arrives, the Measure step is set up from it. */
    internal fun onHelper(h: HelperState?) {
        val s = _survey.value
        if (h == null) { if (s.meshHelper) _survey.value = freshSurvey(); return }
        if (h.status == HelperStatus.ENDED) { if (s.meshHelper) _survey.value = freshSurvey().copy(message = h.message); return }
        val plan = h.plan; val hs = h.hotspot
        if (plan != null && hs != null && !s.meshHelper && (h.status == HelperStatus.JOINED || h.status == HelperStatus.CALIBRATING)) {
            stopWalk(); stopAr()
            _survey.value = freshSurvey().copy(stage = SurveyStage.MEASURE, editor = EditorState().loaded(plan), room = plan.bounds(), plan = plan, hotspotPos = hs,
                hotspotSsid = h.ssid, hotspotBssid = h.bssid, meshHelper = true, message = "Joined the host's session. Measure where the host asks.").remodel()
            scans.setMyHotspot(h.bssid)
        }
        if (_survey.value.meshHelper) {
            val info = when (h.status) {
                HelperStatus.CALIBRATING -> "Calibrating: keep this phone right next to the host's phone."
                else -> "Connected as ${h.role?.name?.lowercase()}. ${plural(h.sent, "reading")} sent" + if (h.unacked > 0) ", ${h.unacked} waiting." else "."
            }
            _survey.update { it.copy(meshTarget = h.target, meshInfo = info) }
        }
    }

    // ---------------------------------------------------------------- room

    /** Applies one editor gesture (tool change, tap, drag, undo...) to the plan being drawn. */
    fun editPlan(f: (EditorState) -> EditorState): EditorState {
        var out = _survey.value.editor
        _survey.update { out = f(it.editor); it.copy(editor = out, fieldError = null) }
        return out          // the gesture code needs the result at once (did the tool claim the drag?)
    }

    /** Replaces the plan being drawn (saved plan, tests). */
    fun setPlan(plan: Plan) = _survey.update { it.copy(editor = it.editor.loaded(plan), fieldError = null) }

    fun confirmPlan() {
        val s = _survey.value
        val plan = s.editor.plan
        val room = plan.bounds()
        if (room == null || room.widthM < 1.0 || room.lengthM < 1.0) {
            _survey.update { it.copy(fieldError = "Draw at least one room (a rectangle or polygon, at least 1 m each way).") }
            return
        }
        _survey.update {
            it.copy(room = room, plan = plan, planReturn = false, fieldError = null, message = if (s.planReturn) "Plan updated." else "",
                stage = if (s.planReturn) SurveyStage.MEASURE else SurveyStage.HOTSPOT).remodel()
        }
        if (s.planReturn) viewModelScope.launch { persist() }
    }

    // ---------------------------------------------------------------- photo backdrop

    /** The picked photo is copied into private storage; the picker's uri is not kept. */
    fun setBackdropFromUri(uri: android.net.Uri) {
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { backdrops.importImage(uri) }
            if (name == null) { _survey.update { it.copy(fieldError = "Could not read that photo.") }; return@launch }
            _survey.value.backdrop?.let { backdrops.delete(it.file) }
            _survey.update { it.copy(backdrop = Backdrop(name, null, 0.5), fieldError = null) }
            persistIfSaved()
        }
    }

    fun backdropBitmap(file: String): android.graphics.Bitmap? = backdrops.load(file)

    fun setBackdropAlpha(alpha: Double) {
        _survey.update { s -> s.copy(backdrop = s.backdrop?.copy(alpha = alpha.coerceIn(0.05, 1.0))) }
    }

    fun commitBackdropAlpha() = persistIfSaved()

    fun removeBackdrop() {
        _survey.value.backdrop?.let { backdrops.delete(it.file) }
        _survey.update { it.copy(backdrop = null, aligningPhoto = false, editor = it.editor.withTool(PlanTool.SELECT)) }
        persistIfSaved()
    }

    fun setAligningPhoto(on: Boolean) = _survey.update { it.copy(aligningPhoto = on && it.backdrop != null) }

    /** One touch gesture while aligning (see [BackdropPose.gesture]); [aroundM] and [panM] are plan metres. */
    fun alignBackdrop(aroundM: Point2, zoom: Double, rotateDeg: Double, panM: Point2) {
        _survey.update { s ->
            val b = s.backdrop ?: return@update s
            val p = b.pose().gesture(aroundM, zoom, rotateDeg, panM)
            s.copy(backdrop = b.copy(mPerPx = p.mPerPx, offsetX = p.offset.x, offsetY = p.offset.y, rotationDeg = p.rotationDeg))
        }
    }

    fun commitBackdropAlign() = persistIfSaved()

    /** Puts the photo back at the plan's top-left, unrotated (its scale is kept). */
    fun resetBackdropAlign() {
        _survey.update { s -> s.copy(backdrop = s.backdrop?.copy(offsetX = 0.0, offsetY = 0.0, rotationDeg = 0.0)) }
        persistIfSaved()
    }

    /** Starts the two-tap scale measurement on the photo. */
    fun startBackdropScale() { setAligningPhoto(false); editPlan { it.withTool(PlanTool.SCALE) } }

    /** The two tapped points are [realM] metres apart in the room: rescale the photo to match. */
    fun applyBackdropScale(realM: Double) {
        val s = _survey.value
        val d = s.editor.draft
        val b = s.backdrop ?: return
        if (d.size < 2) return
        val m = BackdropScale.rescale(b.mPerPx ?: BackdropScale.DEFAULT_M_PER_PX, d[0], d[1], realM)
        if (m == null) { _survey.update { it.copy(fieldError = "Enter a distance above 0 m, and tap two different points.", editor = it.editor.withTool(PlanTool.SELECT)) }; return }
        _survey.update { it.copy(backdrop = b.copy(mPerPx = m), editor = it.editor.withTool(PlanTool.SELECT), fieldError = null) }
        persistIfSaved()
    }

    private fun persistIfSaved() { if (_survey.value.savedSurveyId != null) viewModelScope.launch { persist() } }

    /** Measure -> Results: the map, model and coverage summary. Needs the map to exist. */
    fun showResults() {
        if (_survey.value.grid == null) return
        stopWalk(); stopAr()
        _survey.update { it.copy(stage = SurveyStage.RESULTS, message = "") }
    }

    /** Back to the plan editor from the Measure step, keeping the readings. */
    fun editPlanFromMeasure() {
        stopWalk(); stopAr()
        _survey.update { it.copy(stage = SurveyStage.PLAN, planReturn = true, editor = it.editor.loaded(it.plan), quickMode = it.quickMode && QuickRooms.fromPlan(it.plan) != null, message = "") }
    }

    /** Leaves the editor without applying changes (only when it was opened from Measure). */
    fun cancelPlanEdit() = _survey.update { it.copy(stage = SurveyStage.MEASURE, planReturn = false, message = "") }

    // ---------------------------------------------------------------- hotspot

    fun placeHotspot(pos: Point2) = _survey.update { it.copy(hotspotPos = pos) }

    fun chooseHotspotNetwork(n: WifiNetwork) {
        _survey.update { it.copy(hotspotSsid = n.ssid, hotspotBssid = n.bssid, hotspotFreqMhz = n.frequencyMhz, hotspotWidthMhz = n.channelWidthMhz) }
        scans.setMyHotspot(n.bssid)
    }

    fun confirmHotspot() {
        val s = _survey.value
        if (s.hotspotPos == null || s.hotspotBssid.isBlank()) return
        if (s.points.isNotEmpty() && s.hotspotAtReadings == s.hotspotPos to s.hotspotBssid) {      // Back and Next again without changing the router: nothing is lost
            _survey.update { it.copy(stage = SurveyStage.MEASURE, message = "") }
            return
        }
        _survey.update { it.copy(stage = SurveyStage.MEASURE, points = emptyList(), grid = null, fit = null, uncertainty = null, nextSpot = null, apMaps = emptyList(), layer = LAYER_HOTSPOT, savedSurveyId = null,
            hotspotAtReadings = s.hotspotPos to s.hotspotBssid, message = "Stand somewhere in the room and tap that spot on the plan.") }
    }

    /** One step back (system Back and the Back button): Results, Measure, Router, Plan; at Plan only "cancel" when the plan was opened from Measure. */
    fun goBack() {
        when (_survey.value.stage) {
            SurveyStage.RESULTS -> backTo(SurveyStage.MEASURE)
            SurveyStage.MEASURE -> backTo(SurveyStage.HOTSPOT)
            SurveyStage.HOTSPOT -> backTo(SurveyStage.PLAN)
            SurveyStage.PLAN -> if (_survey.value.planReturn) cancelPlanEdit()
        }
    }

    /** The next step, if its conditions are met (the plan is valid, the router spot and network are chosen, the map exists). */
    fun goNext() {
        when (_survey.value.stage) {
            SurveyStage.PLAN -> confirmPlan()
            SurveyStage.HOTSPOT -> confirmHotspot()
            SurveyStage.MEASURE -> showResults()
            SurveyStage.RESULTS -> {}
        }
    }

    /** Can the stepper jump to [target] right now? Earlier steps always; later ones only when everything before them is in place. */
    fun reachable(target: SurveyStage): Boolean = _survey.value.reachable(target)

    /** Jumps to [target] when [reachable]: backwards at once, forwards by confirming each step on the way. */
    fun goTo(target: SurveyStage) {
        if (!reachable(target)) return
        while (_survey.value.stage.ordinal > target.ordinal) goBack()
        while (_survey.value.stage.ordinal < target.ordinal) {
            val before = _survey.value.stage
            goNext()
            if (_survey.value.stage == before) return
        }
    }

    // ---------------------------------------------------------------- presets and quick rooms

    fun setPreset(p: SurveyPreset) {
        val s = _survey.value
        if (p.quickRooms && s.quickRooms == null) {
            _survey.update { it.copy(fieldError = "This plan has shapes that typed rooms cannot show. Keep drawing, or start a new survey.") }
            return
        }
        if (p == SurveyPreset.PRO && arAvailable && s.mode != PositionMode.AR) setMode(PositionMode.AR)
        _survey.update { it.copy(preset = p, quickMode = p.quickRooms, fieldError = null) }
    }

    fun setAccuracy(a: Accuracy) = _survey.update { it.copy(accuracy = a) }

    /** Advanced and up: switch the plan step between typed rooms and the drawing tools without losing the plan. */
    fun setQuickMode(on: Boolean) {
        if (on && _survey.value.quickRooms == null) { _survey.update { it.copy(fieldError = "This plan has shapes that typed rooms cannot show.") }; return }
        _survey.update { it.copy(quickMode = on, fieldError = null) }
    }

    /** Adds a room by name and size, placed beside the last one. False (with a message) when the size is invalid or the preset allows no more rooms. */
    fun addQuickRoom(name: String, widthM: Double, lengthM: Double): Boolean {
        val s = _survey.value
        val rooms = s.quickRooms ?: return false
        if (s.preset.maxRooms?.let { rooms.size >= it } == true) {
            _survey.update { it.copy(fieldError = "A quick check covers one room. Pick Whole home to add more.") }; return false
        }
        val added = QuickRooms.add(rooms, name.trim().take(MAX_ROOM_NAME), widthM, lengthM)
        if (added == null) { _survey.update { it.copy(fieldError = "Each side must be between ${QuickRooms.MIN_SIDE_M.toInt()} and ${QuickRooms.MAX_SIDE_M.toInt()} m.") }; return false }
        setQuickRooms(added)
        return true
    }

    fun moveQuickRoom(index: Int, x: Double, y: Double) { _survey.value.quickRooms?.let { setQuickRooms(QuickRooms.move(it, index, x, y)) } }
    fun removeQuickRoom(index: Int) { _survey.value.quickRooms?.let { setQuickRooms(QuickRooms.remove(it, index)) } }
    fun renameQuickRoom(index: Int, name: String) { _survey.value.quickRooms?.let { r -> setQuickRooms(r.mapIndexed { i, q -> if (i == index) q.copy(name = name.take(MAX_ROOM_NAME)) else q }) } }
    fun setQuickRoomImportant(index: Int, important: Boolean) { _survey.value.quickRooms?.let { r -> setQuickRooms(r.mapIndexed { i, q -> if (i == index) q.copy(important = important) else q }) } }

    private fun setQuickRooms(rooms: List<QuickRoom>) = _survey.update { it.copy(editor = it.editor.loaded(QuickRooms.toPlan(rooms)), fieldError = null) }

    fun backTo(stage: SurveyStage) { stopWalk(); stopAr(); _survey.update { it.copy(stage = stage, message = "", heightBand = null).remodel() } }

    // ---------------------------------------------------------------- walls

    /** A tap on the plan while measuring: where the user stands (Taps), a waypoint (Steps) or the AR alignment spot. */
    fun tapPlan(pos: Point2) {
        val s = _survey.value
        if (s.meshHelper && mesh?.helper?.value?.role == MeshRole.ANCHOR) {      // an anchor only says where it stands; it then measures on its own
            mesh.setAnchorPosition(pos); _survey.update { it.copy(message = "Anchor placed at (${formatMetres(pos.x)}, ${formatMetres(pos.y)}) m. Leave the phone here; it measures by itself.") }; return
        }
        when (s.mode) {
            PositionMode.STEPS -> _survey.update { it.copy(stepsUi = it.stepsUi.copy(pending = pos)) }
            PositionMode.AR -> if (s.arUi.stage == ArStage.SECOND) _survey.update { it.copy(arUi = it.arUi.copy(pending = pos)) }
            PositionMode.TAPS -> measureAt(pos)
        }
    }

    // ---------------------------------------------------------------- measuring

    /** Reads the hotspot's signal at [pos] (see [ScanRepository.readHotspotRssi]) and saves the survey. */
    fun measureAt(pos: Point2, z: Double? = null) {
        val s = _survey.value
        if (s.measuring || s.room == null || s.hotspotBssid.isBlank()) return
        if (!scans.hasPermission()) { _survey.update { it.copy(message = "Grant location permission first (tap Scan on the Networks tab).") }; return }
        _survey.update { it.copy(measuring = true, message = "Measuring at (${formatMetres(pos.x)}, ${formatMetres(pos.y)}) m. Hold still...") }
        viewModelScope.launch {
            val rssi = scans.readHotspotRssi(s.hotspotBssid, s.accuracy.samples)
            if (rssi == null) {
                _survey.update { it.copy(measuring = false,
                    message = "Could not see ${s.hotspotSsid.ifBlank { "the router" }} from here. Is it on, and is Location enabled?") }
                return@launch
            }
            val p = rssi.point.copy(x = pos.x, y = pos.y, z = z)
            if (s.meshHelper) mesh?.submit(p)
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
            if (!sensors.available) { _survey.update { it.copy(message = "This phone has no motion sensors for Walk mode. Use Taps.") }; return }
            walk = StepWalk(Waypoint(at, now))
            sensors.start(::onMotion)
            _survey.update { it.copy(message = "Walk to the next spot. Stop and wait a moment at each place you want a reading.") }
            publishWalk(null)
            return
        }
        val placed = w.close(Waypoint(at, now))
        val pts = placed.map { it.item.copy(x = it.pos.x, y = it.pos.y) }
        if (s.meshHelper) pts.forEach { mesh?.submit(it) }
        _survey.update {
            it.copy(points = it.points + pts, message = "Waypoint set. ${plural(pts.size, "reading")} placed on your corrected path.").remodel()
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
            it.copy(stepsUi = StepsUiState(), message = if (dropped > 0) "Walk ended. ${plural(dropped, "reading")} after the last waypoint ${if (dropped == 1) "was" else "were"} dropped." else "Walk ended.")
        }
    }

    private fun onMotion(e: MotionEvent) {
        val w = walk ?: return
        when (e) {
            is MotionEvent.Step -> { w.onStep(StepSample(e.timeMs, e.headingRad)); publishWalk() }
            is MotionEvent.Still -> {
                val s = _survey.value
                if (s.measuring || s.hotspotBssid.isBlank()) return
                if (!scans.hasPermission()) { _survey.update { it.copy(message = "Grant location permission first (tap Scan on the Networks tab).") }; return }
                _survey.update { it.copy(measuring = true, message = "Standing still: measuring. Hold still...") }
                viewModelScope.launch {
                    val rssi = scans.readHotspotRssi(s.hotspotBssid, s.accuracy.samples)
                    if (rssi == null) {
                        _survey.update { it.copy(measuring = false, message = "Could not see ${s.hotspotSsid.ifBlank { "the router" }} from here.") }
                        return@launch
                    }
                    if (walk === w) w.addReading(e.timeMs, rssi.point)
                    _survey.update { it.copy(measuring = false, message = "Reading taken (${"%.0f".format(rssi.point.rssi)} dBm). It is placed when you tap the next waypoint. ${rssi.note}") }
                    publishWalk()
                }
            }
        }
    }

    // ---------------------------------------------------------------- AR mode

    private var arLatest: ArFrame? = null
    private var arPrev: ArFrame? = null
    private var arStart: Point2? = null
    private var arY0 = 0.0
    private var arAlign: ArAlignment? = null
    private val arStill = StillnessTracker()

    /** Camera permission is already granted: show the preview and begin the alignment. */
    fun startAr() {
        if (!arAvailable) return
        arLatest = null; arPrev = null; arAlign = null; arStill.reset()
        _survey.update { it.copy(arUi = ArUiState(ArStage.AT_HOTSPOT),
            message = "Stand at the router, holding the phone as you will for the survey, then tap I'm at the router.") }
    }

    fun stopAr() {
        if (_survey.value.arUi.stage == ArStage.IDLE) return
        arAlign = null; arLatest = null; arPrev = null
        _survey.update { it.copy(arUi = ArUiState(), message = "AR stopped.") }
    }

    fun arError(text: String) { arAlign = null; _survey.update { it.copy(arUi = ArUiState(), message = text) } }

    fun arSwitchToSteps() { stopAr(); setMode(PositionMode.STEPS) }

    fun arAtHotspot() {
        val f = arLatest
        if (f == null || f.tracking != ArTracking.TRACKING) { say("Wait until AR is tracking (move the phone slowly), then try again."); return }
        arStart = Point2(f.x, f.z); arY0 = f.y
        _survey.update { it.copy(arUi = it.arUi.copy(stage = ArStage.SECOND, pending = null),
            message = "Walk at least 1 m to another known spot (a corner works), tap it on the plan, then press I'm here.") }
    }

    fun arHere() {
        val s = _survey.value
        val f = arLatest
        val a = arStart
        val hs = s.hotspotPos
        val planB = s.arUi.pending
        if (f == null || f.tracking != ArTracking.TRACKING || a == null || hs == null) { say("Wait until AR is tracking, then try again."); return }
        if (planB == null) { say("Tap your spot on the plan first."); return }
        val now = Point2(f.x, f.z)
        val al = ArAlignment.fromPairs(a, now, hs, planB)
        if (al == null) { say("The two spots must be at least 1 m apart, both on the plan and in real life."); return }
        arAlign = al; arStill.reset()
        val planD = hs.distanceTo(planB)
        val warn = if (al.needsWarning) "You walked ${"%.1f".format(a.distanceTo(now))} m but the plan says ${"%.1f".format(planD)} m. " +
            "Check the room size and the spot you tapped; readings may be off." else null
        _survey.update { it.copy(arUi = ArUiState(ArStage.TRACKING, live = planB, warning = warn),
            message = "Aligned. Walk the room; stop for a moment wherever you want a reading.") }
    }

    /** One pose from the AR session (main thread, about 10 per second). */
    fun onArFrame(f: ArFrame) {
        arLatest = f
        val s = _survey.value
        val al = arAlign
        if (s.arUi.stage != ArStage.TRACKING || al == null) {
            if (s.arUi.stage != ArStage.IDLE && s.arUi.tracking != f.tracking) _survey.update { it.copy(arUi = it.arUi.copy(tracking = f.tracking)) }
            return
        }
        val live = al.apply(Point2(f.x, f.z))
        val prev = arPrev
        arPrev = f
        _survey.update { it.copy(arUi = it.arUi.copy(live = live, tracking = f.tracking, heightM = f.y - arY0)) }
        if (f.tracking != ArTracking.TRACKING || prev == null || f.timeMs <= prev.timeMs) { arStill.reset(); return }
        val speed = Math.sqrt((f.x - prev.x) * (f.x - prev.x) + (f.y - prev.y) * (f.y - prev.y) + (f.z - prev.z) * (f.z - prev.z)) /
            ((f.timeMs - prev.timeMs) / 1000.0)
        if (arStill.onSpeed(f.timeMs, speed) && !s.measuring) {
            val room = s.room ?: return
            if (live.x !in -0.5..room.widthM + 0.5 || live.y !in -0.5..room.lengthM + 0.5) {
                say("You are outside the plan here, so no reading was taken. Check the alignment."); return
            }
            measureAt(Point2(live.x.coerceIn(0.0, room.widthM), live.y.coerceIn(0.0, room.lengthM)), f.y - arY0)
        }
    }

    override fun onCleared() { sensors.stop() }

    private companion object { const val MAX_ROOM_NAME = 40 }

    fun deleteLast() {
        _survey.update { val p = it.points.dropLast(1); it.copy(points = p, message = "Removed the last reading.").remodel() }
        viewModelScope.launch { persist() }
    }

    fun resetWalk() {
        _survey.update { it.copy(points = emptyList(), message = "Walk reset. Tap a spot to start again.").remodel() }
        viewModelScope.launch { persist() }
    }

    fun setSpeedStandard(std: WifiStandard) = _survey.update { it.copy(speedStandard = std) }

    fun setSpeedWidth(mhz: Int) = _survey.update { it.copy(speedWidthMhz = mhz) }

    /** Results: show only the readings of one height band (null = all). */
    fun setHeightBand(band: HeightBand?) = _survey.update { it.copy(heightBand = band).remodel() }

    fun selectLayer(layer: String) = _survey.update { it.copy(layer = layer) }

    fun setBandFilter(band: String?) = _survey.update { it.copy(bandFilter = band) }

    fun setShowValues(v: Boolean) = _survey.update { it.copy(showValues = v) }

    /** The two ask-once answers on Results; null clears one. Saved with the survey, and the advice is recomputed. */
    fun setRouterMovable(v: Boolean?) { _survey.update { it.copy(routerMovable = v) }; persistIfSaved() }
    fun setCablePossible(v: Boolean?) { _survey.update { it.copy(cablePossible = v) }; persistIfSaved() }

    /** Names room [index] of the plan (blank clears it). Saved with the survey; feeds the advice text and S4's per-room verdicts. */
    fun renameRoom(index: Int, name: String) = editRoom(index) { it.copy(name = name.trim().take(40).ifBlank { null }) }

    /** Stars room [index]: the advice weighs an important room x3. */
    fun setRoomImportant(index: Int, important: Boolean) = editRoom(index) { it.copy(important = important) }

    private fun editRoom(index: Int, f: (com.example.wifisensemobile.plan.PlanRoom) -> com.example.wifisensemobile.plan.PlanRoom) {
        _survey.update { s ->
            if (index !in s.plan.rooms.indices) s
            else s.plan.copy(rooms = s.plan.rooms.mapIndexed { i, r -> if (i == index) f(r) else r }).let { p -> s.copy(plan = p, editor = s.editor.loaded(p)) }   // the plan step reloads from the editor: keep both the same
        }
        persistIfSaved()
    }

    fun newSurvey() {
        stopWalk(); arAlign = null
        _survey.value.let { if (it.savedSurveyId == null) it.backdrop?.let { b -> backdrops.delete(b.file) } }   // an unsaved survey owns no photo
        _survey.value = freshSurvey()
    }

    fun setMode(mode: PositionMode) {
        if (mode == PositionMode.AR && !arAvailable) return
        prefs.mode = mode
        if (mode != PositionMode.STEPS) stopWalk()
        if (mode != PositionMode.AR) stopAr()
        _survey.update { it.copy(mode = mode, message = "") }
    }

    fun say(text: String) = _survey.update { it.copy(message = text) }

    fun dismissTip() { prefs.tipSeen = true; _survey.update { it.copy(showTip = false) } }

    /** Rebuilds the coverage map and its fit from the current readings and walls. */
    private fun SurveyUiState.remodel(): SurveyUiState {
        val r = room
        val hs = hotspotPos
        if (r == null || hs == null) return copy(grid = null, fit = null, uncertainty = null, nextSpot = null, apMaps = emptyList())
        val band = heightBand?.takeIf { it in HeightBand.available(points) }
        val pts = band?.let { HeightBand.slice(points, it) } ?: points
        val others = ApMaps.others(r, pts, hotspotBssid)
        val layer = if (layer in listOf(LAYER_HOTSPOT, LAYER_BEST, LAYER_UNCERTAINTY, LAYER_INTERFERENCE, LAYER_SPEED, LAYER_PROBLEMS) || others.any { it.bssid == layer }) layer else LAYER_HOTSPOT
        val next = Guidance.nextSpotByUncertainty(plan, hs, points) ?: Guidance.nextSpot(plan, points.map { it.pos }, hs)
        if (pts.size < HeatmapModel.MIN_POINTS_FOR_MAP) return copy(grid = null, fit = null, uncertainty = null, nextSpot = next, apMaps = others, layer = layer, heightBand = band)
        return copy(nextSpot = next, apMaps = others, layer = layer, heightBand = band)   // grid/fit/uncertainty follow from the model job in init
    }

    // ---------------------------------------------------------------- storage

    private val persistLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun persist() = persistLock.withLock {      // one save at a time; the state is read inside, so a second one sees the id the first stored
        val s = _survey.value
        if (s.meshHelper) return@withLock
        mesh?.setHostReadings(s.points.filter { it.sessionId == null }.map { it.pos })
        s.room ?: return@withLock
        val hs = s.hotspotPos ?: return@withLock
        val id = surveys.save(s.savedSurveyId, s.plan, hs, s.hotspotSsid, s.hotspotBssid, s.points, s.backdrop, s.routerMovable, s.cablePossible)
        if (s.savedSurveyId != id) _survey.update { it.copy(savedSurveyId = id) }
    }

    fun loadSurvey(id: Long) = viewModelScope.launch {
        val sv = surveys.load(id) ?: return@launch
        stopWalk(); stopAr()
        _survey.value = freshSurvey().copy(
            stage = SurveyStage.MEASURE, editor = EditorState().loaded(sv.plan), backdrop = sv.backdrop,
            room = sv.room, plan = sv.plan, hotspotPos = sv.hotspotPos, hotspotSsid = sv.hotspotSsid, hotspotBssid = sv.hotspotBssid,
            points = sv.points, savedSurveyId = id, routerMovable = sv.routerMovable, cablePossible = sv.cablePossible, hotspotAtReadings = sv.hotspotPos to sv.hotspotBssid,
            hotspotFreqMhz = scans.state.value.networks.firstOrNull { it.bssid.equals(sv.hotspotBssid, true) }?.frequencyMhz ?: 0,
            message = "Loaded ${sv.name}. Tap the plan to add more readings."
        ).remodel()
        scans.setMyHotspot(sv.hotspotBssid)
    }

    /** A saved plan reused for a new survey: same rooms, walls, obstacles and doors; no hotspot, no readings. */
    fun newSurveyOnPlan(id: Long) = viewModelScope.launch {
        val sv = surveys.load(id) ?: return@launch
        stopWalk(); stopAr()
        val photo = sv.backdrop?.let { b -> backdrops.duplicate(b.file)?.let { b.copy(file = it) } }
        val typed = QuickRooms.fromPlan(sv.plan) != null && photo == null      // a drawn plan or a photo backdrop is edited with the drawing tools
        _survey.value = freshSurvey().copy(editor = EditorState().loaded(sv.plan), backdrop = photo, preset = if (typed) SurveyPreset.DEFAULT else SurveyPreset.PRO, quickMode = typed,
            message = "Plan copied from ${sv.name}. Adjust it, then continue.")
    }

    fun deleteSurvey(id: Long) = viewModelScope.launch {
        surveys.load(id)?.backdrop?.let { backdrops.delete(it.file) }
        surveys.delete(id)
        if (_survey.value.savedSurveyId == id) { stopWalk(); _survey.value = freshSurvey() }
    }
}
