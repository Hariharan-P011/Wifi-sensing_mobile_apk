package com.example.wifisensemobile.scanner

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import com.example.wifisensemobile.model.WifiNetwork
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** [fresh] is false when Android answered with cached / throttled results. */
data class ScanUpdate(val fresh: Boolean)

data class ConnectedAp(val bssid: String, val ssid: String, val rssi: Int)

class WifiScanner(context: Context) {
    private val appContext = context.applicationContext
    private val wifiManager =
        appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    val supports5Ghz: Boolean
        get() = try { wifiManager.is5GHzBandSupported } catch (_: Exception) { true }

    @Suppress("DEPRECATION")
    fun requestScan(): Boolean = try {
        wifiManager.startScan()
    } catch (_: SecurityException) {
        false
    }

    /** Emits every time Android publishes scan results (fresh or cached). */
    fun updates(): Flow<ScanUpdate> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val fresh = intent?.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false) ?: false
                trySend(ScanUpdate(fresh))
            }
        }
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        if (Build.VERSION.SDK_INT >= 33) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(receiver, filter)
        }
        awaitClose { appContext.unregisterReceiver(receiver) }
    }

    /**
     * Live RSSI of the access point the phone is currently connected to.
     * This is NOT subject to scan throttling, so it is the best source for
     * survey readings when the phone is joined to the hotspot being surveyed.
     */
    @Suppress("DEPRECATION")
    fun connectedAp(): ConnectedAp? = try {
        val info = wifiManager.connectionInfo
        val bssid = info?.bssid
        if (info == null || bssid.isNullOrBlank() || bssid == "02:00:00:00:00:00") null
        else ConnectedAp(bssid, info.ssid.orEmpty().trim('"'), info.rssi)
    } catch (_: SecurityException) {
        null
    }

    @Suppress("DEPRECATION")
    fun readLatestResults(): List<WifiNetwork> = try {
        wifiManager.scanResults
            .filter { !it.BSSID.isNullOrBlank() }
            .map { it.toNetwork() }
            .distinctBy { "${it.bssid}_${it.frequencyMhz}" }
            .sortedByDescending { it.rssi }
    } catch (_: SecurityException) {
        emptyList()
    }

    @Suppress("DEPRECATION")
    private fun ScanResult.toNetwork(): WifiNetwork {
        val widthMhz = when (channelWidth) {
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ -> 160
            ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 80
            else -> if (Build.VERSION.SDK_INT >= 33 && channelWidth == 5) 320 else 20
        }
        val center = if (centerFreq0 > 0) centerFreq0 else frequency
        return WifiNetwork(
            ssid = SSID.orEmpty(),
            bssid = BSSID.orEmpty(),
            rssi = level,
            frequencyMhz = frequency,
            channel = frequencyToChannel(frequency),
            capabilities = capabilities.orEmpty(),
            channelWidthMhz = widthMhz,
            centerFreqMhz = center
        )
    }

    companion object {
        fun frequencyToChannel(frequency: Int): Int = when {
            frequency == 2484 -> 14
            frequency in 2412..2472 -> (frequency - 2407) / 5
            frequency in 5000..5895 -> (frequency - 5000) / 5
            frequency in 5955..7115 -> (frequency - 5950) / 5
            else -> -1
        }
    }
}
