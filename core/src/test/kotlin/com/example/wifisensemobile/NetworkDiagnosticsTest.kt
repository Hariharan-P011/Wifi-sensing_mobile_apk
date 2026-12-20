package com.example.wifisensemobile

import com.example.wifisensemobile.drone.MovingApDetector
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.security.ConnectedNetwork
import com.example.wifisensemobile.security.SecurityCheck
import com.example.wifisensemobile.vendor.OuiDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkDiagnosticsTest {
    private fun net(ssid: String, bssid: String, rssi: Int = -60, caps: String = "[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]", freq: Int = 2437) =
        WifiNetwork(ssid, bssid, rssi, freq, 6, caps)

    private val oui = OuiDatabase.parse(sequenceOf("e80ab9\tCisco Systems", "60601f\tSZ DJI", "bad line", "f4f5d8\tGoogle"))

    @Test fun vendorLookupAndPrivateAddresses() {
        assertEquals("Cisco Systems", oui.label("E8:0A:B9:12:34:56"))
        assertEquals("Cisco Systems", oui.label("e8-0a-b9-12-34-56"))
        assertEquals(OuiDatabase.UNKNOWN, oui.label("00:11:22:33:44:55"))
        assertEquals(OuiDatabase.PRIVATE, oui.label("e2:0a:b9:12:34:56"))          // 0xe2 has the locally administered bit
        assertEquals(OuiDatabase.UNKNOWN, oui.label("garbage"))
        assertNull(oui.vendorOf("e2:0a:b9:12:34:56"))
        assertEquals(3, oui.size)
    }

    @Test fun bundledListParsesWhenPresent() {
        val f = java.io.File("../app/src/main/assets/oui.tsv.gz")
        if (!f.exists()) return
        val db = java.util.zip.GZIPInputStream(f.inputStream()).bufferedReader().useLines { OuiDatabase.parse(it) }
        assertTrue(db.size > 30_000)
        assertEquals("Cisco Systems", db.vendorOf("e8:0a:b9:00:00:01"))
    }

    @Test fun securityClassesAndHints() {
        assertEquals("Open", SecurityCheck.securityClass("[ESS]"))
        assertEquals("WEP", SecurityCheck.securityClass("[WEP][ESS]"))
        assertEquals("WPA", SecurityCheck.securityClass("[WPA-PSK-TKIP][ESS]"))
        assertEquals("WPA2/WPA3", SecurityCheck.securityClass("[RSN-PSK+SAE-CCMP][ESS]"))
        assertEquals("Open (OWE)", SecurityCheck.securityClass("[RSN-OWE-CCMP][ESS]"))
        val codes = { caps: String -> SecurityCheck.hintsFor(net("x", "aa:00:00:00:00:01", caps = caps)).map { it.code } }
        assertEquals(listOf("OPEN"), codes("[ESS]"))
        assertEquals(listOf("WEP"), codes("[WEP][ESS]"))
        assertEquals(listOf("WPA1", "TKIP"), codes("[WPA-PSK-TKIP][ESS]"))
        assertEquals(listOf("TKIP_MIXED", "WPS"), codes("[WPA-PSK-TKIP+CCMP][WPA2-PSK-TKIP+CCMP][WPS][ESS]"))
        assertTrue(codes("[WPA2-PSK-CCMP][RSN-PSK-CCMP][ESS]").isEmpty())
        assertTrue(codes("[RSN-OWE-CCMP][ESS]").isEmpty())
    }

    @Test fun lookAlikesNeedTheConnectedNetwork() {
        val me = net("Home", "e8:0a:b9:00:00:01")
        val weaker = net("Home", "aa:11:22:33:44:55", caps = "[ESS]")
        val otherMaker = net("Home", "60:60:1f:00:00:02")
        val sameMaker = net("Home", "e8:0a:b9:00:00:03")
        val virtual = net("Home", "ea:0a:b9:00:00:04")                           // private (virtual) address
        val unrelated = net("Cafe", "f4:f5:d8:00:00:01")
        val r = SecurityCheck.assess(listOf(me, weaker, otherMaker, sameMaker, virtual, unrelated), ConnectedNetwork("Home", me.bssid), oui)
        assertTrue(r[weaker.bssid]!!.any { it.code == "LOOKALIKE_SECURITY" })
        assertTrue(r[otherMaker.bssid]!!.any { it.code == "LOOKALIKE_VENDOR" })
        assertFalse(r.containsKey(sameMaker.bssid)); assertFalse(r.containsKey(virtual.bssid)); assertFalse(r.containsKey(unrelated.bssid)); assertFalse(r.containsKey(me.bssid))
        assertFalse(SecurityCheck.assess(listOf(me, otherMaker), null, oui).values.flatten().any { it.code.startsWith("LOOKALIKE") })
    }

    @Test fun movingApFlagsSwingAndFlapping() {
        val d = MovingApDetector()
        val swing = listOf(-45, -75, -50, -80, -48, -78)
        var last: Map<String, List<String>> = emptyMap()
        for (i in swing.indices) {
            last = d.update(listOf(net("Phone", "aa:00:00:00:00:01", swing[i]), net("Steady", "aa:00:00:00:00:02", -60 + i % 2)) +
                (if (i % 2 == 0) listOf(net("Flap", "aa:00:00:00:00:03")) else emptyList()))
        }
        assertEquals(listOf("Signal keeps swinging between scans"), last["aa:00:00:00:00:01"])
        assertFalse(last.containsKey("aa:00:00:00:00:02"))
        assertTrue(d.update(listOf(net("Flap", "aa:00:00:00:00:03"))).getValue("aa:00:00:00:00:03").contains("Appears and disappears"))
    }
}
