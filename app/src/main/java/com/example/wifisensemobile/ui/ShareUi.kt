package com.example.wifisensemobile.ui

import com.example.wifisensemobile.text.plural
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.wifisensemobile.heatmap.HeatColors
import com.example.wifisensemobile.cloud.SurveyBundle
import com.example.wifisensemobile.plan.PointsCodec
import com.example.wifisensemobile.viewmodel.ShareUiState
import com.example.wifisensemobile.viewmodel.SharedViewState
import kotlin.math.max
import kotlin.math.min

/** Results -> Share link. Only shown when the cloud is set up, signed in and unlocked. */
@Composable
fun SharePanel(state: ShareUiState, onShare: () -> Unit) {
    val ctx = LocalContext.current
    Panel("Share link") {
        Hint("Uploads an encrypted copy of this survey and gives you a link. The key to open it is inside the link, after the #, and is never sent to the server. Anyone with the whole link can view this survey, read-only, in this app.")
        Button(onClick = onShare, enabled = !state.busy) { Text(if (state.link == null) "Create link" else "Create a new link") }
        if (state.busy) Hint("Encrypting and uploading...")
        state.error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodySmall) }
        state.link?.let { link ->
            Text(link, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                OutlinedButton(onClick = {
                    val clip = ClipData.newPlainText("Wi-Fi survey link", link)    // the link holds the key: keep it out of clipboard previews
                    if (android.os.Build.VERSION.SDK_INT >= 33) clip.description.extras = android.os.PersistableBundle().apply { putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true) }
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
                }) { Text("Copy link") }
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, link) }, "Share link"))
                }) { Text("Share") }
            }
        }
    }
}

/** The read-only view of a shared survey: plan outline and the measured points, coloured by signal. Nothing is saved. */
@Composable
fun SharedSurveyScreen(state: SharedViewState, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding), verticalArrangement = ScreenGap) {
        ScreenTitle("Shared survey", "Read-only")
        when (state) {
            SharedViewState.Loading -> Panel { Text("Downloading and unlocking...") }
            is SharedViewState.Failed -> Panel { Text(state.message, color = Danger) }
            is SharedViewState.Loaded -> Panel(state.bundle.name) {
                SharedPlan(state.bundle)
                Hint("${state.bundle.points.size} measured points, room ${"%.1f".format(state.bundle.widthM)} x ${"%.1f".format(state.bundle.lengthM)} m. Each dot shows its signal in dBm; brighter yellow-green is stronger, darker blue-purple is weaker.")
            }
        }
        OutlinedButton(onClick = onClose) { Text("Close") }
    }
}

@Composable
private fun SharedPlan(b: SurveyBundle) {
    val rooms = b.shapes.filter { it.kind == "ROOM" }.map { PointsCodec.decode(it.points) }.filter { it.size >= 3 }
    val all = rooms.flatten()
    val maxX = max(b.widthM, all.maxOfOrNull { it.x } ?: 0.0).coerceAtLeast(1.0)
    val maxY = max(b.lengthM, all.maxOfOrNull { it.y } ?: 0.0).coerceAtLeast(1.0)
    val fill = MaterialTheme.colorScheme.surfaceVariant; val line = MaterialTheme.colorScheme.outline
    val measurer = rememberTextMeasurer(); val textColor = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.fillMaxWidth().aspectRatio((maxX / maxY).toFloat().coerceIn(0.5f, 2f)).semantics { contentDescription = "Shared plan with ${plural(b.points.size, "reading")}, each labelled in dBm." }) {
        val sc = min(size.width / maxX.toFloat(), size.height / maxY.toFloat())
        fun o(x: Double, y: Double) = Offset(x.toFloat() * sc, y.toFloat() * sc)
        for (r in rooms) {
            val path = Path().apply { r.forEachIndexed { i, p -> o(p.x, p.y).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }
            drawPath(path, fill); drawPath(path, line, style = Stroke(2f))
        }
        for (w in b.walls) drawLine(line, o(w.x1, w.y1), o(w.x2, w.y2), 3f)
        for (p in b.points) {                  // same colour-blind-safe ramp as the signal map, and the dBm value beside each dot
            drawCircle(Color.Black, 9f, o(p.x, p.y)); drawCircle(Color(HeatColors.argb(p.rssi)), 7f, o(p.x, p.y))
            val t = measurer.measure(p.rssi.toInt().toString(), TextStyle(color = textColor, fontSize = 11.sp), softWrap = false)
            val x = (o(p.x, p.y).x + 11f).coerceAtMost((size.width - t.size.width).coerceAtLeast(0f))
            drawText(t, topLeft = Offset(x, (o(p.x, p.y).y - 20f).coerceAtLeast(0f)))
        }
        drawCircle(Color.Black, 9f, o(b.hotspotX, b.hotspotY)); drawCircle(Color.White, 6f, o(b.hotspotX, b.hotspotY))
    }
}
