package com.example.wifisensemobile.data

import android.content.Context
import android.location.LocationManager
import android.os.Build
import com.example.wifisensemobile.congestion.ChannelCongestion
import com.example.wifisensemobile.congestion.ChannelRecommendation
import com.example.wifisensemobile.congestion.CongestionAnalyzer
import com.example.wifisensemobile.congestion.NetworkRank
import com.example.wifisensemobile.database.WifiScanDao
import com.example.wifisensemobile.database.WifiScanEntity
import com.example.wifisensemobile.diagnose.ConnectedSnapshot
import com.example.wifisensemobile.drone.DroneDetector
import com.example.wifisensemobile.drone.MovingApDetector
import com.example.wifisensemobile.security.ConnectedNetwork
import com.example.wifisensemobile.security.SecurityCheck
import com.example.wifisensemobile.security.SecurityHint
import com.example.wifisensemobile.vendor.OuiDatabase
import kotlinx.coroutines.Dispatchers
import java.util.zip.GZIPInputStream
import com.example.wifisensemobile.drone.DroneFinding
import com.example.wifisensemobile.heatmap.ApReading
import com.example.wifisensemobile.heatmap.ReadingStatistics
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.signal.SignalAnalyzer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** What the Networks, Drone and Settings screens show. */
data class ScanUiState(
    val networks: List<WifiNetwork> = emptyList(),
    val smoothedRssi: Map<String, Double> = emptyMap(),
    val status: String = "Tap Scan to discover nearby Wi-Fi networks.",
    val lastUpdated: String = "Not scanned yet",
    val myHotspotBssid: String? = null,
    val congestion: Map<Band, List<ChannelCongestion>> = emptyMap(),
    val recommendations: Map<Band, ChannelRecommendation> = emptyMap(),
    val ranking: List<NetworkRank> = emptyList(),
    val droneFindings: List<DroneFinding> = emptyList(),
    /** BSSID (lower-case) to the vendor text: a name, "Private address" or "Unknown vendor". Empty until the list is loaded. */
    val vendors: Map<String, String> = emptyMap(),
    /** Passive security hints per BSSID (lower-case); networks with none are absent. */
    val securityHints: Map<String, List<SecurityHint>> = emptyMap(),
    /** BSSIDs (lower-case) that look moving or temporary, with the reasons. */
    val movingAps: Map<String, List<String>> = emptyMap(),
    val autoScan: Boolean = false,
    val supports5Ghz: Boolean = true
) {
    val myHotspot: WifiNetwork? get() = networks.firstOrNull { it.bssid.equals(myHotspotBssid, true) }
}

/** A hotspot reading with the position left at the origin; the caller fills in where it was taken. */
data class HotspotReading(val point: SurveyPoint, val note: String)

/** Owns scanning: permission checks, the scan flow, auto scan, analysis of each result set. One per app. */
class ScanRepository(
    private val context: Context,
    private val scanner: WifiScanner,
    private val scanDao: WifiScanDao,
    private val scope: CoroutineScope
) {
    private val signalAnalyzer = SignalAnalyzer()
    private val droneDetector = DroneDetector()
    private val movingDetector = MovingApDetector()
    @Volatile private var oui: OuiDatabase? = null

    private val _state = MutableStateFlow(ScanUiState(supports5Ghz = scanner.supports5Ghz))
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    /** Fires after every scan broadcast; survey measurement waits on it for fresh results. */
    private val scanTicks = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)
    private var autoJob: Job? = null

    init {
        scope.launch {
            scanner.updates().collect { update ->
                publish(if (update.fresh) "Fresh scan results received." else "Android returned cached or throttled results.")
                scanTicks.tryEmit(update.fresh)
            }
        }
        scope.launch(Dispatchers.IO) {          // 40k prefixes, parsed once; the Networks screen shows vendors from the next publish on
            oui = runCatching { GZIPInputStream(context.assets.open("oui.tsv.gz")).bufferedReader().useLines { OuiDatabase.parse(it) } }.getOrNull()
            if (oui != null) publish(_state.value.status)
        }
        scope.launch { scanDao.deleteOlderThan(System.currentTimeMillis() - 7L * 24 * 3600 * 1000) }
        if (hasPermission()) publish("Showing the latest results Android has cached. Tap Scan for a fresh one.")
    }

    fun hasPermission(): Boolean = WifiScanner.hasPermissions(context).also { if (it) scanner.startConnectionWatch() }

    private fun locationEnabled(): Boolean {
        if (Build.VERSION.SDK_INT < 28) return true
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isLocationEnabled
    }

    fun onPermissionDenied() = _state.update {
        it.copy(status = "Location (and, on Android 13+, Nearby devices) permission is required to read Wi-Fi scan results.")
    }

    fun scanNow() {
        if (!hasPermission()) { onPermissionDenied(); return }
        if (!locationEnabled()) {
            _state.update { it.copy(status = "Turn on Location services, then scan again.") }
            return
        }
        val started = scanner.requestScan()
        _state.update {
            it.copy(status = if (started) "Scan requested. Waiting for Android results..."
            else "Scan throttled by Android (about 4 per 2 minutes). Showing the latest results.")
        }
        publish(_state.value.status)
    }

    fun setAutoScan(on: Boolean) {
        _state.update { it.copy(autoScan = on) }
        autoJob?.cancel()
        if (on) autoJob = scope.launch {
            while (true) { scanNow(); delay(AUTO_SCAN_MS) }
        }
    }

    fun setMyHotspot(bssid: String?) {
        _state.update { it.copy(myHotspotBssid = bssid) }
        publish(_state.value.status)
    }

    /** Called when the app is closing: stop background work. */
    fun shutdown() {
        autoJob?.cancel()
        scanner.stopConnectionWatch()
    }

    private fun publish(message: String) {
        val found = scanner.readLatestResults()
        val mine = _state.value.myHotspotBssid
        val exclude = setOfNotNull(mine)
        val congestion = buildMap<Band, List<ChannelCongestion>> {
            put(Band.GHZ_2_4, CongestionAnalyzer.analyze(found, Band.GHZ_2_4, exclude))
            put(Band.GHZ_5, CongestionAnalyzer.analyze(found, Band.GHZ_5, exclude))
        }
        val myNet = found.firstOrNull { it.bssid.equals(mine, true) }
        val recs = buildMap<Band, ChannelRecommendation> {
            congestion.forEach { (band, list) ->
                val current = myNet?.takeIf { it.band == band }?.channel
                CongestionAnalyzer.recommend(list, current)?.let { put(band, it) }
            }
        }
        val smoothed = found.associate { it.bssid to signalAnalyzer.add(it).average }
        _state.update {
            it.copy(
                networks = found,
                smoothedRssi = smoothed,
                status = message,
                lastUpdated = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
                congestion = congestion,
                recommendations = recs,
                ranking = CongestionAnalyzer.rankNetworks(found.filter { n -> !n.bssid.equals(mine, true) }, congestion),
                droneFindings = droneDetector.evaluate(found),
                vendors = oui?.let { db -> found.associate { n -> n.bssid.lowercase() to db.label(n.bssid) } }.orEmpty(),
                securityHints = SecurityCheck.assess(found, scanner.connectedAp()?.let { c -> ConnectedNetwork(c.ssid, c.bssid) }, oui),
                movingAps = movingDetector.update(found)
            )
        }
        if (found.isNotEmpty()) scope.launch {
            val now = System.currentTimeMillis()
            scanDao.insertAll(found.map { n ->
                WifiScanEntity(0, n.ssid, n.bssid, n.rssi, n.frequencyMhz, n.channel, n.capabilities, now)
            })
        }
    }

    /**
     * Reads the hotspot's signal. Preferred source is the live connection RSSI (several samples,
     * unthrottled; reduced to a median with outliers dropped) when the phone is joined to the hotspot.
     * Otherwise a Wi-Fi scan is requested and its single result for the hotspot BSSID is used
     * (Android throttles scans too hard for repeated samples). Returns null if the hotspot is unseen.
     */
    /** The live link's RSSI, only when the phone is joined to [bssid] (used for calibration). */
    fun connectedRssi(bssid: String): Double? = scanner.connectedAp()?.takeIf { it.bssid.equals(bssid, true) }?.rssi?.toDouble()

    /** [samples]: how many readings of the live link to take and reduce to one (a scan-based reading is always one sample). */
    suspend fun readHotspotRssi(bssid: String, samples: Int = ReadingStatistics.DEFAULT_SAMPLES): HotspotReading? {
        val connected = scanner.connectedAp()
        if (connected != null && connected.bssid.equals(bssid, true)) {
            val got = ArrayList<Int>()
            repeat(samples) {
                scanner.connectedAp()?.takeIf { c -> c.bssid.equals(bssid, true) }?.let { c -> got += c.rssi }
                delay(ReadingStatistics.SAMPLE_INTERVAL_MS)
            }
            if (got.isNotEmpty()) {
                val r = ReadingStatistics.summarize(got.map { it.toDouble() })
                val band = scanner.readLatestResults().firstOrNull { it.bssid.equals(bssid, true) }?.band?.label
                return HotspotReading(
                    SurveyPoint(0.0, 0.0, r.median, r.stdDev.takeIf { r.count >= 2 }, r.count, "connected", bssid, band),
                    "(live link, ${r.count} of ${got.size} samples kept)"
                )
            }
        }
        val fresh = coroutineScope {
            // Subscribe BEFORE asking for the scan so the broadcast cannot be missed.
            val wait = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(SCAN_WAIT_MS) { scanTicks.first() }
            }
            scanner.requestScan()
            wait.await()
        }
        val all = scanner.readLatestResults()
        val hit = all.firstOrNull { it.bssid.equals(bssid, true) } ?: return null
        // Keep every AP heard here, so the same walk also maps the other networks.
        val aps = all.distinctBy { it.bssid.lowercase() }.map { ApReading(it.bssid, it.ssid, it.band.label, it.rssi, it.frequencyMhz, it.channelWidthMhz) }
        val note = when (fresh) {
            true -> "(fresh scan)"
            false -> "(Android reused cached results, so this may lag a little)"
            null -> "(scan timed out, using cached results)"
        }
        return HotspotReading(SurveyPoint(0.0, 0.0, hit.rssi.toDouble(), null, 1, "scan", hit.bssid, hit.band.label, aps), note)
    }

    /**
     * Diagnose: the connected link with its RSSI as the median of 5 samples (as a survey reading), plus the latest scan
     * results. Null when the phone is not connected or the permission is missing.
     */
    suspend fun connectedSnapshot(): ConnectedSnapshot? {
        val first = scanner.connectedAp() ?: return null
        val rssi = ArrayList<Double>()
        repeat(ReadingStatistics.DEFAULT_SAMPLES) {
            scanner.connectedAp()?.takeIf { c -> c.bssid.equals(first.bssid, true) }?.let { c -> rssi += c.rssi.toDouble() }
            delay(ReadingStatistics.SAMPLE_INTERVAL_MS)
        }
        val last = scanner.connectedAp()?.takeIf { it.bssid.equals(first.bssid, true) } ?: first
        return ConnectedSnapshot(
            last.ssid, last.bssid, ReadingStatistics.median(rssi.ifEmpty { listOf(first.rssi.toDouble()) }).roundToInt(),
            last.frequencyMhz.takeIf { it > 0 } ?: scanner.readLatestResults().firstOrNull { it.bssid.equals(first.bssid, true) }?.frequencyMhz ?: 0,
            last.linkMbps, last.txMbps, last.rxMbps
        )
    }

    fun latestNetworks(): List<WifiNetwork> = scanner.readLatestResults()
    fun internetValidated(): Boolean? = scanner.internetValidated()

    private companion object {
        const val AUTO_SCAN_MS = 30_000L   // Android allows ~4 foreground scans / 2 min
        const val SCAN_WAIT_MS = 8_000L
    }
}
