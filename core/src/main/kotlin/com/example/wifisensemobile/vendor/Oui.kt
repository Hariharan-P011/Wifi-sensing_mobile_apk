package com.example.wifisensemobile.vendor

/**
 * Vendor of a Wi-Fi access point from the first 3 bytes of its BSSID (IEEE MA-L registry, see docs/OUI_DATA.md).
 * Randomised or virtual addresses (the "locally administered" bit) carry no vendor and say "private address".
 */
class OuiDatabase(private val vendors: Map<String, String>) {
    val size: Int get() = vendors.size

    /** Registered vendor name, or null (unknown prefix, private address or malformed). */
    fun vendorOf(bssid: String): String? = if (isPrivate(bssid)) null else prefix(bssid)?.let { vendors[it] }

    /** Text for the screen: the vendor, "Private address", or "Unknown vendor". */
    fun label(bssid: String): String = when {
        isPrivate(bssid) -> PRIVATE
        else -> vendorOf(bssid) ?: UNKNOWN
    }

    companion object {
        const val PRIVATE = "Private address"
        const val UNKNOWN = "Unknown vendor"

        /** Lines of `prefix<TAB>name` (6 lower-case hex digits). Bad lines are skipped. */
        fun parse(lines: Sequence<String>): OuiDatabase {
            val m = HashMap<String, String>(48_000)
            for (l in lines) { val i = l.indexOf('\t'); if (i == 6) m[l.substring(0, 6)] = l.substring(7).trim() }
            return OuiDatabase(m)
        }

        /** True when the first byte has the locally-administered bit (0x02): phones randomise to these, and so do guest/virtual APs. */
        fun isPrivate(bssid: String): Boolean = bssid.take(2).toIntOrNull(16)?.let { it and 0x02 != 0 } ?: false

        private fun prefix(bssid: String): String? {
            val hex = bssid.filter { it != ':' && it != '-' }.lowercase()
            return hex.take(6).takeIf { it.length == 6 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
        }
    }
}
