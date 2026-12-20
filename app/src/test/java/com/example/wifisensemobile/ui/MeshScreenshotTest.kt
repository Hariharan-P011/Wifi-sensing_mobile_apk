package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.wifisensemobile.heatmap.HeatmapModel
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.mesh.HelperSession
import com.example.wifisensemobile.mesh.HelperStatus
import com.example.wifisensemobile.mesh.HostSession
import com.example.wifisensemobile.mesh.HostState
import com.example.wifisensemobile.mesh.JoinPayload
import com.example.wifisensemobile.mesh.PeerStatus
import com.example.wifisensemobile.mesh.Role
import com.example.wifisensemobile.mesh.SimNetwork
import com.example.wifisensemobile.mesh.SimTransport
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.viewmodel.SurveyUiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Host and helper screens, light and dark, from a host and two helper phones talking over the simulated transport. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h1700dp-xhdpi")
class MeshScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val plan = Plan.rectangle(8.0, 6.0)
    private val hotspot = Point2(1.0, 1.0)
    private val payload = JoinPayload("K7QM", ByteArray(16) { (it * 17 + 3).toByte() })          // fixed, so the QR and words never change
    private val net = SimNetwork(seed = 4)
    private val host = HostSession(SimTransport(net, "host"), payload, plan, hotspot, "aa:bb:cc:dd:ee:ff", "Home WiFi", "00000000-0000-4000-8000-000000000001", { net.now }).also { it.start() }
    private val helpers = ArrayList<HelperSession>()

    private fun phone(id: String, model: String): HelperSession =
        HelperSession(SimTransport(net, id), id, model, "2.0", { net.now }).also { helpers += it; it.join(payload) }

    private fun clock() {
        net.every(500) { host.tick(); helpers.forEach { it.tick(); if (it.state.status == HelperStatus.CONFIRM_DIGITS) it.confirmDigits() } }
    }

    private fun survey(s: HostState) = SurveyUiState(
        room = plan.bounds(), plan = plan, hotspotPos = hotspot, hotspotSsid = "Home WiFi", hotspotBssid = "aa:bb:cc:dd:ee:ff", points = s.points,
        grid = if (s.points.size >= 3) HeatmapModel.grid(plan.bounds()!!, hotspot, s.points) else null
    )

    private fun approveAll() { host.state().peers.filter { it.status == PeerStatus.PENDING }.forEach { host.approve(it.peer) } }

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent { WifiSenseTheme(dark = dark, dynamic = false) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("screenshots/$name-${if (dark) "dark" else "light"}.png")
    }

    private fun lobby(): HostState {
        phone("dev-a", "Pixel 8"); phone("dev-b", "Galaxy S21"); clock()
        net.runFor(3_000)
        return host.state().also { assertEquals(2, it.peers.count { p -> p.status == PeerStatus.PENDING }) }
    }

    private fun calibrating(): HostState {
        phone("dev-a", "Pixel 8"); phone("dev-b", "Galaxy S21"); clock()
        net.runFor(1_500); approveAll(); net.runFor(6_000)
        host.startCalibration()
        repeat(12) { net.runFor(1_000); host.hostCalibrationReading(-50.0); helpers[0].calibrationReading(-47.0); helpers[1].calibrationReading(-52.0) }
        return host.state().also { assertEquals(com.example.wifisensemobile.mesh.Phase.CALIBRATING, it.phase) }
    }

    private fun live(): HostState {
        phone("dev-a", "Pixel 8"); phone("dev-b", "Galaxy S21"); phone("dev-c", "Pixel 6a"); clock()
        net.runFor(1_500); approveAll(); net.runFor(6_000)
        host.setRole(host.state().peers.first { it.deviceId == "dev-c" }.peer, Role.ANCHOR)
        host.startCalibration()
        repeat(40) { net.runFor(1_000); host.hostCalibrationReading(-50.0); helpers[0].calibrationReading(-47.0); helpers[1].calibrationReading(-52.0); helpers[2].calibrationReading(-50.0) }
        val spots = listOf(Point2(2.0, 4.5), Point2(5.5, 1.5), Point2(6.5, 4.5), Point2(3.5, 2.5), Point2(7.0, 2.8), Point2(1.5, 5.2))
        spots.forEachIndexed { i, p ->
            val h = helpers[i % 2]
            h.submitSample(p.x, p.y, null, "aa:bb:cc:dd:ee:ff", "5", -45.0 - 4.5 * p.distanceTo(hotspot) + (if (i % 2 == 0) 3 else -2), 1.4, 5, "connected")
            net.runFor(600)
        }
        listOf(-58.0, -66.0, -52.0, -64.0, -59.0, -70.0).forEach { helpers[2].submitSample(4.0, 3.5, null, "aa:bb:cc:dd:ee:ff", "5", it, 2.0, 5, "connected"); net.runFor(600) }
        net.runFor(2_000)
        return host.state().also { assertTrue("points=${it.points.size} anchors=${it.anchors} peers=${it.peers.map { p -> p.role to p.status to p.sampleCount }} samples=${it.totalSamples} dropped=${host.droppedByReason}", it.points.size >= 4 && it.anchors.any { a -> a.fluctuating }) }
    }

    private fun hostShot(name: String, dark: Boolean, s: HostState) = shot(name, dark) { HostContent(s, payload, survey(s), net.now, HostActions()) }

    @Test fun lobbyLight() = hostShot("mesh-host-lobby", false, lobby())
    @Test fun lobbyDark() = hostShot("mesh-host-lobby", true, lobby())
    @Test fun calibrationLight() = hostShot("mesh-host-calibration", false, calibrating())
    @Test fun calibrationDark() = hostShot("mesh-host-calibration", true, calibrating())
    @Test fun liveLight() = hostShot("mesh-host-live", false, live())
    @Test fun liveDark() = hostShot("mesh-host-live", true, live())

    private fun helperScreen(dark: Boolean) {
        val h = phone("dev-a", "Pixel 8"); clock(); net.runFor(1_500); approveAll(); net.runFor(6_000)
        net.runFor(500); host.startCalibration(); net.runFor(40_000)
        net.runFor(2_000)
        val st = h.state.copy(target = Point2(6.0, 4.5), sent = 3)
        shot("mesh-helper", dark) {
            androidx.compose.foundation.layout.Column(Modifier.fillMaxSize(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Dimens.m)) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(Dimens.m)) { HelperBanner(st, "Connected as roamer. 3 reading(s) sent.") {} }
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(Dimens.m)) {
                    RoomCanvas(plan.bounds()!!, hotspot, emptyList(), null, true, {}, plan = plan, overlay = PlanOverlay(suggestion = st.target, liveDot = Point2(2.0, 3.0)))
                }
            }
        }
    }

    @Test fun helperLight() = helperScreen(false)
    @Test fun helperDark() = helperScreen(true)

    @Test fun digitsLight() = shot("mesh-join-digits", false) { JoinContent(com.example.wifisensemobile.mesh.HelperState(HelperStatus.CONFIRM_DIGITS, digits = "4821"), {}, { _, _ -> }, {}, {}, {}, {}) }
    @Test fun digitsDark() = shot("mesh-join-digits", true) { JoinContent(com.example.wifisensemobile.mesh.HelperState(HelperStatus.CONFIRM_DIGITS, digits = "4821"), {}, { _, _ -> }, {}, {}, {}, {}) }
    @Test fun joinFormLight() = shot("mesh-join-form", false) { JoinContent(null, {}, { _, _ -> }, {}, {}, {}, {}) }
}
