package com.example.wifisensemobile

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.database.DiagnosisEntity
import com.example.wifisensemobile.database.PointReadingEntity
import com.example.wifisensemobile.database.SurveyWallEntity
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanRoom
import com.example.wifisensemobile.plan.PointsCodec
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Builds a real v2 database from the exported schema (app/schemas/.../2.json), fills it with a
 * survey, then opens it with the production (latest) Room database. Room validates the migrated
 * schema against the entities on open, so a wrong migration fails here.
 * (MigrationTestHelper is not used: in Room 2.8.3 it fails under Robolectric with a db-name mismatch.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {
    @Test
    fun v2SurveySurvivesMigrationToLatest() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        createDb(ctx, 2).apply {
            execSQL("INSERT INTO surveys (id,name,widthM,lengthM,hotspotX,hotspotY,hotspotSsid,hotspotBssid,createdAt) VALUES (1,'Lab',5.0,4.0,1.0,2.0,'Net','aa:bb:cc:dd:ee:ff',1000)")
            execSQL("INSERT INTO survey_points (id,surveyId,x,y,rssi,recordedAt) VALUES (1,1,0.5,0.5,-55.0,1001)")
            version = 2
            close()
        }

        val db = openLatest(ctx)
        try {
            val dao = db.surveyDao()
            runBlocking {
                val survey = dao.survey(1)
                assertNotNull(survey)
                assertEquals("Lab", survey!!.name)
                assertEquals(0, survey.floor)
                val pts = dao.points(1)
                assertEquals(1, pts.size)
                assertEquals(-55.0, pts[0].rssi, 0.0)
                assertEquals(1, pts[0].sampleCount)
                assertNull(pts[0].deviceId)
                assertNull(pts[0].stdDev)
                assertNull(pts[0].source)
                // v4: the walls table exists and is empty for old surveys; new walls can be stored
                assertEquals(0, dao.walls(1).size)
                dao.insertWalls(listOf(SurveyWallEntity(surveyId = 1, x1 = 0.0, y1 = 1.0, x2 = 2.0, y2 = 1.0, material = "BRICK")))
                assertEquals("BRICK", dao.walls(1).single().material)
                // v5: per-point AP readings
                assertEquals(0, dao.readings(1).size)
                dao.insertReadings(listOf(PointReadingEntity(pointId = 1, bssid = "11:22", ssid = "Other", band = "5 GHz", rssi = -70)))
                assertEquals(-70, dao.readings(1).single().rssi)
                // v6: the old survey became one rectangle room from its width and length; no backdrop
                val room = dao.shapes(1).single()
                assertEquals("ROOM", room.kind)
                assertEquals(Geometry.rect(Point2(0.0, 0.0), Point2(5.0, 4.0)), PointsCodec.decode(room.points))
                assertNull(survey.backdropFile)
                assertEquals(0.5, survey.backdropAlpha, 0.0)
                // v7: readings carry the AP channel (old ones say unknown), and the Diagnose history works
                assertEquals(0, dao.readings(1).single().frequencyMhz)
                assertEquals(20, dao.readings(1).single().widthMhz)
                val dx = db.diagnosisDao()
                dx.insert(DiagnosisEntity(createdAt = 5L, label = "kitchen", ssid = "Net", summary = "Weak signal", findings = "[]"))
                assertEquals("kitchen", dx.latest()!!.label)
            }
        } finally {
            db.close()
        }
    }

    /** A v5 survey with a saved wall: the migration keeps the wall and adds the room. */
    @Test
    fun v5SurveyKeepsItsWallsAndGetsARectangleRoom() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        createDb(ctx, 5).apply {
            execSQL("INSERT INTO surveys (id,name,widthM,lengthM,hotspotX,hotspotY,hotspotSsid,hotspotBssid,createdAt,floor) VALUES (7,'Flat',6.5,3.0,1.0,2.0,'Net','aa:bb:cc:dd:ee:ff',1000,0)")
            execSQL("INSERT INTO survey_walls (surveyId,x1,y1,x2,y2,material) VALUES (7,3.0,0.0,3.0,2.0,'CONCRETE')")
            version = 5
            close()
        }
        val db = openLatest(ctx)
        try {
            runBlocking {
                val dao = db.surveyDao()
                val plan = Plan(
                    rooms = dao.shapes(7).filter { it.kind == "ROOM" }.map { PlanRoom(PointsCodec.decode(it.points)) },
                    walls = dao.walls(7).map { Wall(it.x1, it.y1, it.x2, it.y2, WallMaterial.parse(it.material)) }
                )
                assertEquals(1, plan.rooms.size)
                assertEquals(6.5 * 3.0, Geometry.polygonArea(plan.rooms[0].vertices), 1e-9)
                assertEquals(WallMaterial.CONCRETE, plan.walls.single().material)
                assertEquals(4 + 1, plan.derivedWalls().size)
            }
        } finally {
            db.close()
        }
    }

    /** A v6 reading saved before the channel columns existed keeps its values and reads as "channel unknown". */
    @Test
    fun v6ReadingsGetUnknownChannelAndTheHistoryTableExists() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        createDb(ctx, 6).apply {
            execSQL("INSERT INTO surveys (id,name,widthM,lengthM,hotspotX,hotspotY,hotspotSsid,hotspotBssid,createdAt,floor,backdropAlpha) VALUES (3,'Old',4.0,3.0,1.0,1.0,'Net','aa:bb:cc:dd:ee:ff',1000,0,0.5)")
            execSQL("INSERT INTO survey_points (id,surveyId,x,y,rssi,recordedAt,sampleCount) VALUES (9,3,1.0,1.0,-50.0,1000,1)")
            execSQL("INSERT INTO point_readings (pointId,bssid,ssid,band,rssi) VALUES (9,'11:22:33:44:55:66','Other','2.4 GHz',-61)")
            version = 6
            close()
        }
        val db = openLatest(ctx)
        try {
            runBlocking {
                val r = db.surveyDao().readings(3).single()
                assertEquals(-61, r.rssi); assertEquals(0, r.frequencyMhz); assertEquals(20, r.widthMhz)
                assertNull(db.diagnosisDao().latest())
            }
        } finally { db.close() }
    }

    /** v7 surveys get a random sync id and updatedAt = createdAt; tombstones work. */
    @Test
    fun v7SurveysGetSyncIdsAndTombstonesWork() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        createDb(ctx, 7).apply {
            execSQL("INSERT INTO surveys (id,name,widthM,lengthM,hotspotX,hotspotY,hotspotSsid,hotspotBssid,createdAt,floor,backdropAlpha) VALUES (1,'A',4.0,3.0,1.0,1.0,'Net','aa',1111,0,0.5)")
            execSQL("INSERT INTO surveys (id,name,widthM,lengthM,hotspotX,hotspotY,hotspotSsid,hotspotBssid,createdAt,floor,backdropAlpha) VALUES (2,'B',4.0,3.0,1.0,1.0,'Net','aa',2222,0,0.5)")
            version = 7
            close()
        }
        val db = openLatest(ctx)
        try {
            runBlocking {
                val dao = db.surveyDao()
                val rows = dao.syncRows()
                assertEquals(2, rows.size)
                assertEquals(32, rows[0].syncId.length)
                assertEquals(2, rows.map { it.syncId }.toSet().size)
                assertEquals(1111L, rows.first { it.id == 1L }.updatedAt)
                dao.insertTombstone(com.example.wifisensemobile.database.SyncTombstoneEntity("x", 5))
                assertEquals(5L, dao.tombstones().single().deletedAt)
            }
        } finally { db.close() }
    }

    /** v8 photo placement: existing surveys keep the old top-left placement (offset 0, rotation 0) and a new placement round-trips. */
    @Test
    fun v8SurveysGetNeutralPhotoPlacementAndPlacementIsStored() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        createDb(ctx, 8).apply {
            execSQL("INSERT INTO surveys (id,name,widthM,lengthM,hotspotX,hotspotY,hotspotSsid,hotspotBssid,createdAt,floor,backdropFile,backdropMPerPx,backdropAlpha,syncId,updatedAt) VALUES (1,'A',4.0,3.0,1.0,1.0,'Net','aa',1111,0,'p.jpg',0.02,0.5,'s1',1111)")
            version = 8
            close()
        }
        val db = openLatest(ctx)
        try {
            runBlocking {
                val dao = db.surveyDao()
                val s = dao.survey(1)!!
                assertEquals(0.0, s.backdropOffsetX, 0.0); assertEquals(0.0, s.backdropOffsetY, 0.0); assertEquals(0.0, s.backdropRotationDeg, 0.0)
                assertEquals("p.jpg", s.backdropFile); assertEquals(0.02, s.backdropMPerPx!!, 0.0)
                dao.setBackdrop(1, "p.jpg", 0.03, 0.5, 1.5, -2.0, 30.0)
                val t = dao.survey(1)!!
                assertEquals(1.5, t.backdropOffsetX, 0.0); assertEquals(-2.0, t.backdropOffsetY, 0.0); assertEquals(30.0, t.backdropRotationDeg, 0.0)
            }
        } finally { db.close() }
    }

    /** v9 -> v10: rooms get a null name and are not important, surveys have no answers yet, old Diagnose runs have no numbers; all can be set and read back. */
    @Test
    fun v9GainsRoomNamesAnswersAndDiagnoseNumbers() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        createDb(ctx, 9).apply {
            execSQL("INSERT INTO surveys (id,name,widthM,lengthM,hotspotX,hotspotY,hotspotSsid,hotspotBssid,createdAt,floor,backdropAlpha,syncId,updatedAt,backdropOffsetX,backdropOffsetY,backdropRotationDeg) VALUES (1,'Flat',5.0,4.0,1.0,2.0,'Net','aa:bb:cc:dd:ee:ff',1000,0,0.5,'abc',1000,0,0,0)")
            execSQL("INSERT INTO plan_shapes (id,surveyId,kind,material,points) VALUES (1,1,'ROOM','DRYWALL','0.0,0.0;5.0,0.0;5.0,4.0;0.0,4.0')")
            execSQL("INSERT INTO diagnoses (id,createdAt,label,ssid,summary,findings) VALUES (1,5,'kitchen','Net','Weak signal','[]')")
            version = 9
            close()
        }
        val db = openLatest(ctx)
        try {
            runBlocking {
                val dao = db.surveyDao()
                val room = dao.shapes(1).single()
                assertNull(room.name); assertEquals(false, room.important)
                val sv = dao.survey(1)!!
                assertNull(sv.routerMovable); assertNull(sv.cablePossible)
                dao.setAnswers(1, true, false)
                assertEquals(true, dao.survey(1)!!.routerMovable); assertEquals(false, dao.survey(1)!!.cablePossible)
                val old = db.diagnosisDao().latest()!!
                assertEquals("kitchen", old.label); assertNull(old.rssi); assertNull(old.internetOk)
                db.diagnosisDao().insert(DiagnosisEntity(createdAt = 9L, label = "office", ssid = "Net", summary = "OK", findings = "[]", rssi = -61.0, band = "5 GHz", linkMbps = 300, routerAvgMs = 4.0, routerLossPct = 0.0, internetOk = false))
                val now = db.diagnosisDao().latest()!!
                assertEquals(-61.0, now.rssi!!, 0.0); assertEquals(false, now.internetOk)
            }
        } finally { db.close() }
    }

    /** A room's name and star, and the two answers, survive a save and a load through the repository (every reading re-saves the plan). */
    @Test
    fun roomNamesAndAnswersSurviveSaveAndLoad() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repo = com.example.wifisensemobile.data.SurveyRepository(db)
            val plan = Plan(rooms = Plan.rectangle(5.0, 4.0).rooms.map { it.copy(name = "Office", important = true) })
            val id = runBlocking { repo.save(null, plan, Point2(1.0, 1.0), "Net", "aa:bb:cc:dd:ee:ff", emptyList(), null, true, null) }
            val back = runBlocking { repo.load(id)!! }
            assertEquals("Office", back.plan.rooms.single().name); assertEquals(true, back.plan.rooms.single().important)
            assertEquals(true, back.routerMovable); assertNull(back.cablePossible)
        } finally { db.close() }
    }

    /** Builds a database of the exported schema [version] (createSql of every entity), ready to be opened by Room. */
    private fun createDb(ctx: Context, version: Int): SQLiteDatabase {
        val dbFile = ctx.getDatabasePath(DB)
        dbFile.parentFile!!.mkdirs()
        dbFile.delete()
        val schema = JSONObject(File("schemas/com.example.wifisensemobile.database.WifiDatabase/$version.json").readText()).getJSONObject("database")
        return SQLiteDatabase.openOrCreateDatabase(dbFile, null).apply {
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                execSQL(e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) execSQL(setup.getString(i))
        }
    }

    private fun openLatest(ctx: Context) = Room.databaseBuilder(ctx, WifiDatabase::class.java, DB)
        .addMigrations(WifiDatabase.MIGRATION_2_3, WifiDatabase.MIGRATION_3_4, WifiDatabase.MIGRATION_4_5, WifiDatabase.MIGRATION_5_6, WifiDatabase.MIGRATION_6_7, WifiDatabase.MIGRATION_7_8, WifiDatabase.MIGRATION_8_9, WifiDatabase.MIGRATION_9_10)
        .allowMainThreadQueries()
        .build()

    private companion object { const val DB = "migration-test.db" }
}
