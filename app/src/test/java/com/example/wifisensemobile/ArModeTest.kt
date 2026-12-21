package com.example.wifisensemobile

import android.content.Context
import android.net.wifi.WifiManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.data.ScanRepository
import com.example.wifisensemobile.data.SurveyRepository
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.positioning.ArFrame
import com.example.wifisensemobile.positioning.ArTracking
import com.example.wifisensemobile.positioning.MemoryPositioningPrefs
import com.example.wifisensemobile.positioning.PositionMode
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.viewmodel.ArStage
import com.example.wifisensemobile.viewmodel.MapViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Drives the real MapViewModel in AR mode with fake ARCore poses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArModeTest {
    private fun viewModel(): MapViewModel {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager).setScanResults(emptyList())
        val db = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        val scans = ScanRepository(ctx, WifiScanner(ctx), db.wifiScanDao(), CoroutineScope(SupervisorJob()))
        val vm = MapViewModel(scans, SurveyRepository(db), MemoryPositioningPrefs(), arAvailable = true, modelDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        vm.setPlan(Plan.rectangle(10.0, 6.0)); vm.confirmPlan(); vm.placeHotspot(Point2(1.0, 1.0))
        vm.chooseHotspotNetwork(WifiNetwork("Hot", "aa:bb:cc:dd:ee:ff", -50, 2437, 6, "[ESS]"))
        vm.confirmHotspot()
        return vm
    }
    private fun frame(t: Long, x: Double, y: Double, z: Double, tr: ArTracking = ArTracking.TRACKING) = ArFrame(t, x, y, z, tr)

    @Test fun arIsDefaultWhenAvailableAndAlignsToThePlan() {
        val vm = viewModel()
        assertEquals(PositionMode.AR, vm.survey.value.mode)
        vm.startAr()
        vm.onArFrame(frame(0, 2.0, 1.2, 3.0))
        vm.arAtHotspot()
        assertEquals(ArStage.SECOND, vm.survey.value.arUi.stage)
        // AR frame is rotated 90 degrees vs the plan: walking +z in AR is +x on the plan
        vm.onArFrame(frame(1000, 2.0, 1.2, 6.0))
        vm.tapPlan(Point2(4.0, 1.0)); vm.arHere()
        val ar = vm.survey.value.arUi
        assertEquals(ArStage.TRACKING, ar.stage)
        assertNull(ar.warning)
        vm.onArFrame(frame(2000, 2.0, 1.7, 8.0))
        val live = vm.survey.value.arUi.live!!
        assertEquals(6.0, live.x, 1e-6); assertEquals(1.0, live.y, 1e-6)
        assertEquals(0.5, vm.survey.value.arUi.heightM!!, 1e-6)
    }

    @Test fun mismatchedDistanceWarnsAndTooClosePointIsRefused() {
        val vm = viewModel()
        vm.startAr(); vm.onArFrame(frame(0, 0.0, 0.0, 0.0)); vm.arAtHotspot()
        vm.onArFrame(frame(1000, 5.0, 0.0, 0.0))                      // walked 5 m
        vm.tapPlan(Point2(4.0, 1.0)); vm.arHere()                      // plan says 3 m
        assertNotNull(vm.survey.value.arUi.warning)

        val vm2 = viewModel()
        vm2.startAr(); vm2.onArFrame(frame(0, 0.0, 0.0, 0.0)); vm2.arAtHotspot()
        vm2.onArFrame(frame(1000, 0.3, 0.0, 0.0))
        vm2.tapPlan(Point2(4.0, 1.0)); vm2.arHere()
        assertEquals(ArStage.SECOND, vm2.survey.value.arUi.stage)
        assertTrue(vm2.survey.value.message.contains("1 m apart"))
    }

    @Test fun standingStillTriggersAReadingAndLostTrackingDoesNot() {
        val vm = viewModel()
        vm.startAr(); vm.onArFrame(frame(0, 0.0, 0.0, 0.0)); vm.arAtHotspot()
        vm.onArFrame(frame(1000, 3.0, 0.0, 0.0)); vm.tapPlan(Point2(4.0, 1.0)); vm.arHere()
        // tracking lost: no reading even when standing still
        for (t in 2000L..5000L step 100) vm.onArFrame(frame(t, 3.0, 0.0, 0.0, ArTracking.LOST_LIGHT))
        assertTrue(!vm.survey.value.message.contains("location permission"))
        assertEquals(ArTracking.LOST_LIGHT, vm.survey.value.arUi.tracking)
        // tracking back, 1.5 s still: the reading is attempted (no location permission in the test, so it says so)
        for (t in 5100L..7000L step 100) vm.onArFrame(frame(t, 3.0, 0.0, 0.0))
        assertTrue(vm.survey.value.message, vm.survey.value.message.contains("location permission"))
    }
}
