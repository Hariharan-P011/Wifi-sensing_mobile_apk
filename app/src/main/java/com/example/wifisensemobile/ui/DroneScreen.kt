package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wifisensemobile.drone.DroneFinding
import com.example.wifisensemobile.drone.DroneLikelihood
import com.example.wifisensemobile.viewmodel.ScanUiState

@Composable
fun DroneScreen(state: ScanUiState, onScan: () -> Unit, onAutoScan: (Boolean) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Text("Drone watch", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Hint("Finds Wi-Fi links that look like a drone and its controller.")
        }
        item {
            Panel {
                Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text("Scan for drone Wi-Fi") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Keep watching (every 30 s)", Modifier.weight(1f))
                    Switch(checked = state.autoScan, onCheckedChange = onAutoScan)
                }
                if (state.autoScan) LinearProgressIndicator(Modifier.fillMaxWidth())
                Hint("${state.status}  Last update: ${state.lastUpdated}")
            }
        }
        item {
            if (state.droneFindings.isEmpty()) {
                Panel("Result") {
                    Text("No drone-like Wi-Fi seen", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Good)
                    Hint("That only means none of the ${state.networks.size} visible networks matched. Drones on non-Wi-Fi links are invisible to this scan.")
                }
            } else {
                Panel("Result") {
                    Text("${state.droneFindings.size} possible drone link(s)", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Amber)
                }
            }
        }
        items(state.droneFindings, key = { it.network.bssid }) { DroneCard(it) }
        item {
            Panel("How it decides") {
                Text("Each visible access point earns points for a drone-style name (Tello, DJI, Mavic, Parrot, Anafi, Autel, Skydio, toy/FPV brands), for a MAC prefix registered to a drone maker, for being an open network, and for a signal that keeps changing between scans. 80+ is a strong match, 50+ likely, 25+ possible.")
                Hint("Distance is a rough guess from signal strength, and can be off by a factor of two or more.")
            }
        }
        item {
            Panel("Limits you should know") {
                Text("• Android only lists access points. It cannot see which device is connected to which, so the drone-to-controller link itself is not observable from a phone.")
                Text("• Drones that use a proprietary link (DJI OcuSync, Crossfire, ELRS, analog video) do not show up in Wi-Fi scans at all.")
                Text("• Names and MACs can be changed, so treat results as leads to check by eye, not proof.")
                Hint("For true detection, add an ESP32 in promiscuous mode or an RF sensor. See docs/DRONE_DETECTION.md.")
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun DroneCard(f: DroneFinding) {
    val color = when (f.likelihood) {
        DroneLikelihood.STRONG -> Danger
        DroneLikelihood.LIKELY -> androidx.compose.ui.graphics.Color(0xFFFB923C)
        DroneLikelihood.POSSIBLE -> Amber
    }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(f.network.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${f.likelihood.label} • ${f.score}", color = color, fontWeight = FontWeight.Bold)
        }
        Hint("${f.vendor ?: "Unknown vendor"} • ${f.network.bssid}")
        Text("${f.network.rssi} dBm • about ${"%.0f".format(f.approxDistanceM)} m (rough) • ch ${f.network.channel} • ${f.network.band.label}")
        Text("Trend: ${f.trend.label}")
        f.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
    }
}
