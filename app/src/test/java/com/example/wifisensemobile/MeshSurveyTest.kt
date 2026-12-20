package com.example.wifisensemobile

import android.os.Looper
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.mesh.HelperState
import com.example.wifisensemobile.mesh.HelperStatus
import com.example.wifisensemobile.mesh.HostState
import com.example.wifisensemobile.mesh.Phase
import com.example.wifisensemobile.mesh.Role
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.SurveyStage
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** How a session's state lands in the survey: host merges helper readings, helper turns into a measuring screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MeshSurveyTest {
    private fun host(vm: MapViewModel, points: List<SurveyPoint>, phase: Phase = Phase.LIVE) =
        vm.onHost(HostState(phase, "ABCD", emptyList(), null, "", points, emptyList(), points.size, 0, "sess-1"))

    private fun pt(x: Double, y: Double, rssi: Double, session: String?) = SurveyPoint(x, y, rssi, 1.0, 5, "connected", "aa:bb:cc:dd:ee:ff", "5 GHz", deviceId = session?.let { "p1" }, sessionId = session)

    @Test fun hostMergesHelperReadingsIntoTheSurveyWithoutDuplicates() {
        val vm = StepsModeTest().viewModel()
        vm.setPlan(Plan.rectangle(8.0, 6.0)); vm.confirmPlan(); vm.placeHotspot(Point2(1.0, 1.0))
        vm.chooseHotspotNetwork(WifiNetwork("Hot", "aa:bb:cc:dd:ee:ff", -50, 2437, 6, "[ESS]")); vm.confirmHotspot()
        host(vm, listOf(pt(2.0, 2.0, -55.0, "sess-1"), pt(4.0, 3.0, -60.0, "sess-1")))
        host(vm, listOf(pt(2.0, 2.0, -55.0, "sess-1"), pt(4.0, 3.0, -60.0, "sess-1"), pt(6.0, 5.0, -70.0, "sess-1")))
        shadowOf(Looper.getMainLooper()).idle()
        val s = vm.survey.value
        assertEquals(3, s.points.size)                       // replaced, not appended
        assertTrue(s.points.all { it.sessionId == "sess-1" && it.deviceId == "p1" })
        assertNotNull(s.grid)                                // 3 readings: the map builds
        assertTrue(s.meshHosting); assertTrue(s.meshInfo.contains("ABCD"))
        host(vm, s.points, Phase.STOPPED)
        assertFalse(vm.survey.value.meshHosting); assertEquals(3, vm.survey.value.points.size)   // readings stay after the session
    }

    @Test fun helperScreenIsBuiltFromTheHostsPlanAndEndsCleanly() {
        val vm = StepsModeTest().viewModel()
        val plan = Plan.rectangle(7.0, 5.0)
        vm.onHelper(HelperState(HelperStatus.JOINED, role = Role.ROAMER, plan = plan, hotspot = Point2(1.0, 1.0), bssid = "aa:bb:cc:dd:ee:ff", ssid = "Home", target = Point2(5.0, 4.0)))
        val s = vm.survey.value
        assertTrue(s.meshHelper); assertEquals(SurveyStage.MEASURE, s.stage)
        assertEquals(7.0, s.room!!.widthM, 0.0); assertEquals("aa:bb:cc:dd:ee:ff", s.hotspotBssid)
        assertEquals(Point2(5.0, 4.0), s.meshTarget)
        vm.onHelper(HelperState(HelperStatus.JOINED, role = Role.ROAMER, plan = plan, hotspot = Point2(1.0, 1.0), bssid = "aa:bb:cc:dd:ee:ff", target = Point2(2.0, 2.0)))
        assertEquals(Point2(2.0, 2.0), vm.survey.value.meshTarget)
        vm.onHelper(HelperState(HelperStatus.ENDED, message = "The host ended the session."))
        assertFalse(vm.survey.value.meshHelper); assertEquals(SurveyStage.PLAN, vm.survey.value.stage)
        assertEquals("The host ended the session.", vm.survey.value.message)
    }
}
