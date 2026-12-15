package com.example.wifisensemobile.heatmap

fun signalBand(rssi: Int): String = when {
    rssi >= -50 -> "Excellent"
    rssi >= -60 -> "Good"
    rssi >= -70 -> "Fair"
    rssi >= -80 -> "Weak"
    else -> "Very weak"
}
