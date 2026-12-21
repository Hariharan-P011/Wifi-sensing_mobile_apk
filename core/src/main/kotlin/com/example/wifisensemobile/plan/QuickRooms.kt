package com.example.wifisensemobile.plan

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.WallMaterial
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A room typed in as "name + width x length" (metres), with its top-left corner on the plan. */
data class QuickRoom(val name: String, val widthM: Double, val lengthM: Double, val x: Double = 0.0, val y: Double = 0.0, val important: Boolean = false) {
    val right: Double get() = x + widthM
    val bottom: Double get() = y + lengthM
}

/**
 * The "quick map": rooms typed in by size and laid out side by side, with no drawing. [toPlan] turns them into ordinary
 * [PlanRoom]s, so the walls between rooms, the model and the advice work exactly as for a drawn plan.
 */
object QuickRooms {
    /** A row wraps to a new one when the next room would end past this x. */
    const val MAX_ROW_M = 12.0
    const val MIN_SIDE_M = 1.0
    const val MAX_SIDE_M = 30.0
    /** While dragging, a room's edge sticks to a neighbour's edge within this distance. */
    const val SNAP_M = 0.4
    private const val EPS = 0.01

    fun validSize(w: Double, l: Double) = w.isFinite() && l.isFinite() && w in MIN_SIDE_M..MAX_SIDE_M && l in MIN_SIDE_M..MAX_SIDE_M

    private fun overlaps(a: QuickRoom, b: QuickRoom) = a.x < b.right - EPS && b.x < a.right - EPS && a.y < b.bottom - EPS && b.y < a.bottom - EPS

    private fun r1(v: Double) = Math.round(v * 10) / 10.0

    /** [rooms] plus a new one placed right of the last room, or at the start of a new row below when the row is full. Null when the size is invalid. */
    fun add(rooms: List<QuickRoom>, name: String, widthM: Double, lengthM: Double, important: Boolean = false): List<QuickRoom>? {
        if (!validSize(widthM, lengthM)) return null
        val w = r1(widthM); val l = r1(lengthM)
        fun at(x: Double, y: Double) = QuickRoom(name, w, l, x, y, important)
        val last = rooms.lastOrNull() ?: return listOf(at(0.0, 0.0))
        val sameRow = at(last.right, last.y)
        if (sameRow.right <= MAX_ROW_M && rooms.none { overlaps(sameRow, it) }) return rooms + sameRow
        val rowBottom = rooms.filter { abs(it.y - last.y) < EPS }.maxOf { it.bottom }
        val nextRow = at(0.0, rowBottom)
        return rooms + (if (rooms.none { overlaps(nextRow, it) }) nextRow else at(0.0, rooms.maxOf { it.bottom }))
    }

    fun remove(rooms: List<QuickRoom>, i: Int) = rooms.filterIndexed { j, _ -> j != i }

    /** Moves room [i] so its top-left is near ([x], [y]): never negative, edges snap to neighbours', and a move onto another room is refused (list unchanged). */
    fun move(rooms: List<QuickRoom>, i: Int, x: Double, y: Double): List<QuickRoom> {
        val r = rooms.getOrNull(i) ?: return rooms
        val others = rooms.filterIndexed { j, _ -> j != i }
        fun snap(v: Double, size: Double, edges: List<Double>): Double {   // v is the low edge; also try snapping the high edge
            val cand = edges.flatMap { listOf(it, it - size) }.minByOrNull { abs(it - v) }
            return if (cand != null && abs(cand - v) <= SNAP_M) cand else r1(v)
        }
        val nx = max(0.0, snap(max(0.0, x), r.widthM, others.flatMap { listOf(it.x, it.right) }))
        val ny = max(0.0, snap(max(0.0, y), r.lengthM, others.flatMap { listOf(it.y, it.bottom) }))
        val moved = r.copy(x = nx, y = ny)
        return if (others.any { overlaps(moved, it) }) rooms else rooms.mapIndexed { j, q -> if (j == i) moved else q }
    }

    /**
     * The plan: one rectangle per room (drywall). A neighbour's corner that falls on a room's edge becomes an extra vertex of that
     * edge, so two rooms of different sizes share exactly the same wall segments and the wall between them is counted once.
     */
    fun toPlan(rooms: List<QuickRoom>, material: WallMaterial = WallMaterial.DRYWALL): Plan {
        val corners = rooms.flatMap { listOf(Point2(it.x, it.y), Point2(it.right, it.y), Point2(it.right, it.bottom), Point2(it.x, it.bottom)) }
        fun withSplits(a: Point2, b: Point2): List<Point2> {
            val horizontal = abs(a.y - b.y) < EPS
            val t = { p: Point2 -> if (horizontal) p.x else p.y }
            val lo = min(t(a), t(b)); val hi = max(t(a), t(b))
            val on = corners.filter { p ->
                (if (horizontal) abs(p.y - a.y) < EPS else abs(p.x - a.x) < EPS) && t(p) > lo + EPS && t(p) < hi - EPS
            }.distinctBy { r1(t(it)) }
            val sorted = if (t(a) <= t(b)) on.sortedBy(t) else on.sortedByDescending(t)
            return listOf(a) + sorted.map { if (horizontal) Point2(r1(it.x), a.y) else Point2(a.x, r1(it.y)) }
        }
        return Plan(rooms = rooms.map { q ->
            val c = listOf(Point2(q.x, q.y), Point2(q.right, q.y), Point2(q.right, q.bottom), Point2(q.x, q.bottom))
            PlanRoom(c.indices.flatMap { withSplits(c[it], c[(it + 1) % 4]) }, material, q.name.ifBlank { null }, q.important)
        })
    }

    /** The quick rooms of [plan] when every room is an axis-aligned rectangle (extra edge vertices allowed); null otherwise. */
    fun fromPlan(plan: Plan): List<QuickRoom>? {
        if (plan.rooms.isEmpty()) return null
        return plan.rooms.mapIndexed { i, r ->
            val v = r.vertices
            val x0 = v.minOf { it.x }; val x1 = v.maxOf { it.x }; val y0 = v.minOf { it.y }; val y1 = v.maxOf { it.y }
            val onBox = v.all { abs(it.x - x0) < EPS || abs(it.x - x1) < EPS || abs(it.y - y0) < EPS || abs(it.y - y1) < EPS }
            if (!onBox || abs(Geometry.polygonArea(v) - (x1 - x0) * (y1 - y0)) > 0.001) return null
            QuickRoom(r.name ?: "Room ${i + 1}", x1 - x0, y1 - y0, x0, y0, r.important)
        }
    }

    /** Area of all rooms in square metres (the target number of readings follows from it). */
    fun areaM2(rooms: List<QuickRoom>) = rooms.sumOf { it.widthM * it.lengthM }

}
