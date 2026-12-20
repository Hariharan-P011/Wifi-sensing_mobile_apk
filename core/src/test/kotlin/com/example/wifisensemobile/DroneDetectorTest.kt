package com.example.wifisensemobile

import com.example.wifisensemobile.drone.DroneDetector
import com.example.wifisensemobile.drone.DroneLikelihood
import com.example.wifisensemobile.drone.Trend
import com.example.wifisensemobile.model.WifiNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DroneDetectorTest {
    private fun net(ssid: String, bssid: String = "02:11:22:33:44:55", rssi: Int = -60, caps: String = "[WPA2-PSK][ESS]") =
        WifiNetwork(ssid, bssid, rssi, 2437, 6, caps)

    @Test fun ordinaryNetworksAreIgnored() {
        val d = DroneDetector()
        val out = d.evaluate(listOf(net("HomeWiFi"), net("Airtel_2.4G"), net("REVOLUTION_CAFE"), net("EVOLVE"), net("Cuddle")))
        assertTrue(out.toString(), out.isEmpty())
    }

    @Test fun telloIsLikelyAndOpenBoostsScore() {
        val out = DroneDetector().evaluate(listOf(net("TELLO-A1B2C3", caps = "[ESS]")))
        assertEquals(1, out.size)
        assertEquals(65, out[0].score)
        assertEquals(DroneLikelihood.LIKELY, out[0].likelihood)
        assertEquals("DJI / Ryze", out[0].vendor)
    }

    @Test fun ssidPlusOuiIsStrong() {
        val out = DroneDetector().evaluate(listOf(net("Mavic-Mini-1234", bssid = "60:60:1F:AA:BB:CC")))
        assertEquals(DroneLikelihood.STRONG, out[0].likelihood)
    }

    @Test fun genericWordIsOnlyPossible() {
        val out = DroneDetector().evaluate(listOf(net("My Drone")))
        assertEquals(DroneLikelihood.POSSIBLE, out[0].likelihood)
    }

    @Test fun randomisedMacsGiveNoVendor() {
        assertNull(DroneDetector.ouiVendor("62:60:1F:AA:BB:CC"))   // locally-administered bit set
        assertNotNull(DroneDetector.ouiVendor("60:60:1F:AA:BB:CC"))
    }

    @Test fun movingTransmitterAndTrend() {
        val d = DroneDetector()
        var last = emptyList<com.example.wifisensemobile.drone.DroneFinding>()
        listOf(-85, -75, -62, -50).forEach { last = d.evaluate(listOf(net("DJI-SPARK-1", rssi = it))) }
        assertEquals(Trend.APPROACHING, last[0].trend)
        assertTrue(last[0].reasons.any { it.contains("varies") })
        assertTrue(last[0].approxDistanceM < 10)
    }

    @Test fun distanceEstimateIsMonotonic() {
        assertTrue(DroneDetector.approxDistanceM(-80) > DroneDetector.approxDistanceM(-50))
    }
}
