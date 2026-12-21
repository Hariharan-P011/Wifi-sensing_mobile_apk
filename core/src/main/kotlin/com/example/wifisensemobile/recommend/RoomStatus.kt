package com.example.wifisensemobile.recommend

import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.plan.Plan

/** One room's measured result: the share of its area with a good signal (-67 dBm or better) and the verdict for that share. */
data class RoomStatus(val room: Int, val name: String, val important: Boolean, val goodPct: Int, val verdict: RoomVerdict, val labelAt: Point2)

object RoomStatuses {
    /** Per-room status from the heat grid, important rooms first, then in plan order. Rooms smaller than one grid cell are left out. */
    fun of(plan: Plan, grid: HeatGrid): List<RoomStatus> = plan.rooms.mapIndexedNotNull { i, r ->
        var n = 0; var good = 0; var sx = 0.0; var sy = 0.0
        for (row in 0 until grid.rows) for (col in 0 until grid.cols) {
            val p = Point2((col + 0.5) * grid.cellM, (row + 0.5) * grid.cellM)
            if (!Geometry.pointInPolygon(p, r.vertices)) continue
            n++; sx += p.x; sy += p.y
            if (grid.at(col, row) >= RuleAdvisor.GOOD_DBM) good++
        }
        if (n == 0) null else {
            val pct = Math.round(100.0 * good / n).toInt()
            RoomStatus(i, r.name ?: "Room ${i + 1}", r.important, pct, RoomVerdict.of(pct), Point2(sx / n, sy / n))
        }
    }.sortedBy { if (it.important) 0 else 1 }
}
