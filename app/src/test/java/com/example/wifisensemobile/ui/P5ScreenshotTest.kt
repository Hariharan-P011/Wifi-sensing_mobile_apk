package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.wifisensemobile.P5Fixture
import com.example.wifisensemobile.data.ScanUiState
import com.example.wifisensemobile.export.ExportKind
import com.example.wifisensemobile.export.ExportedFile
import com.example.wifisensemobile.heatmap.HeightBand
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.security.ConnectedNetwork
import com.example.wifisensemobile.security.SecurityCheck
import com.example.wifisensemobile.vendor.OuiDatabase
import com.example.wifisensemobile.viewmodel.ExportUiState
import com.example.wifisensemobile.viewmodel.LAYER_INTERFERENCE
import com.example.wifisensemobile.viewmodel.LAYER_SPEED
import com.example.wifisensemobile.viewmodel.LAYER_UNCERTAINTY
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Phase 5 screens, light and dark: map layers (uncertainty, interference, link speed, heights), recommendations, export, Networks details. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h1500dp-xhdpi")
class P5ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent { WifiSenseTheme(dark = dark, dynamic = false) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } } }
        rule.onRoot().captureRoboImage("screenshots/$name-${if (dark) "dark" else "light"}.png")
    }

    @Composable private fun Results(vm: MapViewModel) {
        val state by vm.survey.collectAsState()
        WithUiMode(com.example.wifisensemobile.mode.UiMode.ADVANCED) { HeatmapScreen(vm, ScanUiState(), state, emptyList()) {} }      // the layers are an Advanced feature
    }

    @Test fun layerUncertaintyLight() = layerUncertainty(false)
    @Test fun layerUncertaintyDark() = layerUncertainty(true)
    private fun layerUncertainty(dark: Boolean) { val vm = P5Fixture.viewModel(); vm.selectLayer(LAYER_UNCERTAINTY); shot("layer-uncertainty", dark) { Results(vm) } }
    @Test fun layerInterferenceLight() = layerInterference(false)
    @Test fun layerInterferenceDark() = layerInterference(true)
    private fun layerInterference(dark: Boolean) { val vm = P5Fixture.viewModel(); vm.selectLayer(LAYER_INTERFERENCE); shot("layer-interference", dark) { Results(vm) } }
    @Test fun layerLinkSpeedLight() = layerLinkSpeed(false)
    @Test fun layerLinkSpeedDark() = layerLinkSpeed(true)
    private fun layerLinkSpeed(dark: Boolean) { val vm = P5Fixture.viewModel(); vm.selectLayer(LAYER_SPEED); vm.setHeightBand(HeightBand.MID); shot("layer-speed-mid-height", dark) { Results(vm) } }

    @Test fun recommendationsLight() = recommendations(false)
    @Test fun recommendationsDark() = recommendations(true)
    private fun recommendations(dark: Boolean) { val s = P5Fixture.viewModel().survey.value; shot("recommendations", dark) { WithUiMode(com.example.wifisensemobile.mode.UiMode.ADVANCED) { ResultCard(s, s.room!!) } } }

    @Test fun exportPanelLight() = exportPanel(false)
    @Test fun exportPanelDark() = exportPanel(true)
    private fun exportPanel(dark: Boolean) {
        val s = P5Fixture.viewModel().survey.value
        val files = listOf(ExportedFile(ExportKind.PDF, File("wifi-report-20261221-031500.pdf")), ExportedFile(ExportKind.CSV, File("wifi-report-20261221-031512.csv")))
        shot("export-panel", dark) {
            ExportPanel(ExportUiState(label = "My flat", layers = setOf("hotspot", "speed"), files = files), com.example.wifisensemobile.export.availableLayers(s), {}, {}, {}, {}, {})
        }
    }

    @Test fun networksDetailsLight() = networksDetails(false)
    @Test fun networksDetailsDark() = networksDetails(true)
    private fun networksDetails(dark: Boolean) {
        fun net(ssid: String, bssid: String, rssi: Int, freq: Int, ch: Int, caps: String = "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]") = WifiNetwork(ssid, bssid, rssi, freq, ch, caps)
        val nets = listOf(
            net("HomeNet", "e8:0a:b9:00:00:01", -48, 2437, 6),
            net("HomeNet", "60:60:1f:00:00:02", -63, 2437, 6, "[ESS]"),
            net("Neighbour_2G", "f4:f5:d8:00:00:03", -62, 2437, 6, "[WPA-PSK-TKIP][WPS][ESS]"),
            net("Cafe Guest", "ea:0a:b9:00:00:04", -71, 2462, 11, "[ESS]")
        )
        val oui = OuiDatabase.parse(sequenceOf("e80ab9\tCisco Systems", "60601f\tSZ DJI", "f4f5d8\tGoogle"))
        val scan = ScanUiState(
            networks = nets, status = "Fresh scan results received.", lastUpdated = "12:00:00",
            vendors = nets.associate { it.bssid to oui.label(it.bssid) },
            securityHints = SecurityCheck.assess(nets, ConnectedNetwork("HomeNet", "e8:0a:b9:00:00:01"), oui),
            movingAps = mapOf("ea:0a:b9:00:00:04" to listOf("Signal keeps swinging between scans"))
        )
        shot("networks-details", dark) { NetworksScreen(scan, {}, {}, {}) }
    }

    /** Regression: the uncertainty-based "next" spot often sits in a corner; its label used to crash the canvas there. */
    @Test fun nextSpotLabelAtTheCanvasEdgeDoesNotCrash() {
        rule.setContent {
            WifiSenseTheme(dark = false, dynamic = false) {
                com.example.wifisensemobile.ui.RoomCanvas(com.example.wifisensemobile.heatmap.Room(6.0, 4.0), null, emptyList(), null, false, {},
                    overlay = PlanOverlay(suggestion = com.example.wifisensemobile.heatmap.Point2(5.95, 3.95)))
            }
        }
        rule.onRoot().captureRoboImage("screenshots/next-spot-at-edge-light.png")          // the capture draws it; a plain test run does not
    }
}
