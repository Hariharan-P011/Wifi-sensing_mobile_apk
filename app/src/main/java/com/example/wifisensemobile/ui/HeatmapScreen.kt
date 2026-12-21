package com.example.wifisensemobile.ui

import com.example.wifisensemobile.text.plural
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wifisensemobile.heatmap.ApMap
import com.example.wifisensemobile.heatmap.ApMaps
import com.example.wifisensemobile.heatmap.CoverageVerdict
import com.example.wifisensemobile.heatmap.HeatColors
import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Room
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.LaunchedEffect
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.data.formatMetres
import com.example.wifisensemobile.plan.Guidance
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.heatmap.Point2
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.heatmap.WallModel
import kotlin.math.roundToInt
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.positioning.PositionMode
import com.example.wifisensemobile.data.SavedSurvey
import com.example.wifisensemobile.data.ScanUiState
import com.example.wifisensemobile.viewmodel.LAYER_BEST
import com.example.wifisensemobile.viewmodel.LAYER_HOTSPOT
import com.example.wifisensemobile.viewmodel.LAYER_UNCERTAINTY
import com.example.wifisensemobile.viewmodel.LAYER_INTERFERENCE
import com.example.wifisensemobile.viewmodel.LAYER_SPEED
import com.example.wifisensemobile.viewmodel.LAYER_PROBLEMS
import com.example.wifisensemobile.viewmodel.reachable
import com.example.wifisensemobile.survey.ConfidenceGate
import com.example.wifisensemobile.recommend.RoomStatuses
import com.example.wifisensemobile.recommend.RoomVerdict
import androidx.activity.compose.BackHandler
import com.example.wifisensemobile.heatmap.HeightBand
import com.example.wifisensemobile.heatmap.Interference
import com.example.wifisensemobile.recommend.Recommendations
import com.example.wifisensemobile.recommend.Action
import com.example.wifisensemobile.recommend.ActionKind
import com.example.wifisensemobile.recommend.WeakAreaCause
import com.example.wifisensemobile.recommend.Headline
import com.example.wifisensemobile.plan.Geometry
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.draw.rotate
import com.example.wifisensemobile.mode.UiMode
import com.example.wifisensemobile.heatmap.LinkSpeed
import com.example.wifisensemobile.heatmap.WifiStandard
import com.example.wifisensemobile.viewmodel.SurveyStage
import com.example.wifisensemobile.viewmodel.SurveyUiState
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.ExportUiState
import com.example.wifisensemobile.viewmodel.ExportViewModel
import com.example.wifisensemobile.viewmodel.ShareUiState
import com.example.wifisensemobile.viewmodel.ShareViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun HeatmapScreen(
    vm: MapViewModel, scan: ScanUiState, survey: SurveyUiState, saved: List<SavedSurvey>,
    /** Host (true) or Join (false) a multi-phone session. */
    onOpenMesh: (Boolean) -> Unit = {},
    /** Shown above the steps when this phone helps in someone else's session. */
    banner: (@Composable () -> Unit)? = null,
    /** Results -> Export report; null hides it (previews and tests). */
    export: ExportViewModel? = null,
    /** Results -> Share link (null, or cloud not ready, hides it). */
    share: ShareViewModel? = null,
    /** Mode quick switch in the overflow menu. */
    onMode: (UiMode) -> Unit = {},
    onScan: () -> Unit
) {
    val exportState = export?.state?.collectAsStateWithLifecycle()?.value
    val shareState = share?.state?.collectAsStateWithLifecycle()?.value ?: ShareUiState()
    val cloudNow = share?.cloudState?.collectAsStateWithLifecycle()?.value
    val cloudReady = cloudNow != null && cloudNow.configured && cloudNow.keyState == com.example.wifisensemobile.cloud.KeyState.READY
    val showModelCard = showsAt(UiMode.EXPERT)      // model card (RMSE, P0, leave-one-out) is Expert
    val advanced = showsAt(UiMode.ADVANCED)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(survey.stage) { listState.scrollToItem(0) }      // every step opens at its top
    BackHandler(enabled = !survey.meshHelper && (survey.stage != SurveyStage.PLAN || survey.planReturn)) { vm.goBack() }      // Back = previous step; at the first step it leaves the Map tab
    Column(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = ScreenPadding, verticalArrangement = ScreenGap
    ) {
        item {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f)) { ScreenTitle(if (survey.meshHelper) "Helping a host" else "Signal survey") }
                MapMenu(survey, onMode, onOpenMesh)
            }
            Spacer(Modifier.height(Dimens.s))
            if (banner != null) banner() else StepHeader(survey.stage, survey::reachable, vm::goTo)
        }
        when (survey.stage) {
            SurveyStage.PLAN -> planStep(vm, survey, saved, advanced)
            SurveyStage.HOTSPOT -> hotspotStep(vm, scan, survey, onScan)
            SurveyStage.MEASURE -> measureStep(vm, survey, onOpenMesh, advanced)
            SurveyStage.RESULTS -> resultsStep(vm, survey, export, exportState, share, shareState, cloudReady, showModelCard, advanced)
        }
    }
    if (!survey.meshHelper) StepBar(survey, vm)
    }
}

/** Overflow menu of the Map tab: the mode quick switch for everyone, multi-phone sessions for Expert (and while one is running). */
@Composable
private fun MapMenu(s: SurveyUiState, onMode: (UiMode) -> Unit, onOpenMesh: (Boolean) -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val mode = LocalUiMode.current
    val sessions = showsAt(UiMode.EXPERT) || s.meshHosting
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text("View", Modifier.padding(horizontal = Dimens.m, vertical = Dimens.xs), style = MaterialTheme.typography.labelMedium, color = Muted)
            UiMode.entries.forEach { m ->
                DropdownMenuItem(
                    text = { Text(m.label) },
                    leadingIcon = { if (m == mode) Icon(Icons.Filled.Check, contentDescription = "Current mode") },
                    onClick = { open = false; onMode(m) }
                )
            }
            if (sessions && !s.meshHelper) {
                HorizontalDivider()
                Text("Survey with several phones", Modifier.padding(horizontal = Dimens.m, vertical = Dimens.xs), style = MaterialTheme.typography.labelMedium, color = Muted)
                DropdownMenuItem(text = { Text(if (s.meshHosting) "Open the session" else "Host a session") }, enabled = s.meshHosting || (s.hotspotPos != null && !s.measuring), onClick = { open = false; onOpenMesh(true) })
                if (!s.meshHosting) DropdownMenuItem(text = { Text("Join a session") }, onClick = { open = false; onOpenMesh(false) })
            }
        }
    }
}

private fun LazyListScope.planStep(vm: MapViewModel, s: SurveyUiState, saved: List<SavedSurvey>, advanced: Boolean) {
    if (!s.planReturn) item { PresetPanel(s, vm::setPreset, vm::setAccuracy) }
    if (s.quickMode) item { QuickRoomsPanel(s, vm, showDrawSwitch = advanced) }
    else {
        item {
            Panel("Floor plan") {
                val photo = remember(s.backdrop?.file) { s.backdrop?.file?.let { vm.backdropBitmap(it) }?.asImageBitmap() }
                PlanEditorPanel(s.editor, vm::editPlan, backdrop = photo?.let { BackdropLayer(it, s.backdrop!!.pose(), s.backdrop.alpha.toFloat()) },
                    align = if (s.aligningPhoto) PhotoAlign(vm::alignBackdrop, vm::commitBackdropAlign) else null)
                s.fieldError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (advanced && s.preset.quickRooms) TextButton(onClick = { vm.setQuickMode(true) }) { Text("Type the rooms instead") }
            }
        }
        item { BackdropPanel(vm, s) }
    }
    if (saved.isNotEmpty() && !s.planReturn) {
        item { SectionHeader("Saved surveys") }
        items(saved, key = { it.id }) { sv ->
            Panel {
                Text(sv.name, fontWeight = FontWeight.SemiBold)
                Hint("${formatMetres(sv.widthM)} x ${formatMetres(sv.lengthM)} m • ${plural(sv.points, "reading")}")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                    OutlinedButton(onClick = { vm.loadSurvey(sv.id) }) { Text("Open") }
                    OutlinedButton(onClick = { vm.newSurveyOnPlan(sv.id) }) { Text("New survey on this plan") }
                    TextButton(onClick = { vm.deleteSurvey(sv.id) }) { Text("Delete", color = Danger) }
                }
            }
        }
    }
}

/** Optional photo of the floor plan behind the editor: picked with the system Photo Picker (no storage permission), scaled by two taps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackdropPanel(vm: MapViewModel, s: SurveyUiState) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.setBackdropFromUri(uri) }
    var distance by remember { mutableStateOf("") }
    val ask = s.editor.tool == com.example.wifisensemobile.plan.PlanTool.SCALE && s.editor.draft.size == 2
    Panel("Photo backdrop (optional)") {
        Hint("Trace a photo or scan of your floor plan. It stays on this phone, in private storage, and is never uploaded or backed up.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text(if (s.backdrop == null) "Choose photo" else "Change photo")
            }
            if (s.backdrop != null) {
                OutlinedButton(onClick = vm::startBackdropScale) { Text("Set scale") }
                if (s.aligningPhoto) Button(onClick = { vm.setAligningPhoto(false) }) { Text("Done aligning") }
                else OutlinedButton(onClick = { vm.setAligningPhoto(true) }) { Text("Align photo") }
                OutlinedButton(onClick = vm::resetBackdropAlign) { Text("Reset position") }
                TextButton(onClick = vm::removeBackdrop) { Text("Remove", color = Danger) }
            }
        }
        s.backdrop?.let { b ->
            Text(if (b.mPerPx == null) "Scale not set yet: sizes are a rough guess. Set it before drawing rooms." else "Scale set: 1 px = ${"%.1f".format(b.mPerPx * 1000)} mm.",
                style = MaterialTheme.typography.bodySmall, color = if (b.mPerPx == null) Amber else Muted)
            if (s.aligningPhoto) Text("Aligning: drag to move the photo, pinch to scale it, twist two fingers to rotate it. The plan stays still.", style = MaterialTheme.typography.bodySmall, color = Amber)
            Text("Photo opacity", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = b.alpha.toFloat(), onValueChange = { vm.setBackdropAlpha(it.toDouble()) }, onValueChangeFinished = vm::commitBackdropAlpha,
                valueRange = 0.05f..1f, modifier = Modifier.semantics { contentDescription = "Photo opacity" }
            )
        }
    }
    if (ask) AlertDialog(
        onDismissRequest = { vm.editPlan { it.withTool(com.example.wifisensemobile.plan.PlanTool.SELECT) } },
        title = { Text("Real distance") },
        text = {
            OutlinedTextField(
                value = distance, onValueChange = { distance = it }, label = { Text("Distance between the two points (m)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        },
        confirmButton = { TextButton(onClick = { vm.applyBackdropScale(distance.replace(',', '.').toDoubleOrNull() ?: 0.0); distance = "" }) { Text("Set scale") } },
        dismissButton = { TextButton(onClick = { vm.editPlan { it.withTool(com.example.wifisensemobile.plan.PlanTool.SELECT) } }) { Text("Cancel") } }
    )
}

private fun LazyListScope.hotspotStep(vm: MapViewModel, scan: ScanUiState, s: SurveyUiState, onScan: () -> Unit) {
    val room = s.room ?: return
    item { LaunchedEffect(Unit) { if (scan.networks.isEmpty()) onScan() } }   // use the latest results, scan when there are none
    item {
        Panel("1. Tap where the router stands") {
            RoomCanvas(room, s.hotspotPos, emptyList(), null, false, onTap = vm::placeHotspot, plan = s.plan)
            Hint(
                s.hotspotPos?.let { "Router at (${"%.1f".format(it.x)}, ${"%.1f".format(it.y)}) m. Tap again to move it." }
                    ?: "Top-left is (0, 0). The room is ${room.widthM} x ${room.lengthM} m."
            )
        }
    }
    item {
        Panel("2. Which network is the router?") {
            OutlinedButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text("Scan again") }
            if (scan.networks.isEmpty()) Hint("No networks yet. Scan first.")
            Hint("Pick the router you want to map. Tip: the network you are connected to gives the most reliable readings.")
        }
    }
    items(scan.networks, key = { "hs_${it.bssid}_${it.frequencyMhz}" }) { n -> HotspotChoice(n, n.bssid.equals(s.hotspotBssid, true)) { vm.chooseHotspotNetwork(n) } }
}

@Composable
private fun HotspotChoice(n: WifiNetwork, selected: Boolean, onClick: () -> Unit) {
    Panel {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = null)
            Column(Modifier.weight(1f)) {
                Text(n.displayName, fontWeight = FontWeight.SemiBold)
                Hint("Ch ${n.channel} • ${n.band.label}" + if (showsAt(UiMode.ADVANCED)) " • ${n.bssid}" else "")
            }
            SignalValue(n.rssi)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.measureStep(vm: MapViewModel, s: SurveyUiState, onOpenMesh: (Boolean) -> Unit, advanced: Boolean) {
    val room = s.room ?: return
    val need = HeatmapModel.MIN_POINTS_FOR_MAP
    item { PositioningPanel(vm, s) }
    item {
        Panel {
            Text(
                if (s.grid == null) "Readings: ${s.points.size} of $need needed to draw the map" else "Readings: ${s.points.size} of about ${s.targetReadings} • coverage map ready",
                fontWeight = FontWeight.SemiBold
            )
            if (s.measuring) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (s.message.isNotBlank()) Text(s.message, style = MaterialTheme.typography.bodySmall, color = Teal)
            if (remember(s.plan, s.points) { ConfidenceGate.assess(s.plan, s.points) }.nearIdentical) SameReadingsWarning()
            val readings = s.points.map { it.pos }
            val next = s.meshTarget ?: s.nextSpot
            LayerView(vm, s, room, need, results = false, suggestion = next)
            if (s.meshTarget == null) NextSpotHints(s, next)
            ModeControls(vm, s)
            if (advanced) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = s.showValues, onCheckedChange = vm::setShowValues)
                Text("Show values")
            }
            if (!s.meshHelper) {      // a helper's readings are already with the host: nothing here may change the host's plan or readings
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                    OutlinedButton(onClick = vm::deleteLast, enabled = s.points.isNotEmpty() && !s.measuring) { Text("Delete last") }
                    OutlinedButton(onClick = vm::resetWalk, enabled = s.points.isNotEmpty() && !s.measuring) { Text("Reset walk") }
                    OutlinedButton(onClick = vm::editPlanFromMeasure, enabled = !s.measuring) { Text("Edit plan") }
                }
            }
        }
    }
    if (!s.meshHelper && s.meshHosting) item {      // starting a session lives in the overflow menu (Expert); a running one stays reachable in every mode
        Panel("Multi-phone session") {
            Text(s.meshInfo, style = MaterialTheme.typography.bodySmall, color = Teal)
            Button(onClick = { onOpenMesh(true) }, modifier = Modifier.fillMaxWidth()) { Text("Open the session") }
        }
    }
    if (!s.meshHelper) item {
        OutlinedButton(onClick = vm::newSurvey, modifier = Modifier.fillMaxWidth()) { Text("New survey (different room)") }
        Hint("Readings are saved automatically and listed under Saved surveys on the first step.")
    }
}

/** "Stand here next" and the one-sided-wall prompt, under the plan. */
@Composable
private fun NextSpotHints(s: SurveyUiState, next: Point2?) {
    val hs = s.hotspotPos
    if (next != null) Text(
        "Stand here next: (${"%.1f".format(next.x)}, ${"%.1f".format(next.y)}) m, where the map is least certain (green ring on the plan).",
        style = MaterialTheme.typography.bodyMedium, color = Good
    )
    if (hs != null && s.points.size >= 3) {
        val hint = remember(s.plan, hs, s.points) { Guidance.wallHint(s.plan, hs, s.points.map { it.pos }) }
        if (hint != null) Text(
            "Add a reading on the other side of the ${hint.wall.material.label.lowercase()} wall, for example near (${"%.1f".format(hint.at.x)}, ${"%.1f".format(hint.at.y)}) m, so its loss can be measured.",
            style = MaterialTheme.typography.bodyMedium, color = Amber
        )
    }
}

private fun LazyListScope.resultsStep(vm: MapViewModel, s: SurveyUiState, export: ExportViewModel?, exportState: ExportUiState?, share: ShareViewModel?, shareState: ShareUiState, cloudReady: Boolean, showModelCard: Boolean, advanced: Boolean) {
    val room = s.room ?: return
    val ready = s.grid != null && s.hotspotPos != null
    if (ready) item { ResultCard(s, room, vm::setRouterMovable, vm::setCablePossible, vm::setRoomImportant) }      // the answer first: verdict, one action, why
    item {
        Panel("Signal map") {
            LayerView(vm, s, room, HeatmapModel.MIN_POINTS_FOR_MAP, results = true, suggestion = null)
            if (advanced) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = s.showValues, onCheckedChange = vm::setShowValues)
                Text("Show values")
            }
        }
    }
    if (ready) {
        if (showModelCard) s.fit?.let { f -> item { ModelPanel(f) } }
        if (export != null && exportState != null) item { ExportSection(export, s, exportState) }
        if (share != null && cloudReady && s.savedSurveyId != null) item { SharePanel(shareState) { share.share(s.savedSurveyId) } }
    }
    item { Hint("Readings are saved automatically and listed under Saved surveys on the first step.") }
}


private val apPalette = listOf(
    Color(0xFFFF8A3D), Color(0xFF3DDCFF), Color(0xFFB66DFF), Color(0xFF7CFF6B),
    Color(0xFFFF5C8A), Color(0xFFFFE14D), Color(0xFF5C7CFF), Color(0xFF2DD4A8), Color(0xFFD0D0D0)
)

/** The plan with its layer picker (surveyed hotspot, other APs, best AP) and the matching legend. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayerView(vm: MapViewModel, s0: SurveyUiState, room: Room, need: Int, results: Boolean, suggestion: Point2?) {
    val adv = showsAt(UiMode.ADVANCED)
    val mainLayers = listOf(LAYER_HOTSPOT, LAYER_BEST, LAYER_PROBLEMS)
    val s = if (results && (adv || s0.layer in mainLayers)) s0 else s0.copy(layer = LAYER_HOTSPOT)           // Results: 3 main layers for everyone, the rest from Advanced; measuring always shows the surveyed router
    val roomStatuses = remember(s0.grid, s0.plan) { s0.grid?.let { RoomStatuses.of(s0.plan, it) }.orEmpty() }
    val hotspotMap = hotspotApMap(s)
    val all = listOfNotNull(hotspotMap) + s.apMaps
    val bands = all.map { it.band }.filter { it.isNotBlank() }.distinct()
    val inBest = all.filter { s.bandFilter == null || it.band == s.bandFilter }
    val best = remember(s.grid, s.apMaps, s.bandFilter, s.hotspotBssid) { ApMaps.best(inBest) }
    val showBest = s.layer == LAYER_BEST && best != null
    val other = s.apMaps.firstOrNull { it.bssid == s.layer }
    val showSd = s.layer == LAYER_UNCERTAINTY && s.uncertainty != null
    val showProblems = s.layer == LAYER_PROBLEMS && s.grid != null
    val interference = remember(s.apMaps, s.hotspotFreq) { Interference.grid(s.hotspotFreq, s.apMaps) }
    val showInterf = s.layer == LAYER_INTERFERENCE && interference != null
    val speed = remember(s.grid, s.speedStandard, s.speedWidthMhz) { s.grid?.let { LinkSpeed.grid(it, s.speedStandard, s.speedWidthMhz) } }
    val topMbps = LinkSpeed.phyMbps(s.speedStandard.maxMcs, s.speedStandard, s.speedWidthMhz)
    val showSpeed = s.layer == LAYER_SPEED && speed != null
    val grid = when {
        showSd -> s.uncertainty
        showInterf -> interference
        showSpeed -> speed
        showBest -> best!!.grid
        other != null -> other.grid
        else -> s.grid
    }
    val bandsHere = HeightBand.available(s.points)
    if (results && adv && bandsHere.isNotEmpty()) {
        Text("Height of the readings", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(s.heightBand == null, { vm.setHeightBand(null) }, { Text("All heights") })
            bandsHere.forEach { b -> FilterChip(s.heightBand == b, { vm.setHeightBand(b) }, { Text(b.label) }) }
        }
        if (s.grid == null) Hint("Fewer than ${HeatmapModel.MIN_POINTS_FOR_MAP} readings at this height: measure more here, or pick another height.")
    }
    if (results && s.grid != null) {
        var more by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(s.preset == com.example.wifisensemobile.survey.SurveyPreset.PRO) }      // Pro survey opens with every layer
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(s.layer == LAYER_HOTSPOT, { vm.selectLayer(LAYER_HOTSPOT) }, { Text("Signal") })
            if (s.apMaps.isNotEmpty()) FilterChip(s.layer == LAYER_BEST, { vm.selectLayer(LAYER_BEST) }, { Text("Best router") })
            FilterChip(s.layer == LAYER_PROBLEMS, { vm.selectLayer(LAYER_PROBLEMS) }, { Text("Problem spots") })
            if (adv) FilterChip(more, { more = !more }, { Text("More layers") })
        }
        if (adv && more) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            s.apMaps.forEach { m -> FilterChip(s.layer == m.bssid, { vm.selectLayer(m.bssid) }, { Text(m.name) }) }
            FilterChip(s.layer == LAYER_UNCERTAINTY, { vm.selectLayer(LAYER_UNCERTAINTY) }, { Text("Uncertainty") })
            if (interference != null) FilterChip(s.layer == LAYER_INTERFERENCE, { vm.selectLayer(LAYER_INTERFERENCE) }, { Text("Interference") })
            FilterChip(s.layer == LAYER_SPEED, { vm.selectLayer(LAYER_SPEED) }, { Text("Link speed") })
        }
        if (s.layer == LAYER_SPEED) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WifiStandard.entries.forEach { st -> FilterChip(s.speedStandard == st, { vm.setSpeedStandard(st) }, { Text(st.label) }) }
            listOf(20, 40, 80).forEach { w -> FilterChip(s.speedWidthMhz == w, { vm.setSpeedWidth(w) }, { Text("$w MHz") }) }
        }
        if (s.layer == LAYER_BEST && bands.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(s.bandFilter == null, { vm.setBandFilter(null) }, { Text("All bands") })
            bands.forEach { b -> FilterChip(s.bandFilter == b, { vm.setBandFilter(b) }, { Text(b) }) }
        }
    }
    val advice = s.advice.firstOrNull()?.takeIf { results && it.at != null && it.kind in placeKinds }
    val adviceMark = advice?.let { AdviceMark(it.at!!, adviceLabel(it.kind)) }
    val mapSummary = if (!results) "" else buildString {
        if (roomStatuses.isNotEmpty()) append("Rooms: " + roomStatuses.joinToString("; ") { "${it.name} ${it.verdict.label}" } + ". ")
        if (adviceMark != null) append("Recommended spot marked: ${adviceMark.label.lowercase()}.")
    }
    RoomCanvas(room, s.hotspotPos, s.points, grid, s.showValues && adv, onTap = if (results) ({ _ -> }) else vm::tapPlan, summary = mapSummary.trim(),
        walls = s.walls, wallLabels = if (adv) wallLabels(s) else emptyList(), plan = s.plan, overlay = overlayOf(s).copy(suggestion = suggestion, recommended = adviceMark),
        roomLabels = if (results) roomStatuses.filter { roomStatuses.size > 1 || s.plan.rooms[it.room].name != null }.map { RoomLabel(it.labelAt, (if (it.important) "\u2605 " else "") + it.name, it.verdict) } else emptyList(),
        cellColor = if (showProblems) { c, r -> problemColor(s.grid!!.at(c, r)) }
        else if (showInterf) { c, r -> interferenceColor(interference!!.at(c, r)) }
        else if (showSpeed) { c, r -> speedColor(speed!!.at(c, r), topMbps) }
        else if (showSd) { c, r -> uncertaintyColor(s.uncertainty!!.at(c, r)) } else if (showBest) { c, r ->
            val g = best!!.grid
            lerp(Color(0xFF0B1A24), apPalette[best.apAt(c, r) % apPalette.size], (0.3f + 0.7f * ((g.at(c, r) + 90.0) / 50.0).coerceIn(0.0, 1.0)).toFloat())
        } else null)
    when {
        showProblems -> {
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.m)) {
                Swatch(problemColor(-55.0), "Fine"); Swatch(problemColor(-72.0), "Weak"); Swatch(problemColor(-85.0), "Very weak")
            }
            Hint("Where the signal is below -67 dBm, the level that video calls need. Fix these spots first.")
        }
        showBest -> {
            best!!.maps.forEachIndexed { i, m ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(12.dp).background(apPalette[i % apPalette.size], RoundedCornerShape(3.dp)))
                    Text("${m.name}${if (m.modelled) " (surveyed)" else ""}: strongest on ${best.sharePercent(i)}% of the room", style = MaterialTheme.typography.bodySmall)
                }
            }
            Hint("Colour shows which AP is strongest; brighter means a stronger signal. Other APs are interpolated from their own readings only.")
        }
        showSd -> {
            ScaleLegend(listOf(uncertaintyColor(0.0), uncertaintyColor(3.0), uncertaintyColor(6.0)), "0 dB (measured)", "\u00b13", "\u00b16+ dB (guess)")
            Hint("How far the estimate may be off (one standard deviation). It is 0 at your readings and grows away from them: measure in the dark areas to firm the map up.")
        }
        showInterf -> {
            ScaleLegend(listOf(interferenceColor(0.0), interferenceColor(50.0), interferenceColor(100.0)), "0 clear", "50", "100 crowded")
            Hint("How much the other APs' channels overlap the router's channel (${s.hotspotFreq} MHz) at each spot, weighted by their signal there: the Networks-tab channel score, per cell. Neighbours are interpolated from your readings, so it is indicative.")
        }
        showSpeed -> {
            ScaleLegend(listOf(speedColor(0.0, topMbps), speedColor(topMbps / 2, topMbps), speedColor(topMbps, topMbps)), "no link", "${(topMbps / 2).roundToInt()}", "${topMbps.roundToInt()} Mbps")
            Hint("Expected link (PHY) speed for ${s.speedStandard.label} on ${s.speedWidthMhz} MHz from the signal alone. Assumes a phone with 2 spatial streams and short guard interval; real downloads are about ${(LinkSpeed.THROUGHPUT_FACTOR * 100).roundToInt()}% of this, less on a busy channel.")
        }
        grid == null -> Hint(readingsHint(s.mode, need))
        else -> {
            Legend(adv)
            if (other != null) Hint("${other.name}: its position is unknown, so this is interpolated from ${other.readings} readings only (no wall model). Indicative.")
        }
    }
    if (adviceMark != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(12.dp).rotate(45f).background(AdviceColor))
        Text("Recommended spot: ${adviceMark.label.lowercase()}", style = MaterialTheme.typography.bodySmall)
    }
}

private val placeKinds = setOf(ActionKind.MOVE_ROUTER, ActionKind.ADD_EXTENDER, ActionKind.ADD_WIRED_MESH)
private fun adviceLabel(k: ActionKind) = when (k) { ActionKind.MOVE_ROUTER -> "Router here"; ActionKind.ADD_WIRED_MESH -> "Mesh unit"; else -> "Extender" }

/** The surveyed hotspot as an [ApMap] (its band comes from the readings that heard it). */
internal fun hotspotApMap(s: SurveyUiState): ApMap? = s.grid?.let { g ->
    val band = s.points.firstOrNull { it.bssid.equals(s.hotspotBssid, true) }?.band.orEmpty()
    ApMap(s.hotspotBssid, s.hotspotSsid, band, g, true, s.points.size, s.hotspotFreq, s.hotspotWidthMhz)
}

@Composable
internal fun ResultCard(s: SurveyUiState, room: Room, onMovable: (Boolean?) -> Unit = {}, onCable: (Boolean?) -> Unit = {}, onStar: (Int, Boolean) -> Unit = { _, _ -> }) {
    val hs = s.hotspotPos ?: return
    val grid = s.grid ?: return
    val advanced = showsAt(com.example.wifisensemobile.mode.UiMode.ADVANCED)
    val summary = remember(s.grid, s.points, s.hotspotPos) { HeatmapModel.summarize(grid, room, hs) { s.plan.contains(it) } }
    val top = s.advice.firstOrNull()
    var details by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val confidence = remember(s.plan, s.points) { ConfidenceGate.assess(s.plan, s.points) }
    val rooms = remember(s.plan, s.grid) { RoomStatuses.of(s.plan, grid) }
    val headline = remember(summary, rooms) { Headline.of(summary.verdict, rooms) }
    val qualified = headline.contains(" except ")
    val place = remember(s.plan, summary) { s.plan.rooms.withIndex().firstOrNull { Geometry.pointInPolygon(summary.weakest, it.value.vertices) }?.let { it.value.name ?: if (s.plan.rooms.size > 1) "Room ${it.index + 1}" else null } }
    Panel("Your result", Modifier.semantics { isTraversalGroup = true }) {
        if (confidence.rough) {
            RoughChip()
            Hint(confidence.why())
        }
        if (confidence.nearIdentical) SameReadingsWarning()
        val color = if (qualified) Amber else when (summary.verdict) {
            CoverageVerdict.EXCELLENT -> Good; CoverageVerdict.GOOD -> Teal
            CoverageVerdict.PATCHY -> Amber; CoverageVerdict.POOR -> Danger
        }
        // TalkBack reads the verdict first (then the action, why, rooms, questions), even though the rough-estimate chip is drawn above it.
        Text(headline, Modifier.semantics { heading(); traversalIndex = -1f }, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (top != null) ActionBlock(top, advanced) else Text(summary.advice)
        s.fit?.takeIf { summary.verdict != CoverageVerdict.EXCELLENT }?.let {
            val w = WeakAreaCause.explain(hs, it, summary.weakest, summary.weakestRssi, place)
            Hint(if (advanced) w.message else w.plainMessage)      // coordinates and dB only from Advanced
        }
        if (rooms.size > 1) RoomList(rooms, advanced, onStar)
        AskOnce(s, onMovable, onCable)
        if (advanced) {
            TextButton(onClick = { details = !details }) { Text(if (details) "Hide details" else "Details") }
            if (details) ResultDetails(s, summary, top)
        }
    }
}

/** "Rough estimate": too few readings, or too few rooms measured, to lean on the result. */
@Composable
internal fun RoughChip() {
    Surface(color = Amber.copy(alpha = 0.18f), shape = RoundedCornerShape(50), modifier = Modifier.semantics { contentDescription = "Rough estimate" }) {
        Text("Rough estimate", Modifier.padding(horizontal = Dimens.m, vertical = Dimens.xs), color = Amber, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun SameReadingsWarning() =
    Text("Your readings are almost identical. Did you move between readings? Walk to a different spot for each one, or the map cannot tell the rooms apart.", color = Amber, style = MaterialTheme.typography.bodySmall)

/** Per-room verdicts, important rooms first; the star marks (and changes) which rooms the advice weighs extra. */
@Composable
private fun RoomList(rooms: List<com.example.wifisensemobile.recommend.RoomStatus>, numbers: Boolean, onStar: (Int, Boolean) -> Unit) {
    Text("Rooms", Modifier.semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = Muted)
    rooms.forEach { r ->
        val color = when (r.verdict) { RoomVerdict.GOOD -> Good; RoomVerdict.PARTLY -> Amber; RoomVerdict.WEAK -> Danger }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StarToggle(r.name, r.important) { onStar(r.room, it) }
            Text(r.name, Modifier.weight(1f), fontWeight = if (r.important) FontWeight.SemiBold else FontWeight.Normal)
            Text(r.verdict.label + if (numbers) " (${r.goodPct}%)" else "", color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** One piece of advice: title, why, the caveat, and per-room before/after when the plan has several rooms. */
@Composable
private fun ActionBlock(a: Action, numbers: Boolean) {
    Text(a.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
    Text(a.why)
    if (numbers) a.at?.let { Hint("Spot on the plan: (${"%.1f".format(it.x)}, ${"%.1f".format(it.y)}) m (also marked on the map).") }
    a.effect?.rooms?.takeIf { it.size > 1 }?.filter { it.before != it.after }?.filterNot { a.why.contains("${it.name ?: "Room ${it.room + 1}"} goes from ${it.before.label} to ${it.after.label}") }?.forEach {      // the why-sentence already says the important rooms
        Text("${it.name ?: "Room ${it.room + 1}"}: ${it.before.label} to ${it.after.label}", style = MaterialTheme.typography.bodyMedium, color = Teal)
    }
    a.note?.let { Hint(it) }
}

/** Two yes/no questions, shown only when the advice depends on them, and kept visible after answering so the answer can change. */
@Composable
private fun AskOnce(s: SurveyUiState, onMovable: (Boolean?) -> Unit, onCable: (Boolean?) -> Unit) {
    val kinds = s.advice.map { it.kind }.toSet()
    val askMove = s.routerMovable != null || ActionKind.MOVE_ROUTER in kinds
    val askCable = s.cablePossible != null || ActionKind.ADD_EXTENDER in kinds || ActionKind.ADD_WIRED_MESH in kinds
    if (!askMove && !askCable) return
    Text("Two quick questions to tailor this", style = MaterialTheme.typography.labelMedium, color = Muted)
    if (askMove) YesNo("Can your router be moved?", s.routerMovable, onMovable)
    if (askCable) YesNo("Can you run a cable between rooms?", s.cablePossible, onCable)
}

@Composable
private fun YesNo(question: String, answer: Boolean?, onAnswer: (Boolean?) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Text(question, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        FilterChip(answer == true, { onAnswer(if (answer == true) null else true) }, { Text("Yes") })
        FilterChip(answer == false, { onAnswer(if (answer == false) null else false) }, { Text("No") })
    }
}

/** Advanced and up: the numbers, the other options, and the channel and band advice (without repeating the top action). */
@Composable
private fun ResultDetails(s: SurveyUiState, summary: com.example.wifisensemobile.heatmap.CoverageSummary, top: Action?) {
    val report = remember(s.fit, s.plan, s.hotspotPos, s.points, s.apMaps) {
        val f = s.fit; val hs = s.hotspotPos; val me = hotspotApMap(s)
        if (f == null || hs == null) null else Recommendations.build(s.plan, hs, s.hotspotBssid, s.points, f, listOfNotNull(me) + s.apMaps)
    }
    StatRow("Area above -67 dBm (video calls)", "${summary.pctAbove67}%", term = "dBm")
    StatRow("Area above -70 dBm (usable)", "${summary.pctAbove70}%")
    StatRow("Area above -80 dBm (barely)", "${summary.pctAbove80}%")
    StatRow("Average", "${"%.0f".format(summary.averageRssi)} dBm")
    StatRow("Weakest spot", "${"%.0f".format(summary.weakestRssi)} dBm at (${"%.1f".format(summary.weakest.x)}, ${"%.1f".format(summary.weakest.y)}) m")
    StatRow("Strongest", "${"%.0f".format(summary.strongestRssi)} dBm")
    Hint("Areas far from every reading are estimated, so add more readings in weak corners to firm up the map.")
    s.advice.drop(1).takeIf { it.isNotEmpty() }?.let { more ->
        Text("Other options", fontWeight = FontWeight.SemiBold)
        more.forEach { Text(it.title, style = MaterialTheme.typography.bodyMedium); Hint(it.why) }
    }
    if (report == null) return
    if (s.advice.isEmpty()) report.placement?.let { Text("Router position", fontWeight = FontWeight.SemiBold); Text(it.message) }
    val channels = report.channels.filter { it.message != top?.why }          // the top action already says it
    val band = report.band?.takeIf { it.message != top?.why }
    if (channels.isNotEmpty() || report.channels.isEmpty()) {
        Text("Channel", fontWeight = FontWeight.SemiBold)
        if (report.channels.isEmpty()) Hint("No channel data in this survey (readings saved by an older version, or only connected-link readings). Take readings by scan to get channel advice.")
        channels.forEach { Text(it.message) }
        if (report.channels.isNotEmpty()) Hint("Only the networks heard during this survey are counted.")
    }
    band?.let { Text("Band", fontWeight = FontWeight.SemiBold); Text(it.message) }
}


/** What to do next while the map is not yet drawn, per positioning mode. */
internal fun readingsHint(mode: PositionMode, need: Int): String = when (mode) {
    PositionMode.TAPS -> "Tap $need different spots on the plan where you stand (near, middle and far from the router works best) and the full-room map is drawn."
    PositionMode.STEPS -> "Press I'm here at a known spot, walk, and stop for a moment at $need or more places; readings are placed when you confirm the next waypoint."
    PositionMode.AR -> "Finish the AR alignment, then walk and stand still for about 1.5 s at $need or more places; readings are taken automatically."
}

/** Label drawn on each wall: material and fitted loss, or the prior when no readings were on both sides. */
private fun wallLabels(s: SurveyUiState): List<String> = s.walls.mapIndexed { i, w ->
    val f = s.fit?.walls?.getOrNull(i)
    if (f != null && f.hasData) "${f.loss.roundToInt()} dB"
    else if (f != null && s.plan.isInterior(w)) "not learned yet"      // no readings on both sides: say so instead of showing a made-up number
    else ""
}

@Composable
internal fun ModelPanel(f: WallFit) {
    Panel("Model") {
        StatRow("Signal at 1 m (P0)", "${"%.0f".format(f.p0)} dBm", term = "P0")
        StatRow("Path-loss exponent (n)", "${"%.1f".format(f.exponent)}" + if (f.dataDriven) "" else " (typical, readings at similar distances)", term = "path-loss exponent")
        StatRow("Error at your readings (RMSE)", "${"%.1f".format(f.rmse)} dB", term = "RMSE")
        StatRow("Leave-one-out error", f.looRmse?.let { "${"%.1f".format(it)} dB" } ?: "needs 3+ readings", term = "leave-one-out")
        if ((f.looRmse ?: 0.0) > WallModel.LOO_WEAK_DB)
            Text("The model fits weakly here: add readings on both sides of walls.", color = Amber)
        if (f.walls.any { !it.hasData })
            Hint("Walls marked \"prior\" have no readings on both sides, so they use the typical value for their material.")
    }
}

@Composable
private fun StatRow(label: String, value: String, term: String? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (term != null) LabelWithExplain(label, term, Modifier.weight(1f), MaterialTheme.typography.bodySmall, Muted)
        else Text(label, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Colour-blind-safe (viridis-like) ramp shared by the layers: bright = good, dark purple = bad, like the signal map. [f] 0 = good end, 1 = bad end. */
private val viridis = listOf(Color(0xFFFDE725), Color(0xFF5DC863), Color(0xFF21908C), Color(0xFF3B528B), Color(0xFF440154))
private fun ramp(f: Float): Color {
    val x = f.coerceIn(0f, 1f) * (viridis.size - 1)
    val i = x.toInt().coerceAtMost(viridis.size - 2)
    return lerp(viridis[i], viridis[i + 1], x - i)
}

/** Problem-spots layer: fine = dim, weak (below -67 dBm) = amber, very weak (below -80) = red; they differ in lightness too, for colour-blind eyes. */
internal fun problemColor(rssi: Double): Color = when { rssi >= -67.0 -> Color(0xFF1F3B4D); rssi >= -80.0 -> Color(0xFFF2B134); else -> Color(0xFFD7263D) }

/** 0 (clear, bright) to 100 (crowded, dark). */
internal fun interferenceColor(score: Double): Color = ramp((score / 100.0).toFloat())

/** 0 Mbps (dark) to [top] (bright). */
internal fun speedColor(mbps: Double, top: Double): Color = ramp(1f - (mbps / top).toFloat())

/** Low (bright) to high (dark) uncertainty in dB. */
internal fun uncertaintyColor(sd: Double): Color = ramp((sd / 6.0).toFloat())

/** A colour bar with three labels (low, middle, high). */
@Composable
internal fun ScaleLegend(colors: List<Color>, low: String, mid: String, high: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Brush.horizontalGradient(colors)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { listOf(low, mid, high).forEach { Text(it, fontSize = 10.sp, color = Muted) } }
    }
}

@Composable
private fun Legend(dbm: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                .background(Brush.horizontalGradient(HeatColors.gradientColors.map { Color(it) }))
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (if (dbm) listOf("-90 dBm weak", "-65", "-40 dBm strong") else listOf("Bad", "Good", "Excellent")).forEach { Text(it, fontSize = 10.sp, color = Muted) }
        }
    }
}
