package com.example.wifisensemobile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.database.DiagnosisEntity
import com.example.wifisensemobile.diagnose.Diagnosis
import com.example.wifisensemobile.diagnose.Finding
import com.example.wifisensemobile.export.Anonymiser
import com.example.wifisensemobile.export.ExportKind
import com.example.wifisensemobile.export.ExportOptions
import com.example.wifisensemobile.export.ExportService
import com.example.wifisensemobile.export.ReportText
import com.example.wifisensemobile.export.availableLayers
import com.example.wifisensemobile.viewmodel.LAYER_HOTSPOT
import com.example.wifisensemobile.viewmodel.LAYER_INTERFERENCE
import com.example.wifisensemobile.viewmodel.LAYER_SPEED
import com.example.wifisensemobile.viewmodel.LAYER_UNCERTAINTY
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ExportTest {
    private val diag = DiagnosisEntity(createdAt = 1_700_000_000_000, label = "kitchen", ssid = "HomeNet", summary = "Sticky roaming", findings = Diagnosis.encode(listOf(
        Finding(2, "Sticky roaming: another access point of \"HomeNet\" is 12 dB stronger", "Phones hold on to the first access point.", "Reconnect to HomeNet.")
    )))

    @Test fun reportNamesTheWeakAreaAndItsCauseAndHidesNames() {
        val s = P5Fixture.viewModel().survey.value
        val text = ReportText.sections(s, Anonymiser(true, "My flat", "salt"), diag, 0L).flatMap { listOf(it.title) + it.lines }.joinToString("\n")
        assertTrue(text, text.contains("Weakest area: around"))
        assertTrue(text, text.contains("brick wall"))                       // the cause: the wall between the AP and the weak room
        assertTrue(text.contains("Recommendations") && text.contains("Channel:"))
        assertTrue(text.contains("Latest diagnosis (kitchen)") && text.contains("\"My flat\""))
        assertFalse(text, text.contains("HomeNet") || text.contains("Neighbour") || text.contains(P5Fixture.HOTSPOT_BSSID))
        val open = ReportText.sections(s, Anonymiser(false), diag, 0L).flatMap { it.lines }.joinToString("\n")
        assertTrue(open.contains("HomeNet") && open.contains(P5Fixture.HOTSPOT_BSSID))
    }

    @Test fun mapViewModelComputesRankedAdvice() {
        val advice = P5Fixture.viewModel().survey.value.advice
        assertTrue(advice.toString(), advice.isNotEmpty() && advice.first().title.isNotBlank())
    }

    @Test fun surveyWithChannelDataOffersEveryLayer() {
        val ids = availableLayers(P5Fixture.viewModel().survey.value).map { it.first }
        assertEquals(listOf(LAYER_HOTSPOT, LAYER_UNCERTAINTY, LAYER_INTERFERENCE, LAYER_SPEED), ids)
    }

    @Test fun pngAndCsvAreCreatedAndFilesExpireAfterADay() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        var now = 1_700_000_000_000L
        val svc = ExportService(ctx) { now }
        val s = P5Fixture.viewModel().survey.value
        val opt = ExportOptions(true, "My flat", listOf(LAYER_HOTSPOT, LAYER_SPEED))
        // Robolectric's PdfDocument is a stub ("document is closed"), so the PDF itself is checked on the emulator (docs/DEVICE_CHECKS.md);
        // here a stand-in file covers the 24 h expiry.
        val pdf = File(ctx.cacheDir, "exports").apply { mkdirs() }.let { File(it, "old.pdf").apply { writeText("%PDF-stand-in") } }
        val png = runBlocking { svc.create(ExportKind.PNG, s, null, opt) }.file
        val csv = runBlocking { svc.create(ExportKind.CSV, s, null, opt) }.file
        assertEquals(listOf(0x89, 0x50, 0x4E, 0x47), png.inputStream().use { i -> List(4) { i.read() } })
        val lines = csv.readLines()
        assertEquals("x_m,y_m,z_m,rssi_dbm,stddev_db,samples,source,device,band", lines[0])
        assertEquals(1 + s.points.size, lines.size)
        assertEquals("exports", pdf.parentFile!!.name)
        assertFalse(csv.readText().contains(P5Fixture.HOTSPOT_BSSID))
        pdf.setLastModified(now - 25L * 3600 * 1000); png.setLastModified(now - 23L * 3600 * 1000)
        svc.purgeOld()
        assertFalse(pdf.exists()); assertTrue(png.exists()); assertTrue(csv.exists())
        now += 2 * 24L * 3600 * 1000; csv.setLastModified(1L)
        svc.purgeOld(); assertFalse(csv.exists())
        File(pdf.parentFile, "x").delete()
    }
}
