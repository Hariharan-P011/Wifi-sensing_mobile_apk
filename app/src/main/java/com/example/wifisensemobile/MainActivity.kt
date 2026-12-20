package com.example.wifisensemobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.ui.WifiSenseApp
import com.example.wifisensemobile.ui.WifiSenseTheme
import com.example.wifisensemobile.viewmodel.appViewModelFactory

class MainActivity : ComponentActivity() {
    private val container get() = (application as WifiSenseApplication).container
    private val scans get() = container.scanRepository

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (scans.hasPermission()) scans.scanNow() else scans.onPermissionDenied()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val factory = appViewModelFactory(container)
        setContent {
            WifiSenseTheme { WifiSenseApp(factory, onScan = ::requestScan) }
        }
        container.exports.purgeOld()          // report files in the cache expire after 24 h
        if (!scans.hasPermission()) permissionLauncher.launch(WifiScanner.permissionsToRequest())
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) scans.shutdown()
    }

    private fun requestScan() {
        if (scans.hasPermission()) scans.scanNow() else permissionLauncher.launch(WifiScanner.permissionsToRequest())
    }
}
