package com.example.wifisensemobile.database

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

/** One surveyed room: its size, where the router stands, and which AP is being surveyed. */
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
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val floor: Int = 0,
    /** Photo backdrop (v6): file name inside the app-private plans folder, metres per image pixel, and opacity. */
    val backdropFile: String? = null,
    val backdropMPerPx: Double? = null,
    @ColumnInfo(defaultValue = "0.5") val backdropAlpha: Double = 0.5,
    /** v8, optional cloud: a random id that is the same on every phone, and the time of the last change (last write wins). */
    @ColumnInfo(defaultValue = "''") val syncId: String = "",
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    /** v9: where the photo sits (user alignment): its top-left corner in plan metres and its clockwise turn in degrees. */
    @ColumnInfo(defaultValue = "0") val backdropOffsetX: Double = 0.0,
    @ColumnInfo(defaultValue = "0") val backdropOffsetY: Double = 0.0,
    @ColumnInfo(defaultValue = "0") val backdropRotationDeg: Double = 0.0,
    /** v10: the user's answers to "Can your router be moved?" / "Can you run a cable between rooms?"; null = not asked yet. */
    val routerMovable: Boolean? = null,
    val cablePossible: Boolean? = null
)

/** v8: a deleted survey's id, kept so the deletion can reach the cloud and the user's other phones. */
@Entity(tableName = "sync_tombstones")
data class SyncTombstoneEntity(@PrimaryKey val syncId: String, val deletedAt: Long)

data class SyncRow(val id: Long, val syncId: String, val updatedAt: Long)

@Entity(tableName = "survey_points")
data class SurveyPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val surveyId: Long,
    val x: Double,
    val y: Double,
    val rssi: Double,
    val recordedAt: Long,
    // Added in v3 for later phases; null on rows saved by older versions.
    val deviceId: String? = null,
    val sessionId: String? = null,
    val bssid: String? = null,
    val band: String? = null,
    /** "connected" or "scan". */
    val source: String? = null,
    @ColumnInfo(defaultValue = "1") val sampleCount: Int = 1,
    val stdDev: Double? = null,
    val z: Double? = null
)

/** A wall drawn in the survey, in room metres. [material] is a WallMaterial name. */
@Entity(tableName = "survey_walls")
data class SurveyWallEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val surveyId: Long,
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val material: String
)

/** A room, obstacle or door of the survey's plan (v6). [kind] is ROOM, OBSTACLE or OPENING; [points] is "x,y;x,y". Free walls stay in survey_walls. */
@Entity(tableName = "plan_shapes")
data class PlanShapeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val surveyId: Long,
    val kind: String,
    val material: String,
    val points: String,
    /** v10, rooms only: what the user calls the room (null = unnamed) and whether it counts extra in the advice. */
    val name: String? = null,
    @ColumnInfo(defaultValue = "0") val important: Boolean = false
)

/** Every AP heard at one survey point (saved for scan-based readings). */
@Entity(tableName = "point_readings")
data class PointReadingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pointId: Long,
    val bssid: String,
    val ssid: String,
    val band: String,
    val rssi: Int,
    /** v7: primary channel centre and width, for the interference layer; 0 / 20 on rows saved before. */
    @ColumnInfo(defaultValue = "0") val frequencyMhz: Int = 0,
    @ColumnInfo(defaultValue = "20") val widthMhz: Int = 20
)

/** One run of the Diagnose screen (v7). [findings] is the ranked list as JSON; no BSSID is kept. */
@Entity(tableName = "diagnoses")
data class DiagnosisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    /** Optional text the user typed ("kitchen"), empty when none. */
    val label: String,
    val ssid: String,
    /** The headline finding, for the history list. */
    val summary: String,
    val findings: String,
    /** v10: the numbers behind the run, so checks can be compared and fed to the advice; null on runs saved by older versions. */
    val rssi: Double? = null,
    val band: String? = null,
    val linkMbps: Int? = null,
    val routerAvgMs: Double? = null,
    val routerLossPct: Double? = null,
    /** Android's internet check: true reachable, false not, null unknown. */
    val internetOk: Boolean? = null
)

@Dao
interface DiagnosisDao {
    @Insert suspend fun insert(row: DiagnosisEntity): Long

    @Query("SELECT * FROM diagnoses ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DiagnosisEntity>>

    @Query("SELECT * FROM diagnoses ORDER BY createdAt DESC LIMIT 1")
    suspend fun latest(): DiagnosisEntity?

    /** The newest run on the network [ssid] (runs keep no BSSID), for the advice on that network's survey. */
    @Query("SELECT * FROM diagnoses WHERE ssid = :ssid ORDER BY createdAt DESC LIMIT 1")
    fun observeLatestFor(ssid: String): Flow<DiagnosisEntity?>

    @Query("SELECT * FROM diagnoses")
    suspend fun all(): List<DiagnosisEntity>

    @Query("DELETE FROM diagnoses WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT createdAt FROM diagnoses WHERE id = :id")
    suspend fun createdAtOf(id: Long): Long?

    @Query("DELETE FROM diagnoses WHERE createdAt IN (:createdAts)")
    suspend fun deleteByCreatedAt(createdAts: List<Long>)

    /** A deleted run is remembered as a tombstone "diag:<createdAt>" (same table as surveys) so the deletion reaches the cloud. */
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTombstone(t: SyncTombstoneEntity)

    @Query("SELECT syncId FROM sync_tombstones WHERE syncId LIKE 'diag:%'")
    suspend fun deletedTombstones(): List<String>
}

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
    @Insert suspend fun insertPoint(point: SurveyPointEntity): Long
    @Insert suspend fun insertReadings(readings: List<PointReadingEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertSurvey(survey: SurveyEntity): Long

    @Query("SELECT id, syncId, updatedAt FROM surveys")
    suspend fun syncRows(): List<SyncRow>

    @Query("SELECT * FROM surveys WHERE syncId = :syncId LIMIT 1")
    suspend fun bySyncId(syncId: String): SurveyEntity?

    @Query("UPDATE surveys SET updatedAt = :t WHERE id = :id")
    suspend fun touch(id: Long, t: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTombstone(t: SyncTombstoneEntity)

    @Query("SELECT * FROM sync_tombstones")
    suspend fun tombstones(): List<SyncTombstoneEntity>

    @Query("DELETE FROM sync_tombstones WHERE syncId = :syncId")
    suspend fun deleteTombstone(syncId: String)

    @Query("DELETE FROM sync_tombstones")
    suspend fun clearTombstones()

    @Query("SELECT r.* FROM point_readings r JOIN survey_points p ON r.pointId = p.id WHERE p.surveyId = :id")
    suspend fun readings(id: Long): List<PointReadingEntity>

    @Query("DELETE FROM point_readings WHERE pointId IN (SELECT id FROM survey_points WHERE surveyId = :id)")
    suspend fun deleteReadings(id: Long)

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

    @Insert suspend fun insertWalls(walls: List<SurveyWallEntity>)

    @Query("SELECT * FROM survey_walls WHERE surveyId = :id ORDER BY id")
    suspend fun walls(id: Long): List<SurveyWallEntity>

    @Query("DELETE FROM survey_walls WHERE surveyId = :id")
    suspend fun deleteWalls(id: Long)

    @Insert suspend fun insertShapes(shapes: List<PlanShapeEntity>)

    @Query("SELECT * FROM plan_shapes WHERE surveyId = :id ORDER BY id")
    suspend fun shapes(id: Long): List<PlanShapeEntity>

    @Query("DELETE FROM plan_shapes WHERE surveyId = :id")
    suspend fun deleteShapes(id: Long)

    @Query("UPDATE surveys SET backdropFile = :file, backdropMPerPx = :mPerPx, backdropAlpha = :alpha, backdropOffsetX = :offsetX, backdropOffsetY = :offsetY, backdropRotationDeg = :rotationDeg WHERE id = :id")
    suspend fun setBackdrop(id: Long, file: String?, mPerPx: Double?, alpha: Double, offsetX: Double, offsetY: Double, rotationDeg: Double)

    @Query("UPDATE surveys SET routerMovable = :movable, cablePossible = :cable WHERE id = :id")
    suspend fun setAnswers(id: Long, movable: Boolean?, cable: Boolean?)

    @Query("UPDATE surveys SET widthM = :w, lengthM = :l WHERE id = :id")
    suspend fun setSize(id: Long, w: Double, l: Double)

    @Query("DELETE FROM survey_points WHERE surveyId = :id")
    suspend fun deletePoints(id: Long)

    @Query("DELETE FROM surveys WHERE id = :id")
    suspend fun deleteSurvey(id: Long)
}

data class PointCount(val surveyId: Long, val count: Int)

@Database(
    entities = [WifiScanEntity::class, SurveyEntity::class, SurveyPointEntity::class, SurveyWallEntity::class, PointReadingEntity::class, PlanShapeEntity::class, DiagnosisEntity::class, SyncTombstoneEntity::class],
    version = 10,
    exportSchema = true
)
abstract class WifiDatabase : RoomDatabase() {
    abstract fun wifiScanDao(): WifiScanDao
    abstract fun surveyDao(): SurveyDao
    abstract fun diagnosisDao(): DiagnosisDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE surveys ADD COLUMN floor INTEGER NOT NULL DEFAULT 0")
                for (col in listOf("deviceId TEXT", "sessionId TEXT", "bssid TEXT", "band TEXT", "source TEXT"))
                    db.execSQL("ALTER TABLE survey_points ADD COLUMN $col")
                db.execSQL("ALTER TABLE survey_points ADD COLUMN sampleCount INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE survey_points ADD COLUMN stdDev REAL")
                db.execSQL("ALTER TABLE survey_points ADD COLUMN z REAL")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `survey_walls` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`surveyId` INTEGER NOT NULL, `x1` REAL NOT NULL, `y1` REAL NOT NULL, `x2` REAL NOT NULL, " +
                        "`y2` REAL NOT NULL, `material` TEXT NOT NULL)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `point_readings` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`pointId` INTEGER NOT NULL, `bssid` TEXT NOT NULL, `ssid` TEXT NOT NULL, " +
                        "`band` TEXT NOT NULL, `rssi` INTEGER NOT NULL)"
                )
            }
        }

        /** Plan shapes and backdrop columns; every old survey becomes one rectangle room (its walls stay in survey_walls). */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `plan_shapes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`surveyId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `material` TEXT NOT NULL, `points` TEXT NOT NULL)"
                )
                db.execSQL("ALTER TABLE surveys ADD COLUMN backdropFile TEXT")
                db.execSQL("ALTER TABLE surveys ADD COLUMN backdropMPerPx REAL")
                db.execSQL("ALTER TABLE surveys ADD COLUMN backdropAlpha REAL NOT NULL DEFAULT 0.5")
                db.execSQL(
                    "INSERT INTO plan_shapes (surveyId, kind, material, points) SELECT id, 'ROOM', 'DRYWALL', " +
                        "'0.0,0.0;' || widthM || ',0.0;' || widthM || ',' || lengthM || ';0.0,' || lengthM FROM surveys"
                )
            }
        }

        /** AP channel on each reading (interference layer) and the Diagnose history table. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE point_readings ADD COLUMN frequencyMhz INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE point_readings ADD COLUMN widthMhz INTEGER NOT NULL DEFAULT 20")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `diagnoses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`label` TEXT NOT NULL, `ssid` TEXT NOT NULL, `summary` TEXT NOT NULL, `findings` TEXT NOT NULL)"
                )
            }
        }

        /** Cloud sync: every survey gets a random id and a last-changed time (its creation time until edited); deletions leave tombstones. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE surveys ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE surveys ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE surveys SET syncId = lower(hex(randomblob(16))), updatedAt = createdAt")
                db.execSQL("CREATE TABLE IF NOT EXISTS `sync_tombstones` (`syncId` TEXT NOT NULL, `deletedAt` INTEGER NOT NULL, PRIMARY KEY(`syncId`))")
            }
        }

        /** Photo alignment: offset and rotation of the backdrop (0 = the old top-left placement). */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE surveys ADD COLUMN backdropOffsetX REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE surveys ADD COLUMN backdropOffsetY REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE surveys ADD COLUMN backdropRotationDeg REAL NOT NULL DEFAULT 0")
            }
        }

        /** Room names and the important flag, the two ask-once answers, and the numbers of each Diagnose run (all nullable / default 0 for old rows). */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE plan_shapes ADD COLUMN name TEXT")
                db.execSQL("ALTER TABLE plan_shapes ADD COLUMN important INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE surveys ADD COLUMN routerMovable INTEGER")
                db.execSQL("ALTER TABLE surveys ADD COLUMN cablePossible INTEGER")
                for (col in listOf("rssi REAL", "band TEXT", "linkMbps INTEGER", "routerAvgMs REAL", "routerLossPct REAL", "internetOk INTEGER"))
                    db.execSQL("ALTER TABLE diagnoses ADD COLUMN $col")
            }
        }

        @Volatile private var instance: WifiDatabase? = null

        fun getInstance(context: Context): WifiDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WifiDatabase::class.java,
                    "wifisense_mobile.db"
                ).addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10).build().also { instance = it }
            }
    }
}
