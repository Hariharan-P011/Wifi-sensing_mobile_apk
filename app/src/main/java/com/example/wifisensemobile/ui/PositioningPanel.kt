package com.example.wifisensemobile.ui

import com.example.wifisensemobile.text.plural
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.wifisensemobile.positioning.ArTracking
import com.example.wifisensemobile.positioning.PositionMode
import com.example.wifisensemobile.viewmodel.ArStage
import com.example.wifisensemobile.viewmodel.ArUiState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.StepsUiState
import com.example.wifisensemobile.viewmodel.SurveyUiState

/** Mode selector (AR / Steps / Taps), the one-time holding tip, and the controls of the chosen mode. */
@Composable
internal fun PositioningPanel(vm: MapViewModel, s: SurveyUiState) =
    PositioningPanelContent(s.mode, s.arAvailable, s.showTip, vm::setMode, vm::dismissTip)

@Composable
internal fun PositioningPanelContent(mode: PositionMode, arAvailable: Boolean, showTip: Boolean, onMode: (PositionMode) -> Unit, onDismissTip: () -> Unit) {
    Panel("How should readings be placed?") {
        ModeSelector(mode, arAvailable, onMode)
        Hint(
            when (mode) {
                PositionMode.AR -> "Phone camera tracks where you walk. Most accurate."
                PositionMode.STEPS -> "Beta: counts your steps while you walk; you confirm a few known spots on the plan. Less exact than tapping."
                PositionMode.TAPS -> "You tap on the plan where you stand."
            }
        )
        if (showTip) {
            Text("Hold the phone the same way for the whole survey — your body blocks 3–5 dB.", color = Amber, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDismissTip) { Text("Got it") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModeSelector(mode: PositionMode, arAvailable: Boolean, onMode: (PositionMode) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PositionMode.entries.forEach { m ->
            val ok = m != PositionMode.AR || arAvailable
            FilterChip(mode == m, { onMode(m) }, { Text(if (ok) m.label else "AR (unavailable)") }, enabled = ok)
        }
    }
}

/** The controls of the chosen mode, shown right under the plan. */
@Composable
internal fun ModeControls(vm: MapViewModel, s: SurveyUiState) {
    when (s.mode) {
        PositionMode.STEPS -> StepsControls(vm, s.stepsUi, s.measuring)
        PositionMode.AR -> ArControls(vm, s.arUi, s.measuring)
        PositionMode.TAPS -> {}
    }
}

/** Asks for CAMERA when AR starts, then shows the camera preview and the alignment steps. */
@Composable
private fun ArControls(vm: MapViewModel, ar: ArUiState, measuring: Boolean) {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.startAr() else vm.say("AR needs the Camera permission to track your position (pictures are never saved). Allow it in Android settings, or use Walk mode.")
    }
    val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    ArPanelContent(ar, measuring,
        onStart = { if (granted) vm.startAr() else launcher.launch(Manifest.permission.CAMERA) },
        onHotspot = vm::arAtHotspot, onHere = vm::arHere, onStop = vm::stopAr, onSwitch = vm::arSwitchToSteps
    ) {
        ArCameraView(vm::onArFrame, vm::arError, Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArPanelContent(
    ar: ArUiState, measuring: Boolean,
    onStart: () -> Unit, onHotspot: () -> Unit, onHere: () -> Unit, onStop: () -> Unit, onSwitch: () -> Unit,
    camera: @Composable () -> Unit
) {
    if (ar.stage != ArStage.IDLE) camera()
    Hint(
        when (ar.stage) {
            ArStage.IDLE -> "AR aligns itself to the room: you stand at the router, then walk to a second known spot. Readings are taken automatically when you stand still."
            ArStage.AT_HOTSPOT -> "Step 1 of 2: stand at the router (the orange dot) and press I'm at the router."
            ArStage.SECOND -> "Step 2 of 2: walk at least 1 m to a known spot, tap it on the plan, press I'm here."
            ArStage.TRACKING -> "Aligned. Stand still for about 1.5 s to take a reading." +
                (ar.heightM?.let { " Height ${"%+.1f".format(it)} m." } ?: "")
        }
    )
    ar.warning?.let { Text(it, color = Amber, style = MaterialTheme.typography.bodySmall) }
    ar.tracking.problem?.let { if (ar.stage != ArStage.IDLE) Text(it, color = Danger, style = MaterialTheme.typography.bodySmall) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (ar.stage) {
            ArStage.IDLE -> Button(onClick = onStart) { Text("Start AR") }
            ArStage.AT_HOTSPOT -> Button(onClick = onHotspot, enabled = ar.tracking == ArTracking.TRACKING) { Text("I'm at the router") }
            ArStage.SECOND -> Button(onClick = onHere, enabled = ar.pending != null && ar.tracking == ArTracking.TRACKING) { Text("I'm here") }
            ArStage.TRACKING -> {}
        }
        if (ar.stage != ArStage.IDLE) OutlinedButton(onClick = onStop) { Text("Stop AR") }
        if (ar.stage != ArStage.IDLE && ar.tracking != ArTracking.TRACKING) OutlinedButton(onClick = onSwitch) { Text("Switch to Walk mode") }
    }
    if (ar.stage == ArStage.IDLE) Hint("AR uses the Camera permission (asked once). The camera view is only used to track movement; pictures are never saved.")
}

/** Asks for ACTIVITY_RECOGNITION (API 29+) when the walk starts, then runs [onReady]. */
@Composable
private fun StepsControls(vm: MapViewModel, st: StepsUiState, measuring: Boolean) {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.confirmWaypoint() else vm.say("Walk mode needs the Activity recognition permission to count steps. Allow it in Android settings, or use Taps.")
    }
    val needsPermission = Build.VERSION.SDK_INT >= 29 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) != PackageManager.PERMISSION_GRANTED
    StepsPanelContent(st, measuring, onHere = {
        if (!st.walking && needsPermission) launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION) else vm.confirmWaypoint()
    }, onStop = vm::stopWalk)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StepsPanelContent(st: StepsUiState, measuring: Boolean, onHere: () -> Unit, onStop: () -> Unit) {
    Hint(
        if (!st.walking) "1. Tap your spot on the plan, then press I'm here. 2. Walk; stop for a moment wherever you want a reading. 3. Tap the next known spot and press I'm here again."
        else "Steps ${st.steps} • step length ${"%.2f".format(st.stepLengthM)} m • ${plural(st.waitingReadings, "reading")} waiting for the next waypoint. " +
            "Dashed line: raw steps. Solid line: corrected."
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onHere, enabled = st.pending != null && !measuring) { Text("I'm here") }
        if (st.walking) OutlinedButton(onClick = onStop) { Text("Stop") }
    }
    if (!st.walking) Hint("Steps use the Activity recognition permission (asked once, to count steps). Nothing leaves the phone.")
}

internal fun overlayOf(s: SurveyUiState) = PlanOverlay(
    rawPath = s.stepsUi.rawPath, correctedPath = s.stepsUi.correctedPath, livePath = s.stepsUi.livePath,
    liveDot = if (s.mode == PositionMode.AR) s.arUi.live else if (s.stepsUi.walking) s.stepsUi.livePath.lastOrNull() else null,
    pending = if (s.mode == PositionMode.AR) s.arUi.pending else s.stepsUi.pending
)
