package com.example.wifisensemobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wifisensemobile.congestion.ChannelCongestion
import com.example.wifisensemobile.heatmap.signalBand
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.viewmodel.ScanUiState

@Composable
fun NetworksScreen(
    state: ScanUiState,
    onScan: () -> Unit,
    onAutoScan: (Boolean) -> Unit,
    onMyHotspot: (String?) -> Unit
) {
    var band by rememberSaveable { mutableStateOf(Band.GHZ_2_4) }
    val congestion = state.congestion[band].orEmpty()
    val rec = state.recommendations[band]

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            Text("Wi-Fi Sense", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Hint("Nearby hotspots, channel congestion and the best channel to use.")
        }
        item {
            Panel {
                Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text("Scan nearby Wi-Fi") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-scan every 30 s")
                        Hint("Android limits apps to about 4 scans per 2 minutes.")
                    }
                    Switch(checked = state.autoScan, onCheckedChange = onAutoScan)
                }
                Text(state.status, style = MaterialTheme.typography.bodySmall)
                Hint("Last update: ${state.lastUpdated} • ${state.networks.size} access points")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = band == Band.GHZ_2_4, onClick = { band = Band.GHZ_2_4 }, label = { Text("2.4 GHz") })
                if (state.supports5Ghz) FilterChip(selected = band == Band.GHZ_5, onClick = { band = Band.GHZ_5 }, label = { Text("5 GHz") })
            }
        }
        item {
            Panel("Recommended channel for your hotspot") {
                if (rec == null) {
                    Text("Scan first to get a recommendation.")
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Ch ${rec.best.channel}", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Teal)
                        Column {
                            Text("${rec.best.level.label} congestion", color = levelColor(rec.best.level), fontWeight = FontWeight.SemiBold)
                            Hint("${rec.best.score}/100 • ${rec.best.overlappingAps} overlapping AP(s)")
                        }
                    }
                    Text(rec.message)
                }
                val mine = state.myHotspot
                if (mine == null) Hint("Tip: tap \"This is my hotspot\" on one network below. It is then left out of the congestion maths so the advice is about everyone else.")
                else Hint("Your hotspot: ${mine.displayName} (ch ${mine.channel}). Excluded from the congestion maths.")
            }
        }
        item {
            Panel("Channel congestion • ${band.label}") {
                ChannelChart(congestion, rec?.best?.channel, state.myHotspot?.takeIf { it.band == band }?.channel)
                Hint("Bar = how much nearby APs overlap the channel, weighted by their signal. Green = quiet. It is an overlap estimate, not measured airtime.")
            }
        }
        if (state.ranking.isNotEmpty()) {
            item {
                Panel("Best networks to join") {
                    state.ranking.take(3).forEachIndexed { i, r ->
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("${i + 1}. ${r.network.displayName}", fontWeight = FontWeight.SemiBold)
                            Text("${r.total}/100", color = Teal)
                        }
                        Hint("Ch ${r.network.channel} • ${r.network.band.label} • ${r.network.rssi} dBm (signal ${r.signalScore}, channel quietness ${r.channelScore})")
                    }
                }
            }
        }
        item { Text("Nearby hotspots (${state.networks.size})", style = MaterialTheme.typography.titleMedium) }
        if (state.networks.isEmpty()) item { Hint("No results yet. Enable Wi-Fi and Location, grant permission, then scan.") }
        items(state.networks, key = { "${it.bssid}_${it.frequencyMhz}" }) { n ->
            NetworkCard(n, state, onMyHotspot)
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun NetworkCard(n: WifiNetwork, state: ScanUiState, onMyHotspot: (String?) -> Unit) {
    val mine = n.bssid.equals(state.myHotspotBssid, true)
    val level = state.congestion[n.band]?.firstOrNull { it.channel == n.channel }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(n.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${n.rssi} dBm", color = Teal, fontWeight = FontWeight.SemiBold)
        }
        Text("Channel ${n.channel} • ${n.band.label} • ${n.channelWidthMhz} MHz • ${signalBand(n.rssi)}")
        if (level != null) Text("Channel congestion: ${level.level.label} (${level.score}/100)", color = levelColor(level.level), style = MaterialTheme.typography.bodySmall)
        Hint("${n.bssid}${state.smoothedRssi[n.bssid]?.let { " • avg ${"%.1f".format(it)} dBm" } ?: ""}")
        Hint(n.capabilities)
        if (mine) Button(onClick = { onMyHotspot(null) }) { Text("This is my hotspot ✓") }
        else OutlinedButton(onClick = { onMyHotspot(n.bssid) }) { Text("This is my hotspot") }
    }
}

@Composable
private fun ChannelChart(items: List<ChannelCongestion>, recommended: Int?, mine: Int?) {
    if (items.isEmpty()) { Hint("No data yet."); return }
    Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        items.forEach { c ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier.fillMaxWidth().height((110 * (c.score.coerceAtLeast(3) / 100f)).dp)
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(levelColor(c.level))
                )
                Text(
                    c.channel.toString(), fontSize = if (items.size > 14) 7.sp else 10.sp,
                    color = when (c.channel) { recommended -> Teal; mine -> Amber; else -> Muted },
                    fontWeight = if (c.channel == recommended || c.channel == mine) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, softWrap = false
                )
                Box(Modifier.width(6.dp).height(3.dp).background(when (c.channel) { recommended -> Teal; mine -> Amber; else -> androidx.compose.ui.graphics.Color.Transparent }))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("▬ best", color = Teal, fontSize = 11.sp)
        if (mine != null) Text("▬ yours", color = Amber, fontSize = 11.sp)
    }
}
