package com.example.wifisensemobile

import com.example.wifisensemobile.congestion.CongestionAnalyzer
import com.example.wifisensemobile.congestion.CongestionLevel
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CongestionAnalyzerTest {
    private fun ap24(ch: Int, rssi: Int, bssid: String = "aa:bb:cc:00:00:%02x".format(ch + rssi.mod(200))) =
        WifiNetwork("n$ch", bssid, rssi, 2407 + 5 * ch, ch, "[WPA2-PSK][ESS]")

    @Test fun emptyAirIsLow() {
        val r = CongestionAnalyzer.analyze(emptyList(), Band.GHZ_2_4)
        assertEquals(13, r.size)
        assertTrue(r.all { it.score == 0 && it.level == CongestionLevel.LOW })
    }

    @Test fun neighbouringChannelsBleed() {
        val r = CongestionAnalyzer.analyze(listOf(ap24(6, -45)), Band.GHZ_2_4).associateBy { it.channel }
        assertTrue(r[6]!!.score > r[8]!!.score)
        assertTrue(r[8]!!.score > r[10]!!.score)
        assertEquals(0, r[11]!!.score)         // 25 MHz away: no overlap
        assertEquals(0, r[1]!!.score)
        assertEquals(1, r[6]!!.coChannelAps)
    }

    @Test fun strongerApLoadsMore() {
        val loud = CongestionAnalyzer.analyze(listOf(ap24(1, -40)), Band.GHZ_2_4)[0].score
        val quiet = CongestionAnalyzer.analyze(listOf(ap24(1, -90)), Band.GHZ_2_4)[0].score
        assertTrue(loud > quiet * 3)
    }

    @Test fun recommendsQuietestOf1_6_11() {
        val nets = listOf(ap24(1, -50), ap24(1, -55, "aa:00:00:00:00:01"), ap24(6, -50), ap24(6, -60, "aa:00:00:00:00:02"), ap24(11, -80))
        val rec = CongestionAnalyzer.recommend(CongestionAnalyzer.analyze(nets, Band.GHZ_2_4))!!
        assertEquals(11, rec.best.channel)
    }

    @Test fun ownHotspotIsExcluded() {
        val mine = ap24(11, -30, "de:ad:be:ef:00:01")
        val rec = CongestionAnalyzer.recommend(
            CongestionAnalyzer.analyze(listOf(mine), Band.GHZ_2_4, setOf("DE:AD:BE:EF:00:01")), 11)!!
        assertTrue(rec.message.contains("quietest") || rec.message.contains("about as quiet"))
    }

    @Test fun wideFiveGhzApBlocksBondedChannels() {
        val ap = WifiNetwork("w", "11:22:33:44:55:66", -50, 5180, 36, "[WPA2-PSK]", 80, 5210)
        val r = CongestionAnalyzer.analyze(listOf(ap), Band.GHZ_5).associateBy { it.channel }
        listOf(36, 40, 44, 48).forEach { assertTrue("ch $it", r[it]!!.score > 20) }
        assertEquals(0, r[149]!!.score)
        assertEquals(0, CongestionAnalyzer.recommend(CongestionAnalyzer.analyze(listOf(ap), Band.GHZ_5))!!.best.score)
    }

    @Test fun rankingPrefersStrongAndQuiet() {
        val a = ap24(1, -50); val b = ap24(6, -50, "aa:00:00:00:00:09")
        val extra = (1..4).map { ap24(1, -45, "bb:00:00:00:00:0$it") }
        val all = CongestionAnalyzer.analyze(listOf(a, b) + extra, Band.GHZ_2_4)
        val ranked = CongestionAnalyzer.rankNetworks(listOf(a, b), mapOf(Band.GHZ_2_4 to all))
        assertEquals(6, ranked.first().network.channel)
    }
}
