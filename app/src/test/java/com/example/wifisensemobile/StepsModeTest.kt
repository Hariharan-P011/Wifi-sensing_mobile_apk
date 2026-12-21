package com.example.wifisensemobile

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.data.ScanRepository
import com.example.wifisensemobile.data.SurveyRepository
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.positioning.MemoryPositioningPrefs
import com.example.wifisensemobile.positioning.MotionEvent
import com.example.wifisensemobile.positioning.MotionSensors
import com.example.wifisensemobile.positioning.PositionMode
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.SurveyStage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Drives the real MapViewModel in Steps mode with a fake sensor and clock. */
class FakeMotionSensors : MotionSensors {
    override val available = true
    var listener: ((MotionEvent) -> Unit)? = null
    var running = false
    override fun start(listener: (MotionEvent) -> Unit) { this.listener = listener; running = true }
    override fun stop() { running = false }
    fun emit(e: MotionEvent) = listener?.invoke(e)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StepsModeTest {
    private val sensors = FakeMotionSensors()
    private var now = 0L

    internal fun viewModel(): MapViewModel {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager).setScanResults(emptyList())
        val db = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        val scans = ScanRepository(ctx, WifiScanner(ctx), db.wifiScanDao(), CoroutineScope(SupervisorJob()))
        return MapViewModel(scans, SurveyRepository(db), MemoryPositioningPrefs(), false, sensors, modelDispatcher = kotlinx.coroutines.Dispatchers.Unconfined) { now }
    }

    @Test fun walkIsCorrectedToTheSecondWaypoint() {
        val vm = viewModel()
        assertEquals(PositionMode.TAPS, vm.survey.value.mode)           // default without ARCore is Taps; Walk mode (Steps) is a choice
        vm.setMode(PositionMode.STEPS)
        vm.setPlan(Plan.rectangle(10.0, 6.0)); vm.confirmPlan()
        vm.placeHotspot(Point2(1.0, 1.0))
        vm.chooseHotspotNetwork(com.example.wifisensemobile.model.WifiNetwork("Hot", "aa:bb:cc:dd:ee:ff", -50, 2437, 6, "[ESS]"))
        vm.confirmHotspot()
        assertEquals(SurveyStage.MEASURE, vm.survey.value.stage)

        vm.tapPlan(Point2(1.0, 1.0)); vm.confirmWaypoint()
        assertTrue(vm.survey.value.stepsUi.walking)
        assertTrue(sensors.running)
        assertTrue(vm.survey.value.points.isEmpty())                     // Steps mode: taps are waypoints, not readings

        // 10 steps right at 0.7 m (assumed) but the user really walked 8 m, with the phone's heading 15 degrees off
        val bias = Math.toRadians(15.0)
        repeat(10) { i -> now = 1000L * (i + 1); sensors.emit(MotionEvent.Step(now, bias)) }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(10, vm.survey.value.stepsUi.steps)
        assertEquals(11, vm.survey.value.stepsUi.livePath.size)             // live path is drawn

        now = 12_000
        vm.tapPlan(Point2(9.0, 1.0)); vm.confirmWaypoint()
        val ui = vm.survey.value.stepsUi
        assertEquals(0, ui.steps)
        assertEquals(9.0, ui.correctedPath.last().x, 1e-9)
        assertEquals(1.0, ui.correctedPath.last().y, 1e-9)
        assertEquals(0.8, ui.stepLengthM, 0.01)                           // 8 m / 10 steps, learnt
        assertTrue(ui.rawPath.size == 11)

        vm.stopWalk()
        assertFalse(sensors.running)
        assertFalse(vm.survey.value.stepsUi.walking)
    }

    @Test fun tapsModeStillMeasuresOnTap() {
        val vm = viewModel()
        vm.setMode(PositionMode.TAPS)
        vm.setPlan(Plan.rectangle(10.0, 6.0)); vm.confirmPlan(); vm.placeHotspot(Point2(1.0, 1.0))
        vm.tapPlan(Point2(3.0, 3.0))
        assertEquals(null, vm.survey.value.stepsUi.pending)              // not treated as a waypoint
    }
}
