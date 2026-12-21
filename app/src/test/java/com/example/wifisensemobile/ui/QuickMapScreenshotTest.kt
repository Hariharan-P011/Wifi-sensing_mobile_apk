package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.wifisensemobile.QuickMapFixture
import com.example.wifisensemobile.data.ScanUiState
import com.example.wifisensemobile.mode.UiMode
import com.example.wifisensemobile.survey.Accuracy
import com.example.wifisensemobile.viewmodel.LAYER_PROBLEMS
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** S4 screens on a real-looking flat (four named rooms, the starred Office behind brick): presets, typed rooms, Results with per-room verdicts, rough estimate. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h1500dp-xhdpi")
class QuickMapScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent { WifiSenseTheme(dark = dark, dynamic = false) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } } }
        rule.onRoot().captureRoboImage("screenshots/$name-${if (dark) "dark" else "light"}.png")
    }

    @Composable private fun MapScreen(vm: MapViewModel, mode: UiMode = UiMode.SIMPLE) {
        val state by vm.survey.collectAsState()
        WithUiMode(mode) { HeatmapScreen(vm, ScanUiState(), state, emptyList()) {} }
    }

    @Test fun resultsSimpleLight() { val vm = QuickMapFixture.viewModel(); shot("s4-results-simple", false) { MapScreen(vm) } }
    @Test fun resultsSimpleDark() { val vm = QuickMapFixture.viewModel(); shot("s4-results-simple", true) { MapScreen(vm) } }
    @Test fun resultsRoughLight() { val vm = QuickMapFixture.viewModel(readings = 4); shot("s4-results-rough", false) { MapScreen(vm) } }
    @Test fun resultsRoughDark() { val vm = QuickMapFixture.viewModel(readings = 4); shot("s4-results-rough", true) { MapScreen(vm) } }
    @Test fun problemSpotsAdvancedLight() { val vm = QuickMapFixture.viewModel(); vm.selectLayer(LAYER_PROBLEMS); shot("s4-problem-spots-advanced", false) { MapScreen(vm, UiMode.ADVANCED) } }
    @Test fun problemSpotsAdvancedDark() { val vm = QuickMapFixture.viewModel(); vm.selectLayer(LAYER_PROBLEMS); shot("s4-problem-spots-advanced", true) { MapScreen(vm, UiMode.ADVANCED) } }
    @Test fun measureIdenticalLight() { val vm = QuickMapFixture.viewModel(readings = 6, results = false, identical = true); shot("s4-measure-identical", false) { MapScreen(vm) } }

    @Test fun presetsLight() { val vm = QuickMapFixture.typedRooms(); vm.setAccuracy(Accuracy.THOROUGH); shot("s4-presets", false) { MapScreen(vm) } }
    @Test fun presetsDark() { val vm = QuickMapFixture.typedRooms(); shot("s4-presets", true) { MapScreen(vm) } }

    @Test fun quickRoomsLight() { val vm = QuickMapFixture.typedRooms(); shot("s4-quick-rooms", false) { QuickRooms(vm) } }
    @Test fun quickRoomsDark() { val vm = QuickMapFixture.typedRooms(); shot("s4-quick-rooms", true) { QuickRooms(vm) } }

    @Composable private fun QuickRooms(vm: MapViewModel) {
        val state by vm.survey.collectAsState()
        Column(Modifier.padding(Dimens.m)) { WithUiMode(UiMode.ADVANCED) { QuickRoomsPanel(state, vm, showDrawSwitch = true) } }
    }
}
