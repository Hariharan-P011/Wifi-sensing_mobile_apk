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
import androidx.compose.foundation.layout.safeDrawingPadding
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
import com.example.wifisensemobile.viewmodel.DiagnoseViewModel
import com.example.wifisensemobile.viewmodel.DroneViewModel
import com.example.wifisensemobile.viewmodel.ExportViewModel
import com.example.wifisensemobile.viewmodel.MapViewModel
import com.example.wifisensemobile.viewmodel.MeshViewModel
import androidx.compose.runtime.remember
import com.example.wifisensemobile.viewmodel.NetworksViewModel
import com.example.wifisensemobile.viewmodel.SettingsViewModel
import com.example.wifisensemobile.viewmodel.UiModeViewModel

/** Top-level destinations of the bottom bar. Drone watch is reached from Settings, under the Settings tab. */
enum class Destination(val route: String, val icon: ImageVector, val label: String) {
    Diagnose("diagnose", Icons.Outlined.MonitorHeart, "Diagnose"),
    Map("map", Icons.Outlined.Map, "Map"),
    Networks("networks", Icons.Outlined.Wifi, "Networks"),
    Settings("settings", Icons.Outlined.Settings, "Settings")
}

private const val DRONE_ROUTE = "settings/drone"
private const val MESH_HOST = "map/mesh/host"
private const val MESH_JOIN = "map/mesh/join"

/** Stateful shell: wires each destination to its own ViewModel. [factory] is the app's ViewModel factory. */
@Composable
fun WifiSenseApp(factory: androidx.lifecycle.ViewModelProvider.Factory, onScan: () -> Unit, sharedLink: String? = null, onCloseShared: () -> Unit = {}) {
    if (sharedLink != null) {
        val vm: com.example.wifisensemobile.viewmodel.SharedSurveyViewModel = viewModel(factory = factory)
        androidx.compose.runtime.LaunchedEffect(sharedLink) { vm.open(sharedLink) }
        val st by vm.state.collectAsStateWithLifecycle()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { androidx.compose.foundation.layout.Box(Modifier.safeDrawingPadding()) { SharedSurveyScreen(st, onCloseShared) } }
        return
    }
    val modeVm: UiModeViewModel = viewModel(factory = factory)
    val mode by modeVm.mode.collectAsStateWithLifecycle()
    androidx.compose.runtime.CompositionLocalProvider(LocalUiMode provides mode) { AppShell(factory, onScan, modeVm) }
}

@Composable
private fun AppShell(factory: androidx.lifecycle.ViewModelProvider.Factory, onScan: () -> Unit, modeVm: UiModeViewModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { d ->
                    val selected = current?.hierarchy?.any { it.route == d.route || (d == Destination.Map && (it.route == MESH_HOST || it.route == MESH_JOIN)) || (d == Destination.Settings && it.route == DRONE_ROUTE) } == true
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
            NavHost(nav, startDestination = Destination.Diagnose.route) {
                composable(Destination.Diagnose.route) {
                    val vm: DiagnoseViewModel = viewModel(factory = factory)
                    val state by vm.state.collectAsStateWithLifecycle()
                    val history by vm.history.collectAsStateWithLifecycle()
                    val introSeen by modeVm.introSeen.collectAsStateWithLifecycle()
                    DiagnoseScreen(state, history, vm::setLabel, { onScan(); vm.run() }, vm::delete,     // onScan asks for the permissions on first use
                        introSeen = introSeen, onIntroDone = { modeVm.dismissIntro(); onScan() })
                }
                composable(Destination.Map.route) {
                    val vm: MapViewModel = viewModel(factory = factory)
                    val scan by vm.scan.collectAsStateWithLifecycle()
                    val survey by vm.survey.collectAsStateWithLifecycle()
                    val saved by vm.savedSurveys.collectAsStateWithLifecycle()
                    val mesh: MeshViewModel = viewModel(factory = factory)
                    val helper by mesh.helper.collectAsStateWithLifecycle()
                    val helping = survey.meshHelper
                    // The helper's own measuring screen, with the session banner on top
                    val export: ExportViewModel = viewModel(factory = factory)
                    val share: com.example.wifisensemobile.viewmodel.ShareViewModel = viewModel(factory = factory)
                    HeatmapScreen(vm, scan, survey, saved, export = export, share = share, onMode = modeVm::setMode, onOpenMesh = { host -> nav.navigate(if (host) MESH_HOST else MESH_JOIN) },
                        banner = if (helping && helper != null) ({ HelperBanner(helper!!, survey.meshInfo, mesh::stop) }) else null, onScan = onScan)
                }
                composable(MESH_HOST) {
                    val mapEntry = remember(it) { nav.getBackStackEntry(Destination.Map.route) }
                    val vm: MapViewModel = viewModel(mapEntry, factory = factory)
                    val mesh: MeshViewModel = viewModel(factory = factory)
                    val survey by vm.survey.collectAsStateWithLifecycle()
                    val host by mesh.host.collectAsStateWithLifecycle()
                    val payload by mesh.payload.collectAsStateWithLifecycle()
                    HostRoute(mesh, vm, survey, host, payload, onBack = { nav.popBackStack() })
                }
                composable(MESH_JOIN) {
                    val mapEntry = remember(it) { nav.getBackStackEntry(Destination.Map.route) }
                    val vm: MapViewModel = viewModel(mapEntry, factory = factory)
                    val mesh: MeshViewModel = viewModel(factory = factory)
                    val helper by mesh.helper.collectAsStateWithLifecycle()
                    JoinRoute(mesh, helper, onBack = { nav.popBackStack() })
                }
                composable(Destination.Networks.route) {
                    val vm: NetworksViewModel = viewModel(factory = factory)
                    val scan by vm.scan.collectAsStateWithLifecycle()
                    NetworksScreen(scan, onScan, vm::setAutoScan, vm::setMyHotspot)
                }
                composable(Destination.Settings.route) {
                    val vm: SettingsViewModel = viewModel(factory = factory)
                    val scan by vm.scan.collectAsStateWithLifecycle()
                    val cloud by vm.cloud.state.collectAsStateWithLifecycle()
                    val c = vm.cloud
                    val activity = androidx.compose.ui.platform.LocalContext.current       // the Google account sheet needs an Activity
                    val actions = remember(c, activity) { CloudActions(c::signIn, c::register, c::signOut, c::createPassphrase, c::unlock, c::setBackup, c::setSync, c::setPhotos, c::setDiagnoses, c::setPeriodic, c::syncNow, { pw -> c.deleteEverything(pw, activity) }, { c.signInWithGoogle(activity) }) }
                    SettingsScreen(scan.autoScan, vm::setAutoScan, onOpenDrone = { nav.navigate(DRONE_ROUTE) }, cloud = cloud, cloudActions = actions, mode = LocalUiMode.current, onMode = modeVm::setMode)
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
