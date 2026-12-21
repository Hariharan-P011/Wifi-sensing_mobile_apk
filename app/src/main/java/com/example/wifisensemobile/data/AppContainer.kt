package com.example.wifisensemobile.data

import android.content.Context
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.diagnose.AndroidGatewayProbe
import com.example.wifisensemobile.diagnose.GatewayProbe
import com.example.wifisensemobile.positioning.AndroidMotionSensors
import com.example.wifisensemobile.positioning.ArSupport
import com.example.wifisensemobile.positioning.MotionSensors
import com.example.wifisensemobile.positioning.PositioningPrefs
import com.example.wifisensemobile.positioning.SharedPositioningPrefs
import com.example.wifisensemobile.scanner.WifiScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.example.wifisensemobile.mesh.MeshController
import com.example.wifisensemobile.mesh.MeshService
import com.example.wifisensemobile.mesh.NearbyTransport
import com.example.wifisensemobile.mesh.PrefsCalibrationStore

/** Manual dependency injection: one place that builds the app's long-lived objects. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val db by lazy { WifiDatabase.getInstance(appContext) }
    private val scanner by lazy { WifiScanner(appContext) }

    val scanRepository by lazy { ScanRepository(appContext, scanner, db.wifiScanDao(), scope) }
    val surveyRepository by lazy { SurveyRepository(db) }
    val uiSettings by lazy { UiSettings(appContext) }
    val diagnosisDao by lazy { db.diagnosisDao() }
    val exports by lazy { com.example.wifisensemobile.export.ExportService(appContext) }
    val gatewayProbe: GatewayProbe by lazy { AndroidGatewayProbe(scanner) }
    val positioningPrefs: PositioningPrefs by lazy { SharedPositioningPrefs(appContext) }
    val motionSensors: MotionSensors by lazy { AndroidMotionSensors(appContext) }
    val backdropFiles: BackdropFiles by lazy { PrivateBackdropFiles(appContext) }
    /** The one multi-phone session. Device id: random per install, never a hardware id. */
    val mesh by lazy {
        val prefs = appContext.getSharedPreferences("mesh", Context.MODE_PRIVATE)
        val id = prefs.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("deviceId", it).apply() }
        val version = runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName }.getOrNull() ?: "?"
        MeshController(scope, { NearbyTransport(appContext) }, android.os.SystemClock::elapsedRealtime,
            { scanRepository.connectedRssi(it) }, { scanRepository.readHotspotRssi(it)?.point }, PrefsCalibrationStore(prefs),
            id, android.os.Build.MODEL.take(40), version) { MeshService.setRunning(appContext, it) }
    }
    /** Optional cloud: Firebase in the cloud flavour when it has google-services.json, else a stub that says "not set up" / "not available" (see CloudFactory per flavour). */
    val cloud: com.example.wifisensemobile.cloud.CloudBackend by lazy { com.example.wifisensemobile.cloud.CloudFactory.create(appContext) }
    val cloudController by lazy {
        com.example.wifisensemobile.cloud.CloudController(
            cloud, com.example.wifisensemobile.cloud.KeystoreKeyVault(appContext), com.example.wifisensemobile.cloud.SharedCloudPrefs(appContext),
            com.example.wifisensemobile.cloud.RoomLocalSurveys(surveyRepository, backdropFiles, diagnosisDao), scope,
            schedule = { com.example.wifisensemobile.cloud.CloudSyncWorker.schedule(appContext, it) }
        )
    }
    val arAvailable by lazy { ArSupport.isSupported(appContext) }
}
