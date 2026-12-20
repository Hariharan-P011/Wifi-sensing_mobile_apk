package com.example.wifisensemobile

import com.example.wifisensemobile.export.Anonymiser
import com.example.wifisensemobile.export.ExportCsv
import com.example.wifisensemobile.heatmap.SurveyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportDataTest {
    @Test fun hashedBssidsAreStablePerSaltAndDifferAcrossSalts() {
        val a = Anonymiser(true, "Flat", "s1"); val b = Anonymiser(true, "Flat", "s2")
        assertEquals(a.bssid("AA:BB:CC:00:00:01"), a.bssid("aa:bb:cc:00:00:01"))
        assertNotEquals(a.bssid("aa:bb:cc:00:00:01"), a.bssid("aa:bb:cc:00:00:02"))
        assertNotEquals(a.bssid("aa:bb:cc:00:00:01"), b.bssid("aa:bb:cc:00:00:01"))
        assertTrue(a.bssid("aa:bb:cc:00:00:01").matches(Regex("AP-[0-9a-f]{6}")))
        assertEquals("aa:bb:cc:00:00:01", Anonymiser(false).bssid("aa:bb:cc:00:00:01"))
    }

    @Test fun ssidsAreReplacedByTheUsersLabel() {
        val a = Anonymiser(true, "My flat", "s")
        assertEquals("My flat", a.ssid("HomeNet"))
        assertEquals("this network", Anonymiser(true).ssid("HomeNet"))
        assertEquals("Another access point of \"My flat\" is 12 dB stronger", a.scrub("Another access point of \"HomeNet\" is 12 dB stronger", "HomeNet"))
        assertEquals("HomeNet", Anonymiser(false).ssid("HomeNet"))
    }

    @Test fun csvHasTheAgreedColumnsAndNoAddresses() {
        val pts = listOf(
            SurveyPoint(1.0, 2.5, -61.0, 1.5, 5, "connected", "aa:bb:cc:00:00:01", "5 GHz", z = 1.2),
            SurveyPoint(3.0, 4.0, -70.0, null, 1, "scan", null, null, deviceId = "device-1234")
        )
        val csv = ExportCsv.points(pts, Anonymiser(true, "", "salt")).lines()
        assertEquals("x_m,y_m,z_m,rssi_dbm,stddev_db,samples,source,device,band", csv[0])
        assertEquals("1.00,2.50,1.20,-61.0,1.5,5,connected,this phone,5 GHz", csv[1])
        assertTrue(csv[2].startsWith("3.00,4.00,,-70.0,,1,scan,phone-"))
        val all = csv.joinToString("\n")
        assertFalse(all.contains("aa:bb:cc") || all.contains("device-1234"))
        assertTrue(ExportCsv.points(pts, Anonymiser(false)).contains("device-1234"))
    }
}
