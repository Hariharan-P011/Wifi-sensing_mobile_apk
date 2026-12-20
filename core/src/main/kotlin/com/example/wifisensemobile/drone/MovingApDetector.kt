package com.example.wifisensemobile.drone

import com.example.wifisensemobile.model.WifiNetwork

/** The signal-swing test shared by [DroneDetector] and [MovingApDetector]. */
object SignalSwing {
    const val MIN_SAMPLES = 4
    const val SWING_DB = 6.0
    fun swinging(history: Collection<Int>?): Boolean = history != null && history.size >= MIN_SAMPLES && DroneDetector.stdDev(history) >= SWING_DB
}

/**
 * Flags access points that look like they are moving or temporary (a phone hotspot, a car, a drone), under a neutral name:
 * the signal keeps swinging between scans (same rule as the drone watch), or the AP keeps appearing and disappearing.
 * Needs a few scans; call [update] once per scan result set.
 */
class MovingApDetector(private val window: Int = 8) {
    private val rssi = HashMap<String, ArrayDeque<Int>>()
    private val present = HashMap<String, ArrayDeque<Boolean>>()
    private var scans = 0

    /** BSSID (lower-case) to the reasons it looks mobile; APs with no reason are absent. */
    fun update(networks: List<WifiNetwork>): Map<String, List<String>> {
        scans++
        val now = networks.map { it.bssid.lowercase() }.toSet()
        for (n in networks) rssi.getOrPut(n.bssid.lowercase()) { ArrayDeque() }.also { it.addLast(n.rssi); while (it.size > window) it.removeFirst() }
        for (id in (now + present.keys)) present.getOrPut(id) { ArrayDeque<Boolean>().also { q -> repeat(minOf(scans - 1, window)) { q.addLast(false) } } }
            .also { it.addLast(id in now); while (it.size > window) it.removeFirst() }
        val out = LinkedHashMap<String, List<String>>()
        for (id in now) {
            val reasons = ArrayList<String>()
            if (SignalSwing.swinging(rssi[id])) reasons += "Signal keeps swinging between scans"
            val p = present[id]
            if (p != null && p.size >= SignalSwing.MIN_SAMPLES && p.zipWithNext().count { (a, b) -> a != b } >= 2 && p.count { it } >= 2 && scans > SignalSwing.MIN_SAMPLES) reasons += "Appears and disappears"
            if (reasons.isNotEmpty()) out[id] = reasons
        }
        return out
    }

    fun reset() { rssi.clear(); present.clear(); scans = 0 }
}
