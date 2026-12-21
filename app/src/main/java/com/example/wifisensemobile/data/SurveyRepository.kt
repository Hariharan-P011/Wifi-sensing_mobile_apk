package com.example.wifisensemobile.data

import androidx.room.withTransaction
import com.example.wifisensemobile.database.PointReadingEntity
import com.example.wifisensemobile.database.PlanShapeEntity
import com.example.wifisensemobile.database.SurveyEntity
import com.example.wifisensemobile.database.SyncTombstoneEntity
import com.example.wifisensemobile.cloud.*
import com.example.wifisensemobile.plan.BackdropPose
import com.example.wifisensemobile.plan.BackdropScale
import com.example.wifisensemobile.plan.Obstacle
import com.example.wifisensemobile.plan.Opening
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanRoom
import com.example.wifisensemobile.plan.PointsCodec
import com.example.wifisensemobile.database.SurveyPointEntity
import com.example.wifisensemobile.database.SurveyWallEntity
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.heatmap.ApReading
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedSurvey(val id: Long, val name: String, val widthM: Double, val lengthM: Double, val points: Int)

/** The photo behind the plan: private file, metres per image pixel, opacity 0..1, and where it sits ([pose] offset and rotation). */
data class Backdrop(val file: String, val mPerPx: Double?, val alpha: Double, val offsetX: Double = 0.0, val offsetY: Double = 0.0, val rotationDeg: Double = 0.0) {
    fun pose() = BackdropPose(Point2(offsetX, offsetY), rotationDeg, mPerPx ?: BackdropScale.DEFAULT_M_PER_PX)
}

data class LoadedSurvey(
    val name: String,
    val plan: Plan,
    val backdrop: Backdrop? = null,
    val hotspotPos: Point2,
    val hotspotSsid: String,
    val hotspotBssid: String,
    val points: List<SurveyPoint>,
    /** The ask-once answers; null = not asked. */
    val routerMovable: Boolean? = null,
    val cablePossible: Boolean? = null
) {
    val room: Room get() = plan.bounds() ?: Room(1.0, 1.0)
}

private fun newSyncId() = java.util.UUID.randomUUID().toString().replace("-", "")

fun formatMetres(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v)

/** Saved room surveys, over the Room DAO. */
class SurveyRepository(private val db: WifiDatabase) {
    private val dao = db.surveyDao()

    val saved: Flow<List<SavedSurvey>> = combine(dao.observeSurveys(), dao.observePointCounts()) { surveys, counts ->
        val byId = counts.associate { it.surveyId to it.count }
        surveys.map { SavedSurvey(it.id, it.name, it.widthM, it.lengthM, byId[it.id] ?: 0) }
    }

    /** Inserts the survey (when [id] is null) or replaces the points of an existing one. Returns its id. */
    suspend fun save(
        id: Long?, plan: Plan, hotspot: Point2, hotspotSsid: String, hotspotBssid: String, points: List<SurveyPoint>,
        backdrop: Backdrop? = null, routerMovable: Boolean? = null, cablePossible: Boolean? = null
    ): Long = db.withTransaction {
        val room = plan.bounds() ?: Room(1.0, 1.0)
        val existing = id?.takeIf { dao.survey(it) != null }       // a survey deleted meanwhile (e.g. by sync) is saved as a new one, not as orphan rows
        val surveyId = existing ?: dao.insertSurvey(
            SurveyEntity(
                name = "Room ${formatMetres(room.widthM)} x ${formatMetres(room.lengthM)} m, " +
                    SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date()),
                widthM = room.widthM, lengthM = room.lengthM, hotspotX = hotspot.x, hotspotY = hotspot.y,
                hotspotSsid = hotspotSsid, hotspotBssid = hotspotBssid, createdAt = System.currentTimeMillis(),
                syncId = newSyncId(), updatedAt = System.currentTimeMillis()
            )
        )
        if (existing != null) { dao.setSize(surveyId, room.widthM, room.lengthM); dao.touch(surveyId, System.currentTimeMillis()) }
        dao.setAnswers(surveyId, routerMovable, cablePossible)
        dao.setBackdrop(surveyId, backdrop?.file, backdrop?.mPerPx, backdrop?.alpha ?: 0.5, backdrop?.offsetX ?: 0.0, backdrop?.offsetY ?: 0.0, backdrop?.rotationDeg ?: 0.0)
        dao.deleteReadings(surveyId)
        dao.deletePoints(surveyId)
        for (it in points) {
            val pointId = dao.insertPoint(SurveyPointEntity(
                surveyId = surveyId, x = it.x, y = it.y, rssi = it.rssi, recordedAt = System.currentTimeMillis(),
                bssid = it.bssid, band = it.band, source = it.source, sampleCount = it.sampleCount, stdDev = it.stdDev, z = it.z, deviceId = it.deviceId, sessionId = it.sessionId
            ))
            if (it.aps.isNotEmpty()) dao.insertReadings(it.aps.map { a -> PointReadingEntity(pointId = pointId, bssid = a.bssid, ssid = a.ssid, band = a.band, rssi = a.rssi, frequencyMhz = a.frequencyMhz, widthMhz = a.widthMhz) })
        }
        dao.deleteShapes(surveyId)
        dao.insertShapes(
            plan.rooms.map { PlanShapeEntity(surveyId = surveyId, kind = "ROOM", material = it.material.name, points = PointsCodec.encode(it.vertices), name = it.name, important = it.important) } +
                plan.obstacles.map { PlanShapeEntity(surveyId = surveyId, kind = "OBSTACLE", material = it.material.name, points = PointsCodec.encode(it.vertices)) } +
                plan.openings.map { PlanShapeEntity(surveyId = surveyId, kind = "OPENING", material = "", points = PointsCodec.encode(listOf(it.a, it.b))) }
        )
        dao.deleteWalls(surveyId)
        dao.insertWalls(plan.walls.map { SurveyWallEntity(surveyId = surveyId, x1 = it.x1, y1 = it.y1, x2 = it.x2, y2 = it.y2, material = it.material.name) })
        surveyId
    }

    suspend fun load(id: Long): LoadedSurvey? {
        val sv = dao.survey(id) ?: return null
        val shapes = dao.shapes(id)
        fun verts(kind: String) = shapes.filter { it.kind == kind }
        val plan = Plan(
            rooms = verts("ROOM").map { PlanRoom(PointsCodec.decode(it.points), WallMaterial.parse(it.material), it.name, it.important) }.filter { it.vertices.size >= 3 },
            walls = dao.walls(id).map { Wall(it.x1, it.y1, it.x2, it.y2, WallMaterial.parse(it.material)) },
            obstacles = verts("OBSTACLE").map { Obstacle(PointsCodec.decode(it.points), WallMaterial.parse(it.material)) }.filter { it.vertices.size >= 3 },
            openings = verts("OPENING").mapNotNull { s -> PointsCodec.decode(s.points).let { if (it.size == 2) Opening(it[0], it[1]) else null } }
        ).let { if (it.rooms.isEmpty()) it.copy(rooms = Plan.rectangle(sv.widthM, sv.lengthM).rooms) else it }   // defensive: never a plan without rooms
        val readings = dao.readings(id).groupBy { it.pointId }
        return LoadedSurvey(
            sv.name, plan, sv.backdropFile?.let { Backdrop(it, sv.backdropMPerPx, sv.backdropAlpha, sv.backdropOffsetX, sv.backdropOffsetY, sv.backdropRotationDeg) },
            Point2(sv.hotspotX, sv.hotspotY), sv.hotspotSsid, sv.hotspotBssid,
            dao.points(id).map {
                SurveyPoint(it.x, it.y, it.rssi, it.stdDev, it.sampleCount, it.source, it.bssid, it.band,
                    readings[it.id].orEmpty().map { r -> ApReading(r.bssid, r.ssid, r.band, r.rssi, r.frequencyMhz, r.widthMhz) }, it.z, it.deviceId, it.sessionId)
            },
            sv.routerMovable, sv.cablePossible
        )
    }

    suspend fun delete(id: Long) = db.withTransaction {
        dao.survey(id)?.takeIf { it.syncId.isNotEmpty() }?.let { dao.insertTombstone(SyncTombstoneEntity(it.syncId, System.currentTimeMillis())) }   // lets the cloud tell the other phones
        dao.deleteReadings(id); dao.deletePoints(id); dao.deleteWalls(id); dao.deleteShapes(id); dao.deleteSurvey(id)
    }

    suspend fun syncIdOf(id: Long): String? = dao.survey(id)?.syncId?.takeIf { it.isNotEmpty() }

    // ---- cloud sync (see cloud/RoomLocalSurveys) ----

    suspend fun syncEntries(): List<LocalEntry> = dao.syncRows().map { LocalEntry(it.syncId, it.updatedAt, false) } + dao.tombstones().filterNot { it.syncId.startsWith("diag:") }.map { LocalEntry(it.syncId, it.deletedAt, true) }

    /** The survey as a bundle, without the photo (the caller adds it) and with its backdrop file name for that. */
    suspend fun exportBundle(syncId: String): Pair<SurveyBundle, String?>? {
        val sv = dao.bySyncId(syncId) ?: return null
        val readings = dao.readings(sv.id).groupBy { it.pointId }
        val bundle = SurveyBundle(
            syncId = sv.syncId, updatedAt = sv.updatedAt, name = sv.name, widthM = sv.widthM, lengthM = sv.lengthM,
            hotspotX = sv.hotspotX, hotspotY = sv.hotspotY, hotspotSsid = sv.hotspotSsid, hotspotBssid = sv.hotspotBssid,
            createdAt = sv.createdAt, floor = sv.floor, backdropMPerPx = sv.backdropMPerPx, backdropAlpha = sv.backdropAlpha,
            backdropOffsetX = sv.backdropOffsetX, backdropOffsetY = sv.backdropOffsetY, backdropRotationDeg = sv.backdropRotationDeg,
            shapes = dao.shapes(sv.id).map { BundleShape(it.kind, it.material, it.points, it.name, it.important) },
            walls = dao.walls(sv.id).map { BundleWall(it.x1, it.y1, it.x2, it.y2, it.material) },
            points = dao.points(sv.id).map { p ->
                BundlePoint(p.x, p.y, p.rssi, p.recordedAt, p.deviceId, p.sessionId, p.bssid, p.band, p.source, p.sampleCount, p.stdDev, p.z,
                    readings[p.id].orEmpty().map { BundleReading(it.bssid, it.ssid, it.band, it.rssi, it.frequencyMhz, it.widthMhz) })
            },
            routerMovable = sv.routerMovable, cablePossible = sv.cablePossible
        )
        return bundle to sv.backdropFile
    }

    /**
     * Inserts or replaces the survey with this syncId, keeping the bundle's updatedAt. [backdropFile] is the already-stored new photo;
     * when null the survey keeps its existing photo. Returns the photo file that was replaced (the caller deletes it), if any.
     * shortcut: a photo removed on one phone is not removed on the others; upgrade with an explicit "no photo" flag in the bundle.
     */
    suspend fun importBundle(b: SurveyBundle, backdropFile: String?): String? = db.withTransaction {
        val old = dao.bySyncId(b.syncId)
        val file = backdropFile ?: old?.backdropFile
        val id = dao.upsertSurvey(SurveyEntity(
            id = old?.id ?: 0, name = b.name, widthM = b.widthM, lengthM = b.lengthM, hotspotX = b.hotspotX, hotspotY = b.hotspotY,
            hotspotSsid = b.hotspotSsid, hotspotBssid = b.hotspotBssid, createdAt = b.createdAt, floor = b.floor,
            backdropFile = file, backdropMPerPx = b.backdropMPerPx, backdropAlpha = b.backdropAlpha,
            backdropOffsetX = b.backdropOffsetX, backdropOffsetY = b.backdropOffsetY, backdropRotationDeg = b.backdropRotationDeg, syncId = b.syncId, updatedAt = b.updatedAt,
            routerMovable = b.routerMovable ?: old?.routerMovable, cablePossible = b.cablePossible ?: old?.cablePossible      // an older bundle carries no answers: keep this phone's
        ))   // REPLACE keeps the old row id
        dao.deleteReadings(id); dao.deletePoints(id); dao.deleteWalls(id); dao.deleteShapes(id)
        dao.insertShapes(b.shapes.map { PlanShapeEntity(surveyId = id, kind = it.kind, material = it.material, points = it.points, name = it.name?.trim()?.take(40)?.ifBlank { null }, important = it.important) })
        dao.insertWalls(b.walls.map { SurveyWallEntity(surveyId = id, x1 = it.x1, y1 = it.y1, x2 = it.x2, y2 = it.y2, material = it.material) })
        for (p in b.points) {
            val pid = dao.insertPoint(SurveyPointEntity(surveyId = id, x = p.x, y = p.y, rssi = p.rssi, recordedAt = p.recordedAt, deviceId = p.deviceId, sessionId = p.sessionId,
                bssid = p.bssid, band = p.band, source = p.source, sampleCount = p.sampleCount, stdDev = p.stdDev, z = p.z))
            if (p.readings.isNotEmpty()) dao.insertReadings(p.readings.map { PointReadingEntity(pointId = pid, bssid = it.bssid, ssid = it.ssid, band = it.band, rssi = it.rssi, frequencyMhz = it.frequencyMhz, widthMhz = it.widthMhz) })
        }
        dao.deleteTombstone(b.syncId)
        old?.backdropFile?.takeIf { backdropFile != null && it != backdropFile }
    }

    /** Removes a survey because another phone deleted it; no tombstone (the cloud already has one). */
    suspend fun deleteFromCloud(syncId: String): String? = db.withTransaction {
        val sv = dao.bySyncId(syncId) ?: return@withTransaction null
        dao.deleteReadings(sv.id); dao.deletePoints(sv.id); dao.deleteWalls(sv.id); dao.deleteShapes(sv.id); dao.deleteSurvey(sv.id)
        sv.backdropFile
    }
}
