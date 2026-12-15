package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.wifisensemobile.viewmodel.WifiSenseViewModel

@Composable
fun WifiSenseApp(vm: WifiSenseViewModel, onScan: () -> Unit) {
    val scan by vm.scan.collectAsStateWithLifecycle()
    val survey by vm.survey.collectAsStateWithLifecycle()
    val saved by vm.savedSurveys.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }

    val tabs = listOf("📶" to "Networks", "🗺" to "Heatmap", "🛩" to "Drone")
    Scaffold(
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, (icon, label) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(icon) }, label = { Text(label) })
                }
            }
        }
    ) { padding ->
        Surface(Modifier.fillMaxSize().padding(padding), color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
            Box {
                when (tab) {
                    0 -> NetworksScreen(scan, onScan, vm::setAutoScan, vm::setMyHotspot)
                    1 -> HeatmapScreen(vm, scan, survey, saved, onScan)
                    else -> DroneScreen(scan, onScan, vm::setAutoScan)
                }
            }
        }
    }
}
