package com.example.wifisensemobile.diagnose

import com.example.wifisensemobile.congestion.CongestionAnalyzer
import com.example.wifisensemobile.heatmap.LinkSpeed
import com.example.wifisensemobile.heatmap.WifiStandard
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.model.frequencyToChannel
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** [severity]: 0 fine, 1 note, 2 worth fixing, 3 serious. */
@Serializable
data class Finding(val severity: Int, val title: String, val cause: String, val fix: String)

/** The phone's own link, with RSSI already reduced from 5 samples (median). */
data class ConnectedSnapshot(
    val ssid: String, val bssid: String, val rssi: Int, val frequencyMhz: Int,
    val linkMbps: Int? = null, val txMbps: Int? = null, val rxMbps: Int? = null
) {
    val band: Band get() = when { frequencyMhz < 3000 -> Band.GHZ_2_4; frequencyMhz < 5925 -> Band.GHZ_5; else -> Band.GHZ_6 }
    val channel: Int get() = frequencyToChannel(frequencyMhz)
}

/** Round trips to the default gateway. [method] says what ran ("ICMP ping" or "TCP connect to port 53"). Times in ms. */
data class GatewayStats(val method: String, val sent: Int, val received: Int, val minMs: Double, val avgMs: Double, val maxMs: Double, val jitterMs: Double) {
    val lossPct: Double get() = if (sent == 0) 0.0 else 100.0 * (sent - received) / sent

    companion object {
        /** Jitter is the mean absolute difference between consecutive round trips. Null when nothing was sent. */
        fun of(method: String, sent: Int, rtts: List<Double>): GatewayStats? {
            if (sent <= 0) return null
            if (rtts.isEmpty()) return GatewayStats(method, sent, 0, 0.0, 0.0, 0.0, 0.0)
            val jitter = if (rtts.size < 2) 0.0 else rtts.zipWithNext { a, b -> abs(b - a) }.average()
            return GatewayStats(method, sent, rtts.size, rtts.min(), rtts.average(), rtts.max(), jitter)
        }
    }
}

/** Reads the text of Android's `/system/bin/ping` (iputils or toybox style). */
object PingParser {
    private val reply = Regex("""time[=<]\s*([0-9.]+)\s*ms""")
    private val sentRx = Regex("""(\d+)\s+packets transmitted""")

    fun parse(output: String): GatewayStats? {
        val rtts = output.lineSequence().filter { "bytes from" in it }.mapNotNull { reply.find(it)?.groupValues?.get(1)?.toDoubleOrNull() }.toList()
        val sent = sentRx.find(output)?.groupValues?.get(1)?.toIntOrNull() ?: rtts.size.takeIf { it > 0 } ?: return null
        return GatewayStats.of("ICMP ping", sent, rtts)
    }
}

/**
 * Turns one measurement at one spot into a ranked list of findings with a plain cause and fix each.
 * Everything here is a heuristic on a single spot and a few seconds of data: a hint, not a verdict.
 */
object Diagnosis {
    const val WEAK_DBM = -70
    const val VERY_WEAK_DBM = -80
    const val STICKY_DB = 10

    fun analyze(link: ConnectedSnapshot?, networks: List<WifiNetwork>, gateway: GatewayStats?, internetValidated: Boolean?): List<Finding> {
        if (link == null) return listOf(Finding(3, "Not connected to Wi-Fi", "The phone is not joined to a network (or the app may not read it without the location permission).",
            "Join your Wi-Fi network, allow Location and Nearby devices for this app, then run the check again."))
        val out = ArrayList<Finding>()
        val me = link.bssid.lowercase()
        val rssi = link.rssi

        when {
            rssi <= VERY_WEAK_DBM -> out += Finding(3, "Very weak signal ($rssi dBm)", "You are far from the access point or there are thick walls or floors between you and it.",
                "Move closer to the router, or add an access point or mesh node nearer this spot.")
            rssi <= WEAK_DBM -> out += Finding(2, "Weak signal ($rssi dBm)", "Distance and walls are eating the signal, so speeds drop and calls may stutter.",
                "Move closer, open a door, or add an access point nearer this spot.")
            rssi < -67 -> out += Finding(1, "Fair signal ($rssi dBm)", "Good enough for browsing, borderline for video calls.", "Move a little closer if calls stutter.")
        }

        // Channel load around the connected AP, ignoring that AP itself.
        if (link.band != Band.GHZ_6) {
            val list = CongestionAnalyzer.analyze(networks, link.band, setOf(link.bssid))
            val here = list.firstOrNull { it.channel == link.channel }
            val rec = CongestionAnalyzer.recommend(list, link.channel)
            if (here != null && rec != null && here.score >= 50 && here.score - rec.best.score >= 10) {
                out += Finding(if (here.score >= 75) 3 else 2, "Busy channel (${link.channel}, ${here.score}/100)",
                    "${here.overlappingAps} other access point(s) share or overlap this channel, so everyone waits for the air.",
                    "Set the router to channel ${rec.best.channel} on ${link.band.label} (${rec.best.score}/100). It is a setting in the router's admin page.")
            }
        }

        val sameSsid = networks.filter { link.ssid.isNotBlank() && it.ssid == link.ssid && !it.bssid.equals(link.bssid, true) }
        val fiveHere = sameSsid.filter { it.band == Band.GHZ_5 }.maxByOrNull { it.rssi }
        var bandFlagged: WifiNetwork? = null
        if (link.band == Band.GHZ_2_4 && fiveHere != null && fiveHere.rssi >= -70) {
            bandFlagged = fiveHere
            out += Finding(2, "Connected to the 2.4 GHz band while 5 GHz is strong here (${fiveHere.rssi} dBm)",
                "2.4 GHz is slower and more crowded; the phone stayed on it because it was joined first.",
                "Switch off Wi-Fi and on again, or give the 5 GHz band its own network name and join that. A router with band steering can do it for you.")
        }
        val stronger = sameSsid.filter { it.rssi >= rssi + STICKY_DB && it !== bandFlagged }.maxByOrNull { it.rssi }
        if (stronger != null) out += Finding(2, "Sticky roaming: another access point of \"${link.ssid}\" is ${stronger.rssi - rssi} dB stronger",
            "Phones hold on to the first access point until it is almost unusable instead of moving to a closer one.",
            "Turn Wi-Fi off and on to reconnect to the closest one. On the router, enable roaming help (802.11k/v/r) or lower the far access point's power.")

        link.linkMbps?.let { mbps ->
            if (mbps in 1..24) out += Finding(2, "Low link speed ($mbps Mbps)",
                "The radio link has fallen back to a slow rate: ${if (link.band == Band.GHZ_2_4) "2.4 GHz at low signal, or an old device/router" else "weak signal or interference"}.",
                "Improve the signal first; if it stays low next to the router, check the router's Wi-Fi mode (allow Wi-Fi 5/6) and channel width.")
        }

        if (gateway != null) {
            when {
                gateway.received == 0 -> out += Finding(3, "The router does not answer", "Nothing came back from the router in ${gateway.sent} tries (${gateway.method}).",
                    "Move closer and retry. If it persists, restart the router; some routers also ignore ping, so the result may be a false alarm.")
                gateway.lossPct >= 10 -> out += Finding(3, "Lost ${"%.0f".format(gateway.lossPct)}% of packets to the router", "Radio interference or a weak link is dropping packets, which looks like random stalls.",
                    "Move closer, change channel, or move away from microwaves and other busy access points.")
                gateway.lossPct >= 2 -> out += Finding(2, "Some packet loss to the router (${"%.0f".format(gateway.lossPct)}%)", "A few packets are lost over the air, enough to hurt calls and games.",
                    "Improve the signal or switch to a quieter channel.")
            }
            if (gateway.received > 0) {
                if (gateway.avgMs >= 100) out += Finding(3, "Very slow answers from the router (${"%.0f".format(gateway.avgMs)} ms)", "The wireless hop alone takes this long: a bad link or a router under load.", "Move closer, reduce what else is using the network, or restart the router.")
                else if (gateway.avgMs >= 30) out += Finding(2, "Slow answers from the router (${"%.0f".format(gateway.avgMs)} ms)", "A healthy Wi-Fi hop answers in under 10 ms. Interference, a weak link or a busy router adds delay.", "Improve the signal or channel; check for devices hogging bandwidth.")
                if (gateway.jitterMs >= 20) out += Finding(2, "Unsteady connection (jitter ${"%.0f".format(gateway.jitterMs)} ms)", "Response times jump around, which breaks video calls and games even when the average is fine.", "Reduce interference (change channel) or move closer to the router.")
            }
        } else out += Finding(1, "Router test did not run", "The phone would not let the app ping or connect to the router.", "The other checks still apply.")

        if (internetValidated == false) out += Finding(3, "Connected to Wi-Fi but Android finds no internet", "The router is reachable but cannot reach the internet, or a login page (captive portal) is blocking you.",
            "Open a web page to see a login page; otherwise restart the modem and router, or check with your provider.")

        val ranked = out.sortedByDescending { it.severity }
        return if (ranked.none { it.severity >= 2 }) ranked + Finding(0, "No Wi-Fi problem found at this spot",
            "Signal, channel, router response and internet all look fine here. If it is still slow, the cause is probably beyond your router (your provider or the site).", "Run the check again at the spot where it is slow.")
        else ranked
    }

    /** Link speed at this signal as the app expects it, for the details panel (Wi-Fi 5, 80 MHz on 5 GHz, else 20 MHz). */
    fun expectedMbps(link: ConnectedSnapshot): Double =
        LinkSpeed.expectedMbps(link.rssi.toDouble(), WifiStandard.WIFI5, if (link.band == Band.GHZ_2_4) 20 else 80)

    fun encode(findings: List<Finding>): String = Json.encodeToString(ListSerializer(Finding.serializer()), findings)
    fun decode(json: String): List<Finding> = runCatching { Json.decodeFromString(ListSerializer(Finding.serializer()), json) }.getOrDefault(emptyList())
    fun headline(findings: List<Finding>) = findings.firstOrNull()?.title.orEmpty()
}
