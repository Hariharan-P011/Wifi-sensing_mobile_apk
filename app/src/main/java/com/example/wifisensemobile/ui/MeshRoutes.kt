package com.example.wifisensemobile.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.wifisensemobile.mesh.HelperState
import com.example.wifisensemobile.mesh.HelperStatus
import com.example.wifisensemobile.mesh.HostState
import com.example.wifisensemobile.mesh.JoinPayload
import com.example.wifisensemobile.mesh.QrCode
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.MeshViewModel
import com.example.wifisensemobile.viewmodel.SurveyUiState
import kotlinx.coroutines.delay

/** Host: starts the session from the current plan and hotspot, then shows the host screen. */
@Composable
fun HostRoute(mesh: MeshViewModel, map: MapViewModel, survey: SurveyUiState, host: HostState?, payload: JoinPayload?, onBack: () -> Unit) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { while (true) { now = SystemClock.elapsedRealtime(); delay(500) } }
    LaunchedEffect(Unit) { if (host?.phase == com.example.wifisensemobile.mesh.Phase.STOPPED) mesh.dismiss() }      // a finished session's screen is not reopened
    val ready = survey.room != null && survey.hotspotPos != null && survey.hotspotBssid.isNotBlank()
    if (host != null) {
        HostContent(host, payload, survey, now, HostActions(mesh::approve, mesh::reject, mesh::setRole, mesh::calibrate,
            onStop = mesh::stop, onBack = { if (host.phase == com.example.wifisensemobile.mesh.Phase.STOPPED) mesh.dismiss(); onBack() }))
        return
    }
    Column(Modifier.fillMaxSize().padding(Dimens.m), verticalArrangement = Arrangement.spacedBy(Dimens.m)) {
        ScreenTitle("Host a session", "Other phones help you measure")
        if (!ready) Panel { Text("Draw the plan, place the hotspot and choose its network first (the Measure step). The session uses that plan."); TextButton(onClick = onBack) { Text("Back") } }
        else MeshPermissionGate {
            Panel("Start") {
                Text("Your phone keeps the plan, the clock and the final map. Helpers join with a QR code and you approve each one.")
                Hint("Stay connected to ${survey.hotspotSsid.ifBlank { "the hotspot" }}: the link between phones is Bluetooth only, so no phone leaves its Wi-Fi.")
                Button(onClick = { mesh.startHost(survey.plan, survey.hotspotPos!!, survey.hotspotBssid, survey.hotspotSsid) }, modifier = Modifier.fillMaxWidth()) { Text("Start hosting") }
                TextButton(onClick = onBack) { Text("Back") }
            }
        }
    }
}

/** Join: scan or type the code; once the host approves, the Map tab turns into the helper's measuring screen. */
@Composable
fun JoinRoute(mesh: MeshViewModel, helper: HelperState?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    fun join(p: JoinPayload?) { if (p == null) error = "That is not a valid code." else { error = null; mesh.join(p) } }
    // Once joined the Map tab shows the measuring screen; leave this one
    LaunchedEffect(helper?.status) { if (helper?.status == HelperStatus.JOINED) onBack() }
    MeshPermissionGate {
        JoinContent(helper, onScan = { QrCode.scan(ctx) { join(it?.let(JoinPayload::fromQr)) } },
            onJoin = { c, w -> join(JoinPayload.fromTyped(c, w)) }, onMatch = mesh::confirmDigits, onNoMatch = mesh::declineDigits,
            onLeave = mesh::stop, onBack = { if (helper?.status == HelperStatus.ENDED) mesh.dismiss(); onBack() }, error = error)
    }
}
