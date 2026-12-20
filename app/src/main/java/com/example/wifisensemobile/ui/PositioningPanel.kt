package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.positioning.PositionMode
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.SurveyUiState

/** Mode selector (AR / Steps / Taps) and the one-time holding tip, above the plan. */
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
