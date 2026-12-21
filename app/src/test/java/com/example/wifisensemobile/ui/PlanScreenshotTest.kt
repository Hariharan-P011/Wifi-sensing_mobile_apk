package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.EditorState
import com.example.wifisensemobile.plan.PlanTool
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Golden screenshots of the plan editor from fake state. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class PlanScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun p(x: Double, y: Double) = Point2(x, y)

    /** Two rooms sharing a wall (a door between them), a metal cabinet in the first and a glass partition. */
    internal fun twoRooms(): EditorState {
        var s = EditorState().withTool(PlanTool.RECTANGLE).withMaterial(WallMaterial.BRICK)
        s = s.tap(p(0.0, 0.0), 0.2).tap(p(5.0, 4.0), 0.2)
        s = s.withMaterial(WallMaterial.DRYWALL).tap(p(5.0, 0.0), 0.2).tap(p(8.0, 4.0), 0.2)
        s = s.withTool(PlanTool.OPENING).tap(p(5.0, 1.2), 0.2).tap(p(5.0, 2.2), 0.2)
        s = s.withTool(PlanTool.OBSTACLE).withMaterial(WallMaterial.METAL)
            .tap(p(0.4, 0.4), 0.2).tap(p(1.6, 0.4), 0.2).tap(p(1.6, 1.0), 0.2).tap(p(0.4, 1.0), 0.2).close()
        return s.withTool(PlanTool.SELECT)
    }

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent {
            WifiSenseTheme(dark = dark, dynamic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(Dimens.m), verticalArrangement = Arrangement.spacedBy(Dimens.s)) { content() }
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("screenshots/$name-${if (dark) "dark" else "light"}.png")
    }

    @Test fun editorLight() = shot("plan-editor", false) { PlanEditorPanel(twoRooms().tap(p(2.5, 2.5), 0.2), { f -> f(twoRooms()) }) }
    @Test fun editorDark() = shot("plan-editor", true) { PlanEditorPanel(twoRooms().tap(p(2.5, 2.5), 0.2), { f -> f(twoRooms()) }) }

    /** A fake scanned floor plan: 800 x 500 px, walls as thick dark lines, at 0.01 m per pixel (8 x 5 m). */
    private fun photo(): androidx.compose.ui.graphics.ImageBitmap {
        val bmp = android.graphics.Bitmap.createBitmap(800, 500, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(android.graphics.Color.rgb(235, 228, 210))
        val p = android.graphics.Paint().apply { color = android.graphics.Color.rgb(40, 40, 40); strokeWidth = 8f; style = android.graphics.Paint.Style.STROKE }
        c.drawRect(0f, 0f, 500f, 400f, p)
        c.drawRect(500f, 0f, 800f, 400f, p)
        c.drawLine(500f, 120f, 500f, 220f, android.graphics.Paint().apply { color = android.graphics.Color.rgb(235, 228, 210); strokeWidth = 12f })
        return bmp.asImageBitmap()
    }

    private fun withScaleTaps() = twoRooms().withTool(PlanTool.SCALE).tap(p(0.0, 0.0), 0.2).tap(p(5.0, 0.0), 0.2)

    @Test fun backdropLight() = shot("plan-backdrop", false) { PlanEditorPanel(withScaleTaps(), { f -> f(withScaleTaps()) }, backdrop = BackdropLayer(photo(), com.example.wifisensemobile.plan.BackdropPose(), 0.6f)) }
    @Test fun backdropDark() = shot("plan-backdrop", true) { PlanEditorPanel(withScaleTaps(), { f -> f(withScaleTaps()) }, backdrop = BackdropLayer(photo(), com.example.wifisensemobile.plan.BackdropPose(), 0.6f)) }

    /** The same photo moved by 1 m / 0.5 m and turned 12 degrees by the user's alignment; the plan stays put. */
    @Test fun backdropAlignedLight() = shot("plan-backdrop-aligned", false) {
        PlanEditorPanel(twoRooms(), { f -> f(twoRooms()) }, backdrop = BackdropLayer(photo(), com.example.wifisensemobile.plan.BackdropPose(p(1.0, 0.5), 12.0, 0.01), 0.6f))
    }
}
