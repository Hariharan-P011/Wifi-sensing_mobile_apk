package com.example.wifisensemobile.plan

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallMaterial
import kotlin.math.abs

/** SCALE is not a drawing tool: two taps on the photo backdrop, then the real distance is typed to set its scale. */
enum class PlanTool { SELECT, RECTANGLE, POLYGON, WALL, OBSTACLE, OPENING, SCALE }

enum class ShapeKind { ROOM, OBSTACLE, WALL, OPENING }

/** A selected shape, or one of its vertices (walls and openings have two: 0 = start, 1 = end). */
data class Selection(val kind: ShapeKind, val index: Int, val vertex: Int? = null)

/**
 * The plan editor as an immutable state: every gesture returns a new state. No Android, so it is unit-tested.
 * Coordinates are metres, never negative. [tol] arguments are the hit distance in metres (a finger width
 * divided by the zoom), so touch targets stay the same size on screen at any zoom.
 *
 * Gestures: a tap is [tap]; a drag is [dragBegin] (returns a state whose [dragging] says whether the tool claimed it,
 * otherwise the caller pans), then [dragMove]s, then [dragEnd].
 */
data class EditorState(
    val plan: Plan = Plan(),
    val tool: PlanTool = PlanTool.SELECT,
    val material: WallMaterial = WallMaterial.DRYWALL,
    /** Corners placed so far for a polygon, obstacle, wall, opening or the first rectangle corner. */
    val draft: List<Point2> = emptyList(),
    /** Live second corner of a rectangle being dragged. */
    val dragTo: Point2? = null,
    val selection: Selection? = null,
    val dragging: Boolean = false,
    val past: List<Plan> = emptyList(),
    val future: List<Plan> = emptyList()
) {
    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()
    val canClose: Boolean get() = (tool == PlanTool.POLYGON || tool == PlanTool.OBSTACLE) && draft.size >= 3

    // ------------------------------------------------------------ tools, material, history

    fun withTool(t: PlanTool) = copy(tool = t, draft = emptyList(), dragTo = null, dragging = false, selection = if (t == PlanTool.SELECT) selection else null)

    /** Sets the material for new shapes and applies it to the selected room, obstacle or wall. */
    fun withMaterial(m: WallMaterial): EditorState {
        val s = selection ?: return copy(material = m)
        val p = when (s.kind) {
            ShapeKind.ROOM -> plan.copy(rooms = plan.rooms.mapAt(s.index) { it.copy(material = m) })
            ShapeKind.OBSTACLE -> plan.copy(obstacles = plan.obstacles.mapAt(s.index) { it.copy(material = m) })
            ShapeKind.WALL -> plan.copy(walls = plan.walls.mapAt(s.index) { it.copy(material = m) })
            ShapeKind.OPENING -> return copy(material = m)
        }
        return copy(material = m).commit(p)
    }

    /** Names room [index] (blank clears the name); one undo step. */
    fun withRoomName(index: Int, name: String): EditorState =
        if (index !in plan.rooms.indices) this else commit(plan.copy(rooms = plan.rooms.mapAt(index) { it.copy(name = name.trim().take(MAX_NAME).ifBlank { null }) }))

    /** Stars or unstars room [index] (an important room counts x3 in the advice). */
    fun withRoomImportant(index: Int, important: Boolean): EditorState =
        if (index !in plan.rooms.indices) this else commit(plan.copy(rooms = plan.rooms.mapAt(index) { it.copy(important = important) }))

    fun undo(): EditorState = if (past.isEmpty()) this else copy(plan = past.last(), past = past.dropLast(1), future = future + plan, draft = emptyList(), selection = null, dragTo = null)

    fun redo(): EditorState = if (future.isEmpty()) this else copy(plan = future.last(), future = future.dropLast(1), past = past + plan, draft = emptyList(), selection = null, dragTo = null)

    fun cancelDraft() = copy(draft = emptyList(), dragTo = null)

    /** Replaces the whole plan (loading a saved one): history starts empty. */
    fun loaded(p: Plan) = EditorState(plan = p, material = material)

    private fun commit(p: Plan) = copy(plan = p, past = (past + plan).takeLast(MAX_HISTORY), future = emptyList())

    // ------------------------------------------------------------ taps

    fun tap(p: Point2, tol: Double): EditorState {
        val at = snap(p, tol)
        return when (tool) {
            PlanTool.SELECT -> copy(selection = hit(p, tol))
            PlanTool.SCALE -> copy(draft = if (draft.size >= 2) listOf(p) else draft + p)    // raw points: no snapping, accuracy matters here
            PlanTool.RECTANGLE ->
                if (draft.isEmpty()) copy(draft = listOf(at)) else addRect(draft[0], at)
            PlanTool.POLYGON, PlanTool.OBSTACLE ->
                if (draft.size >= 3 && at.distanceTo(draft[0]) <= tol) close()
                else if (draft.lastOrNull() == at) this else copy(draft = draft + at)
            PlanTool.WALL ->
                if (draft.isEmpty()) copy(draft = listOf(at))
                else if (draft[0].distanceTo(at) < MIN_SIDE) this
                else commit(plan.copy(walls = plan.walls + Wall(draft[0].x, draft[0].y, at.x, at.y, material))).copy(draft = emptyList())
            PlanTool.OPENING -> {
                val on = nearestEdgePoint(p, tol * 2) ?: return this          // doors must sit on a wall
                if (draft.isEmpty()) copy(draft = listOf(on))
                else if (draft[0].distanceTo(on) < MIN_SIDE) this
                else commit(plan.copy(openings = plan.openings + Opening(draft[0], on))).copy(draft = emptyList())
            }
        }
    }

    /** Closes the polygon being drawn into a room or an obstacle. */
    fun close(): EditorState {
        if (!canClose || Geometry.polygonArea(draft) < MIN_SIDE * MIN_SIDE) return this
        val p = if (tool == PlanTool.OBSTACLE) plan.copy(obstacles = plan.obstacles + Obstacle(draft, material))
        else plan.copy(rooms = plan.rooms + PlanRoom(draft, material))
        return commit(p).copy(draft = emptyList())
    }

    private fun addRect(a: Point2, b: Point2): EditorState {
        if (abs(a.x - b.x) < MIN_SIDE || abs(a.y - b.y) < MIN_SIDE) return copy(draft = emptyList(), dragTo = null)
        return commit(plan.copy(rooms = plan.rooms + PlanRoom(Geometry.rect(a, b), material))).copy(draft = emptyList(), dragTo = null)
    }

    // ------------------------------------------------------------ drags

    fun dragBegin(p: Point2, tol: Double): EditorState = when (tool) {
        PlanTool.RECTANGLE -> copy(draft = listOf(snap(p, tol)), dragTo = snap(p, tol), dragging = true)
        PlanTool.SELECT -> {
            val h = hit(p, tol)
            if (h?.vertex != null) commit(plan).copy(selection = h, dragging = true)   // one history entry for the whole drag
            else copy(selection = h ?: selection)
        }
        else -> this
    }

    fun dragMove(p: Point2, tol: Double): EditorState {
        if (!dragging) return this
        return when (tool) {
            PlanTool.RECTANGLE -> copy(dragTo = snap(p, tol))
            PlanTool.SELECT -> {
                val s = selection?.takeIf { it.vertex != null } ?: return this
                copy(plan = moveVertex(s, snap(p, tol, exclude = s)))
            }
            else -> this
        }
    }

    fun dragEnd(): EditorState {
        if (!dragging) return this
        return when (tool) {
            PlanTool.RECTANGLE -> addRect(draft[0], dragTo ?: draft[0]).copy(dragging = false)
            else -> copy(dragging = false)
        }
    }

    // ------------------------------------------------------------ delete

    fun deleteSelected(): EditorState {
        val s = selection ?: return this
        val p = when (s.kind) {
            ShapeKind.ROOM -> plan.copy(rooms = plan.rooms.without(s.index))
            ShapeKind.OBSTACLE -> plan.copy(obstacles = plan.obstacles.without(s.index))
            ShapeKind.WALL -> plan.copy(walls = plan.walls.without(s.index))
            ShapeKind.OPENING -> plan.copy(openings = plan.openings.without(s.index))
        }
        return commit(p).copy(selection = null)
    }

    // ------------------------------------------------------------ geometry helpers

    /** The vertex list of a shape (walls and openings: their two ends). */
    fun vertices(s: Selection): List<Point2> = when (s.kind) {
        ShapeKind.ROOM -> plan.rooms.getOrNull(s.index)?.vertices
        ShapeKind.OBSTACLE -> plan.obstacles.getOrNull(s.index)?.vertices
        ShapeKind.WALL -> plan.walls.getOrNull(s.index)?.let { listOf(it.a, it.b) }
        ShapeKind.OPENING -> plan.openings.getOrNull(s.index)?.let { listOf(it.a, it.b) }
    }.orEmpty()

    private fun allVertices(): List<Pair<Selection, Point2>> = buildList {
        for (k in ShapeKind.entries) {
            val n = when (k) { ShapeKind.ROOM -> plan.rooms.size; ShapeKind.OBSTACLE -> plan.obstacles.size; ShapeKind.WALL -> plan.walls.size; ShapeKind.OPENING -> plan.openings.size }
            for (i in 0 until n) vertices(Selection(k, i)).forEachIndexed { v, pt -> add(Selection(k, i, v) to pt) }
        }
    }

    /** Snap to a nearby existing vertex (or draft corner), else to the 0.1 m grid; never negative. */
    fun snap(p: Point2, tol: Double, exclude: Selection? = null): Point2 {
        val near = (allVertices().filter { it.first != exclude }.map { it.second } + draft)
            .filter { it.distanceTo(p) <= tol }.minByOrNull { it.distanceTo(p) }
        return near ?: Point2(grid(p.x), grid(p.y))
    }

    /** Vertex under [p] first, then the shape itself (inside a room or obstacle, near a wall or opening). */
    fun hit(p: Point2, tol: Double): Selection? {
        allVertices().filter { it.second.distanceTo(p) <= tol }.minByOrNull { it.second.distanceTo(p) }?.let { return it.first }
        plan.openings.indices.firstOrNull { Geometry.distanceToSegment(p, plan.openings[it].a, plan.openings[it].b) <= tol }?.let { return Selection(ShapeKind.OPENING, it) }
        plan.walls.indices.firstOrNull { Geometry.distanceToSegment(p, plan.walls[it].a, plan.walls[it].b) <= tol }?.let { return Selection(ShapeKind.WALL, it) }
        plan.obstacles.indices.lastOrNull { Geometry.pointInPolygon(p, plan.obstacles[it].vertices) }?.let { return Selection(ShapeKind.OBSTACLE, it) }
        plan.rooms.indices.lastOrNull { Geometry.pointInPolygon(p, plan.rooms[it].vertices) }?.let { return Selection(ShapeKind.ROOM, it) }
        return null
    }

    private fun nearestEdgePoint(p: Point2, tol: Double): Point2? {
        val edges = plan.rooms.flatMap { Geometry.edges(it.vertices) } + plan.walls.map { it.a to it.b }
        val best = edges.map { (a, b) -> Geometry.nearestOnSegment(p, a, b) }.filter { it.distanceTo(p) <= tol }.minByOrNull { it.distanceTo(p) } ?: return null
        val onGrid = Point2(grid(best.x), grid(best.y))
        return if (edges.any { (a, b) -> Geometry.distanceToSegment(onGrid, a, b) <= 0.02 }) onGrid else Point2(cm(best.x), cm(best.y))
    }

    private fun moveVertex(s: Selection, to: Point2): Plan {
        val v = s.vertex ?: return plan
        fun List<Point2>.set() = mapIndexed { i, q -> if (i == v) to else q }
        return when (s.kind) {
            ShapeKind.ROOM -> plan.copy(rooms = plan.rooms.mapAt(s.index) { it.copy(vertices = it.vertices.set()) })
            ShapeKind.OBSTACLE -> plan.copy(obstacles = plan.obstacles.mapAt(s.index) { it.copy(vertices = it.vertices.set()) })
            ShapeKind.WALL -> plan.copy(walls = plan.walls.mapAt(s.index) { if (v == 0) it.copy(x1 = to.x, y1 = to.y) else it.copy(x2 = to.x, y2 = to.y) })
            ShapeKind.OPENING -> plan.copy(openings = plan.openings.mapAt(s.index) { if (v == 0) it.copy(a = to) else it.copy(b = to) })
        }
    }

    companion object {
        const val GRID_M = 0.1
        const val MIN_SIDE = 0.2
        const val MAX_HISTORY = 100
        const val MAX_NAME = 40

        private fun grid(v: Double) = Math.round(v / GRID_M).coerceAtLeast(0) / 10.0
        private fun cm(v: Double) = Math.round(v * 100).coerceAtLeast(0) / 100.0

        private fun <T> List<T>.mapAt(i: Int, f: (T) -> T) = mapIndexed { j, x -> if (j == i) f(x) else x }
        private fun <T> List<T>.without(i: Int) = filterIndexed { j, _ -> j != i }
    }
}
