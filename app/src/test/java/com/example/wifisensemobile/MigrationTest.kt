package com.example.wifisensemobile

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
        .addMigrations(WifiDatabase.MIGRATION_2_3, WifiDatabase.MIGRATION_3_4, WifiDatabase.MIGRATION_4_5, WifiDatabase.MIGRATION_5_6)
        .allowMainThreadQueries()
        .build()

    private companion object { const val DB = "migration-test.db" }
}
