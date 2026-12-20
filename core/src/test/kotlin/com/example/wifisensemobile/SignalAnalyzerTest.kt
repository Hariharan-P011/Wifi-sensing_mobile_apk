package com.example.wifisensemobile

import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.signal.SignalAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalAnalyzerTest {
    private fun net(rssi: Int, bssid: String = "aa:aa:aa:aa:aa:01") =
        WifiNetwork("n", bssid, rssi, 2437, 6, "[WPA2]")

    @Test fun averagesWithinWindowAndDropsOldest() {
        val a = SignalAnalyzer(windowSize = 3)
        listOf(-50, -60, -70, -80).forEach { a.add(net(it)) }
        val r = a.current(net(-80))
        assertEquals(3, r.sampleCount)
        assertEquals(-70.0, r.average, 1e-9) // (-60 -70 -80) / 3
    }

    @Test fun noBaselineMeansNoDifference() {
        val r = SignalAnalyzer().add(net(-55))
        assertNull(r.baseline)
        assertNull(r.difference)
        assertFalse(r.possibleChange)
    }

    @Test fun baselineIsTakenFromCurrentAverage() {
        val a = SignalAnalyzer()
        a.add(net(-50)); a.add(net(-60))
        a.setBaseline(listOf(net(-60)))
        assertEquals(-55.0, a.current(net(-60)).baseline!!, 1e-9)
    }

    @Test fun flagsChangeOnlyAfterRequiredConsecutiveHits() {
        val a = SignalAnalyzer(windowSize = 1, thresholdDb = 5.0, requiredHits = 3)
        a.add(net(-50)); a.setBaseline(listOf(net(-50)))
        assertFalse(a.add(net(-70)).possibleChange) // hit 1
        assertFalse(a.add(net(-70)).possibleChange) // hit 2
        assertTrue(a.add(net(-70)).possibleChange)  // hit 3
    }

    @Test fun returningToBaselineResetsHits() {
        val a = SignalAnalyzer(windowSize = 1, requiredHits = 2)
        a.add(net(-50)); a.setBaseline(listOf(net(-50)))
        a.add(net(-70))
        assertEquals(0, a.add(net(-50)).consecutiveThresholdHits)
    }

    @Test fun networksAreTrackedIndependently() {
        val a = SignalAnalyzer(windowSize = 5)
        a.add(net(-40, "aa:aa:aa:aa:aa:01")); a.add(net(-80, "aa:aa:aa:aa:aa:02"))
        assertEquals(-40.0, a.current(net(-40, "aa:aa:aa:aa:aa:01")).average, 1e-9)
    }
}
