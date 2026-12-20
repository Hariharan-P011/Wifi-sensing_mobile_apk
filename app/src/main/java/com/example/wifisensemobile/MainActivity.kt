package com.example.wifisensemobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.ui.WifiSenseApp
import com.example.wifisensemobile.ui.WifiSenseTheme
import com.example.wifisensemobile.viewmodel.WifiSenseViewModel

class MainActivity : ComponentActivity() {
    private val vm: WifiSenseViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (vm.hasPermission()) vm.scanNow() else vm.onPermissionDenied()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WifiSenseTheme { WifiSenseApp(vm, onScan = ::requestScan) }
        }
        if (!vm.hasPermission()) permissionLauncher.launch(WifiScanner.requiredPermissions())
    }

    private fun requestScan() {
        if (vm.hasPermission()) vm.scanNow() else permissionLauncher.launch(WifiScanner.requiredPermissions())
    }
}
