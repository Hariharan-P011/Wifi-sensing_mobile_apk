package com.example.wifisensemobile

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.data.ScanRepository
import com.example.wifisensemobile.data.SurveyRepository
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.heatmap.ApReading
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.QuickRoom
import com.example.wifisensemobile.plan.QuickRooms
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.SurveyStage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf
import kotlin.math.log10
import kotlin.math.max

/**
 * A flat of four named rooms (9 x 8 m) for the S4 screenshots: the router stands in the Kitchen, the Office (starred) lies behind
 * a brick wall at the far side, so it is Weak while the other rooms are fine. Readings follow a log-distance law with a wall loss
 * per room crossed (brick into the Office).
 */
object QuickMapFixture {
    const val BSSID = "aa:bb:cc:00:00:01"
    val router = Point2(8.0, 1.0)
    val rooms = listOf(
        QuickRoom("Office", 5.0, 4.0, 0.0, 4.0, important = true), QuickRoom("Living room", 5.0, 4.0, 0.0, 0.0),
        QuickRoom("Kitchen", 4.0, 4.0, 5.0, 0.0), QuickRoom("Bedroom", 4.0, 4.0, 5.0, 4.0)
    )
    val plan = QuickRooms.toPlan(rooms).let { p -> p.copy(rooms = p.rooms.mapIndexed { i, r -> if (i == 0) r.copy(material = WallMaterial.BRICK) else r }) }

    private fun truth(x: Double, y: Double): Double {
        val d = max(0.5, Point2(x, y).distanceTo(router))
        val loss = when { x < 5.0 && y >= 4.0 -> 14.0; x < 5.0 -> 4.0; x >= 5.0 && y >= 4.0 -> 4.0; else -> 0.0 }
        return -32.0 - 28.0 * log10(d) - loss
    }

    /** Where the readings were taken: the first four are enough for a map but not for a firm answer. */
    private val spots = listOf(7.0 to 2.0, 3.0 to 1.5, 2.0 to 6.0, 7.0 to 6.0, 1.0 to 0.8, 4.5 to 3.0, 3.5 to 5.5, 6.0 to 0.8, 8.5 to 7.0, 4.0 to 2.5)

    fun points(n: Int = spots.size, identical: Boolean = false): List<SurveyPoint> = spots.take(n).map { (x, y) ->
        SurveyPoint(x, y, if (identical) -58.0 else Math.round(truth(x, y)).toDouble(), 1.0, 5, "scan", BSSID, "5 GHz",
            listOf(ApReading(BSSID, "HomeNet", "5 GHz", Math.round(truth(x, y)).toInt(), 5180, 80)))
    }

    /** The Map tab on this survey, loaded from an in-memory database; at Results, or at Measure. */
    fun viewModel(readings: Int = spots.size, results: Boolean = true, identical: Boolean = false): MapViewModel {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager).setScanResults(emptyList())
        val db = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        val surveys = SurveyRepository(db)
        val scans = ScanRepository(ctx, WifiScanner(ctx), db.wifiScanDao(), CoroutineScope(SupervisorJob()))
        val id = runBlocking { surveys.save(null, plan, router, "HomeNet", BSSID, points(readings, identical), routerMovable = false) }
        runBlocking { db.surveyDao().rename(id, "Flat") }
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

    /** A fresh survey on the Plan step with the four rooms typed in. */
    fun typedRooms(): MapViewModel = StepsModeTest().viewModel().also { vm ->
        rooms.sortedBy { it.y * 10 + it.x }.forEach { vm.addQuickRoom(it.name, it.widthM, it.lengthM) }
        vm.setQuickRoomImportant(rooms.sortedBy { it.y * 10 + it.x }.indexOfFirst { it.name == "Office" }, true)
    }
}
