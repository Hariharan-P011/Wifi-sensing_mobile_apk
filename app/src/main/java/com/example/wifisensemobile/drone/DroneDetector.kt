package com.example.wifisensemobile.drone

import com.example.wifisensemobile.model.WifiNetwork
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt

enum class DroneLikelihood(val label: String) {
    POSSIBLE("Possible"), LIKELY("Likely"), STRONG("Strong match")
}

enum class Trend(val label: String) {
    APPROACHING("Getting stronger (approaching)"),
    RECEDING("Getting weaker (moving away)"),
    STEADY("Steady"),
    UNKNOWN("Need more scans")
}

data class DroneFinding(
    val network: WifiNetwork,
    val score: Int,
    val likelihood: DroneLikelihood,
    val reasons: List<String>,
    val vendor: String?,
    val approxDistanceM: Double,
    val trend: Trend
)

/**
 * Finds Wi-Fi access points that look like a drone (or a drone's controller) broadcasting its link.
 *
 * Consumer drones that use Wi-Fi for the controller link (DJI Tello/Spark/Mavic Wi-Fi mode, Parrot,
 * many toy and FPV-camera drones) advertise an access point. We score each visible AP on:
 *   - SSID pattern (brand-specific names score higher than generic words like "drone"),
 *   - BSSID vendor prefix (OUI) of known drone makers,
 *   - open security, which is typical of toy drones (only counted when something else matched),
 *   - RSSI that keeps changing between scans (a moving transmitter).
 *
 * This is a lead generator, not proof: names and MACs can be changed, and a drone that uses a
 * proprietary (non-Wi-Fi) link such as OcuSync or Crossfire is invisible to phone Wi-Fi scans.
 */
class DroneDetector(private val historySize: Int = 8) {

    private data class SsidRule(val vendor: String, val regex: Regex, val points: Int)

    private val history = mutableMapOf<String, ArrayDeque<Int>>()

    fun evaluate(networks: List<WifiNetwork>): List<DroneFinding> {
        networks.forEach { n ->
            val q = history.getOrPut(n.bssid.lowercase()) { ArrayDeque() }
            q.addLast(n.rssi)
            while (q.size > historySize) q.removeFirst()
        }
        return networks.mapNotNull { evaluateOne(it) }.sortedByDescending { it.score }
    }

    fun reset() = history.clear()

    private fun evaluateOne(n: WifiNetwork): DroneFinding? {
        var score = 0
        var vendor: String? = null
        val reasons = mutableListOf<String>()
        val ssid = n.ssid.uppercase(Locale.ROOT)

        ssidRules.firstOrNull { it.regex.containsMatchIn(ssid) }?.let { rule ->
            score += rule.points
            vendor = rule.vendor
            reasons += if (rule.points >= 50) "SSID matches a ${rule.vendor} drone name pattern"
            else "SSID contains a generic drone-related word"
        }
        ouiVendor(n.bssid)?.let { v ->
            score += 40
            if (vendor == null) vendor = v
            reasons += "BSSID prefix ${n.bssid.take(8).uppercase()} is registered to $v"
        }

        if (score == 0) return null

        if (n.isOpen) { score += 10; reasons += "Open (no password) network, common on toy and FPV drones" }
        val q = history[n.bssid.lowercase()]
        if (q != null && q.size >= 4 && stdDev(q) >= 6.0) {
            score += 10
            reasons += "Signal strength varies a lot between scans (moving transmitter)"
        }
        score = score.coerceAtMost(100)
        val likelihood = when {
            score >= 80 -> DroneLikelihood.STRONG
            score >= 50 -> DroneLikelihood.LIKELY
            else -> DroneLikelihood.POSSIBLE
        }
        return DroneFinding(n, score, likelihood, reasons, vendor, approxDistanceM(n.rssi), trendOf(q))
    }

    companion object {
        private fun r(vendor: String, pattern: String, points: Int) =
            SsidRule(vendor, Regex(pattern), points)

        // Matched against the upper-cased SSID. Word boundaries stop "EVO" matching "REVOLUTION".
        private val ssidRules = listOf(
            r("DJI / Ryze", """(^|[^A-Z])(DJI|MAVIC|MATRICE|TELLO|RMTT)([^A-Z]|$)|^PHANTOM[-_ ]?\d|^SPARK[-_]|^INSPIRE[-_ ]?\d""", 55),
            r("Parrot", """PARROT|^BEBOP|^ANAFI|^DISCO[-_]|^SKYCONTROLLER""", 55),
            r("Autel", """(^|[^A-Z])AUTEL|^EVO[-_ ]?(II|2|LITE|NANO|MAX)""", 55),
            r("Skydio", """SKYDIO""", 55),
            r("Toy/FPV brand", """HOLY[-_ ]?STONE|POTENSIC|EACHINE|HUBSAN|JJRC|SYMA|FIMI|YUNEEC|CHEERSON|SNAPTAIN|CONTIXO|XIRO|WLTOYS|WIFI[-_ ]?UFO""", 50),
            r("Generic", """(^|[^A-Z])(DRONE|UAV|QUADCOPTER|FPV|QUADROTOR)([^A-Z]|$)""", 30)
        )

        /**
         * Starter list of IEEE OUI prefixes (lower-case, first 3 bytes). Verify and extend it from
         * https://standards-oui.ieee.org/oui/oui.csv before relying on it. Locally administered
         * (randomised) MACs are skipped because they carry no vendor information.
         */
        val droneOuis: Map<String, String> = mapOf(
            "60:60:1f" to "DJI", "34:d2:62" to "DJI", "48:1c:b9" to "DJI", "0c:9a:e6" to "DJI",
            "8c:58:23" to "DJI", "e4:7a:2c" to "DJI", "9c:5a:8a" to "DJI", "58:b8:58" to "DJI",
            "90:03:b7" to "Parrot", "a0:14:3d" to "Parrot", "00:12:1c" to "Parrot", "00:26:7e" to "Parrot",
            "38:1d:14" to "Skydio"
        )

        fun ouiVendor(bssid: String): String? {
            val b = bssid.lowercase()
            if (b.length < 8) return null
            val firstByte = b.substring(0, 2).toIntOrNull(16) ?: return null
            if (firstByte and 0x02 != 0) return null            // locally administered / randomised
            return droneOuis[b.substring(0, 8)]
        }

        /** Very rough: free-space-ish path loss with n = 2.2 from -40 dBm at 1 m. */
        fun approxDistanceM(rssi: Int): Double = 10.0.pow((-40.0 - rssi) / (10.0 * 2.2)).coerceIn(0.5, 500.0)

        fun stdDev(values: Collection<Int>): Double {
            val m = values.average()
            return sqrt(values.sumOf { (it - m) * (it - m) } / values.size)
        }

        fun trendOf(q: Collection<Int>?): Trend {
            if (q == null || q.size < 4) return Trend.UNKNOWN
            val l = q.toList()
            val d = l.takeLast(2).average() - l.take(2).average()
            return when {
                d >= 4 -> Trend.APPROACHING
                d <= -4 -> Trend.RECEDING
                else -> Trend.STEADY
            }
        }
    }
}
