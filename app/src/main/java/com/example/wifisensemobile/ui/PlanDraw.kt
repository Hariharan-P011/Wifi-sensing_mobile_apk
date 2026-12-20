package com.example.wifisensemobile.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.Selection
import com.example.wifisensemobile.plan.ShapeKind

/** One colour per wall material, readable on the dark plan background. */
internal fun materialColor(m: WallMaterial): Color = when (m) {
    WallMaterial.DRYWALL -> Color(0xFFA9BCD0)
    WallMaterial.WOOD -> Color(0xFFD29A66)
    WallMaterial.GLASS -> Color(0xFF7DD3FC)
    WallMaterial.BRICK -> Color(0xFFEF6A52)
    WallMaterial.CONCRETE -> Color(0xFFC4CAD1)
    WallMaterial.METAL -> Color(0xFFB69CFF)
}

internal val PlanBackground = Color(0xFF0B1A24)
private val RoomFill = Color(0xFF14313F)
private val DoorColor = Color(0xFF4ADE80)
private val SelectColor = Color(0xFFFBBF24)

/**
 * Draws a plan: room fills, obstacles, every wall in its material colour (openings are gaps, marked with a dashed green line),
 * and the selection with its vertex handles. [px] maps metres to canvas pixels.
 */
internal fun DrawScope.drawPlan(plan: Plan, px: (Point2) -> Offset, selected: Selection? = null, fills: Boolean = true, lines: Boolean = true, fillAlpha: Float = 1f) {
    fun path(v: List<Point2>) = Path().apply { v.forEachIndexed { i, p -> val o = px(p); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }
    if (fills) {
        plan.rooms.forEach { drawPath(path(it.vertices), RoomFill, alpha = fillAlpha) }
        plan.obstacles.forEach { drawPath(path(it.vertices), materialColor(it.material).copy(alpha = 0.4f)) }
    }
    if (!lines) return
    plan.derivedWalls().forEach { drawLine(materialColor(it.material), px(it.a), px(it.b), 6f) }
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
    plan.openings.forEach { drawLine(DoorColor, px(it.a), px(it.b), 4f, pathEffect = dash) }
    if (selected != null) {
        val v = when (selected.kind) {
            ShapeKind.ROOM -> plan.rooms.getOrNull(selected.index)?.vertices
            ShapeKind.OBSTACLE -> plan.obstacles.getOrNull(selected.index)?.vertices
            ShapeKind.WALL -> plan.walls.getOrNull(selected.index)?.let { listOf(it.a, it.b) }
            ShapeKind.OPENING -> plan.openings.getOrNull(selected.index)?.let { listOf(it.a, it.b) }
        }.orEmpty()
        if (v.size >= 3) drawPath(path(v), SelectColor, style = Stroke(4f))
        else if (v.size == 2) drawLine(SelectColor.copy(alpha = 0.6f), px(v[0]), px(v[1]), 10f)
        v.forEachIndexed { i, p ->
            drawCircle(Color.White, 13f, px(p))
            drawCircle(if (selected.vertex == i) Color(0xFFF97316) else SelectColor, 9f, px(p))
        }
    }
}
