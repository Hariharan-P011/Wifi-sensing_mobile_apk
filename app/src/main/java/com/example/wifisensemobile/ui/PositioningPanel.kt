package com.example.wifisensemobile.ui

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
import com.example.wifisensemobile.positioning.PositionMode
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.StepsUiState
import com.example.wifisensemobile.viewmodel.SurveyUiState

/** Mode selector (AR / Steps / Taps), the one-time holding tip, and the controls of the chosen mode. */
@Composable
internal fun PositioningPanel(vm: MapViewModel, s: SurveyUiState) {
    Panel("How should readings be placed?") {
        ModeSelector(s.mode, s.arAvailable, vm::setMode)
        Hint(
            when (s.mode) {
                PositionMode.AR -> "Phone camera tracks where you walk. Most accurate."
                PositionMode.STEPS -> "Counts your steps; you confirm a few known spots on the plan."
                PositionMode.TAPS -> "You tap on the plan where you stand."
            }
        )
        if (s.showTip) {
            Text("Hold the phone the same way for the whole survey — your body blocks 3–5 dB.", color = Amber, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = vm::dismissTip) { Text("Got it") }
        }
    }
}

/** The controls of the chosen mode, shown right under the plan. */
@Composable
internal fun ModeControls(vm: MapViewModel, s: SurveyUiState) {
    if (s.mode == PositionMode.STEPS) StepsControls(vm, s.stepsUi, s.measuring)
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

/** Asks for ACTIVITY_RECOGNITION (API 29+) when the walk starts, then runs [onReady]. */
@Composable
private fun StepsControls(vm: MapViewModel, st: StepsUiState, measuring: Boolean) {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.confirmWaypoint() else vm.say("Steps mode needs the Activity recognition permission to count steps. Allow it in Android settings, or use Taps.")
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
        else "Steps ${st.steps} • step length ${"%.2f".format(st.stepLengthM)} m • ${st.waitingReadings} reading(s) waiting for the next waypoint. " +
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
    liveDot = if (s.stepsUi.walking) s.stepsUi.livePath.lastOrNull() else null, pending = s.stepsUi.pending
)
