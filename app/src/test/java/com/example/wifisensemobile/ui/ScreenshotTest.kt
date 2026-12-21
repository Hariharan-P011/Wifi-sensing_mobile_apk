package com.example.wifisensemobile.ui

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Looper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.congestion.CongestionAnalyzer
import com.example.wifisensemobile.data.ScanRepository
import com.example.wifisensemobile.data.ScanUiState
import com.example.wifisensemobile.data.SurveyRepository
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.diagnose.ConnectedSnapshot
import com.example.wifisensemobile.diagnose.Diagnosis
import com.example.wifisensemobile.diagnose.Finding
import com.example.wifisensemobile.diagnose.GatewayStats
import com.example.wifisensemobile.drone.DroneDetector
import com.example.wifisensemobile.security.ConnectedNetwork
import com.example.wifisensemobile.security.SecurityCheck
import com.example.wifisensemobile.vendor.OuiDatabase
import com.example.wifisensemobile.viewmodel.DiagnoseResult
import com.example.wifisensemobile.viewmodel.DiagnoseUiState
import com.example.wifisensemobile.viewmodel.HistoryItem
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.mode.UiMode
import com.example.wifisensemobile.heatmap.Room as RoomSize
import com.example.wifisensemobile.heatmap.ApReading
import com.example.wifisensemobile.heatmap.FittedWall
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.model.Band
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.viewmodel.LAYER_BEST
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.SurveyStage
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Golden screenshots of the top-level screens with fake state (no real Wi-Fi).
 * Record: ./gradlew.bat recordRoborazziDebug   Verify: ./gradlew.bat verifyRoborazziDebug
 * Fixed (non-dynamic) colours keep the images identical across machines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun net(ssid: String, bssid: String, rssi: Int, freq: Int, ch: Int, caps: String = "[WPA2-PSK][ESS]") =
        WifiNetwork(ssid, bssid, rssi, freq, ch, caps)

    private val networks = listOf(
        net("HomeNet", "aa:bb:cc:00:00:01", -48, 2437, 6),
        net("Neighbour_2G", "aa:bb:cc:00:00:02", -62, 2437, 6, "[WPA-PSK-TKIP][WPS][ESS]"),
        net("Cafe Guest", "aa:bb:cc:00:00:03", -71, 2462, 11, "[ESS]"),
        net("HomeNet_5G", "aa:bb:cc:00:00:04", -55, 5180, 36),
        net("TELLO-A1B2C3", "60:60:1f:00:00:05", -66, 2412, 1, "[ESS]")
    )

    private val oui = OuiDatabase.parse(sequenceOf("60601f\tSZ DJI", "e80ab9\tCisco Systems"))

    private val scan: ScanUiState = run {
        val congestion = mapOf(
            Band.GHZ_2_4 to CongestionAnalyzer.analyze(networks, Band.GHZ_2_4),
            Band.GHZ_5 to CongestionAnalyzer.analyze(networks, Band.GHZ_5)
        )
        ScanUiState(
            networks = networks,
            smoothedRssi = networks.associate { it.bssid to it.rssi.toDouble() },
            status = "Fresh scan results received.",
            lastUpdated = "12:00:00",
            congestion = congestion,
            recommendations = congestion.mapNotNull { (b, l) -> CongestionAnalyzer.recommend(l)?.let { b to it } }.toMap(),
            ranking = CongestionAnalyzer.rankNetworks(networks, congestion),
            droneFindings = DroneDetector().evaluate(networks),
            vendors = networks.associate { it.bssid to oui.label(it.bssid) },
            securityHints = SecurityCheck.assess(networks, ConnectedNetwork("HomeNet", "aa:bb:cc:00:00:01"), oui),
            movingAps = mapOf("aa:bb:cc:00:00:03" to listOf("Signal keeps swinging between scans"))
        )
    }

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent {
            WifiSenseTheme(dark = dark, dynamic = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        rule.onRoot().captureRoboImage("screenshots/$name-${if (dark) "dark" else "light"}.png")
    }

    // Diagnose after a run at a weak spot on 2.4 GHz with a stronger 5 GHz AP of the same network nearby.
    private val diagLink = ConnectedSnapshot("HomeNet", "aa:bb:cc:00:00:01", -76, 2437, 24, 24, 36)
    private val diagGateway = GatewayStats.of("ICMP ping", 10, listOf(18.0, 42.0, 25.0, 90.0, 30.0, 22.0, 61.0, 35.0))
    private val diagFindings = Diagnosis.analyze(diagLink, networks + net("HomeNet", "aa:bb:cc:00:00:09", -58, 5200, 40), diagGateway, true)
    private val diagResult = DiagnoseResult(0L, "kitchen", diagLink, 62, diagGateway, true, diagFindings,
        listOf("Connected signal: median of 5 samples", "Router ICMP ping: 10 tries", "Channel load from the latest scan (5 networks)", "Internet check: Android's own validation state (no traffic sent)"))
    private val diagHistory = listOf(
        HistoryItem(2, 1_700_000_000_000, "bedroom", "HomeNet", "Weak signal (-78 dBm)", emptyList()),
        HistoryItem(1, 1_699_900_000_000, "", "HomeNet", "No Wi-Fi problem found at this spot", listOf(Finding(0, "No Wi-Fi problem found at this spot", "", "")))
    )

    @Test fun diagnoseLight() = shot("diagnose", false) { DiagnoseScreen(DiagnoseUiState(label = "kitchen", result = diagResult), diagHistory, {}, {}, {}) }
    @Test fun diagnoseDark() = shot("diagnose", true) { DiagnoseScreen(DiagnoseUiState(label = "kitchen", result = diagResult), diagHistory, {}, {}, {}) }

    @Test fun diagnoseAdvancedLight() = shot("diagnose-advanced", false) { WithUiMode(UiMode.ADVANCED) { DiagnoseScreen(DiagnoseUiState(label = "kitchen", result = diagResult), diagHistory, {}, {}, {}) } }
    @Test fun diagnoseFirstRunLight() = shot("diagnose-first-run", false) { DiagnoseScreen(DiagnoseUiState(), emptyList(), {}, {}, {}, introSeen = false) }
    @Test fun diagnoseFirstRunDark() = shot("diagnose-first-run", true) { DiagnoseScreen(DiagnoseUiState(), emptyList(), {}, {}, {}, introSeen = false) }

    // Two places compared: Office has two checks (newest weak), Living room one (good); the Office checks are open.
    private val placeHistory = listOf(
        HistoryItem(4, 1_700_000_300_000, "Office", "HomeNet", "Weak signal", listOf(Finding(2, "Weak signal", "", "")), -76.0),
        HistoryItem(3, 1_700_000_200_000, "living room", "HomeNet", "No Wi-Fi problem found at this spot", listOf(Finding(0, "No Wi-Fi problem found at this spot", "", "")), -55.0),
        HistoryItem(2, 1_700_000_100_000, "office", "HomeNet", "Fair signal", listOf(Finding(1, "Fair signal", "", "")), -66.0)
    )
    @Test fun diagnosePlacesLight() = shot("diagnose-places", false) { DiagnoseScreen(DiagnoseUiState(), placeHistory, {}, {}, {}, openPlaces = setOf("Office")) }
    @Test fun diagnosePlacesDark() = shot("diagnose-places", true) { DiagnoseScreen(DiagnoseUiState(), placeHistory, {}, {}, {}, openPlaces = setOf("Office")) }

    @Test fun networksLight() = shot("networks", false) { NetworksScreen(scan, {}, {}, {}) }
    @Test fun networksDark() = shot("networks", true) { NetworksScreen(scan, {}, {}, {}) }

    @Test fun settingsLight() = shot("settings", false) { SettingsScreen(true, {}, {}, versionName = "2.0.0-alpha01") }
    @Test fun settingsDark() = shot("settings", true) { SettingsScreen(true, {}, {}, versionName = "2.0.0-alpha01") }

    @Test fun droneLight() = shot("drone", false) { DroneScreen(scan, {}, {}) }
    @Test fun droneDark() = shot("drone", true) { DroneScreen(scan, {}, {}) }

    // The Results step (map, layers, summary), the best-AP layer, and the other guided steps.
    @Test fun mapLight() { val vm = mapViewModel(results = true); shot("map", false) { MapContent(vm) } }
    @Test fun mapDark() { val vm = mapViewModel(results = true); shot("map", true) { MapContent(vm) } }
    @Test fun mapAdvancedLight() { val vm = mapViewModel(results = true); shot("map-advanced", false) { WithUiMode(UiMode.ADVANCED) { MapContent(vm) } } }
    @Test fun mapAdvancedDark() { val vm = mapViewModel(results = true); shot("map-advanced", true) { WithUiMode(UiMode.ADVANCED) { MapContent(vm) } } }
    @Test fun mapBestApLight() { val vm = mapViewModel(results = true); vm.selectLayer(LAYER_BEST); shot("map-best", false) { WithUiMode(UiMode.ADVANCED) { MapContent(vm) } } }
    @Test fun mapBestApDark() { val vm = mapViewModel(results = true); vm.selectLayer(LAYER_BEST); shot("map-best", true) { WithUiMode(UiMode.ADVANCED) { MapContent(vm) } } }
    @Test fun stepMeasureLight() { val vm = mapViewModel(); shot("step-measure", false) { MapContent(vm) } }
    @Test fun stepMeasureDark() { val vm = mapViewModel(); shot("step-measure", true) { MapContent(vm) } }
    @Test fun stepPlanLight() { val vm = planViewModel(); shot("step-plan", false) { MapContent(vm) } }
    @Test fun stepPlanDark() { val vm = planViewModel(); shot("step-plan", true) { MapContent(vm) } }
    @Test fun stepHotspotLight() { val vm = hotspotViewModel(); shot("step-hotspot", false) { MapContent(vm) } }
    @Test fun stepHotspotDark() { val vm = hotspotViewModel(); shot("step-hotspot", true) { MapContent(vm) } }

    @Test fun modelPanelLight() = shot("model", false) { ModelPanel(weakFit) }
    @Test fun modelPanelDark() = shot("model", true) { ModelPanel(weakFit) }

    private val weakFit = WallFit(
        p0 = -38.0, exponent = 3.2, dataDriven = true, rmse = 3.4, looRmse = 7.1,
        walls = listOf(
            FittedWall(Wall(2.0, 0.0, 2.0, 2.6, WallMaterial.DRYWALL), 4.5, true),
            FittedWall(Wall(4.2, 1.2, 4.2, 4.0, WallMaterial.BRICK), 8.0, false)
        )
    )

    /** The Map tab on a loaded survey, built through the real ViewModel over an in-memory database. */
    @Composable
    private fun MapContent(vm: MapViewModel) {
        val state by vm.survey.collectAsState()
        val saved by vm.savedSurveys.collectAsState()
        HeatmapScreen(vm, scan, state, saved) {}
    }

    private fun planViewModel(): MapViewModel = bareViewModel().also { it.setPlan(PlanScreenshotTest().twoRooms().plan) }

    private fun hotspotViewModel(): MapViewModel = planViewModel().also {
        it.confirmPlan(); it.placeHotspot(Point2(1.5, 2.0)); it.chooseHotspotNetwork(networks[0])
    }

    private fun bareViewModel(): MapViewModel {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager).setScanResults(emptyList())
        val db = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        return MapViewModel(ScanRepository(ctx, WifiScanner(ctx), db.wifiScanDao(), CoroutineScope(SupervisorJob())), SurveyRepository(db), modelDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
    }

    private fun mapViewModel(results: Boolean = false): MapViewModel {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // Robolectric's WifiManager returns null scan results until told otherwise.
        shadowOf(ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager).setScanResults(emptyList())
        val db = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        val surveys = SurveyRepository(db)
        val scans = ScanRepository(ctx, WifiScanner(ctx), db.wifiScanDao(), CoroutineScope(SupervisorJob()))
        val hotspot = Point2(1.0, 2.0)
        val points = listOf(
            0.5 to 0.5, 1.0 to 3.5, 2.5 to 2.0, 3.0 to 0.8, 3.5 to 3.4, 4.5 to 2.0, 5.2 to 0.7, 5.4 to 3.5
        ).map { (x, y) ->
            val d = maxOf(0.5, Point2(x, y).distanceTo(hotspot))
            SurveyPoint(x, y, -35.0 - 25.0 * Math.log10(d), stdDev = if (x > 5.3) 6.0 else 1.5, sampleCount = 6,
                aps = listOf(ApReading("aa:bb:cc:00:00:02", "Neighbour", "5 GHz", (-92.0 + 8.5 * x).toInt()),
                    ApReading("aa:bb:cc:00:00:01", "HomeNet", "2.4 GHz", -40)))
        }
        val walls = listOf(Wall(2.0, 0.0, 2.0, 2.6, WallMaterial.DRYWALL), Wall(4.2, 1.2, 4.2, 4.0, WallMaterial.BRICK))
        val id = runBlocking { surveys.save(null, Plan.rectangle(6.0, 4.0).copy(walls = walls), hotspot, "HomeNet", "aa:bb:cc:00:00:01", points) }
        runBlocking { db.surveyDao().rename(id, "Living room") } // default name has the clock time in it
        return MapViewModel(scans, surveys, modelDispatcher = kotlinx.coroutines.Dispatchers.Unconfined).also { vm ->
            vm.loadSurvey(id)
            repeat(100) {
                shadowOf(Looper.getMainLooper()).idle()
                if (vm.survey.value.stage == SurveyStage.MEASURE) { if (results) vm.showResults(); return@also }
                Thread.sleep(50)
            }
            error("survey did not load")
        }
    }
}
