package com.example.wifisensemobile.model

/** Wi-Fi channel number for a centre frequency in MHz, or -1 when it is not a known Wi-Fi channel. */
fun frequencyToChannel(frequency: Int): Int = when {
    frequency == 2484 -> 14
    frequency in 2412..2472 -> (frequency - 2407) / 5
    frequency in 5000..5895 -> (frequency - 5000) / 5
    frequency in 5955..7115 -> (frequency - 5950) / 5
    else -> -1
}
