package com.example.wifisensemobile.model

enum class Band(val label: String) {
    GHZ_2_4("2.4 GHz"),
    GHZ_5("5 GHz"),
    GHZ_6("6 GHz")
}

data class WifiNetwork(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val capabilities: String,
    /** Occupied width of the access point, in MHz (20/40/80/160). */
    val channelWidthMhz: Int = 20,
    /** Centre of the occupied spectrum. For 20 MHz APs this equals [frequencyMhz]. */
    val centerFreqMhz: Int = frequencyMhz
) {
    val band: Band
        get() = when {
            frequencyMhz < 3000 -> Band.GHZ_2_4
            frequencyMhz < 5925 -> Band.GHZ_5
            else -> Band.GHZ_6
        }

    /** True when the beacon advertises no WPA/WEP/SAE/EAP security. */
    val isOpen: Boolean
        get() = listOf("WPA", "WEP", "SAE", "EAP", "PSK").none { capabilities.contains(it) }

    val displayName: String get() = ssid.ifBlank { "(Hidden SSID)" }
}
