package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.QuickMapFixture
import com.example.wifisensemobile.data.ScanUiState
import com.example.wifisensemobile.diagnose.ConnectedSnapshot
import com.example.wifisensemobile.diagnose.Diagnosis
import com.example.wifisensemobile.diagnose.GatewayStats
import com.example.wifisensemobile.mode.UiMode
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.viewmodel.DiagnoseResult
import com.example.wifisensemobile.viewmodel.DiagnoseUiState
import com.example.wifisensemobile.viewmodel.HistoryItem
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S5: big-text goldens (font scale 1.5 and 2.0: text must wrap, not clip; the sticky bar stays usable) and a touch-target audit
 * (every clickable thing is at least 48 dp, counting the padding Material adds to small controls).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h2200dp-xhdpi")
class AccessibilityTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String, scale: Float, content: @Composable () -> Unit) {
        rule.setContent {
            WifiSenseTheme(dark = false, dynamic = false) {
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
                }
            }
        }
        (if (name == "stepbar") rule.onNodeWithTag("bar") else rule.onRoot()).captureRoboImage("screenshots/a11y-$name-x${scale}.png")
    }

    // ---- fixtures
    private val link = ConnectedSnapshot("HomeNet", "aa:bb:cc:00:00:01", -76, 2437, 24, 24, 36)
    private val nets = listOf(WifiNetwork("HomeNet", "aa:bb:cc:00:00:01", -48, 2437, 6, "[WPA2-PSK][ESS]"), WifiNetwork("Neighbour", "aa:bb:cc:00:00:02", -62, 2437, 6, "[ESS]"))
    private val gw = GatewayStats.of("ICMP ping", 10, listOf(18.0, 42.0, 25.0, 90.0, 30.0, 22.0, 61.0, 35.0))
    private val result = DiagnoseResult(0L, "kitchen", link, 62, gw, true, Diagnosis.analyze(link, nets, gw, true), listOf("Connected signal: median of 5 samples"))
    private val history = listOf(HistoryItem(2, 1_700_000_000_000, "Office", "HomeNet", "Weak signal", emptyList(), -78.0))

    @Composable private fun MapScreen(vm: MapViewModel, mode: UiMode = UiMode.SIMPLE) {
        val state by vm.survey.collectAsState()
        WithUiMode(mode) { HeatmapScreen(vm, ScanUiState(), state, emptyList()) {} }
    }

    @Composable private fun QuickRooms(vm: MapViewModel) {
        val state by vm.survey.collectAsState()
        Column(Modifier.padding(Dimens.m)) { WithUiMode(UiMode.ADVANCED) { QuickRoomsPanel(state, vm, showDrawSwitch = true) } }
    }

    @Composable private fun Bar(vm: MapViewModel) {
        val state by vm.survey.collectAsState()
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) { Column(Modifier.testTag("bar")) { StepBar(state, vm) } }
    }

    // ---- font scale goldens (one test per scale: a compose rule takes one setContent per test)
    private fun diagnose(sc: Float) = shot("diagnose", sc) { DiagnoseScreen(DiagnoseUiState(label = "kitchen", result = result), history, {}, {}, {}) }
    private fun results(sc: Float) { val vm = QuickMapFixture.viewModel(); shot("results", sc) { MapScreen(vm) } }
    private fun quickRooms(sc: Float) { val vm = QuickMapFixture.typedRooms(); shot("quick-rooms", sc) { QuickRooms(vm) } }
    private fun stickyBar(sc: Float) { val vm = QuickMapFixture.typedRooms(); shot("stepbar", sc) { Bar(vm) } }
    private fun settings(sc: Float) = shot("settings", sc) { SettingsScreen(true, {}, {}, versionName = "2.1.0-alpha01") }
    @Test fun diagnose15() = diagnose(1.5f)
    @Test fun diagnose20() = diagnose(2.0f)
    @Test fun results15() = results(1.5f)
    @Test fun results20() = results(2.0f)
    @Test fun quickRooms15() = quickRooms(1.5f)
    @Test fun quickRooms20() = quickRooms(2.0f)
    @Test fun stickyBar15() = stickyBar(1.5f)
    @Test fun stickyBar20() = stickyBar(2.0f)
    @Test fun settings15() = settings(1.5f)
    @Test fun settings20() = settings(2.0f)

    // ---- touch targets
    private fun audit(what: String) {
        val min = with(rule.density) { 48.dp.toPx() } - 1.5f
        val all = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("$what: no clickable nodes found, the audit would prove nothing", all.size >= 2)
        val small = all.filter { n ->
            val b = n.touchBoundsInRoot
            n.config.getOrNull(SemanticsActions.OnClick) != null && (b.width < min || b.height < min)
        }.map { n -> (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "?") + " " + n.touchBoundsInRoot.size }
        assertTrue("$what: touch targets under 48 dp: $small", small.isEmpty())
    }

    private fun content(c: @Composable () -> Unit) = rule.setContent { WifiSenseTheme(dark = false, dynamic = false) { Surface(Modifier.fillMaxSize()) { c() } } }

    @Test fun targetsResultsSimple() { val vm = QuickMapFixture.viewModel(); content { MapScreen(vm) }; audit("Results simple") }
    @Test fun targetsResultsAdvanced() { val vm = QuickMapFixture.viewModel(); content { MapScreen(vm, UiMode.ADVANCED) }; audit("Results advanced") }
    @Test fun targetsResultsExpert() { val vm = QuickMapFixture.viewModel(); content { MapScreen(vm, UiMode.EXPERT) }; audit("Results expert") }
    @Test fun targetsQuickRooms() { val vm = QuickMapFixture.typedRooms(); content { QuickRooms(vm) }; rule.onNodeWithText("Move Office with buttons").performClick(); audit("Quick rooms") }
    @Test fun targetsDiagnose() { content { DiagnoseScreen(DiagnoseUiState(label = "kitchen", result = result), history, {}, {}, {}) }; audit("Diagnose") }
    @Test fun targetsSettings() { content { WithUiMode(UiMode.EXPERT) { SettingsScreen(true, {}, {}, versionName = "x", mode = UiMode.EXPERT) } }; audit("Settings") }
    @Test fun targetsStepBar() { val vm = QuickMapFixture.viewModel(); content { Bar(vm) }; audit("Step bar") }
}
