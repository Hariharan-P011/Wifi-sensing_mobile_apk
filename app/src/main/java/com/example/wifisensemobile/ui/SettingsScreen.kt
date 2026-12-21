package com.example.wifisensemobile.ui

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

@Composable
fun SettingsScreen(
    autoScan: Boolean, onAutoScan: (Boolean) -> Unit, onOpenDrone: () -> Unit, versionName: String = appVersion(),
    cloud: CloudUiState = CloudUiState(), cloudActions: CloudActions = CloudActions()
) {
    var showAbout by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding), verticalArrangement = ScreenGap) {
        ScreenTitle("Settings")
        Panel {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Auto scan")
                    Hint("Scan every 30 s while the app is open.")
                }
                Switch(checked = autoScan, onCheckedChange = onAutoScan)
            }
        }
        Panel { SettingsRow("Drone watch (experimental)", "Looks for Wi-Fi links that resemble a drone.", onOpenDrone) }
        CloudSection(cloud, cloudActions)
        Panel { SettingsRow("About", "Version $versionName", { showAbout = true }) }
    }
    if (showAbout) AlertDialog(
        onDismissRequest = { showAbout = false },
        confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } },
        title = { Text("Wi-Fi Sense") },
        text = { Text("Version $versionName\n\nAnalyses nearby Wi-Fi. Everything stays on this phone unless you turn on the optional cloud backup.") }
    )
}

@Composable
private fun SettingsRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Hint(subtitle)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Muted)
    }
}

@Composable
private fun appVersion(): String {
    val ctx = LocalContext.current
    return remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty() } catch (_: PackageManager.NameNotFoundException) { "" }
    }
}
