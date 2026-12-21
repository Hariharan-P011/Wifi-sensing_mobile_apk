package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.diagnose.PlaceCheck
import com.example.wifisensemobile.diagnose.PlaceComparison
import com.example.wifisensemobile.diagnose.PlaceGroup
import com.example.wifisensemobile.mode.UiMode
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.example.wifisensemobile.diagnose.Finding
import com.example.wifisensemobile.viewmodel.DiagnoseResult
import com.example.wifisensemobile.viewmodel.DiagnoseUiState
import com.example.wifisensemobile.viewmodel.HistoryItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun severityColor(severity: Int): Color = when (severity) { 3 -> Danger; 2 -> Amber; 1 -> Muted; else -> Good }

private fun severityWord(severity: Int) = when (severity) { 3 -> "Serious"; 2 -> "Fix this"; 1 -> "Note"; else -> "OK" }

private fun whenText(at: Long) = SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(at))

/**
 * "Why is my Wi-Fi slow here?" One button measures at the current spot. The result is a card: the verdict, the one thing to do,
 * why, and a Details expander with the other findings (and, from Advanced up, the numbers). Earlier checks are grouped by place.
 * [introSeen] false shows the welcome card first; [onIntroDone] is its button (it also asks for the Wi-Fi permission).
 */
@Composable
fun DiagnoseScreen(
    state: DiagnoseUiState, history: List<HistoryItem>,
    onLabel: (String) -> Unit, onRun: () -> Unit, onDelete: (Long) -> Unit,
    introSeen: Boolean = true, onIntroDone: () -> Unit = {},
    /** Places whose checks start expanded (previews and tests). */
    openPlaces: Set<String> = emptySet()
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = ScreenGap) {
        item { ScreenTitle("Why is my Wi-Fi slow here?", "Measures where you stand, then explains the likely cause and what to change.") }
        if (!introSeen) item { IntroCard(onIntroDone) }
        item {
            Panel {
                OutlinedTextField(
                    value = state.label, onValueChange = onLabel, label = { Text("Where are you?") }, supportingText = { Text("Optional, e.g. kitchen") },
                    singleLine = true, enabled = !state.running, modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = onRun, enabled = !state.running, modifier = Modifier.fillMaxWidth()) { Text(if (state.running) "Checking..." else "Check Wi-Fi here") }
                if (state.running) { LinearProgressIndicator(Modifier.fillMaxWidth()); Hint(state.step) }
                else Hint("Takes about 8 seconds. Only your router is contacted; nothing is sent out of your network.")
            }
        }
        state.result?.let { r -> item { ResultCard(r) } }
        if (history.isNotEmpty()) {
            val groups = PlaceComparison.group(history.map { PlaceCheck(it.label, it.at, it.rssi, it.findings.firstOrNull()?.severity ?: 0) })
            item { SectionHeader("Earlier checks") }
            if (groups.size > 1) item { Panel("Compare places") { Text(PlaceComparison.summary(groups), fontWeight = FontWeight.SemiBold) } }
            items(groups, key = { it.name }) { g -> PlaceGroupCard(g, history, onDelete, g.name in openPlaces) }
        }
    }
}

/** First run: what the app does, why Android wants Location for Wi-Fi scans, and that nothing leaves the phone. */
@Composable
internal fun IntroCard(onDone: () -> Unit) {
    Panel("Welcome") {
        Text("Wi-Fi Sense finds out why your Wi-Fi is slow where you stand, and can map the signal across your home.", style = MaterialTheme.typography.bodyMedium)
        Text("Why Location? Android only lets an app scan for Wi-Fi networks when Location is allowed. The app never tracks where you are.", style = MaterialTheme.typography.bodyMedium)
        Text("Your readings stay on your phone. Nothing is uploaded unless you turn on the optional cloud backup yourself.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Allow Location and continue") }
    }
}

private fun verdictLine(severity: Int) = when (severity) { 3 -> "A serious problem here"; 2 -> "A problem worth fixing here"; 1 -> "Mostly fine here"; else -> "No problem found here" }

/** Verdict line (signal bars and word), the top action, why, then Details. */
@Composable
internal fun ResultCard(r: DiagnoseResult) {
    val top = r.findings.firstOrNull() ?: return
    var details by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Panel("Result") {
        Text(verdictLine(top.severity), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = severityColor(top.severity))
        r.link?.let { SignalValue(it.rssi) }
        Text(top.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        if (top.severity > 0 || r.findings.size == 1) Text("What to do: ${top.fix}", style = MaterialTheme.typography.bodyMedium, color = Teal)
        Hint(top.cause)
        val others = r.findings.drop(1).filter { it.severity > 0 || top.severity == 0 }
        if (others.isNotEmpty() || showsAt(UiMode.ADVANCED)) {
            TextButton(onClick = { details = !details }) { Text(if (details) "Hide details" else "Details") }
            if (details) {
                others.forEach { FindingCard(it) }
                ShowAt(UiMode.ADVANCED) { DetailsPanel(r) }
            }
        }
    }
}

/** One place's heading ("Office: Weak (2 checks)"); tapping it lists that place's checks. */
@Composable
private fun PlaceGroupCard(g: PlaceGroup, history: List<HistoryItem>, onDelete: (Long) -> Unit, startOpen: Boolean) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(g.name) { mutableStateOf(startOpen) }
    val byAt = history.associateBy { it.at }
    Panel {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = androidx.compose.ui.semantics.Role.Button) { open = !open }
                .semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(PlaceComparison.title(g), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = Muted)
        }
        if (open) g.checks.forEach { c ->
            val h = byAt[c.at] ?: return@forEach
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(whenText(h.at), style = MaterialTheme.typography.bodySmall, color = Muted)
                TextButton(onClick = { onDelete(h.id) }) { Text("Delete", color = Danger) }
            }
            Text(h.summary.ifBlank { "No result" }, color = severityColor(h.findings.firstOrNull()?.severity ?: 0))
            h.rssi?.let { SignalValue(it.toInt()) }
            if (h.ssid.isNotBlank()) ShowAt(UiMode.ADVANCED) { Hint("Network: ${h.ssid}") }
        }
    }
}

@Composable

internal fun FindingCard(f: Finding) {
    Panel {
        Text(severityWord(f.severity).uppercase(), style = MaterialTheme.typography.labelMedium, color = severityColor(f.severity), fontWeight = FontWeight.Bold)
        Text(f.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        Text(f.cause, style = MaterialTheme.typography.bodyMedium)
        Text("What to do: ${f.fix}", style = MaterialTheme.typography.bodyMedium, color = Teal)
    }
}

@Composable
private fun DetailsPanel(r: DiagnoseResult) {
    Panel("What was measured") {
        val l = r.link
        if (l != null) {
            Detail("Signal", "${l.rssi} dBm (${l.ssid})", "dBm")
            Detail("Band / channel", "${l.band.label}, channel ${l.channel}", "channel")
            l.linkMbps?.let { Detail("Link speed", term = "link speed", value = "$it Mbps" + listOfNotNull(l.txMbps?.let { t -> "Tx $t" }, l.rxMbps?.let { x -> "Rx $x" }).takeIf { it.isNotEmpty() }?.joinToString(prefix = " (", postfix = ")")) }
            r.congestionScore?.let { Detail("Channel congestion", "$it / 100", "congestion") }
        }
        r.gateway?.let { g ->
            Detail("Router round trip", if (g.received > 0) "${"%.0f".format(g.avgMs)} ms avg, ${"%.0f".format(g.maxMs)} ms max" else "no answer", "round trip")
            Detail("Packet loss", "${"%.0f".format(g.lossPct)}%", "packet loss")
            Detail("Jitter", "${"%.0f".format(g.jitterMs)} ms", "jitter")
        }
        r.validated?.let { Detail("Internet (Android's check)", if (it) "reachable" else "not reachable") }
        Hint("What ran: " + r.ran.joinToString("; ") + ".")
    }
}

@Composable
private fun Detail(label: String, value: String, term: String? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (term != null) LabelWithExplain(label, term, Modifier.weight(1f), MaterialTheme.typography.bodySmall, Muted)
        else Text(label, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
