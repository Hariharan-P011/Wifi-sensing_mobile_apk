package com.example.wifisensemobile.data

import androidx.room.withTransaction
import com.example.wifisensemobile.database.PointReadingEntity
import com.example.wifisensemobile.database.PlanShapeEntity
import com.example.wifisensemobile.database.SurveyEntity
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

/** The photo behind the plan: private file, metres per image pixel, opacity 0..1. */
data class Backdrop(val file: String, val mPerPx: Double?, val alpha: Double)

data class LoadedSurvey(
    val name: String,
    val plan: Plan,
    val backdrop: Backdrop? = null,
    val hotspotPos: Point2,
    val hotspotSsid: String,
    val hotspotBssid: String,
    val points: List<SurveyPoint>
) {
    val room: Room get() = plan.bounds() ?: Room(1.0, 1.0)
}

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
        backdrop: Backdrop? = null
    ): Long = db.withTransaction {
        val room = plan.bounds() ?: Room(1.0, 1.0)
        val surveyId = id ?: dao.insertSurvey(
            SurveyEntity(
                name = "Room ${formatMetres(room.widthM)} x ${formatMetres(room.lengthM)} m, " +
                    SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date()),
                widthM = room.widthM, lengthM = room.lengthM, hotspotX = hotspot.x, hotspotY = hotspot.y,
                hotspotSsid = hotspotSsid, hotspotBssid = hotspotBssid, createdAt = System.currentTimeMillis()
            )
        )
        if (id != null) dao.setSize(surveyId, room.widthM, room.lengthM)
        dao.setBackdrop(surveyId, backdrop?.file, backdrop?.mPerPx, backdrop?.alpha ?: 0.5)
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
            plan.rooms.map { PlanShapeEntity(surveyId = surveyId, kind = "ROOM", material = it.material.name, points = PointsCodec.encode(it.vertices)) } +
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
            rooms = verts("ROOM").map { PlanRoom(PointsCodec.decode(it.points), WallMaterial.parse(it.material)) }.filter { it.vertices.size >= 3 },
            walls = dao.walls(id).map { Wall(it.x1, it.y1, it.x2, it.y2, WallMaterial.parse(it.material)) },
            obstacles = verts("OBSTACLE").map { Obstacle(PointsCodec.decode(it.points), WallMaterial.parse(it.material)) }.filter { it.vertices.size >= 3 },
            openings = verts("OPENING").mapNotNull { s -> PointsCodec.decode(s.points).let { if (it.size == 2) Opening(it[0], it[1]) else null } }
        ).let { if (it.rooms.isEmpty()) it.copy(rooms = Plan.rectangle(sv.widthM, sv.lengthM).rooms) else it }   // defensive: never a plan without rooms
        val readings = dao.readings(id).groupBy { it.pointId }
        return LoadedSurvey(
            sv.name, plan, sv.backdropFile?.let { Backdrop(it, sv.backdropMPerPx, sv.backdropAlpha) },
            Point2(sv.hotspotX, sv.hotspotY), sv.hotspotSsid, sv.hotspotBssid,
            dao.points(id).map {
                SurveyPoint(it.x, it.y, it.rssi, it.stdDev, it.sampleCount, it.source, it.bssid, it.band,
                    readings[it.id].orEmpty().map { r -> ApReading(r.bssid, r.ssid, r.band, r.rssi, r.frequencyMhz, r.widthMhz) }, it.z, it.deviceId, it.sessionId)
            }
        )
    }

    suspend fun delete(id: Long) = db.withTransaction { dao.deleteReadings(id); dao.deletePoints(id); dao.deleteWalls(id); dao.deleteShapes(id); dao.deleteSurvey(id) }
}
