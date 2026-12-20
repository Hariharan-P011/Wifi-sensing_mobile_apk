package com.example.wifisensemobile.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.wifisensemobile.export.ExportKind
import com.example.wifisensemobile.export.ExportedFile
import com.example.wifisensemobile.viewmodel.ExportUiState
import com.example.wifisensemobile.viewmodel.ExportViewModel
import com.example.wifisensemobile.viewmodel.SurveyUiState
import com.example.wifisensemobile.export.availableLayers

/** Results -> Export report: options, create PDF / PNG / CSV, then Share (the only thing that sends a file anywhere). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportPanel(
    state: ExportUiState, layers: List<Pair<String, String>>,
    onHide: (Boolean) -> Unit, onLabel: (String) -> Unit, onToggle: (String) -> Unit,
    onCreate: (ExportKind) -> Unit, onShare: (ExportedFile) -> Unit
) {
    Panel("Export report") {
        Hint("PDF with the plan, maps, model, recommendations and the latest diagnosis; a PNG of the map; a CSV of the points. Files stay on this phone until you tap Share, and are deleted after 24 hours.")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Hide network addresses", Modifier.weight(1f))
            Switch(state.hideAddresses, onHide, modifier = Modifier.semantics { contentDescription = "Hide network addresses" })
        }
        Hint(if (state.hideAddresses) "Addresses (BSSIDs) are hashed with a one-time salt and network names are left out." else "Network names and addresses will be in the files. BSSIDs are location data: share with care.")
        if (state.hideAddresses) OutlinedTextField(
            value = state.label, onValueChange = onLabel, label = { Text("Name for this network in the report (optional)") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Text("Maps to include (PDF); the PNG uses the first ticked one", style = MaterialTheme.typography.labelMedium)
        layers.forEach { (id, name) ->
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(id in state.layers, { onToggle(id) }); Text(name) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
            ExportKind.entries.forEach { k -> Button(onClick = { onCreate(k) }, enabled = !state.busy) { Text(k.label) } }
        }
        if (state.busy) Hint("Creating the file...")
        state.error?.let { Text(it, color = Danger, style = MaterialTheme.typography.bodySmall) }
        state.files.forEach { f ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${f.kind.label}: ${f.file.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { onShare(f) }) { Text("Share") }
            }
        }
    }
}

/** Wires [ExportPanel] to the [ExportViewModel] and the system share sheet. */
@Composable
internal fun ExportSection(export: ExportViewModel, survey: SurveyUiState, state: ExportUiState) {
    val ctx = LocalContext.current
    ExportPanel(state, availableLayers(survey), export::setHide, export::setLabel, export::toggleLayer, { export.create(it, survey) }) { f ->
        val send = Intent(Intent.ACTION_SEND).apply {
            type = f.kind.mime
            putExtra(Intent.EXTRA_STREAM, export.uri(f.file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Share ${f.kind.label}"))
    }
}
