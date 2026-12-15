package com.example.wifisensemobile.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "wifi_scans")
data class WifiScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val capabilities: String,
    val scannedAt: Long
)

/** One surveyed room: its size, where the hotspot stands, and which AP is being surveyed. */
@Entity(tableName = "surveys")
data class SurveyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val widthM: Double,
    val lengthM: Double,
    val hotspotX: Double,
    val hotspotY: Double,
    val hotspotSsid: String,
    val hotspotBssid: String,
    val createdAt: Long
)

@Entity(tableName = "survey_points")
data class SurveyPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val surveyId: Long,
    val x: Double,
    val y: Double,
    val rssi: Double,
    val recordedAt: Long
)

@Dao
interface WifiScanDao {
    @Insert suspend fun insertAll(rows: List<WifiScanEntity>)

    @Query("SELECT * FROM wifi_scans ORDER BY scannedAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<WifiScanEntity>>

    @Query("DELETE FROM wifi_scans WHERE scannedAt < :before")
    suspend fun deleteOlderThan(before: Long)
}

@Dao
interface SurveyDao {
    @Insert suspend fun insertSurvey(survey: SurveyEntity): Long
    @Insert suspend fun insertPoints(points: List<SurveyPointEntity>)

    @Query("UPDATE surveys SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("SELECT * FROM surveys ORDER BY createdAt DESC")
    fun observeSurveys(): Flow<List<SurveyEntity>>

    @Query("SELECT * FROM surveys WHERE id = :id")
    suspend fun survey(id: Long): SurveyEntity?

    @Query("SELECT * FROM survey_points WHERE surveyId = :id ORDER BY id")
    suspend fun points(id: Long): List<SurveyPointEntity>

    @Query("SELECT surveyId, COUNT(*) AS count FROM survey_points GROUP BY surveyId")
    fun observePointCounts(): Flow<List<PointCount>>

    @Query("DELETE FROM survey_points WHERE surveyId = :id")
    suspend fun deletePoints(id: Long)

    @Query("DELETE FROM surveys WHERE id = :id")
    suspend fun deleteSurvey(id: Long)
}

data class PointCount(val surveyId: Long, val count: Int)

@Database(
    entities = [WifiScanEntity::class, SurveyEntity::class, SurveyPointEntity::class],
    version = 2,
    exportSchema = false
)
abstract class WifiDatabase : RoomDatabase() {
    abstract fun wifiScanDao(): WifiScanDao
    abstract fun surveyDao(): SurveyDao

    companion object {
        @Volatile private var instance: WifiDatabase? = null

        fun getInstance(context: Context): WifiDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WifiDatabase::class.java,
                    "wifisense_mobile.db"
                ).fallbackToDestructiveMigration(true).build().also { instance = it }
            }
    }
}
