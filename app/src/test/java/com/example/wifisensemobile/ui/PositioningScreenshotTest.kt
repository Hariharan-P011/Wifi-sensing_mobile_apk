package com.example.wifisensemobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.positioning.ArTracking
import com.example.wifisensemobile.positioning.PositionMode
import com.example.wifisensemobile.positioning.StepSample
import com.example.wifisensemobile.positioning.StepWalk
import com.example.wifisensemobile.positioning.Waypoint
import com.example.wifisensemobile.viewmodel.ArStage
import com.example.wifisensemobile.viewmodel.ArUiState
import com.example.wifisensemobile.viewmodel.StepsUiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Golden screenshots of the P2 positioning UI from fake state (no sensors, no camera). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class PositioningScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent {
            WifiSenseTheme(dark = dark, dynamic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
                }
            }
        }
        rule.onRoot().captureRoboImage("screenshots/$name-${if (dark) "dark" else "light"}.png")
    }

    @Test fun modeSelectorLight() = shot("positioning-modes", false) { modes() }
    @Test fun modeSelectorDark() = shot("positioning-modes", true) { modes() }
    @Test fun stepsPathLight() = shot("positioning-steps", false) { steps() }
    @Test fun stepsPathDark() = shot("positioning-steps", true) { steps() }
    @Test fun arAlignLight() = shot("positioning-ar", false) { arAlign() }
    @Test fun arAlignDark() = shot("positioning-ar", true) { arAlign() }

    @Composable private fun modes() {
        PositioningPanelContent(PositionMode.STEPS, arAvailable = false, showTip = true, onMode = {}, onDismissTip = {})
        PositioningPanelContent(PositionMode.AR, arAvailable = true, showTip = false, onMode = {}, onDismissTip = {})
    }

    private val room = Room(8.0, 5.0)
    private val hotspot = Point2(1.0, 1.0)

    /** A real StepWalk fed a walk with a 15 degree heading error and a too-short step length, closed on a known waypoint. */
    @Composable private fun steps() {
        val w = StepWalk<SurveyPoint>(Waypoint(Point2(1.0, 4.0), 0), stepLengthM = 0.6)
        val bias = Math.toRadians(15.0)
        (1..10).forEach { w.onStep(StepSample(it * 1000L, bias)) }                              // along the bottom, heading drifted
        w.addReading(5_000, SurveyPoint(0.0, 0.0, -58.0, 1.2, 6, "connected"))
        val placed = w.close(Waypoint(Point2(7.0, 4.0), 11_000))
        (1..6).forEach { w.onStep(StepSample(11_000L + it * 1000L, -Math.PI / 2 + bias)) }     // second leg, not closed yet
        val points = placed.map { it.item.copy(x = it.pos.x, y = it.pos.y) } +
            SurveyPoint(6.0, 4.0, -64.0, 1.0, 6, "connected")
        val ui = StepsUiState(
            walking = true, pending = Point2(7.0, 1.2), rawPath = w.rawPath, correctedPath = w.correctedPath,
            livePath = w.livePath(), steps = w.stepCount, waitingReadings = 0, stepLengthM = w.stepLengthM
        )
        Panel("Steps mode") {
            RoomCanvas(room, hotspot, points, null, true, onTap = {},
                overlay = PlanOverlay(ui.rawPath, ui.correctedPath, ui.livePath, ui.livePath.last(), ui.pending))
            StepsPanelContent(ui, measuring = false, onHere = {}, onStop = {})
        }
    }

    @Composable private fun arAlign() {
        val ui = ArUiState(
            stage = ArStage.SECOND, pending = Point2(7.0, 4.0), tracking = ArTracking.LOST_LIGHT,
            warning = "You walked 5.4 m but the plan says 6.7 m. Check the room size and the spot you tapped; readings may be off."
        )
        Panel("AR mode") {
            ArPanelContent(ui, measuring = false, onStart = {}, onHotspot = {}, onHere = {}, onStop = {}, onSwitch = {}) {
                Box(Modifier.fillMaxWidth().height(100.dp).background(Color(0xFF222222)), contentAlignment = Alignment.Center) {
                    Text("camera preview", color = Color.White)
                }
            }
            RoomCanvas(room, hotspot, emptyList(), null, true, onTap = {}, overlay = PlanOverlay(liveDot = Point2(3.0, 2.5), pending = ui.pending))
        }
    }
}
