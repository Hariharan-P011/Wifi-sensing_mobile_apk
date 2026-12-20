package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.wifisensemobile.viewmodel.DroneViewModel
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.NetworksViewModel
import com.example.wifisensemobile.viewmodel.SettingsViewModel

/** Top-level destinations of the bottom bar. Drone watch is reached from Settings, under the Settings tab. */
enum class Destination(val route: String, val icon: ImageVector, val label: String) {
    Diagnose("diagnose", Icons.Outlined.MonitorHeart, "Diagnose"),
    Map("map", Icons.Outlined.Map, "Map"),
    Networks("networks", Icons.Outlined.Wifi, "Networks"),
    Settings("settings", Icons.Outlined.Settings, "Settings")
}

private const val DRONE_ROUTE = "settings/drone"

/** Stateful shell: wires each destination to its own ViewModel. [factory] is the app's ViewModel factory. */
@Composable
fun WifiSenseApp(factory: androidx.lifecycle.ViewModelProvider.Factory, onScan: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { d ->
                    val selected = current?.hierarchy?.any { it.route == d.route || (d == Destination.Settings && it.route == DRONE_ROUTE) } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            nav.navigate(d.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(d.icon, contentDescription = null) },
                        label = { Text(d.label) }
                    )
                }
            }
        }
    ) { padding ->
        Surface(Modifier.fillMaxSize().padding(padding), color = MaterialTheme.colorScheme.background) {
            NavHost(nav, startDestination = Destination.Networks.route) {
                composable(Destination.Diagnose.route) { DiagnoseScreen() }
                composable(Destination.Map.route) {
                    val vm: MapViewModel = viewModel(factory = factory)
                    val scan by vm.scan.collectAsStateWithLifecycle()
                    val survey by vm.survey.collectAsStateWithLifecycle()
                    val saved by vm.savedSurveys.collectAsStateWithLifecycle()
                    HeatmapScreen(vm, scan, survey, saved, onScan)
                }
                composable(Destination.Networks.route) {
                    val vm: NetworksViewModel = viewModel(factory = factory)
                    val scan by vm.scan.collectAsStateWithLifecycle()
                    NetworksScreen(scan, onScan, vm::setAutoScan, vm::setMyHotspot)
                }
                composable(Destination.Settings.route) {
                    val vm: SettingsViewModel = viewModel(factory = factory)
                    val scan by vm.scan.collectAsStateWithLifecycle()
                    SettingsScreen(scan.autoScan, vm::setAutoScan, onOpenDrone = { nav.navigate(DRONE_ROUTE) })
                }
                composable(DRONE_ROUTE) {
                    val vm: DroneViewModel = viewModel(factory = factory)
                    val scan by vm.scan.collectAsStateWithLifecycle()
                    DroneScreen(scan, onScan, vm::setAutoScan)
                }
            }
        }
    }
}
