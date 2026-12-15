package com.example.wifisensemobile

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.example.wifisensemobile.ui.WifiSenseApp
import com.example.wifisensemobile.ui.WifiSenseTheme
import com.example.wifisensemobile.viewmodel.WifiSenseViewModel

class MainActivity : ComponentActivity() {
    private val vm: WifiSenseViewModel by viewModels()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) vm.scanNow() else vm.onPermissionDenied()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WifiSenseTheme { WifiSenseApp(vm, onScan = ::requestScan) }
        }
        if (!vm.hasPermission()) permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun requestScan() {
        if (vm.hasPermission()) vm.scanNow() else permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}
