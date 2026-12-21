package com.example.wifisensemobile.ui

import com.example.wifisensemobile.text.plural
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.wifisensemobile.heatmap.HeatColors
import com.example.wifisensemobile.heatmap.HeatGrid
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.ReadingStatistics
import com.example.wifisensemobile.heatmap.Room
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.plan.Plan

/** Positioning marks drawn over the plan: Steps paths, the live position, a tapped-but-unconfirmed spot. */
data class PlanOverlay(
    val rawPath: List<Point2> = emptyList(),
    val correctedPath: List<Point2> = emptyList(),
    val livePath: List<Point2> = emptyList(),
    val liveDot: Point2? = null,
    val pending: Point2? = null,
    /** "Stand here next": the suggested spot for the next reading. */
    val suggestion: Point2? = null,
    /** Multi-phone session: where each helper phone last measured, and the spot the host sent it to. */
    val devices: List<DeviceMark> = emptyList(),
    val targets: List<DeviceMark> = emptyList(),
    /** Results: where the top advice puts an extender, mesh unit or the moved router. */
    val recommended: AdviceMark? = null
)

/** The spot the advice recommends, drawn as a diamond with a short label. */
data class AdviceMark(val pos: Point2, val label: String)

internal val AdviceColor = Color(0xFFFF4FD8)

/** A room's name and verdict, drawn inside the room on the Results map. */
data class RoomLabel(val pos: Point2, val name: String, val verdict: com.example.wifisensemobile.recommend.RoomVerdict)

/** One phone in a session, drawn in its own colour. */
data class DeviceMark(val pos: Point2, val color: Color, val label: String)

/**
 * Top-down plan of the room. Draws the heat grid (when there is one), the hotspot, the readings
 * and dashed hotspot-to-reading lines. Taps are reported in room metres.
 */
@Composable
fun RoomCanvas(
    room: Room,
    hotspot: Point2?,
    points: List<SurveyPoint>,
    grid: HeatGrid?,
    showValues: Boolean,
    onTap: (Point2) -> Unit,
    walls: List<Wall> = emptyList(),
    wallLabels: List<String> = emptyList(),
    plan: Plan? = null,
    roomLabels: List<RoomLabel> = emptyList(),
    /** Overrides the heat colour of a cell (col, row); used by the best-AP layer. */
    cellColor: ((Int, Int) -> Color)? = null,
    overlay: PlanOverlay = PlanOverlay(),
    /** Spoken after the size and reading count, e.g. the per-room verdicts (the picture itself says nothing to TalkBack). */
    summary: String = "",
    modifier: Modifier = Modifier
) {
    val measurer = rememberTextMeasurer()
    val aspect = (room.widthM / room.lengthM).toFloat().coerceIn(0.6f, 1.8f)

    fun layout(w: Float, h: Float): Triple<Float, Float, Float> {          // scale px/m, offsetX, offsetY
        val s = minOf(w / room.widthM.toFloat(), h / room.lengthM.toFloat())
        return Triple(s, (w - room.widthM.toFloat() * s) / 2f, (h - room.lengthM.toFloat() * s) / 2f)
    }

    val teal = Teal
    val amber = Amber
    Canvas(
        modifier.fillMaxWidth().aspectRatio(aspect)
            .semantics { contentDescription = "Plan, ${"%.1f".format(room.widthM)} by ${"%.1f".format(room.lengthM)} metres, ${plural(points.size, "reading")}${if (hotspot != null) ", router marked" else ""}.${if (summary.isNotBlank()) " $summary" else ""}" }
            .pointerInput(room) {
            detectTapGestures { tap ->
                val (s, ox, oy) = layout(size.width.toFloat(), size.height.toFloat())
                val x = ((tap.x - ox) / s).toDouble()
                val y = ((tap.y - oy) / s).toDouble()
                if (x in 0.0..room.widthM && y in 0.0..room.lengthM) onTap(Point2(x, y))
            }
        }
    ) {
        val (s, ox, oy) = layout(size.width, size.height)
        val roomW = room.widthM.toFloat() * s
        val roomH = room.lengthM.toFloat() * s
        fun px(p: Point2) = Offset(ox + p.x.toFloat() * s, oy + p.y.toFloat() * s)

        drawRect(PlanBackground, Offset(ox, oy), Size(roomW, roomH))
        if (plan != null && grid == null) drawPlan(plan, { px(it) }, lines = false)
        if (grid != null) clipRect(ox, oy, ox + roomW, oy + roomH) {
            val cell = grid.cellM.toFloat() * s
            for (r in 0 until grid.rows) for (c in 0 until grid.cols) {
                // L-shaped and multi-room plans: leave cells outside every room empty
                if (plan != null && !plan.contains(Point2((c + 0.5) * grid.cellM, (r + 0.5) * grid.cellM))) continue
                drawRect(
                    cellColor?.invoke(c, r) ?: Color(HeatColors.argb(grid.at(c, r))),
                    Offset(ox + c * cell, oy + r * cell),
                    Size(cell + 1f, cell + 1f)
                )
            }
        } else {
            // faint metre grid so the user can judge where to tap
            var m = 1
            while (m < room.widthM) { drawLine(Color(0x22FFFFFF), Offset(ox + m * s, oy), Offset(ox + m * s, oy + roomH)); m++ }
            m = 1
            while (m < room.lengthM) { drawLine(Color(0x22FFFFFF), Offset(ox, oy + m * s), Offset(ox + roomW, oy + m * s)); m++ }
        }
        if (plan == null) drawRect(teal, Offset(ox, oy), Size(roomW, roomH), style = Stroke(3f))

        val label = TextStyle(color = Color.White, fontSize = 11.sp)
        // Text on a dark chip: readable on every heat colour (yellow included), light or dark theme.
        fun chip(t: androidx.compose.ui.text.TextLayoutResult, at: Offset) {
            drawRoundRect(Color(0xCC000000), Offset(at.x - 3f, at.y - 1f), Size(t.size.width + 6f, t.size.height + 2f), androidx.compose.ui.geometry.CornerRadius(4f, 4f))
            drawText(t, topLeft = at)
        }
        fun clamp(t: androidx.compose.ui.text.TextLayoutResult, x: Float, y: Float) =
            Offset(x.coerceIn(3f, (size.width - t.size.width - 3f).coerceAtLeast(3f)), y.coerceIn(1f, (size.height - t.size.height - 1f).coerceAtLeast(1f)))
        val roomChips = roomLabels.map { rl ->
            val nm = measurer.measureCapped(this, if (rl.name.length > 14) rl.name.take(13) + "\u2026" else rl.name, label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), softWrap = false)
            val vd = measurer.measureCapped(this, rl.verdict.label, label.copy(color = when (rl.verdict) {
                com.example.wifisensemobile.recommend.RoomVerdict.GOOD -> Color(0xFF4ADE80); com.example.wifisensemobile.recommend.RoomVerdict.PARTLY -> Color(0xFFFBBF24); else -> Color(0xFFFCA5A5)
            }), softWrap = false)
            val c = px(rl.pos)
            val w = maxOf(nm.size.width, vd.size.width) + 14f; val h = nm.size.height + vd.size.height + 8f
            val tl = Offset((c.x - w / 2f).coerceIn(0f, (size.width - w).coerceAtLeast(0f)), (c.y - h / 2f).coerceIn(0f, (size.height - h).coerceAtLeast(0f)))
            Triple(nm to vd, tl, Size(w, h))
        }
        val taken = roomChips.map { (_, tl, sz) -> androidx.compose.ui.geometry.Rect(tl, sz) }.toMutableList()      // wall labels skip any spot already used
        if (hotspot != null) {
            val h = px(hotspot)
            points.forEach {
                drawLine(Color(0xAAFFFFFF), h, px(it.pos), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            }
        }
        val wallColor = Color(0xFFFF8A3D)
        if (plan != null) drawPlan(plan, { px(it) }, fills = false)
        walls.forEachIndexed { i, w ->
            if (plan == null) drawLine(wallColor, px(w.a), px(w.b), 7f)
            val text = wallLabels.getOrNull(i) ?: ""
            if (text.isEmpty()) return@forEachIndexed
            val mid = Offset((px(w.a).x + px(w.b).x) / 2f, (px(w.a).y + px(w.b).y) / 2f)
            val layout = measurer.measureCapped(this, text, label.copy(color = wallColor), softWrap = false)
            val at = clamp(layout, mid.x - layout.size.width / 2f, mid.y - layout.size.height / 2f)      // centred on the wall, so it is clear which wall it names
            val box = androidx.compose.ui.geometry.Rect(Offset(at.x - 3f, at.y - 1f), Size(layout.size.width + 6f, layout.size.height + 2f))
            if (taken.any { it.overlaps(box) }) return@forEachIndexed      // would sit on another label: skip it rather than crowd the map
            taken += box
            chip(layout, at)
        }
        fun line(path: List<Point2>, color: Color, width: Float, dash: PathEffect? = null) {
            for (i in 1 until path.size) drawLine(color, px(path[i - 1]), px(path[i]), width, pathEffect = dash)
        }
        val faint = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
        line(overlay.rawPath, Color(0x66FFFFFF), 3f, faint)
        line(overlay.livePath, Color(0x66FFFFFF), 3f, faint)
        line(overlay.correctedPath, Color(0xFF3DDCFF), 5f)
        points.forEach {
            val o = px(it.pos)
            val a = if ((it.stdDev ?: 0.0) > ReadingStatistics.WIDE_SPREAD_DB) 0.4f else 1f   // wide spread: faded
            drawCircle(Color.Black, 9f, o, alpha = a)
            drawCircle(Color.White, 6f, o, alpha = a)
            if (showValues) {
                val text = it.rssi.toInt().toString() + (it.stdDev?.let { sd -> " ±${"%.1f".format(sd)}" } ?: "")
                val tl = measurer.measureCapped(this, text, label.copy(color = Color.White.copy(alpha = a)), softWrap = false)
                val x = if (o.x + 10f + tl.size.width > size.width) o.x - 10f - tl.size.width else o.x + 10f   // flip left at the edge
                chip(tl, clamp(tl, x, o.y - 28f))
            }
        }
        roomChips.forEach { (texts, tl, sz) ->      // a dark chip with white name and a coloured verdict word
            val (nm, vd) = texts
            drawRoundRect(Color(0xE6000000), tl, sz, androidx.compose.ui.geometry.CornerRadius(8f, 8f))
            drawText(nm, topLeft = Offset(tl.x + (sz.width - nm.size.width) / 2f, tl.y + 4f))
            drawText(vd, topLeft = Offset(tl.x + (sz.width - vd.size.width) / 2f, tl.y + 4f + nm.size.height))
        }
        overlay.suggestion?.let {
            val c = px(it)
            drawCircle(Color(0xFF4ADE80), 20f, c, style = Stroke(5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            val tl = measurer.measureCapped(this, "next", label.copy(color = Color(0xFF4ADE80)), softWrap = false)      // unconstrained and clamped: the spot can sit on the canvas edge
            chip(tl, clamp(tl, c.x - 14f, c.y + 24f))
        }
        overlay.targets.forEach {
            val c = px(it.pos)
            drawCircle(it.color, 20f, c, style = Stroke(5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            val tl = measurer.measureCapped(this, "go: ${it.label}", label.copy(color = it.color), softWrap = false)      // measured unconstrained: no crash near the edge
            drawText(tl, topLeft = Offset((c.x - 18f).coerceIn(0f, (size.width - tl.size.width).coerceAtLeast(0f)), c.y + 24f))
        }
        overlay.devices.forEach {
            val c = px(it.pos)
            drawCircle(Color.White, 15f, c)
            drawCircle(it.color, 11f, c)
            val tl = measurer.measureCapped(this, it.label, label.copy(color = it.color), softWrap = false)
            drawText(tl, topLeft = Offset((c.x + 16f).coerceAtMost((size.width - tl.size.width).coerceAtLeast(0f)), c.y - 8f))
        }
        overlay.recommended?.let { r ->
            val c = px(r.pos)
            val d = 17f
            val diamond = androidx.compose.ui.graphics.Path().apply { moveTo(c.x, c.y - d); lineTo(c.x + d, c.y); lineTo(c.x, c.y + d); lineTo(c.x - d, c.y); close() }
            drawPath(diamond, Color.White, style = Stroke(9f)); drawPath(diamond, AdviceColor)
            val t = measurer.measureCapped(this, r.label, label.copy(color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), softWrap = false)
            chip(t, clamp(t, c.x - t.size.width / 2f, c.y + d + 6f))
        }
        overlay.pending?.let { drawCircle(amber, 16f, px(it), style = Stroke(4f)) }
        overlay.liveDot?.let {
            drawCircle(Color.White, 13f, px(it))
            drawCircle(Color(0xFF2F7BFF), 9f, px(it))
        }
        if (hotspot != null) {
            val h = px(hotspot)
            drawCircle(Color.Black, 15f, h)
            drawCircle(Color.White, 11f, h)
            drawCircle(amber, 6f, h)
            val t = measurer.measureCapped(this, "Router", label, softWrap = false)      // unconstrained, then clamped: it no longer wraps at the edge
            chip(t, clamp(t, if (h.x + 16f + t.size.width > size.width - 3f) h.x - 16f - t.size.width else h.x + 16f, h.y - 8f))
        }
    }
}

/** Canvas labels sit on a fixed-size map, so they follow the system font size only up to 1.3x (the surrounding text scales fully and wraps). */
internal fun androidx.compose.ui.text.TextMeasurer.measureCapped(d: androidx.compose.ui.unit.Density, text: String, style: TextStyle, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, constraints: androidx.compose.ui.unit.Constraints = androidx.compose.ui.unit.Constraints()) =
    measure(text, style, softWrap = softWrap, maxLines = maxLines, constraints = constraints, density = androidx.compose.ui.unit.Density(d.density, minOf(d.fontScale, 1.3f)))
