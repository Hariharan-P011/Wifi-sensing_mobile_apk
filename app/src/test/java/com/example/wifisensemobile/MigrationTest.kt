package com.example.wifisensemobile

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.database.PointReadingEntity
import com.example.wifisensemobile.database.SurveyWallEntity
import com.example.wifisensemobile.database.WifiDatabase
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
        val dbFile = ctx.getDatabasePath(DB)
        dbFile.parentFile!!.mkdirs()

        val schema = JSONObject(File("schemas/com.example.wifisensemobile.database.WifiDatabase/2.json").readText())
            .getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).apply {
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                execSQL(e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) execSQL(setup.getString(i))
            execSQL("INSERT INTO surveys (id,name,widthM,lengthM,hotspotX,hotspotY,hotspotSsid,hotspotBssid,createdAt) VALUES (1,'Lab',5.0,4.0,1.0,2.0,'Net','aa:bb:cc:dd:ee:ff',1000)")
            execSQL("INSERT INTO survey_points (id,surveyId,x,y,rssi,recordedAt) VALUES (1,1,0.5,0.5,-55.0,1001)")
            version = 2
            close()
        }

        val db = Room.databaseBuilder(ctx, WifiDatabase::class.java, DB)
            .addMigrations(WifiDatabase.MIGRATION_2_3, WifiDatabase.MIGRATION_3_4, WifiDatabase.MIGRATION_4_5)
            .allowMainThreadQueries()
            .build()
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
            }
        } finally {
            db.close()
        }
    }

    private companion object { const val DB = "migration-test.db" }
}
