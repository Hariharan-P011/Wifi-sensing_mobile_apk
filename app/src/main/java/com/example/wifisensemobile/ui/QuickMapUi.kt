package com.example.wifisensemobile.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wifisensemobile.mode.UiMode
import com.example.wifisensemobile.plan.QuickRoom
import com.example.wifisensemobile.plan.QuickRooms
import com.example.wifisensemobile.survey.Accuracy
import com.example.wifisensemobile.survey.SurveyPreset
import com.example.wifisensemobile.text.plural
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.SurveyStage
import com.example.wifisensemobile.viewmodel.SurveyUiState
import com.example.wifisensemobile.viewmodel.reachable
import kotlin.math.min

/** Survey start: what is it for (a preset: only defaults change) and how thorough (the accuracy slider, with a reset when it is not the default). */
@Composable
internal fun PresetPanel(s: SurveyUiState, onPreset: (SurveyPreset) -> Unit, onAccuracy: (Accuracy) -> Unit) {
    Panel("What do you want to check?") {
        SurveyPreset.entries.forEach { p ->
            val picked = s.preset == p
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected = picked, onClick = { onPreset(p) }, role = Role.RadioButton),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = picked, onClick = null)
                Column(Modifier.padding(start = Dimens.s)) {
                    Text(p.label, fontWeight = FontWeight.SemiBold)
                    Hint(p.summary)
                }
            }
        }
        AccuracySlider(s, onAccuracy)
    }
}

/** Quick / Normal / Thorough. A dot shows it differs from the default, with "Reset" (same pattern as Settings). Advanced and up also see the numbers. */
@Composable
internal fun AccuracySlider(s: SurveyUiState, onAccuracy: (Accuracy) -> Unit) {
    val changed = s.accuracy != Accuracy.DEFAULT
    val numbers = showsAt(UiMode.ADVANCED)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Text("Accuracy", fontWeight = FontWeight.SemiBold)
        if (changed) Box(Modifier.size(8.dp).background(Teal, CircleShape).semantics { contentDescription = "Changed from default" })
        Box(Modifier.weight(1f))
        Text(s.accuracy.label, color = Teal, fontWeight = FontWeight.SemiBold)
    }
    Slider(
        value = s.accuracy.ordinal.toFloat(), onValueChange = { onAccuracy(Accuracy.entries[it.toInt().coerceIn(0, 2)]) }, valueRange = 0f..2f, steps = 1,
        modifier = Modifier.semantics { contentDescription = "Accuracy"; stateDescription = s.accuracy.label }
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Accuracy.entries.forEach { Hint(it.label) } }
    Hint("Aim for about ${plural(s.targetReadings, "reading")}" + if (numbers) ", ${s.accuracy.samples} samples each (when the phone is connected to the router)." else ". More readings take longer and give a firmer answer.")
    if (changed) TextButton(onClick = { onAccuracy(Accuracy.DEFAULT) }) { Text("Reset to default") }
}

private val roomSuggestions = listOf("Living room", "Bedroom", "Kitchen", "Office", "Bathroom", "Hall", "Dining room", "Bedroom 2")

/**
 * "Add room: name + width x length", rooms placed side by side (drag to rearrange), each with a rename field and a star
 * ("important": the advice weighs it x3). Produces an ordinary plan, so walls, model and advice work as for a drawn plan.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickRoomsPanel(s: SurveyUiState, vm: MapViewModel, showDrawSwitch: Boolean) {
    val rooms = s.quickRooms
    Panel("Your rooms") {
        if (rooms == null) {
            Text("This plan has shapes that typed rooms cannot show.")
            OutlinedButton(onClick = { vm.setQuickMode(false) }) { Text("Use the drawing tools") }
            return@Panel
        }
        if (rooms.isEmpty()) Hint("Type each room's name and size, then press Add room. Rooms line up side by side; press and hold one to move it.")
        AddRoomForm(rooms.size, s.preset, vm)      // first, so it stays where the thumb is while the room list grows below it
        if (rooms.isNotEmpty()) {
            QuickCanvas(rooms, vm::moveQuickRoom)
            Hint("Press and hold a room, then drag to move it, or use the move buttons under each room. Rooms that touch share a wall.")
            rooms.forEachIndexed { i, r -> RoomRow(i, r, vm) }
        }
        s.fieldError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (showDrawSwitch) TextButton(onClick = { vm.setQuickMode(false) }) { Text("Draw the plan instead") }
    }
}

@Composable
private fun RoomRow(i: Int, r: QuickRoom, vm: MapViewModel) {
    var text by remember(i) { mutableStateOf(r.name) }      // local so a cleared field can stay empty while the plan falls back to "Room n"
    var movePanel by rememberSaveable(i) { mutableStateOf(false) }
    val name = r.name.ifBlank { "room ${i + 1}" }
    val moves = listOf("left" to (-MOVE_STEP to 0.0), "right" to (MOVE_STEP to 0.0), "up" to (0.0 to -MOVE_STEP), "down" to (0.0 to MOVE_STEP))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.xs)) {
        OutlinedTextField(
            text, { text = it; vm.renameQuickRoom(i, it) },
            Modifier.weight(1f).semantics { customActions = moves.map { (dir, d) -> CustomAccessibilityAction("Move $name $dir") { vm.moveQuickRoom(i, r.x + d.first, r.y + d.second); true } } },      // TalkBack: no press-and-hold needed
            singleLine = true, label = { Text("Room ${i + 1}") }, supportingText = { Text(QuickRoomText.size(r)) }
        )
        StarToggle(name, r.important) { vm.setQuickRoomImportant(i, it) }
        IconButton(onClick = { vm.removeQuickRoom(i) }, Modifier.size(48.dp)) { Icon(Icons.Filled.Delete, contentDescription = "Remove $name") }
    }
    TextButton(onClick = { movePanel = !movePanel }, Modifier.heightIn(min = 48.dp)) { Text(if (movePanel) "Hide move buttons" else "Move $name with buttons") }
    if (movePanel) FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
        moves.forEach { (dir, d) ->
            OutlinedButton(onClick = { vm.moveQuickRoom(i, r.x + d.first, r.y + d.second) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Move $name $dir by half a metre" }) { Text(dir.replaceFirstChar { it.uppercase() }) }
        }
    }
}

private const val MOVE_STEP = 0.5

internal object QuickRoomText {
    fun size(r: QuickRoom) = "${com.example.wifisensemobile.data.formatMetres(r.widthM)} x ${com.example.wifisensemobile.data.formatMetres(r.lengthM)} m"
}

/** The "important room" star: 48 dp target, announces its state. */
@Composable
internal fun StarToggle(roomName: String, on: Boolean, onChange: (Boolean) -> Unit) {
    IconButton(
        onClick = { onChange(!on) },
        Modifier.size(48.dp).semantics { contentDescription = "Important room: $roomName"; stateDescription = if (on) "Important" else "Not important" }
    ) { Icon(if (on) Icons.Filled.Star else Icons.Outlined.StarOutline, contentDescription = null, tint = if (on) Amber else Muted) }
}

@Composable
private fun AddRoomForm(count: Int, preset: SurveyPreset, vm: MapViewModel) {
    var name by rememberSaveable(count) { mutableStateOf(roomSuggestions[count % roomSuggestions.size]) }
    var w by rememberSaveable { mutableStateOf("4") }
    var l by rememberSaveable { mutableStateOf("4") }
    val full = preset.maxRooms?.let { count >= it } == true
    if (full) { Hint("A quick check covers one room. Pick Whole home above to add more."); return }
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Room name") })
    val big = LocalDensity.current.fontScale > 1.3f      // large text: one field per line, so the labels never wrap onto the border
    val widthField: @Composable (Modifier) -> Unit = { m -> OutlinedTextField(w, { w = it }, m, singleLine = true, label = { Text("Width (m)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) }
    val lengthField: @Composable (Modifier) -> Unit = { m -> OutlinedTextField(l, { l = it }, m, singleLine = true, label = { Text("Length (m)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) }
    if (big) { widthField(Modifier.fillMaxWidth()); lengthField(Modifier.fillMaxWidth()) }
    else Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s), verticalAlignment = Alignment.CenterVertically) {
        widthField(Modifier.weight(1f)); Text("x"); lengthField(Modifier.weight(1f))
    }
    Button(onClick = { vm.addQuickRoom(name, w.replace(',', '.').toDoubleOrNull() ?: 0.0, l.replace(',', '.').toDoubleOrNull() ?: 0.0) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Add room") }
}

/** The typed rooms to scale; a drag that starts on a room moves it (a drag on empty space scrolls the page). */
@Composable
private fun QuickCanvas(rooms: List<QuickRoom>, onMove: (Int, Double, Double) -> Unit) {
    val measurer = rememberTextMeasurer()
    val now by rememberUpdatedState(rooms)
    val move by rememberUpdatedState(onMove)
    val right = (rooms.maxOfOrNull { it.right } ?: 4.0) + 1.0
    val bottom = (rooms.maxOfOrNull { it.bottom } ?: 4.0) + 1.0
    val fill = Color(0xFF14313F); val edge = Color(0xFFA9BCD0); val star = Color(0xFFFBBF24)
    Canvas(
        Modifier.fillMaxWidth().height(220.dp)
            .semantics { contentDescription = "Room layout: ${rooms.joinToString { "${it.name} ${QuickRoomText.size(it)}" }}. Press and hold a room, then drag to move it, or use the move buttons in the room list." }
            .pointerInput(right, bottom) {
                val sc = min(size.width / right, size.height / bottom).toFloat()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val (mx, my) = (down.position.x / sc).toDouble() to (down.position.y / sc).toDouble()
                    val i = now.indexOfLast { mx in it.x..it.right && my in it.y..it.bottom }
                    if (i < 0) return@awaitEachGesture
                    val r0 = now[i]
                    awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture      // a quick swipe over a room still scrolls the page; press and hold to move it
                    drag(down.id) { change ->
                        change.consume()
                        val d = change.position - down.position
                        move(i, r0.x + d.x / sc, r0.y + d.y / sc)
                    }
                }
            }
    ) {
        val sc = min(size.width / right, size.height / bottom).toFloat()
        rooms.forEach { r ->
            val tl = Offset(r.x.toFloat() * sc, r.y.toFloat() * sc); val sz = Size(r.widthM.toFloat() * sc, r.lengthM.toFloat() * sc)
            drawRect(fill, tl, sz); drawRect(edge, tl, sz, style = Stroke(3f))
            val label = (if (r.important) "\u2605 " else "") + r.name.ifBlank { "Room" }
            val t = measurer.measureCapped(this, label, TextStyle(color = if (r.important) star else Color.White, fontSize = 12.sp), maxLines = 2, softWrap = true, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (sz.width - 8f).toInt().coerceAtLeast(1)))
            drawText(t, topLeft = Offset(tl.x + 6f, tl.y + 4f))
            val d = measurer.measureCapped(this, QuickRoomText.size(r), TextStyle(color = Color(0xFFB8C7D4), fontSize = 10.sp), softWrap = false)
            drawText(d, topLeft = Offset(tl.x + 6f, (tl.y + sz.height - d.size.height - 4f).coerceAtLeast(tl.y + 4f)))
        }
    }
}

/** Sticky bar at the bottom of the survey: the step's one-line hint, Back and Next. Stays visible while drawing and measuring. */
@Composable
internal fun StepBar(s: SurveyUiState, vm: MapViewModel) {
    val (back, next) = stepButtons(s)
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = Dimens.m, vertical = Dimens.s), verticalArrangement = Arrangement.spacedBy(Dimens.xs)) {
            Text(stepHint(s), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 1, maxLines = 3)
            val big = LocalDensity.current.fontScale > 1.3f      // large text: the two buttons would squeeze each other, so stack them full width
            val backButton: @Composable (Modifier) -> Unit = { m -> if (back != null) OutlinedButton(onClick = vm::goBack, modifier = m.heightIn(min = 48.dp)) { Text(back) } }      // no earlier step: no button (a greyed one looked invisible)
            val nextButton: @Composable (Modifier) -> Unit = { m -> Button(onClick = vm::goNext, enabled = next.enabled, modifier = m.heightIn(min = 48.dp)) { Text(next.label) } }
            if (big) Column(verticalArrangement = Arrangement.spacedBy(Dimens.s)) { nextButton(Modifier.fillMaxWidth()); backButton(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) { backButton(Modifier); nextButton(Modifier.weight(1f)) }
        }
    }
}

internal data class NextButton(val label: String, val enabled: Boolean)

/** Back is null when there is no earlier step (the system Back then leaves the Map tab). */
internal fun stepButtons(s: SurveyUiState): Pair<String?, NextButton> = when (s.stage) {
    SurveyStage.PLAN -> (if (s.planReturn) "Cancel" else null) to NextButton(if (s.planReturn) "Apply plan" else "Next: place the router", s.reachable(SurveyStage.HOTSPOT))
    SurveyStage.HOTSPOT -> "Back" to NextButton("Start measuring", s.reachable(SurveyStage.MEASURE))
    SurveyStage.MEASURE -> "Back" to NextButton("See results", s.reachable(SurveyStage.RESULTS) && !s.measuring)
    SurveyStage.RESULTS -> "Add readings" to NextButton("New survey", true)
}

internal fun stepHint(s: SurveyUiState): String = when (s.stage) {
    SurveyStage.PLAN -> when {
        s.planReturn -> "Change the rooms, then apply. Your readings are kept."
        s.quickMode -> if (s.reachable(SurveyStage.HOTSPOT)) "Rooms ready. Continue, or add another room." else "Add at least one room: a name and its size."
        else -> if (s.reachable(SurveyStage.HOTSPOT)) "Draw the rest of the rooms, walls and doors, then continue." else "Draw at least one room with the Rectangle or Polygon tool."
    }
    SurveyStage.HOTSPOT -> when {
        s.hotspotPos == null -> "Tap the plan where the router stands."
        s.hotspotBssid.isBlank() -> "Now pick the router's network in the list."
        s.points.isNotEmpty() && s.hotspotAtReadings != s.hotspotPos to s.hotspotBssid -> "Changing the router spot or network clears the ${plural(s.points.size, "reading")} taken so far."
        else -> "Router set. Start measuring."
    }
    SurveyStage.MEASURE -> when {
        s.measuring -> "Measuring. Hold still."
        s.points.size < com.example.wifisensemobile.heatmap.HeatmapModel.MIN_POINTS_FOR_MAP -> "Stand in a room and tap that spot on the plan. ${com.example.wifisensemobile.heatmap.HeatmapModel.MIN_POINTS_FOR_MAP - s.points.size} more to build the map."
        s.points.size < s.targetReadings -> "${plural(s.points.size, "reading")} of about ${s.targetReadings}. Cover every room, then see the results."
        else -> "Enough readings. See the results."
    }
    SurveyStage.RESULTS -> s.grid?.let { com.example.wifisensemobile.recommend.Headline.barHint(com.example.wifisensemobile.recommend.RoomStatuses.of(s.plan, it)) } ?: "Add readings to firm the answer up."
}

/** Plan, Router, Measure, Results: done steps show a tick, the current one is highlighted; a step that can be reached is tappable. */
@Composable
internal fun StepHeader(current: SurveyStage, reachable: (SurveyStage) -> Boolean = { false }, onStep: (SurveyStage) -> Unit = {}) {
    val labels = listOf("Plan", "Router", "Measure", "Results")
    val now = current.ordinal
    val big = LocalDensity.current.fontScale > 1.3f
    Column {
    Row(Modifier.fillMaxWidth().semantics { contentDescription = "Step ${now + 1} of 4: ${labels[now]}" }, horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEachIndexed { i, label ->
            val active = i == now
            val color = if (i <= now) MaterialTheme.colorScheme.primary else Muted
            val stage = SurveyStage.entries[i]
            val canGo = !active && reachable(stage)
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .then(if (canGo) Modifier.selectable(selected = false, onClick = { onStep(stage) }, role = Role.Button) else Modifier)
                    .semantics { if (canGo) contentDescription = "Go to step ${i + 1}: $label" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Dimens.xs, Alignment.CenterVertically)
            ) {
                Box(
                    Modifier.size(28.dp).background(if (active) color else Color.Transparent, CircleShape).border(2.dp, color, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (i < now) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = color)
                    else Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = if (active) MaterialTheme.colorScheme.onPrimary else color)
                }
                if (!big) Text(label, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, maxLines = 1, softWrap = false)
            }
        }
    }
    if (big) Text("Step ${now + 1} of 4: ${labels[now]}", Modifier.padding(top = Dimens.xs), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)      // large text: no room for four labels, name only the current step
    }
}
