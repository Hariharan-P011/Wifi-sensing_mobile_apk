package com.example.wifisensemobile

import com.example.wifisensemobile.diagnose.ConnectedSnapshot
import com.example.wifisensemobile.diagnose.Diagnosis
import com.example.wifisensemobile.diagnose.GatewayStats
import com.example.wifisensemobile.diagnose.PingParser
import com.example.wifisensemobile.model.WifiNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosisTest {
    private fun net(ssid: String, bssid: String, rssi: Int, freq: Int) = WifiNetwork(ssid, bssid, rssi, freq, com.example.wifisensemobile.model.frequencyToChannel(freq), "[WPA2-PSK]")
    private val good = GatewayStats.of("ICMP ping", 10, List(10) { 3.0 + it % 2 })
    private fun link(rssi: Int, freq: Int = 5180, mbps: Int? = 400) = ConnectedSnapshot("Home", "aa:00:00:00:00:01", rssi, freq, mbps)

    @Test fun healthyLinkSaysSo() {
        val f = Diagnosis.analyze(link(-52), listOf(net("Home", "aa:00:00:00:00:01", -52, 5180)), good, true)
        assertEquals(1, f.size); assertEquals(0, f[0].severity)
    }

    @Test fun weakSignalIsRankedFirstWithAFix() {
        val f = Diagnosis.analyze(link(-78, 2437, 24), listOf(net("Home", "aa:00:00:00:00:01", -78, 2437)), good, false)
        assertEquals("Weak signal (-78 dBm)", f.first { it.severity == 2 }.title)
        assertEquals(3, f.first().severity)                                   // no internet outranks everything
        assertTrue(f.map { it.severity }.zipWithNext().all { (a, b) -> a >= b })
        assertTrue(f.any { it.title.startsWith("Low link speed") })
        assertTrue(f.first { it.title.startsWith("Weak signal") }.fix.contains("add an access point"))
    }

    @Test fun busyChannelNamesTheQuietOne() {
        val neighbours = listOf(net("A", "bb:00:00:00:00:01", -45, 2437), net("B", "bb:00:00:00:00:02", -50, 2437), net("C", "bb:00:00:00:00:03", -48, 2432), net("D", "bb:00:00:00:00:04", -55, 2442))
        val f = Diagnosis.analyze(link(-55, 2437), listOf(net("Home", "aa:00:00:00:00:01", -55, 2437)) + neighbours, good, true)
        val busy = f.first { it.title.startsWith("Busy channel") }
        assertTrue(busy.fix.contains("channel 1") || busy.fix.contains("channel 11"))
    }

    @Test fun twoPointFourWhileFiveIsStrong() {
        val nets = listOf(net("Home", "aa:00:00:00:00:01", -60, 2437), net("Home", "aa:00:00:00:00:02", -55, 5180))
        val f = Diagnosis.analyze(link(-60, 2437), nets, good, true)
        assertNotNull(f.firstOrNull { it.title.startsWith("Connected to the 2.4 GHz band while 5 GHz is strong") })
        assertNull(f.firstOrNull { it.title.startsWith("Sticky") })           // same AP is not reported twice
    }

    @Test fun stickyRoamingNeedsTenDbMore() {
        val me = net("Home", "aa:00:00:00:00:01", -75, 5180)
        assertNotNull(Diagnosis.analyze(link(-75), listOf(me, net("Home", "aa:00:00:00:00:09", -62, 5200)), good, true).firstOrNull { it.title.startsWith("Sticky roaming") })
        assertNull(Diagnosis.analyze(link(-75), listOf(me, net("Home", "aa:00:00:00:00:09", -68, 5200)), good, true).firstOrNull { it.title.startsWith("Sticky roaming") })
        assertNull(Diagnosis.analyze(link(-75), listOf(me, net("Other", "aa:00:00:00:00:09", -50, 5200)), good, true).firstOrNull { it.title.startsWith("Sticky roaming") })   // different SSID
    }

    @Test fun gatewayLossLatencyAndJitter() {
        val lossy = GatewayStats.of("ICMP ping", 10, listOf(5.0, 6.0, 5.0, 7.0, 6.0, 5.0, 6.0, 5.0))
        assertEquals(20.0, lossy!!.lossPct, 0.01)
        assertTrue(Diagnosis.analyze(link(-50), emptyList(), lossy, true).any { it.title.startsWith("Lost 20% of packets") })
        val slow = GatewayStats.of("TCP connect to port 53", 10, listOf(10.0, 90.0, 20.0, 120.0, 15.0, 95.0, 10.0, 100.0, 20.0, 90.0))!!
        val f = Diagnosis.analyze(link(-50), emptyList(), slow, true)
        assertTrue(f.any { it.title.startsWith("Slow answers") } && f.any { it.title.startsWith("Unsteady") })
        assertEquals(3, Diagnosis.analyze(link(-50), emptyList(), GatewayStats.of("ICMP ping", 10, emptyList()), true).first().severity)
        assertTrue(Diagnosis.analyze(link(-50), emptyList(), null, true).any { it.title == "Router test did not run" })
    }

    @Test fun notConnectedIsReportedAlone() {
        assertEquals("Not connected to Wi-Fi", Diagnosis.analyze(null, emptyList(), null, null).single().title)
    }

    @Test fun pingOutputIsParsed() {
        val out = """PING 192.168.1.1 (192.168.1.1) 56(84) bytes of data.
64 bytes from 192.168.1.1: icmp_seq=1 ttl=64 time=3.10 ms
64 bytes from 192.168.1.1: icmp_seq=2 ttl=64 time=5.30 ms
64 bytes from 192.168.1.1: icmp_seq=4 ttl=64 time=4.20 ms

--- 192.168.1.1 ping statistics ---
4 packets transmitted, 3 received, 25% packet loss, time 640ms
rtt min/avg/max/mdev = 3.100/4.200/5.300/0.900 ms"""
        val s = PingParser.parse(out)!!
        assertEquals(4, s.sent); assertEquals(3, s.received); assertEquals(25.0, s.lossPct, 0.01)
        assertEquals(4.2, s.avgMs, 0.01); assertEquals(3.1, s.minMs, 0.01); assertEquals(5.3, s.maxMs, 0.01)
        assertEquals(1.65, s.jitterMs, 0.01)                                   // mean of |5.3-3.1| and |4.2-5.3|
        assertNull(PingParser.parse("ping: unknown host"))
    }

    @Test fun findingsSurviveStorage() {
        val f = Diagnosis.analyze(link(-85, 2437, 6), emptyList(), null, false)
        assertEquals(f, Diagnosis.decode(Diagnosis.encode(f)))
        assertTrue(Diagnosis.decode("not json").isEmpty())
    }
}
