package com.example.wifisensemobile.export

import com.example.wifisensemobile.heatmap.SurveyPoint
import java.security.MessageDigest

/**
 * Names for a shared report. With [hide] (the default) BSSIDs become a salted hash (a different random [salt] per export, so
 * two reports cannot be matched up), SSIDs are left out and the user's own [label] stands for the network.
 */
class Anonymiser(val hide: Boolean = true, val label: String = "", val salt: String = "") {
    /** "AP-3fa91c" when hiding, else the BSSID. */
    fun bssid(bssid: String): String = if (hide) "AP-" + sha256(salt + bssid.lowercase()).take(6) else bssid

    /** The network name to print: the user's label (or "this network") when hiding. */
    fun ssid(ssid: String): String = if (hide) label.ifBlank { "this network" } else ssid.ifBlank { "(hidden)" }

    /** Replaces the SSID inside free text (finding titles mention it) when hiding. */
    fun scrub(text: String, ssid: String): String = if (hide && ssid.isNotBlank()) text.replace("\"$ssid\"", "\"${ssid(ssid)}\"").replace(ssid, ssid(ssid)) else text

    /** Device ids are random per install but still identify a phone: hashed too. */
    fun device(id: String?): String = when {
        id == null -> "this phone"
        hide -> "phone-" + sha256(salt + id).take(6)
        else -> id
    }

    companion object {
        fun sha256(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

/** The point table of a report: x, y, z, rssi, stdDev, samples, source, device, band. No BSSID or SSID column at all. */
object ExportCsv {
    const val HEADER = "x_m,y_m,z_m,rssi_dbm,stddev_db,samples,source,device,band"

    private fun f(v: Double?, digits: Int) = v?.let { "%.${digits}f".format(java.util.Locale.ROOT, it) }.orEmpty()
    private fun q(s: String?) = s.orEmpty().let { if (it.any { c -> c == ',' || c == '"' || c == '\n' }) "\"" + it.replace("\"", "\"\"") + "\"" else it }

    fun points(points: List<SurveyPoint>, names: Anonymiser): String = buildString {
        append(HEADER).append('\n')
        for (p in points) append(listOf(f(p.x, 2), f(p.y, 2), f(p.z, 2), f(p.rssi, 1), f(p.stdDev, 1), p.sampleCount.toString(), q(p.source), q(names.device(p.deviceId)), q(p.band)).joinToString(",")).append('\n')
    }
}
