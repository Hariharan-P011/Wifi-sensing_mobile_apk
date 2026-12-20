package com.example.wifisensemobile.scanner

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.model.frequencyToChannel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** [fresh] is false when Android answered with cached / throttled results. */
data class ScanUpdate(val fresh: Boolean)

data class ConnectedAp(
    val bssid: String, val ssid: String, val rssi: Int,
    val frequencyMhz: Int = 0, val linkMbps: Int? = null, val txMbps: Int? = null, val rxMbps: Int? = null
)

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

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    /** Latest connected AP seen by [watchCallback]; only used on API 31+. */
    @Volatile private var watchedAp: ConnectedAp? = null
    private var watchCallback: ConnectivityManager.NetworkCallback? = null

    /**
     * API 31+: WifiManager.connectionInfo is deprecated and redacted, so connected-AP data comes from a
     * NetworkCallback with FLAG_INCLUDE_LOCATION_INFO (needs ACCESS_FINE_LOCATION when it is registered).
     * Safe to call repeatedly; does nothing below API 31 or before the permission is granted.
     */
    fun startConnectionWatch() {
        if (Build.VERSION.SDK_INT < 31 || watchCallback != null) return
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) return
        val callback = object : ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                watchedAp = (caps.transportInfo as? WifiInfo)?.toConnectedAp()
            }
            override fun onLost(network: Network) { watchedAp = null }
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        try {
            connectivityManager.registerNetworkCallback(request, callback)
            watchCallback = callback
        } catch (_: SecurityException) { /* permission revoked meanwhile; retried on the next call */ }
    }

    fun stopConnectionWatch() {
        watchCallback?.let { try { connectivityManager.unregisterNetworkCallback(it) } catch (_: IllegalArgumentException) {} }
        watchCallback = null
        watchedAp = null
    }

    /**
     * Live RSSI of the access point the phone is currently connected to.
     * This is NOT subject to scan throttling, so it is the best source for
     * survey readings when the phone is joined to the hotspot being surveyed.
     */
    @Suppress("DEPRECATION")
    fun connectedAp(): ConnectedAp? = try {
        if (Build.VERSION.SDK_INT >= 31) {
            startConnectionWatch()
            watchedAp
        } else {
            wifiManager.connectionInfo?.toConnectedAp()
        }
    } catch (_: SecurityException) {
        null
    }

    private fun WifiInfo.toConnectedAp(): ConnectedAp? {
        val id = bssid
        return if (id.isNullOrBlank() || id == "02:00:00:00:00:00") null
        else ConnectedAp(
            id, ssid.orEmpty().trim('"'), rssi, frequency,
            linkSpeed.takeIf { it > 0 },
            if (Build.VERSION.SDK_INT >= 29) txLinkSpeedMbps.takeIf { it > 0 } else null,
            if (Build.VERSION.SDK_INT >= 29) rxLinkSpeedMbps.takeIf { it > 0 } else null
        )
    }

    /**
     * Android's own verdict on whether the current network reaches the internet (NET_CAPABILITY_VALIDATED).
     * No traffic is generated by this call. Null when there is no active network.
     */
    fun internetValidated(): Boolean? {
        val caps = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork ?: return null) ?: return null
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** The active network when it is Wi-Fi (the local router test must not go over mobile data). */
    fun wifiNetwork(): Network? = connectivityManager.activeNetwork?.takeIf {
        connectivityManager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    /** IPv4 default gateway of [network], or null. */
    fun gatewayOf(network: Network): java.net.InetAddress? =
        connectivityManager.getLinkProperties(network)?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is java.net.Inet4Address }?.gateway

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
        /** Runtime permissions needed to read Wi-Fi scan results and the connected AP on this Android version. */
        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= 33)
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.NEARBY_WIFI_DEVICES)
            else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

        /** What to ask for: [requiredPermissions] plus COARSE, which Android 12+ wants requested together with FINE. */
        fun permissionsToRequest(): Array<String> = requiredPermissions() + Manifest.permission.ACCESS_COARSE_LOCATION

        fun hasPermissions(context: Context): Boolean = requiredPermissions().all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }
}
