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

/** "Why is my Wi-Fi slow here?" One button measures at the current spot, then findings are ranked worst first. */
@Composable
fun DiagnoseScreen(
    state: DiagnoseUiState, history: List<HistoryItem>,
    onLabel: (String) -> Unit, onRun: () -> Unit, onDelete: (Long) -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = ScreenGap) {
        item { ScreenTitle("Why is my Wi-Fi slow here?", "Measures where you stand, then explains the likely cause and what to change.") }
        item {
            Panel {
                OutlinedTextField(
                    value = state.label, onValueChange = onLabel, label = { Text("Where are you? (optional, e.g. kitchen)") },
                    singleLine = true, enabled = !state.running, modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = onRun, enabled = !state.running, modifier = Modifier.fillMaxWidth()) { Text(if (state.running) "Checking..." else "Check Wi-Fi here") }
                if (state.running) { LinearProgressIndicator(Modifier.fillMaxWidth()); Hint(state.step) }
                else Hint("Takes about 8 seconds. Only your router is contacted; nothing is sent out of your network.")
            }
        }
        state.result?.let { r ->
            item { SectionHeader("Findings, worst first") }
            items(r.findings) { FindingCard(it) }
            item { DetailsPanel(r) }
        }
        if (history.isNotEmpty()) {
            item { SectionHeader("Earlier checks") }
            items(history, key = { it.id }) { h ->
                Panel {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(listOf(whenText(h.at), h.label).filter { it.isNotBlank() }.joinToString(" • "), fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { onDelete(h.id) }) { Text("Delete", color = Danger) }
                    }
                    val top = h.findings.firstOrNull()
                    Text(h.summary.ifBlank { "No result" }, color = severityColor(top?.severity ?: 0))
                    if (h.ssid.isNotBlank()) Hint("Network: ${h.ssid}")
                }
            }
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
            Detail("Signal", "${l.rssi} dBm (${l.ssid})")
            Detail("Band / channel", "${l.band.label}, channel ${l.channel}")
            l.linkMbps?.let { Detail("Link speed", "$it Mbps" + listOfNotNull(l.txMbps?.let { t -> "Tx $t" }, l.rxMbps?.let { x -> "Rx $x" }).takeIf { it.isNotEmpty() }?.joinToString(prefix = " (", postfix = ")")) }
            r.congestionScore?.let { Detail("Channel congestion", "$it / 100") }
        }
        r.gateway?.let { g ->
            Detail("Router round trip", if (g.received > 0) "${"%.0f".format(g.avgMs)} ms avg, ${"%.0f".format(g.maxMs)} ms max" else "no answer")
            Detail("Packet loss / jitter", "${"%.0f".format(g.lossPct)}% / ${"%.0f".format(g.jitterMs)} ms")
        }
        r.validated?.let { Detail("Internet (Android's check)", if (it) "reachable" else "not reachable") }
        Hint("What ran: " + r.ran.joinToString("; ") + ".")
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
