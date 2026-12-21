package com.example.wifisensemobile.plan

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.Volume
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * A room: a rectangle or polygon, vertices in metres (x right, y down, never negative). Its edges are walls of [material].
 * [name] is what the user calls it (null until named); [important] weights it x3 when advice is ranked (a home office, say).
 */
data class PlanRoom(val vertices: List<Point2>, val material: WallMaterial = WallMaterial.DRYWALL, val name: String? = null, val important: Boolean = false)

/** Furniture or a cabinet: the signal loses a little per edge crossed plus dB per metre inside, by [material] (see [Volume]). */
data class Obstacle(val vertices: List<Point2>, val material: WallMaterial = WallMaterial.WOOD)

/** A door or gap lying on a wall edge, from [a] to [b]. The wall has no loss along it. */
data class Opening(val a: Point2, val b: Point2)

/**
 * A floor plan: rooms, free wall segments, obstacles and openings. [walls] (free walls) are what old surveys already
 * stored; [modelWalls] and [volumes] are what the signal model uses; [derivedWalls] also has the obstacle edges, for drawing.
 */
data class Plan(
    val rooms: List<PlanRoom> = emptyList(),
    val walls: List<Wall> = emptyList(),
    val obstacles: List<Obstacle> = emptyList(),
    val openings: List<Opening> = emptyList()
) {
    val isEmpty: Boolean get() = rooms.isEmpty()

    /** Room edges, free walls and obstacle edges, with openings cut out and identical segments merged (one wall, not two). */
    fun derivedWalls(includeObstacles: Boolean = true): List<Wall> {
        val out = ArrayList<Wall>()
        val seen = HashSet<String>()
        fun add(a: Point2, b: Point2, m: WallMaterial, cut: Boolean) {
            val parts = if (cut) Geometry.cutOpenings(a, b, openings) else listOf(a to b)
            for ((p, q) in parts) if ((!cut || p.distanceTo(q) >= MIN_WALL_M) && seen.add(Geometry.key(p, q))) out += Wall(p.x, p.y, q.x, q.y, m)   // slivers left beside a door are dropped
        }
        for (r in rooms) Geometry.edges(r.vertices).forEach { (a, b) -> add(a, b, r.material, true) }
        for (w in walls) add(w.a, w.b, w.material, true)
        if (includeObstacles) for (o in obstacles) Geometry.edges(o.vertices).forEach { (a, b) -> add(a, b, o.material, false) }
        return out
    }

    /** What the signal model sees: walls without obstacle edges (those are [volumes]: loss grows with the length inside). */
    fun modelWalls(): List<Wall> = derivedWalls(includeObstacles = false)

    fun volumes(): List<Volume> = obstacles.map { Volume(it.vertices, it.material) }

    /** The survey area: from the origin to the far corner of all rooms. Null with no rooms. */
    fun bounds(): Room? {
        val v = rooms.flatMap { it.vertices }
        if (v.isEmpty()) return null
        return Room(v.maxOf { it.x }, v.maxOf { it.y })
    }

    /** True when [w] has plan on both sides (a wall between rooms or inside one), not on the outer edge of the plan. */
    fun isInterior(w: Wall): Boolean {
        val dx = w.b.x - w.a.x; val dy = w.b.y - w.a.y
        val len = hypot(dx, dy)
        if (len < 1e-6) return false
        val mx = (w.a.x + w.b.x) / 2; val my = (w.a.y + w.b.y) / 2
        val nx = -dy / len * SIDE_M; val ny = dx / len * SIDE_M
        return contains(Point2(mx + nx, my + ny)) && contains(Point2(mx - nx, my - ny))
    }

    /** True when [p] is inside (or on the edge of) any room. */
    fun contains(p: Point2): Boolean = rooms.any { Geometry.pointInPolygon(p, it.vertices) }

    companion object {
        private const val MIN_WALL_M = 0.2
        private const val SIDE_M = 0.2
        fun rectangle(widthM: Double, lengthM: Double, material: WallMaterial = WallMaterial.DRYWALL) =
            Plan(rooms = listOf(PlanRoom(Geometry.rect(Point2(0.0, 0.0), Point2(widthM, lengthM)), material)))
    }
}

object Geometry {
    private const val EPS = 0.05          // metres: how close to an edge counts as "on" it
    private const val MIN_PIECE = 0.02    // shorter wall pieces are dropped

    fun rect(a: Point2, b: Point2): List<Point2> =
        listOf(Point2(min(a.x, b.x), min(a.y, b.y)), Point2(max(a.x, b.x), min(a.y, b.y)), Point2(max(a.x, b.x), max(a.y, b.y)), Point2(min(a.x, b.x), max(a.y, b.y)))

    /** Closed edges of a polygon: v0-v1, v1-v2, ..., vn-v0. */
    fun edges(v: List<Point2>): List<Pair<Point2, Point2>> =
        if (v.size < 2) emptyList() else v.indices.map { v[it] to v[(it + 1) % v.size] }

    /** Shoelace area in square metres (always positive). */
    fun polygonArea(v: List<Point2>): Double =
        abs(edges(v).sumOf { (a, b) -> a.x * b.y - b.x * a.y }) / 2.0

    /** Ray casting; a point within [EPS] of an edge counts as inside. */
    fun pointInPolygon(p: Point2, v: List<Point2>): Boolean {
        if (v.size < 3) return false
        if (edges(v).any { (a, b) -> distanceToSegment(p, a, b) <= EPS }) return true
        var inside = false
        for ((a, b) in edges(v)) {
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        }
        return inside
    }

    fun distanceToSegment(p: Point2, a: Point2, b: Point2): Double = p.distanceTo(nearestOnSegment(p, a, b))

    private fun lineDistance(p: Point2, a: Point2, b: Point2): Double =
        abs((b.x - a.x) * (a.y - p.y) - (a.x - p.x) * (b.y - a.y)) / hypot(b.x - a.x, b.y - a.y)

    fun nearestOnSegment(p: Point2, a: Point2, b: Point2): Point2 {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 == 0.0) return a
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0.0, 1.0)
        return Point2(a.x + t * dx, a.y + t * dy)
    }

    /** Orientation-free key of a segment, rounded to 1 cm, to spot walls that coincide. */
    fun key(a: Point2, b: Point2): String {
        fun c(p: Point2) = "${(p.x * 100).roundToLong()},${(p.y * 100).roundToLong()}"
        val (s, t) = listOf(c(a), c(b)).sorted()
        return "$s|$t"
    }

    /**
     * The pieces of edge [a]-[b] that are not covered by an opening. An opening covers part of the edge when both of its
     * ends lie within 5 cm of the edge's line (the part beyond the edge is ignored); pieces shorter than 2 cm are dropped.
     */
    fun cutOpenings(a: Point2, b: Point2, openings: List<Opening>): List<Pair<Point2, Point2>> {
        val len = hypot(b.x - a.x, b.y - a.y)
        if (len < MIN_PIECE) return emptyList()
        fun t(p: Point2) = ((p.x - a.x) * (b.x - a.x) + (p.y - a.y) * (b.y - a.y)) / (len * len)
        val gaps = openings
            .filter { lineDistance(it.a, a, b) <= EPS && lineDistance(it.b, a, b) <= EPS }
            .map { min(t(it.a), t(it.b)).coerceIn(0.0, 1.0) to max(t(it.a), t(it.b)).coerceIn(0.0, 1.0) }
            .sortedBy { it.first }
        val pieces = ArrayList<Pair<Point2, Point2>>()
        var from = 0.0
        fun at(s: Double) = Point2(a.x + s * (b.x - a.x), a.y + s * (b.y - a.y))
        for ((g0, g1) in gaps) {
            if (g0 > from) pieces += at(from) to at(g0)
            from = max(from, g1)
        }
        if (from < 1.0) pieces += at(from) to b
        return pieces.filter { (p, q) -> p.distanceTo(q) >= MIN_PIECE }
    }
}

/** Compact text form of a vertex list for the database: "x,y;x,y;...". */
object PointsCodec {
    fun encode(v: List<Point2>): String = v.joinToString(";") { "${it.x},${it.y}" }

    fun decode(s: String): List<Point2> =
        s.split(';').mapNotNull { part ->
            val xy = part.split(',')
            val x = xy.getOrNull(0)?.toDoubleOrNull()
            val y = xy.getOrNull(1)?.toDoubleOrNull()
            if (x != null && y != null && x.isFinite() && y.isFinite()) Point2(x, y) else null
        }
}
