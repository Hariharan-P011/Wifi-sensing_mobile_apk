package com.example.wifisensemobile.ui

import com.example.wifisensemobile.text.plural
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoorFront
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Pentagon
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.EditorState
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.plan.PlanTool
import com.example.wifisensemobile.plan.ShapeKind
import kotlin.math.max
import kotlin.math.min

/** A photo shown under the plan: [pose] says where it sits, how it is turned and its metres per image pixel; [alpha] 0..1. */
/** Align mode: [onGesture] gets the centre of the fingers, zoom, clockwise degrees and pan, all in plan metres; [onEnd] when the fingers lift. */
class PhotoAlign(val onGesture: (around: Point2, zoom: Double, rotateDeg: Double, panM: Point2) -> Unit, val onEnd: () -> Unit)

class BackdropLayer(val image: ImageBitmap, val pose: com.example.wifisensemobile.plan.BackdropPose, val alpha: Float)

/** Pan and zoom of the editor canvas: screen = metres * [scale] + [offset]. */
private data class ViewXf(val scale: Float, val offset: Offset) {
    fun toScreen(p: Point2) = Offset(offset.x + p.x.toFloat() * scale, offset.y + p.y.toFloat() * scale)
    fun toWorld(o: Offset) = Point2(((o.x - offset.x) / scale).toDouble(), ((o.y - offset.y) / scale).toDouble())
    /** Zoom by [z] keeping the point under [around] fixed, then move by [pan]. */
    fun zoomed(z: Float, around: Offset, pan: Offset): ViewXf {
        val s = (scale * z).coerceIn(MIN_SCALE, MAX_SCALE)
        val k = s / scale
        return ViewXf(s, around - (around - offset) * k + pan)
    }
    companion object { const val MIN_SCALE = 6f; const val MAX_SCALE = 400f }
}

private fun fit(plan: com.example.wifisensemobile.plan.Plan, size: IntSize): ViewXf {
    val b = plan.bounds()
    val w = max(b?.widthM ?: 0.0, 6.0) + 1.0
    val h = max(b?.lengthM ?: 0.0, 6.0) + 1.0
    val s = min(size.width / w.toFloat(), size.height / h.toFloat()).coerceIn(ViewXf.MIN_SCALE, ViewXf.MAX_SCALE)
    return ViewXf(s, Offset(0.5f * s, 0.5f * s))
}

/**
 * The plan editor: tool chips, undo/redo/delete, material picker, and a pan/zoom canvas. One finger uses the tool
 * (or pans on empty space when nothing is grabbed); two fingers pan and pinch-zoom; the zoom buttons do the same without a pinch.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanEditorPanel(state: EditorState, onEdit: ((EditorState) -> EditorState) -> EditorState, backdrop: BackdropLayer? = null, align: PhotoAlign? = null, modifier: Modifier = Modifier) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var view by remember { mutableStateOf<ViewXf?>(null) }
    // Fit once when the canvas is measured; after that only the user's pan/zoom changes the view.
    LaunchedEffect(canvasSize) { if (view == null && canvasSize != IntSize.Zero) view = fit(state.plan, canvasSize) }
    val xf = view ?: ViewXf(40f, Offset(20f, 20f))
    val density = LocalDensity.current
    val sel = state.selection

    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        ToolChip(state, PlanTool.SELECT, "Select", Icons.Filled.NearMe, onEdit)
        ToolChip(state, PlanTool.RECTANGLE, "Rectangle", Icons.Filled.CropSquare, onEdit)
        ToolChip(state, PlanTool.POLYGON, "Polygon", Icons.Filled.Pentagon, onEdit)
        ToolChip(state, PlanTool.WALL, "Wall", Icons.Filled.HorizontalRule, onEdit)
        ToolChip(state, PlanTool.OBSTACLE, "Obstacle", Icons.Filled.Weekend, onEdit)
        ToolChip(state, PlanTool.OPENING, "Door", Icons.Filled.DoorFront, onEdit)
    }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        IconBtn(Icons.AutoMirrored.Filled.Undo, "Undo", state.canUndo) { onEdit { it.undo() } }
        IconBtn(Icons.AutoMirrored.Filled.Redo, "Redo", state.canRedo) { onEdit { it.redo() } }
        IconBtn(Icons.Filled.Delete, "Delete selected shape", sel != null) { onEdit { it.deleteSelected() } }
        IconBtn(Icons.Filled.ZoomIn, "Zoom in", true) { view = xf.zoomed(1.4f, Offset(canvasSize.width / 2f, canvasSize.height / 2f), Offset.Zero) }
        IconBtn(Icons.Filled.ZoomOut, "Zoom out", true) { view = xf.zoomed(1f / 1.4f, Offset(canvasSize.width / 2f, canvasSize.height / 2f), Offset.Zero) }
        IconBtn(Icons.Filled.FitScreen, "Fit plan to screen", true) { view = fit(state.plan, canvasSize) }
    }
    val measurer = rememberTextMeasurer()
    val onEditNow = rememberUpdatedState(onEdit)
    val xfNow = rememberUpdatedState(xf)
    val tolPx = with(density) { 24.dp.toPx() }
    val alignNow = rememberUpdatedState(align)
    Canvas(
        modifier.fillMaxWidth().height(340.dp).clipToBounds()      // zoomed drawing must not spill over the controls
            .semantics { contentDescription = "Floor plan editor. ${plural(state.plan.rooms.size, "room")}, ${plural(state.plan.derivedWalls().size, "wall segment")}." }
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    alignNow.value?.let { al ->            // aligning the photo: any number of fingers move, pinch and turn it
                        do {
                            val ev = awaitPointerEvent()
                            val x = xfNow.value
                            val pan = ev.calculatePan()
                            if (pan != Offset.Zero || ev.calculateZoom() != 1f || ev.calculateRotation() != 0f)
                                al.onGesture(x.toWorld(ev.calculateCentroid()), ev.calculateZoom().toDouble(), ev.calculateRotation().toDouble(), Point2((pan.x / x.scale).toDouble(), (pan.y / x.scale).toDouble()))
                            ev.changes.forEach { it.consume() }
                        } while (ev.changes.any { it.pressed })
                        al.onEnd()
                        return@awaitEachGesture
                    }
                    val slop = viewConfiguration.touchSlop
                    var moved = false; var multi = false; var claimed = false
                    do {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            if (claimed) { onEditNow.value { it.dragEnd() }; claimed = false }
                            multi = true
                            view = xfNow.value.zoomed(ev.calculateZoom(), ev.calculateCentroid(), ev.calculatePan())
                            ev.changes.forEach { it.consume() }
                        } else if (!multi && pressed.size == 1) {
                            val ch = pressed[0]
                            val x = xfNow.value
                            val tol = (tolPx / x.scale).toDouble()
                            if (!moved && (ch.position - down.position).getDistance() > slop) {
                                moved = true
                                claimed = onEditNow.value { it.dragBegin(x.toWorld(down.position), tol) }.dragging
                            }
                            if (moved && claimed) {            // an unclaimed one-finger drag is left to the page scroll; two fingers pan and zoom the plan
                                onEditNow.value { it.dragMove(x.toWorld(ch.position), tol) }
                                ch.consume()
                            }
                        }
                    } while (ev.changes.any { it.pressed })
                    val x = xfNow.value
                    if (claimed) onEditNow.value { it.dragEnd() }
                    else if (!moved && !multi) onEditNow.value { it.tap(x.toWorld(down.position), (tolPx / x.scale).toDouble()) }
                }
            }
    ) {
        drawRect(PlanBackground)
        backdrop?.let { b ->
            val mpp = b.pose.mPerPx               // unscaled photo: the default (a rough size) until the scale is set
            val wPx = (b.image.width * mpp * xf.scale).toInt().coerceAtLeast(1)
            val hPx = (b.image.height * mpp * xf.scale).toInt().coerceAtLeast(1)
            val o = xf.toScreen(b.pose.offset)
            withTransform({ translate(o.x, o.y); rotate(b.pose.rotationDeg.toFloat(), Offset.Zero) }) {
                drawImage(b.image, dstOffset = IntOffset.Zero, dstSize = IntSize(wPx, hPx), alpha = b.alpha)
            }
        }
        drawGrid(xf)
        drawPlan(state.plan, xf::toScreen, state.selection, fillAlpha = if (backdrop != null) 0.3f else 1f)   // let the photo show through the rooms
        drawDraft(state, xf, measurer)
        state.selection?.let { s ->
            val v = state.vertices(s)
            val edges = if (v.size >= 3) Geometry.edges(v) else if (v.size == 2) listOf(v[0] to v[1]) else emptyList()
            edges.forEach { (a, b) -> dimLabel(measurer, xf.toScreen(a), xf.toScreen(b), a.distanceTo(b)) }
        }
    }
    val materialShown = when (sel?.kind) {
        ShapeKind.ROOM -> state.plan.rooms.getOrNull(sel.index)?.material
        ShapeKind.OBSTACLE -> state.plan.obstacles.getOrNull(sel.index)?.material
        ShapeKind.WALL -> state.plan.walls.getOrNull(sel.index)?.material
        else -> null
    }
    // Below the canvas and always present, so choosing a tool never moves the canvas under the finger.
    Hint(if (materialShown != null) "Material of the selected shape" else "Material for new shapes")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {          // wraps: a scrolling row hid the last chips at the right edge
        WallMaterial.entries.forEach { m ->
            FilterChip((materialShown ?: state.material) == m, { onEdit { it.withMaterial(m) } }, { Text(m.label) }, enabled = state.tool != PlanTool.OPENING && state.tool != PlanTool.SCALE)
        }
    }
    Hint(editorHint(state))
    if (state.draft.isNotEmpty() && state.tool != PlanTool.SCALE) Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        if (state.canClose) OutlinedButton(onClick = { onEdit { it.close() } }) { Text("Close shape") }
        OutlinedButton(onClick = { onEdit { it.cancelDraft() } }) { Text("Cancel drawing") }
    }
}

private fun editorHint(s: EditorState): String {
    val sel = s.selection
    if (sel != null && s.tool == PlanTool.SELECT) {
        val v = s.vertices(sel)
        return when (sel.kind) {
            ShapeKind.ROOM, ShapeKind.OBSTACLE -> "${if (sel.kind == ShapeKind.ROOM) "Room" else "Obstacle"}: ${"%.1f".format(Geometry.polygonArea(v))} m². Drag a corner to move it, or press Delete."
            ShapeKind.WALL -> "Wall ${"%.1f".format(v[0].distanceTo(v[1]))} m. Drag an end to move it."
            ShapeKind.OPENING -> "Door ${"%.1f".format(v[0].distanceTo(v[1]))} m wide."
        }
    }
    return when (s.tool) {
        PlanTool.SELECT -> "Tap a shape to select it, drag a corner to move it. Drag empty space to scroll the page; two fingers pan and zoom the plan."
        PlanTool.RECTANGLE -> if (s.draft.isEmpty()) "Drag from one corner to the opposite corner (or tap two corners). Sizes snap to 0.1 m." else "Tap the opposite corner."
        PlanTool.POLYGON -> if (s.draft.size < 3) "Tap each corner of the room, ${3 - s.draft.size} more at least." else "Tap the first corner again, or press Close shape."
        PlanTool.WALL -> if (s.draft.isEmpty()) "Tap one end of the wall." else "Tap the other end."
        PlanTool.OBSTACLE -> if (s.draft.size < 3) "Tap each corner of the furniture or cabinet." else "Tap the first corner again, or press Close shape."
        PlanTool.OPENING -> if (s.draft.isEmpty()) "Tap the start of the door on a wall." else "Tap the end of the door on the same wall."
        PlanTool.SCALE -> if (s.draft.size < 2) "Tap two points on the photo whose real distance you know (a doorway, a wall).${if (s.draft.isEmpty()) "" else " One more."}" else "Now type the real distance."
    }
}

@Composable
private fun ToolChip(state: EditorState, tool: PlanTool, label: String, icon: ImageVector, onEdit: ((EditorState) -> EditorState) -> EditorState) {
    FilterChip(state.tool == tool, { onEdit { it.withTool(tool) } }, { Text(label) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) })
}

@Composable
private fun IconBtn(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick, enabled = enabled) { Icon(icon, contentDescription = description) }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGrid(xf: ViewXf) {
    val step = if (xf.scale >= 30f) 1 else 5
    val w = size.width; val h = size.height
    var m = Math.ceil((-xf.offset.x / xf.scale / step).toDouble()).toInt() * step
    while (xf.offset.x + m * xf.scale <= w) { val x = xf.offset.x + m * xf.scale; drawLine(Color(if (m == 0) 0x66FFFFFF else 0x1FFFFFFF), Offset(x, 0f), Offset(x, h)); m += step }
    m = Math.ceil((-xf.offset.y / xf.scale / step).toDouble()).toInt() * step
    while (xf.offset.y + m * xf.scale <= h) { val y = xf.offset.y + m * xf.scale; drawLine(Color(if (m == 0) 0x66FFFFFF else 0x1FFFFFFF), Offset(0f, y), Offset(w, y)); m += step }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDraft(s: EditorState, xf: ViewXf, measurer: TextMeasurer) {
    val c = Color(0xFFFBBF24)
    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
    if (s.tool == PlanTool.RECTANGLE && s.draft.isNotEmpty()) {
        val a = s.draft[0]
        val b = s.dragTo
        drawCircle(c, 9f, xf.toScreen(a))
        if (b != null) {
            val r = Geometry.rect(a, b)
            Geometry.edges(r).forEach { (p, q) -> drawLine(c, xf.toScreen(p), xf.toScreen(q), 4f, pathEffect = dash) }
            dimLabel(measurer, xf.toScreen(r[0]), xf.toScreen(r[1]), r[0].distanceTo(r[1]))
            dimLabel(measurer, xf.toScreen(r[1]), xf.toScreen(r[2]), r[1].distanceTo(r[2]))
        }
        return
    }
    val d = s.draft
    for (i in 1 until d.size) {
        drawLine(c, xf.toScreen(d[i - 1]), xf.toScreen(d[i]), 4f, pathEffect = dash)
        dimLabel(measurer, xf.toScreen(d[i - 1]), xf.toScreen(d[i]), d[i - 1].distanceTo(d[i]))
    }
    d.forEachIndexed { i, p -> drawCircle(if (i == 0 && s.canClose) Color(0xFF4ADE80) else c, if (i == 0) 12f else 8f, xf.toScreen(p)) }
}

/** Edge length on its midpoint, on a dark chip so it reads over any background. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.dimLabel(measurer: TextMeasurer, a: Offset, b: Offset, lengthM: Double) {
    val layout = measurer.measure("%.1f m".format(lengthM), TextStyle(color = Color.White, fontSize = 11.sp), softWrap = false)
    val mid = Offset((a.x + b.x) / 2f - layout.size.width / 2f, (a.y + b.y) / 2f - layout.size.height / 2f)
    drawRect(Color(0xCC000000), mid, Size(layout.size.width.toFloat(), layout.size.height.toFloat()))
    drawText(layout, topLeft = mid)
}
