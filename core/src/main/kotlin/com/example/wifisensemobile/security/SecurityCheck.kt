package com.example.wifisensemobile.security

import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.vendor.OuiDatabase

/** A passive hint from what a network advertises. [severity] 1 = note, 2 = worth a look. Never a verdict. */
data class SecurityHint(val code: String, val text: String, val severity: Int)

/** Who the phone is connected to, for the look-alike check. */
data class ConnectedNetwork(val ssid: String, val bssid: String)

/**
 * Looks only at the capabilities string each beacon carries and the vendor prefixes: no probing, no connecting.
 * Open networks, WEP, WPA(1)-only or TKIP-only, WPS advertised, and "look-alikes" of the network you are joined to
 * (same name, different security or maker). These are hints: repeaters, mesh nodes and guest networks trigger some of them legitimately.
 */
object SecurityCheck {
    private val wpa1 = Regex("""\[WPA-""")
    private val wpa2 = Regex("""WPA2|RSN""")
    private val wpa3 = Regex("""SAE|WPA3""")

    /** "Open", "WEP", "WPA", "WPA2", "WPA3" or "WPA2/WPA3". Enhanced Open (OWE) counts as "Open (OWE)". */
    fun securityClass(caps: String): String = when {
        "WEP" in caps -> "WEP"
        "OWE" in caps && "PSK" !in caps && "SAE" !in caps -> "Open (OWE)"        // encrypted, but anyone may join
        wpa3.containsMatchIn(caps) && wpa2.containsMatchIn(caps) -> "WPA2/WPA3"
        wpa3.containsMatchIn(caps) -> "WPA3"
        wpa2.containsMatchIn(caps) -> "WPA2"
        wpa1.containsMatchIn(caps) -> "WPA"
        "EAP" in caps -> "WPA2"          // enterprise without a version tag
        else -> "Open"
    }

    fun hintsFor(n: WifiNetwork): List<SecurityHint> = buildList {
        val caps = n.capabilities
        when (securityClass(caps)) {
            "Open" -> add(SecurityHint("OPEN", "Open network: no password, traffic can be read by others nearby.", 2))
            "WEP" -> add(SecurityHint("WEP", "WEP security is broken: it can be cracked in minutes.", 2))
            "WPA" -> add(SecurityHint("WPA1", "Old WPA (version 1) only: weaker than WPA2/WPA3.", 2))
        }
        if ("TKIP" in caps && "CCMP" !in caps && "GCMP" !in caps && securityClass(caps) != "WEP") add(SecurityHint("TKIP", "TKIP encryption only: outdated.", 2))
        else if ("TKIP" in caps && "CCMP" in caps) add(SecurityHint("TKIP_MIXED", "Also accepts older TKIP devices, which weakens the network.", 1))
        if ("WPS" in caps) add(SecurityHint("WPS", "WPS setup is advertised: the PIN method can be attacked. Turn it off in the router if you do not use it.", 1))
    }

    /**
     * Hints per network (key: BSSID lower-case; networks with no hint are absent). Look-alikes compare every other
     * network that has the connected network's SSID with it: a different security class, or a different registered vendor
     * (private addresses and unknown prefixes are not compared, because virtual and guest APs use them).
     */
    fun assess(networks: List<WifiNetwork>, connected: ConnectedNetwork?, oui: OuiDatabase? = null): Map<String, List<SecurityHint>> {
        val out = LinkedHashMap<String, List<SecurityHint>>()
        val mine = connected?.let { c -> networks.firstOrNull { it.bssid.equals(c.bssid, true) } }
        for (n in networks) {
            val hints = hintsFor(n).toMutableList()
            if (connected != null && connected.ssid.isNotBlank() && n.ssid == connected.ssid && !n.bssid.equals(connected.bssid, true)) {
                val otherSec = mine?.let { securityClass(it.capabilities) }
                val differs = otherSec != null && securityClass(n.capabilities) != otherSec
                val v1 = oui?.vendorOf(connected.bssid); val v2 = oui?.vendorOf(n.bssid)
                if (differs) hints += SecurityHint("LOOKALIKE_SECURITY", "Same name as the network you are connected to but different security (${securityClass(n.capabilities)} against $otherSec). Could be a repeater, or an imitation.", 2)
                else if (v1 != null && v2 != null && v1 != v2) hints += SecurityHint("LOOKALIKE_VENDOR", "Same name as the network you are connected to but made by a different vendor ($v2 against $v1). Normal for a repeater or mixed mesh; suspicious if you own neither.", 1)
            }
            if (hints.isNotEmpty()) out[n.bssid.lowercase()] = hints
        }
        return out
    }
}
