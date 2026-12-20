package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.ApMap
import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.heatmap.HeightBand
import com.example.wifisensemobile.heatmap.Interference
import com.example.wifisensemobile.heatmap.LinkSpeed
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.WifiStandard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayersTest {
    private fun map(bssid: String, freq: Int, rssi: Double, width: Int = 20) =
        ApMap(bssid, "n", "2.4 GHz", HeatGrid(2, 1, 1.0, doubleArrayOf(rssi, -95.0)), false, 3, freq, width)

    @Test fun cochannelNeighbourIsWorseThanAdjacentWorseThanFarChannel() {
        val co = Interference.grid(2437, listOf(map("a", 2437, -50.0)))!!.values[0]
        val adj = Interference.grid(2437, listOf(map("a", 2442, -50.0)))!!.values[0]          // channel 7, 5 MHz away
        assertTrue(co > adj && adj > 0.0)
        assertNull(Interference.grid(2412, listOf(map("a", 2462, -50.0))))                   // channel 1 vs 11: no overlap
        assertNull(Interference.grid(0, listOf(map("a", 2437, -50.0))))                      // own channel unknown
    }

    @Test fun interferenceFadesWithTheNeighboursSignal() {
        val g = Interference.grid(2437, listOf(map("a", 2437, -45.0)))!!
        assertTrue(g.values[0] > g.values[1])
    }

    @Test fun mcsAndRatesMatchTheStandardTables() {
        assertEquals(72.2, LinkSpeed.phyMbps(7, WifiStandard.WIFI4, 20, 1), 0.1)             // HT20 MCS7 1ss SGI
        assertEquals(433.3, LinkSpeed.phyMbps(9, WifiStandard.WIFI5, 80, 1), 0.1)            // VHT80 MCS9 1ss SGI
        assertEquals(600.5, LinkSpeed.phyMbps(11, WifiStandard.WIFI6, 80, 1), 0.1)           // HE80 MCS11 1ss 0.8 GI
        assertEquals(0, LinkSpeed.mcsFor(-82.0, WifiStandard.WIFI5, 20))
        assertNull(LinkSpeed.mcsFor(-83.0, WifiStandard.WIFI5, 20))
        assertEquals(9, LinkSpeed.mcsFor(-40.0, WifiStandard.WIFI5, 80))
        assertEquals(7, LinkSpeed.mcsFor(-40.0, WifiStandard.WIFI4, 80))                     // Wi-Fi 4 tops out at MCS 7
    }

    @Test fun widerChannelNeedsMoreSignalAndSpeedFallsWithRssi() {
        assertTrue(LinkSpeed.mcsFor(-60.0, WifiStandard.WIFI5, 20)!! > LinkSpeed.mcsFor(-60.0, WifiStandard.WIFI5, 80)!!)
        val speeds = listOf(-40.0, -55.0, -65.0, -75.0, -85.0).map { LinkSpeed.expectedMbps(it, WifiStandard.WIFI5, 80) }
        for (i in 1 until speeds.size) assertTrue(speeds[i] <= speeds[i - 1])
        assertEquals(0.0, speeds.last(), 0.0)
    }

    @Test fun heightBandsOnlyWithTwoOrMoreBands() {
        fun p(z: Double?) = SurveyPoint(0.0, 0.0, -50.0, z = z)
        assertTrue(HeightBand.available(listOf(p(null), p(0.9), p(1.2))).isEmpty())           // one band
        assertEquals(listOf(HeightBand.LOW, HeightBand.HIGH), HeightBand.available(listOf(p(0.2), p(1.8), p(null))))
        assertEquals(1, HeightBand.slice(listOf(p(0.2), p(1.8)), HeightBand.HIGH).size)
        assertEquals(HeightBand.MID, HeightBand.of(0.7)); assertEquals(HeightBand.MID, HeightBand.of(1.4))
    }
}
