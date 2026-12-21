package com.example.wifisensemobile.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.example.wifisensemobile.text.plural
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.mesh.HelperState
import com.example.wifisensemobile.mesh.HelperStatus
import com.example.wifisensemobile.mesh.HostState
import com.example.wifisensemobile.mesh.JoinPayload
import com.example.wifisensemobile.mesh.MeshPermissions
import com.example.wifisensemobile.mesh.OffsetKind
import com.example.wifisensemobile.mesh.PeerStatus
import com.example.wifisensemobile.mesh.PeerView
import com.example.wifisensemobile.mesh.Phase
import com.example.wifisensemobile.mesh.QrCode
import com.example.wifisensemobile.mesh.Role
import com.example.wifisensemobile.viewmodel.SurveyUiState

class HostActions(
    val onApprove: (String) -> Unit = {}, val onReject: (String) -> Unit = {}, val onRole: (String, Role) -> Unit = { _, _ -> },
    val onCalibrate: () -> Unit = {}, val onStop: () -> Unit = {}, val onBack: () -> Unit = {}
)

private val deviceColors = listOf(Color(0xFF2F7BFF), Color(0xFFE879F9), Color(0xFF22D3EE), Color(0xFFF97316), Color(0xFFA3E635), Color(0xFFFACC15))
internal fun deviceColor(i: Int) = deviceColors[i % deviceColors.size]

private fun ago(nowMs: Long, thenMs: Long): String = when (val s = ((nowMs - thenMs) / 1000).coerceAtLeast(0)) {
    in 0..4 -> "just now"; in 5..59 -> "${s}s ago"; else -> "${s / 60} min ago"
}

private fun offsetText(p: PeerView): String = when {
    p.offsetDb == null -> "not calibrated"
    p.offsetKind == OffsetKind.MEASURED -> "%+.1f dB (measured)".format(p.offsetDb)
    else -> "%+.1f dB (from an earlier session, same model)".format(p.offsetDb)
}

/** Asks for the Bluetooth/Nearby permissions with a reason, then shows [content]. */
@Composable
fun MeshPermissionGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var missing by remember { mutableStateOf(MeshPermissions.missing(ctx)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { missing = MeshPermissions.missing(ctx) }
    val blocking = missing.filter { it in MeshPermissions.required(android.os.Build.VERSION.SDK_INT) }
    if (blocking.isEmpty()) content()
    else Panel("Permission needed") {
        Text(MeshPermissions.REASON)
        Button(onClick = { launcher.launch(missing.toTypedArray()) }, modifier = Modifier.fillMaxWidth()) { Text("Allow nearby devices") }
        if (missing.isNotEmpty() && blocking.isNotEmpty()) Hint("Missing: ${blocking.joinToString { it.substringAfterLast('.') }}")
    }
}

// ------------------------------------------------------------------------ host

/** The host's screen: join code, phones (approve, role), calibration, the live merged map. [nowMs] is the host clock. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HostContent(state: HostState, payload: JoinPayload?, survey: SurveyUiState, nowMs: Long, a: HostActions) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = ScreenGap) {
        item { ScreenTitle("Multi-phone session", if (state.phase == Phase.STOPPED) "Ended" else "You are the host: your plan, your clock, your map") }
        if (payload != null && state.phase != Phase.STOPPED) item {
            Panel("Join code") {
                Row(horizontalArrangement = Arrangement.spacedBy(Dimens.m), verticalAlignment = Alignment.CenterVertically) {
                    QrView(payload.toQr(), Modifier.size(150.dp))
                    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(Dimens.xs)) {
                        Text(payload.code, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                        Hint("Helpers: Map > Multi-phone session > Join, then scan this QR code.")
                    }
                }
                Hint("No camera? Type the code and these words:")
                Text(payload.words(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Hint("Keep it private. Every phone still needs your Approve, and the 4 digits must match.")
            }
        }
        item {
            Panel("Phones (${state.peers.count { it.status == PeerStatus.ACTIVE }} joined)") {
                val shown = state.peers.filter { it.status != PeerStatus.REJECTED && it.status != PeerStatus.LEFT }
                if (shown.isEmpty()) Hint("Nobody yet. Waiting for helpers to scan the code.")
                shown.forEachIndexed { i, p -> PeerRow(p, i, nowMs, a) }
                val gone = state.peers.count { it.status == PeerStatus.LEFT }
                if (gone > 0) Hint("${plural(gone, "phone")} left; their readings stay in the map.")
            }
        }
        item { CalibrationPanel(state, nowMs, a) }
        item {
            Panel("Live map") {
                val room = survey.room
                if (room == null) Hint("The survey has no plan yet.") else {
                    val peers = state.peers.filter { it.status == PeerStatus.ACTIVE }
                    RoomCanvas(room, survey.hotspotPos, survey.points, survey.grid, survey.showValues, onTap = {}, walls = survey.walls, plan = survey.plan,
                        overlay = PlanOverlay(
                            devices = peers.mapIndexedNotNull { i, p -> p.position?.let { DeviceMark(it, deviceColor(i), p.model.take(6)) } },
                            targets = peers.mapIndexedNotNull { i, p -> p.target?.let { DeviceMark(it, deviceColor(i), p.model.take(6)) } }))
                }
                Text("${state.totalSamples} readings from helpers • ${state.points.size} points on the map", style = MaterialTheme.typography.bodySmall)
                state.anchors.filter { it.fluctuating }.forEach {
                    Text("Anchor at (${"%.1f".format(it.pos.x)}, ${"%.1f".format(it.pos.y)}) swings ${"%.0f".format(it.max - it.min)} dB (min ${"%.0f".format(it.min)}, median ${"%.0f".format(it.median)}, max ${"%.0f".format(it.max)}): the signal there fluctuates.", style = MaterialTheme.typography.bodySmall, color = Amber)
                }
                if (state.dropped > 0) Hint("${plural(state.dropped, "bad or unexpected message")} ignored.")
            }
        }
        item {
            var confirmStop by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
            if (confirmStop) androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirmStop = false },
                title = { Text("Stop the session?") },
                text = { Text("This ends the session for every phone. Readings already received stay in the survey.") },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmStop = false; a.onStop() }) { Text("Stop session", color = Danger) } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmStop = false }) { Text("Keep running") } }
            )
            if (state.phase == Phase.STOPPED) Button(onClick = a.onBack, modifier = Modifier.fillMaxWidth()) { Text("Back to the survey") }
            else Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                OutlinedButton(onClick = a.onBack, modifier = Modifier.weight(1f)) { Text("Back to survey") }
                Button(onClick = { confirmStop = true }, colors = ButtonDefaults.buttonColors(containerColor = Danger), modifier = Modifier.weight(1f)) { Text("Stop session") }
            }
            Hint("Back keeps the session running (see the notification). Stop ends it for every phone.")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeerRow(p: PeerView, index: Int, nowMs: Long, a: HostActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s), verticalAlignment = Alignment.Top) {
        androidx.compose.foundation.layout.Box(Modifier.padding(top = 5.dp).size(12.dp).background(deviceColor(index), androidx.compose.foundation.shape.CircleShape))
        androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.model, fontWeight = FontWeight.SemiBold)
            when (p.status) {
                PeerStatus.PENDING -> {
                    Text("Wants to join. Check that ${p.digits} is also on that phone, then approve.", style = MaterialTheme.typography.bodyMedium, color = Amber)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                        Button(onClick = { a.onApprove(p.peer) }) { Text("Digits match: Approve") }
                        OutlinedButton(onClick = { a.onReject(p.peer) }) { Text("Reject") }
                    }
                }
                PeerStatus.APPROVED -> Hint("Approved (digits ${p.digits}). Joining...")
                else -> {
                    Hint("Seen ${ago(nowMs, p.lastSeenMs)} • ${plural(p.sampleCount, "reading")} • offset ${offsetText(p)}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                        FilterChip(p.role == Role.ROAMER, { a.onRole(p.peer, Role.ROAMER) }, { Text("Roamer") })
                        FilterChip(p.role == Role.ANCHOR, { a.onRole(p.peer, Role.ANCHOR) }, { Text("Anchor") })
                    }
                    p.target?.let { Hint("Going to (${"%.1f".format(it.x)}, ${"%.1f".format(it.y)}) m") }
                }
            }
        }
    }
}

@Composable
private fun CalibrationPanel(state: HostState, nowMs: Long, a: HostActions) {
    Panel("Calibration") {
        val active = state.peers.count { it.status == PeerStatus.ACTIVE }
        when (state.phase) {
            Phase.CALIBRATING -> {
                val left = ((state.calibrationEndMs ?: nowMs) - nowMs).coerceAtLeast(0)
                Text("Keep all phones side by side. ${left / 1000} s left.", fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { (1f - left / 32_000f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Hint("Every phone reads the same Wi-Fi signal for 30 s. Different phones read a few dB apart; this measures that.")
            }
            else -> {
                Hint("Phones read the same signal a few dB apart. Put them side by side for 30 s so the map can correct for it.")
                Button(onClick = a.onCalibrate, enabled = active > 0 && state.phase != Phase.STOPPED, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.peers.any { it.offsetKind == OffsetKind.MEASURED }) "Redo calibration (30 s)" else "Calibrate (30 s)")
                }
                if (state.calibrationNote.isNotBlank()) Text(state.calibrationNote, color = Amber, style = MaterialTheme.typography.bodySmall)
                val done = state.peers.filter { it.offsetKind == OffsetKind.MEASURED }
                if (done.isNotEmpty()) Text("Offsets: " + done.joinToString { "${it.model} ${"%+.1f".format(it.offsetDb)} dB" }, style = MaterialTheme.typography.bodyMedium, color = Good)
            }
        }
    }
}

/** The QR as dark squares on a white tile (white stays white in dark mode: scanners need the contrast). */
@Composable
fun QrView(text: String, modifier: Modifier = Modifier) {
    val modules = remember(text) { QrCode.modules(text) }
    Canvas(modifier.background(Color.White).semantics { contentDescription = "QR code to join the session. The code and words are written beside it." }) {
        val n = modules.size
        val cell = size.minDimension / (n + 2)
        for (y in 0 until n) for (x in 0 until n) if (modules[y][x]) drawRect(Color.Black, Offset((x + 1) * cell, (y + 1) * cell), Size(cell + 0.5f, cell + 0.5f))
    }
}

// ------------------------------------------------------------------------ helper

/** What the helper sees above the measuring screen: connection, role, the host's current target. */
@Composable
fun HelperBanner(state: HelperState, info: String, onLeave: () -> Unit) {
    Panel("Helping ${state.ssid.ifBlank { "the host" }}") {
        val role = state.role
        Text(
            when {
                state.status == HelperStatus.CALIBRATING -> "Calibrating"
                role == Role.ANCHOR -> "Anchor: tap on the plan where this phone stands, then leave it there"
                else -> "Roamer: walk to the green ring, then measure as usual"
            }, fontWeight = FontWeight.SemiBold
        )
        if (info.isNotBlank()) Text(info, style = MaterialTheme.typography.bodySmall, color = Teal)
        state.target?.let { if (role == Role.ROAMER) Text("Host asks you to go to (${"%.1f".format(it.x)}, ${"%.1f".format(it.y)}) m", color = Good) }
        if (state.unacked > 0) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick = onLeave) { Text("Leave session") }
    }
}

/** Join form and the steps before the host's plan arrives. */
@Composable
fun JoinContent(state: HelperState?, onScan: () -> Unit, onJoin: (String, String) -> Unit, onMatch: () -> Unit, onNoMatch: () -> Unit, onLeave: () -> Unit, onBack: () -> Unit, error: String? = null) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = ScreenGap) {
        item { ScreenTitle("Join a session", "Help a host map their Wi-Fi") }
        item {
            when (state?.status) {
                null, HelperStatus.IDLE, HelperStatus.ENDED -> Panel("Join") {
                    if (state?.status == HelperStatus.ENDED) Text(state.message, color = Amber)
                    Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text("Scan the host's QR code") }
                    Hint("Or type what the host's screen shows:")
                    var code by remember { mutableStateOf("") }
                    var words by remember { mutableStateOf("") }
                    OutlinedTextField(code, { code = it.uppercase().take(4) }, label = { Text("Code (4 letters)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(words, { words = it }, label = { Text("The 6 words") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodySmall) }
                    OutlinedButton(onClick = { onJoin(code, words) }, enabled = code.length == 4 && words.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Join with code") }
                    Hint("Stay connected to the same Wi-Fi network as the host's phone.")
                }
                HelperStatus.CONFIRM_DIGITS -> Panel("Check the digits") {
                    Text(state.digits.orEmpty(), fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                    Text("Is the same number on the host's screen?")
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                        Button(onClick = onMatch) { Text("Yes, they match") }
                        OutlinedButton(onClick = onNoMatch) { Text("No") }
                    }
                }
                else -> Panel(when (state.status) { HelperStatus.SEARCHING -> "Looking for the session"; HelperStatus.CONNECTING -> "Waiting for the host"; else -> "Joining" }) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(state.message)
                    OutlinedButton(onClick = onLeave) { Text("Cancel") }
                }
            }
        }
        item { TextButton(onClick = onBack) { Text("Back to the map") } }
    }
}
