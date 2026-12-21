package com.example.wifisensemobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.data.PrivateBackdropFiles
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.plan.BackdropScale
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackdropTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    private fun pickedPhoto(w: Int, h: Int): Uri {
        val f = File(ctx.cacheDir, "picked_${w}x$h.png")
        f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }

    @Test fun importedPhotoIsCopiedIntoPrivateFilesDownscaledAndDuplicable() {
        val files = PrivateBackdropFiles(ctx)
        val name = files.importImage(pickedPhoto(3000, 1500))
        assertNotNull(name)
        val stored = File(ctx.filesDir, "plans/$name")
        assertTrue(stored.exists())
        assertTrue(stored.path.startsWith(ctx.filesDir.path))               // app-private storage only
        val b = BitmapFactory.decodeFile(stored.path)
        assertEquals(2048, b.width)                                          // longest side capped
        assertEquals(1024, b.height)
        val copy = files.duplicate(name!!)
        assertNotEquals(name, copy)
        files.delete(name)
        assertFalse(stored.exists())
        assertNotNull(files.load(copy!!))                                    // the copy lives on
    }

    @Test fun unreadablePhotoGivesNullAndPathsCannotEscape() {
        val files = PrivateBackdropFiles(ctx)
        assertNull(files.importImage(Uri.fromFile(File(ctx.cacheDir, "missing.png"))))
        val outside = File(ctx.filesDir, "secret.txt").apply { writeText("x") }
        files.delete("../secret.txt")
        assertTrue(outside.exists())                                          // only bare names inside plans/ are touched
    }

    @Test fun backupRulesExcludeTheFilesDomainWhereTheBackdropsLive() {
        val dir = File("src/main/res/xml")
        val extraction = File(dir, "data_extraction_rules.xml").readText()
        assertEquals(2, Regex("""<exclude domain="file" />""").findAll(extraction).count())     // cloud-backup and device-transfer
        assertTrue(File(dir, "backup_rules.xml").readText().contains("""<exclude domain="file" />"""))
        assertTrue(File("src/main/AndroidManifest.xml").readText().contains("""android:allowBackup="false""""))
    }

    private class FakeFiles : com.example.wifisensemobile.data.BackdropFiles {
        val deleted = mutableListOf<String>()
        override fun importImage(uri: Uri) = "bd_fake.jpg"
        override fun load(name: String): Bitmap? = null
        override fun delete(name: String) { deleted += name }
        override fun duplicate(name: String) = "copy_$name"
    }

    @Test fun alignGesturesMoveScaleAndRotateThePhotoAndSurviveSaveLoadAndReset() {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(ctx, com.example.wifisensemobile.database.WifiDatabase::class.java).allowMainThreadQueries().build()
        val scans = com.example.wifisensemobile.data.ScanRepository(ctx, com.example.wifisensemobile.scanner.WifiScanner(ctx), db.wifiScanDao(), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()))
        val repo = com.example.wifisensemobile.data.SurveyRepository(db)
        val vm = com.example.wifisensemobile.viewmodel.MapViewModel(scans, repo, backdrops = FakeFiles(), modelDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        vm.setBackdropFromUri(Uri.EMPTY)
        for (i in 1..100) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (vm.survey.value.backdrop != null) break; Thread.sleep(20) }
        vm.setAligningPhoto(true)
        assertTrue(vm.survey.value.aligningPhoto)
        vm.alignBackdrop(Point2(0.0, 0.0), 1.0, 0.0, Point2(2.0, 1.0))                  // drag
        vm.alignBackdrop(Point2(0.0, 0.0), 2.0, 15.0, Point2(0.0, 0.0))                 // pinch + twist
        val b = vm.survey.value.backdrop!!
        assertEquals(0.02, b.mPerPx!!, 1e-12); assertEquals(15.0, b.rotationDeg, 1e-9)
        assertNotEquals(0.0, b.offsetX)
        val id = kotlinx.coroutines.runBlocking { repo.save(null, Plan.rectangle(4.0, 3.0), Point2(1.0, 1.0), "Net", "aa", emptyList(), b) }
        val back = kotlinx.coroutines.runBlocking { repo.load(id) }!!.backdrop!!
        assertEquals(b.offsetX, back.offsetX, 0.0); assertEquals(b.offsetY, back.offsetY, 0.0); assertEquals(15.0, back.rotationDeg, 0.0)
        vm.resetBackdropAlign()
        val r = vm.survey.value.backdrop!!
        assertEquals(0.0, r.offsetX, 0.0); assertEquals(0.0, r.rotationDeg, 0.0); assertEquals(0.02, r.mPerPx!!, 1e-12)   // scale is kept
    }

    @Test fun scaleTapsThroughTheViewModelRescaleThePhoto() {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(ctx, com.example.wifisensemobile.database.WifiDatabase::class.java).allowMainThreadQueries().build()
        val scans = com.example.wifisensemobile.data.ScanRepository(ctx, com.example.wifisensemobile.scanner.WifiScanner(ctx), db.wifiScanDao(), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()))
        val files = FakeFiles()
        val vm = com.example.wifisensemobile.viewmodel.MapViewModel(scans, com.example.wifisensemobile.data.SurveyRepository(db), backdrops = files, modelDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        vm.setBackdropFromUri(Uri.EMPTY)
        for (i in 1..100) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (vm.survey.value.backdrop != null) break; Thread.sleep(20) }
        assertNull(vm.survey.value.backdrop!!.mPerPx)                          // picked but unscaled
        vm.startBackdropScale()
        vm.editPlan { it.tap(Point2(1.0, 1.0), 0.2).tap(Point2(3.0, 1.0), 0.2) }      // 2 m on the unscaled photo
        vm.applyBackdropScale(5.0)                                             // really 5 m
        assertEquals(0.025, vm.survey.value.backdrop!!.mPerPx!!, 1e-12)
        assertEquals(PlanTool.SELECT, vm.survey.value.editor.tool)
        vm.removeBackdrop()
        assertNull(vm.survey.value.backdrop)
        assertEquals(listOf("bd_fake.jpg"), files.deleted)                     // the private copy is removed with it
    }
}
