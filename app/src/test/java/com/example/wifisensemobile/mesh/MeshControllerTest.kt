package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.plan.Plan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class MeshControllerTest {
    private val net = SimNetwork()

    private fun controller(active: MutableList<Boolean>, id: String, store: CalibrationStore = NoCalibrationStore) =
        MeshController(CoroutineScope(Dispatchers.Unconfined + Job()), { SimTransport(net, id) }, { net.now }, { null }, { null }, store, id, "Test phone", "2.0") { active += it }

    @Test fun hostSessionStartsWithAQrAndStopsCleanly() {
        val active = mutableListOf<Boolean>()
        val c = controller(active, "host")
        c.startHost(Plan.rectangle(6.0, 4.0), Point2(1.0, 1.0), "aa:bb:cc:dd:ee:ff", "Home")
        val p = c.payload.value!!
        assertEquals(Phase.LOBBY, c.host.value!!.phase); assertEquals(p.code, c.host.value!!.code)
        assertNotNull(JoinPayload.fromQr(p.toQr()))
        assertTrue(c.active); assertEquals(listOf(true), active)
        c.stop()
        assertEquals(Phase.STOPPED, c.host.value!!.phase)
        assertNull(c.payload.value); assertFalse(c.active); assertEquals(listOf(true, false), active)
        c.dismiss(); assertNull(c.host.value)
    }

    @Test fun secondSessionCannotStartWhileOneRuns() {
        val c = controller(mutableListOf(), "host")
        c.startHost(Plan.rectangle(6.0, 4.0), Point2(1.0, 1.0), "", "")
        val code = c.payload.value!!.code
        c.startHost(Plan.rectangle(6.0, 4.0), Point2(1.0, 1.0), "", "")
        assertEquals(code, c.payload.value!!.code)
        c.stop()
    }

    @Test fun helperLeavingClearsEverything() {
        val active = mutableListOf<Boolean>()
        val c = controller(active, "helper")
        c.join(JoinCode("ABCD"))
        assertEquals(HelperStatus.SEARCHING, c.helper.value!!.status)
        c.stop()
        assertEquals(HelperStatus.ENDED, c.helper.value!!.status); assertFalse(c.active)
    }

    @Test fun helperSessionEndedByTheHostFreesTheController() {
        val hostActive = mutableListOf<Boolean>(); val active = mutableListOf<Boolean>()
        val host = controller(hostActive, "host"); val helper = controller(active, "helper")
        host.startHost(Plan.rectangle(6.0, 4.0), Point2(1.0, 1.0), "", "")
        helper.join(host.payload.value!!); net.runFor(500)
        assertEquals(HelperStatus.CONFIRM_DIGITS, helper.helper.value!!.status)
        host.stop(); net.runFor(500)
        assertEquals(HelperStatus.ENDED, helper.helper.value!!.status)
        assertFalse(helper.active); assertEquals(listOf(true, false), active)
        helper.join(host.payload.value ?: JoinCode("ABCD")); assertTrue(helper.active)   // can join again
        helper.stop()
    }

    private fun JoinCode(code: String) = JoinPayload(code, ByteArray(9))

    @Test fun permissionsDependOnTheAndroidVersion() {
        assertTrue(MeshPermissions.needed(30).contains("android.permission.ACCESS_FINE_LOCATION"))
        assertFalse(MeshPermissions.needed(30).contains("android.permission.BLUETOOTH_SCAN"))
        val s31 = MeshPermissions.needed(31)
        assertTrue(s31.containsAll(listOf("android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_ADVERTISE", "android.permission.BLUETOOTH_CONNECT")))
        assertFalse(s31.contains("android.permission.NEARBY_WIFI_DEVICES"))
        assertTrue(MeshPermissions.needed(34).containsAll(listOf("android.permission.NEARBY_WIFI_DEVICES", "android.permission.POST_NOTIFICATIONS")))
    }

    @Test fun qrCodeIsSquareAndDiffersPerPayload() {
        val a = QrCode.modules(JoinPayload.create().toQr()); val b = QrCode.modules(JoinPayload.create().toQr())
        assertEquals(a.size, a[0].size); assertTrue(a.size in 21..60)
        assertFalse(a.indices.all { y -> a[y].contentEquals(b[y]) })
    }
}
