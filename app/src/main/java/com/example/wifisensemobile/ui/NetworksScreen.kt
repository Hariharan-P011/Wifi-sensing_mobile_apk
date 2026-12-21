package com.example.wifisensemobile.ui

import androidx.compose.ui.semantics.stateDescription
import com.example.wifisensemobile.mode.UiMode
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.example.wifisensemobile.text.plural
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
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
import com.example.wifisensemobile.heatmap.SignalQuality
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.data.ScanUiState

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
        Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = ScreenGap
    ) {
        item { ScreenTitle("Networks", "Networks nearby, channel congestion and the best channel to use.") }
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
                Hint("Last update: ${state.lastUpdated} • ${plural(state.networks.size, "network")}")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = band == Band.GHZ_2_4, onClick = { band = Band.GHZ_2_4 }, label = { Text("2.4 GHz") })
                if (state.supports5Ghz) FilterChip(selected = band == Band.GHZ_5, onClick = { band = Band.GHZ_5 }, label = { Text("5 GHz") })
            }
        }
        item {
            Panel("Recommended channel for your router") {
                if (rec == null) {
                    Text("Scan first to get a recommendation.")
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Ch ${rec.best.channel}", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Teal)
                        Column {
                            Text("${rec.best.level.label} congestion", color = levelColor(rec.best.level), fontWeight = FontWeight.SemiBold)
                            Hint("${rec.best.score}/100 • ${plural(rec.best.overlappingAps, "overlapping network")}")
                        }
                    }
                    Text(rec.message)
                }
                val mine = state.myHotspot
                if (mine == null) Hint("Tip: tap \"This is my router\" on one network below. It is then left out of the congestion maths so the advice is about everyone else.")
                else Hint("Your router: ${mine.displayName} (ch ${mine.channel}). Excluded from the congestion maths.")
            }
        }
        item {
            Panel("Channel congestion • ${band.label}") {
                ChannelChart(congestion, rec?.best?.channel, state.myHotspot?.takeIf { it.band == band }?.channel)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Hint("Bar = how much nearby networks overlap the channel, weighted by their signal. Green = quiet. It is an overlap estimate, not measured airtime.") }
                    Explain("congestion")
                }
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
                        Hint("Ch ${r.network.channel} • ${r.network.band.label} • ${SignalQuality.of(r.network.rssi).label}" + if (showsAt(UiMode.ADVANCED)) " (${r.network.rssi} dBm; signal ${r.signalScore}, channel quietness ${r.channelScore})" else "")
                    }
                }
            }
        }
        if (state.securityHints.isNotEmpty() || state.movingAps.isNotEmpty()) item {
            Panel("Security and oddities (hints)") {
                val h = state.securityHints.values.flatten()
                val open = h.count { it.code == "OPEN" }; val weak = h.count { it.code in setOf("WEP", "WPA1", "TKIP") }
                val wps = h.count { it.code == "WPS" }; val look = h.count { it.code.startsWith("LOOKALIKE") }
                if (open > 0) Text("${plural(open, "open network")} with no password.")
                if (weak > 0) Text("${plural(weak, "network")} with outdated security (WEP, WPA1 or TKIP only).")
                if (wps > 0) Text("${plural(wps, "network")} advertising WPS.")
                if (look > 0) Text("${plural(look, "look-alike")} of the network you are connected to.", color = Amber)
                if (state.movingAps.isNotEmpty()) Text("${plural(state.movingAps.size, "network")} look${if (state.movingAps.size == 1) "s" else ""} moving or temporary.")
                Hint("Hints only, from what each network advertises. Nothing is probed or connected to. Repeaters, guest networks and phone hotspots trigger some of them legitimately.")
            }
        }
        item { SectionHeader("Networks nearby (${state.networks.size})") }
        if (state.networks.isEmpty()) item { Hint("No results yet. Enable Wi-Fi and Location, grant permission, then scan.") }
        items(state.networks, key = { "${it.bssid}_${it.frequencyMhz}" }) { n ->
            NetworkCard(n, state, onMyHotspot)
        }
    }
}

@Composable
private fun NetworkCard(n: WifiNetwork, state: ScanUiState, onMyHotspot: (String?) -> Unit) {
    val mine = n.bssid.equals(state.myHotspotBssid, true)
    val level = state.congestion[n.band]?.firstOrNull { it.channel == n.channel }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(n.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            SignalValue(n.rssi)
        }
        Text("Channel ${n.channel} • ${n.band.label}" + if (showsAt(UiMode.ADVANCED)) " • ${n.channelWidthMhz} MHz" else "")
        if (level != null) Text("Channel congestion: ${level.level.label} (${level.score}/100)", color = levelColor(level.level), style = MaterialTheme.typography.bodySmall)
        ShowAt(UiMode.ADVANCED) {
            state.vendors[n.bssid.lowercase()]?.let { Hint("Vendor: $it") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Hint("${n.bssid}${state.smoothedRssi[n.bssid]?.let { " • avg ${"%.1f".format(it)} dBm" } ?: ""}") }
                Explain("BSSID")
            }
        }
        state.movingAps[n.bssid.lowercase()]?.let { Text("Possibly a moving or temporary network: ${it.joinToString("; ").lowercase()}.", style = MaterialTheme.typography.bodySmall, color = Amber) }
        state.securityHints[n.bssid.lowercase()]?.forEach { Text("Hint: ${it.text}", style = MaterialTheme.typography.bodySmall, color = if (it.severity >= 2) Danger else Amber) }
        ShowAt(UiMode.ADVANCED) { Hint(n.capabilities) }
        val sel = Modifier.semantics { selected = mine; stateDescription = if (mine) "Selected" else "Not selected" }
        if (mine) Button(onClick = { onMyHotspot(null) }, modifier = sel) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(Dimens.s)); Text("This is my router") }
        else OutlinedButton(onClick = { onMyHotspot(n.bssid) }, modifier = sel) { Text("This is my router") }
    }
}

@Composable
private fun ChannelChart(items: List<ChannelCongestion>, recommended: Int?, mine: Int?) {
    if (items.isEmpty()) { Hint("No data yet."); return }
    Row(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = "Channel congestion chart. " + items.joinToString(". ") { "Channel ${it.channel}: ${it.level.label}, ${it.score} of 100" } + (recommended?.let { ". Best channel: $it." } ?: "") },
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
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
        Swatch(Teal, "best")
        if (mine != null) Swatch(Amber, "yours")
    }
}
