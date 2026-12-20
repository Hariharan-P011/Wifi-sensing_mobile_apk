package com.example.wifisensemobile.mesh

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.Obstacle
import com.example.wifisensemobile.plan.Opening
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanRoom
import kotlinx.serialization.Serializable

/** Wire protocol version. A message with any other version is dropped. */
const val PROTOCOL_VERSION = 1

@Serializable enum class Role { ANCHOR, ROAMER }

/** Every message between phones. Plain interface: the wire type is the one-byte tag in [Codec], so size caps apply before parsing. */
sealed interface Msg

@Serializable data class JoinRequest(val deviceId: String, val model: String, val appVersion: String) : Msg
@Serializable data class JoinAccepted(
    val sessionId: String, val role: Role, val plan: PlanDto, val hotspotX: Double, val hotspotY: Double,
    val bssid: String, val ssid: String, val hostTimeMs: Long
) : Msg
@Serializable data class Reject(val reason: String) : Msg
@Serializable data class ClockPing(val id: Int, val t0: Long) : Msg
@Serializable data class ClockPong(val id: Int, val t0: Long, val hostTimeMs: Long) : Msg
@Serializable data class CalibrationStart(val startHostTimeMs: Long, val durationMs: Long) : Msg
@Serializable data class CalSample(val hostTimeMs: Long, val rssi: Double)
@Serializable data class CalibrationReport(val deviceId: String, val model: String, val samples: List<CalSample>) : Msg
@Serializable data class Sample(
    val id: String, val deviceId: String, val seq: Long, val hostTimeMs: Long,
    val x: Double, val y: Double, val z: Double? = null,
    val bssid: String, val band: String, val rssiMedian: Double, val stdDev: Double, val sampleCount: Int, val source: String
) : Msg
@Serializable data class Ack(val ids: List<String>) : Msg
@Serializable data class RoleChange(val role: Role) : Msg
@Serializable data class GoHere(val x: Double, val y: Double) : Msg
/** Coarse map for helpers: one byte per cell, rssi + 120 (0..120), 255 = no value; base64 in [data]. */
@Serializable data class MapPreview(val cols: Int, val rows: Int, val cellM: Double, val data: String) : Msg
@Serializable data class Leave(val reason: String = "") : Msg

/** The plan as sent to helpers: flat x,y,x,y lists in metres. */
@Serializable data class ShapeDto(val pts: List<Double>, val material: String)
@Serializable data class WallDto(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val material: String)
@Serializable data class PlanDto(
    val rooms: List<ShapeDto>, val walls: List<WallDto>, val obstacles: List<ShapeDto>, val openings: List<List<Double>>
) {
    fun toPlan(): Plan {
        fun pts(f: List<Double>) = f.chunked(2).map { Point2(it[0], it[1]) }
        return Plan(
            rooms = rooms.map { PlanRoom(pts(it.pts), WallMaterial.parse(it.material)) },
            walls = walls.map { Wall(it.x1, it.y1, it.x2, it.y2, WallMaterial.parse(it.material)) },
            obstacles = obstacles.map { Obstacle(pts(it.pts), WallMaterial.parse(it.material)) },
            openings = openings.map { Opening(Point2(it[0], it[1]), Point2(it[2], it[3])) }
        )
    }

    companion object {
        fun of(p: Plan) = PlanDto(
            p.rooms.map { r -> ShapeDto(r.vertices.flatMap { listOf(it.x, it.y) }, r.material.name) },
            p.walls.map { WallDto(it.x1, it.y1, it.x2, it.y2, it.material.name) },
            p.obstacles.map { o -> ShapeDto(o.vertices.flatMap { listOf(it.x, it.y) }, o.material.name) },
            p.openings.map { listOf(it.a.x, it.a.y, it.b.x, it.b.y) }
        )
    }
}
