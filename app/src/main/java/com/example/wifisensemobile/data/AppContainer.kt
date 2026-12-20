package com.example.wifisensemobile.data

import android.content.Context
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.positioning.AndroidMotionSensors
import com.example.wifisensemobile.positioning.ArSupport
import com.example.wifisensemobile.positioning.MotionSensors
import com.example.wifisensemobile.positioning.PositioningPrefs
import com.example.wifisensemobile.positioning.SharedPositioningPrefs
import com.example.wifisensemobile.scanner.WifiScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency injection: one place that builds the app's long-lived objects. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val db by lazy { WifiDatabase.getInstance(appContext) }
    private val scanner by lazy { WifiScanner(appContext) }

    val scanRepository by lazy { ScanRepository(appContext, scanner, db.wifiScanDao(), scope) }
    val surveyRepository by lazy { SurveyRepository(db) }
    val positioningPrefs: PositioningPrefs by lazy { SharedPositioningPrefs(appContext) }
    val motionSensors: MotionSensors by lazy { AndroidMotionSensors(appContext) }
    val backdropFiles: BackdropFiles by lazy { PrivateBackdropFiles(appContext) }
    val arAvailable by lazy { ArSupport.isSupported(appContext) }
}
