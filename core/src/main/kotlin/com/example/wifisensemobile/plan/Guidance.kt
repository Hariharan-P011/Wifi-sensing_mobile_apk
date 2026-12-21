package com.example.wifisensemobile.plan

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.ResidualKriging
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.WallModel
import com.example.wifisensemobile.heatmap.Wall
import kotlin.math.ceil

/** A wall with readings on only one side, and a spot to stand on the other side. */
data class WallHint(val wall: Wall, val at: Point2)

/**
 * "Where should I measure next" for the guided survey: [nextSpotByUncertainty] (the model's own kriging uncertainty),
 * with the plain farthest-cell heuristic [nextSpot] as the fallback while there are too few readings to model.
 */
object Guidance {
    const val CELL_M = 0.5
    private const val MIN_WALL_M = 1.0

    /** Centres of a 0.5 m grid that lie inside a room and outside every obstacle: places a person can stand. */
    fun standingCells(plan: Plan): List<Point2> {
        val b = plan.bounds() ?: return emptyList()
        val out = ArrayList<Point2>()
        for (r in 0 until ceil(b.lengthM / CELL_M).toInt()) for (c in 0 until ceil(b.widthM / CELL_M).toInt()) {
            val p = Point2((c + 0.5) * CELL_M, (r + 0.5) * CELL_M)
            if (plan.contains(p) && plan.obstacles.none { Geometry.pointInPolygon(p, it.vertices) }) out += p
        }
        return out
    }

    /**
     * The standing cell farthest from every reading (ties: the first one found, so the answer is stable).
     * With no readings yet, the cell farthest from [hotspot]; null when the plan has no room.
     */
    fun nextSpot(plan: Plan, readings: List<Point2>, hotspot: Point2?): Point2? {
        val anchors = readings.ifEmpty { listOfNotNull(hotspot) }
        val cells = standingCells(plan)
        if (anchors.isEmpty()) return cells.firstOrNull()
        return cells.maxByOrNull { c -> anchors.minOf { it.distanceTo(c) } }
    }

    /**
     * The standing cell where the map is least certain (highest kriging standard deviation of the wall-aware model).
     * [extra] are spots already promised to other phones: they count as known locations. Null with fewer than 3 readings
     * or no standing cell; callers then use [nextSpot].
     */
    fun nextSpotByUncertainty(plan: Plan, hotspot: Point2, points: List<SurveyPoint>, extra: List<Point2> = emptyList()): Point2? {
        if (points.size < 3) return null
        val cells = standingCells(plan).ifEmpty { return null }
        val k = ResidualKriging(hotspot, WallModel.fit(hotspot, points, plan.modelWalls(), plan.volumes()), points, extra)
        return cells.maxByOrNull { k.at(it).sd }
    }

    /**
     * A room edge or free wall (at least 1 m long, doors cut out) that no pair of readings brackets: either none of the
     * readings are on the far side from the hotspot, or all are. Returns the longest such wall that has a standing cell on
     * the missing side, with the best cell (farthest from the readings). Outer walls have no cell beyond them, so they never qualify.
     * Obstacles are ignored: nobody measures through a cabinet.
     */
    fun wallHint(plan: Plan, hotspot: Point2, readings: List<Point2>): WallHint? {
        if (readings.isEmpty()) return null
        val walls = plan.copy(obstacles = emptyList()).derivedWalls().filter { it.a.distanceTo(it.b) >= MIN_WALL_M }
        val cells = standingCells(plan)
        for (w in walls.sortedByDescending { it.a.distanceTo(it.b) }) {
            val crossing = readings.count { w.crossedBy(hotspot, it) }
            if (crossing in 1 until readings.size) continue            // readings on both sides: the fit can measure it
            val needCrossed = crossing == 0
            val candidates = cells.filter { w.crossedBy(hotspot, it) == needCrossed }
            val best = candidates.maxByOrNull { c -> readings.minOf { it.distanceTo(c) } } ?: continue
            return WallHint(w, best)
        }
        return null
    }
}
