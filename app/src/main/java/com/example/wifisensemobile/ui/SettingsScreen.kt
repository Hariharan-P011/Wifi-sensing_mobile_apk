package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.wifisensemobile.mode.SettingsSearch
import com.example.wifisensemobile.mode.UiMode
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.wifisensemobile.cloud.CloudUiState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    autoScan: Boolean, onAutoScan: (Boolean) -> Unit, onOpenDrone: () -> Unit, versionName: String = appVersion(),
    cloud: CloudUiState = CloudUiState(), cloudActions: CloudActions = CloudActions(),
    mode: UiMode = UiMode.DEFAULT, onMode: (UiMode) -> Unit = {}
) {
    var showAbout by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    CompositionLocalProvider(LocalSettingsQuery provides query, LocalUiMode provides mode) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding), verticalArrangement = ScreenGap) {
            ScreenTitle("Settings")
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search settings") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "Clear search") } }
            )
            SettingCard(
                "Mode", "How much detail the app shows. Switching never loses data.", keywords = "simple advanced expert detail level",
                changed = mode != UiMode.DEFAULT, onReset = { onMode(UiMode.DEFAULT) },
                below = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimens.s)) {
                        UiMode.entries.forEach { m -> FilterChip(mode == m, { onMode(m) }, { Text(m.label) }) }
                    }
                    Hint(mode.summary)
                }
            )
            SettingCard(
                "Auto scan", "Scan every 30 s while the app is open.", keywords = "scan wifi networks",
                changed = autoScan, onReset = { onAutoScan(false) },
                trailing = { Switch(checked = autoScan, onCheckedChange = onAutoScan) }
            )
            SettingCard("Drone watch (experimental)", "Looks for Wi-Fi links that resemble a drone.", keywords = "drone detection", minMode = UiMode.EXPERT, onClick = onOpenDrone,
                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Muted) })
            if (SettingsSearch.matches(query, "cloud backup sync account sign in passphrase share encrypted")) CloudSection(cloud, cloudActions)
            SettingCard("About", "Version $versionName", keywords = "version licence", onClick = { showAbout = true },
                trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Muted) })
            if (query.isNotBlank()) Hint("Search looks through the settings shown in the ${mode.label} mode.")
        }
    }
    if (showAbout) AlertDialog(
        onDismissRequest = { showAbout = false },
        confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } },
        title = { Text("Wi-Fi Sense") },
        text = { Text("Version $versionName\n\nAnalyses nearby Wi-Fi. Everything stays on this phone unless you turn on the optional cloud backup.") }
    )
}

@Composable
private fun appVersion(): String {
    val ctx = LocalContext.current
    return remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty() } catch (_: PackageManager.NameNotFoundException) { "" }
    }
}
