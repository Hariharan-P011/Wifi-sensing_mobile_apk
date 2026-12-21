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
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.Plan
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
 * A synthetic two-room survey for Phase 5 tests: 10 x 5 m, a brick wall at x = 5 with a gap-free span, the hotspot (2.4 GHz,
 * channel 6) at the left, neighbours on channels 6 and 11 and a 5 GHz AP, readings at three heights. The truth is a
 * log-distance field with 10 dB lost behind the brick wall.
 */
object P5Fixture {
    const val HOTSPOT_BSSID = "aa:bb:cc:00:00:01"
    val hotspot = Point2(1.5, 2.5)
    val plan: Plan = Plan.rectangle(10.0, 5.0).copy(walls = listOf(Wall(5.0, 0.0, 5.0, 5.0, WallMaterial.BRICK)))

    private fun truth(p: Point2, from: Point2, p0: Double, wall: Boolean) =
        p0 - 28.0 * log10(max(0.5, p.distanceTo(from))) - (if (wall && ((p.x > 5.0) != (from.x > 5.0))) 10.0 else 0.0)

    val points: List<SurveyPoint> = listOf(
        0.6 to 0.6, 0.8 to 4.2, 2.5 to 2.0, 3.2 to 4.0, 3.8 to 0.8, 4.6 to 2.6, 5.6 to 0.7, 5.8 to 4.3, 6.8 to 2.4, 7.6 to 1.0, 8.4 to 3.9, 9.4 to 2.5
    ).mapIndexed { i, (x, y) ->
        val at = Point2(x, y)
        val neighbour = Point2(3.0, 0.2); val far5 = Point2(1.5, 2.5)
        SurveyPoint(x, y, Math.round(truth(at, hotspot, -32.0, true) + (i % 3 - 1) * 0.7).toDouble(), 1.2, 5, "scan", HOTSPOT_BSSID, "2.4 GHz",
            aps = listOf(
                ApReading(HOTSPOT_BSSID, "HomeNet", "2.4 GHz", Math.round(truth(at, hotspot, -32.0, true)).toInt(), 2437, 20),
                ApReading("aa:bb:cc:00:00:02", "Neighbour_2G", "2.4 GHz", Math.round(truth(at, neighbour, -35.0, true)).toInt(), 2437, 20),
                ApReading("aa:bb:cc:00:00:03", "Cafe Guest", "2.4 GHz", Math.round(truth(at, Point2(9.5, 0.2), -38.0, false)).toInt(), 2462, 20),
                ApReading("aa:bb:cc:00:00:04", "HomeNet_5G", "5 GHz", Math.round(truth(at, far5, -36.0, true) - 8).toInt(), 5180, 80)
            ), z = listOf(0.3, 1.0, 1.7)[i % 3])
    }

    /** A Map-tab ViewModel on the saved survey, at Results (or Measure). */
    fun viewModel(results: Boolean = true): MapViewModel {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager).setScanResults(emptyList())
        val db = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        val surveys = SurveyRepository(db)
        val scans = ScanRepository(ctx, WifiScanner(ctx), db.wifiScanDao(), CoroutineScope(SupervisorJob()))
        val id = runBlocking { surveys.save(null, plan, hotspot, "HomeNet", HOTSPOT_BSSID, points) }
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
}
