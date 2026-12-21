package com.example.wifisensemobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.result.contract.ActivityResultContracts
import com.example.wifisensemobile.scanner.WifiScanner
import com.example.wifisensemobile.ui.WifiSenseApp
import com.example.wifisensemobile.ui.WifiSenseTheme
import com.example.wifisensemobile.viewmodel.appViewModelFactory

class MainActivity : ComponentActivity() {
    private val container get() = (application as WifiSenseApplication).container
    private val scans get() = container.scanRepository

    /** A `wifisense://s/<id>#k=<key>` link that opened the app: shown read-only until closed. */
    private var sharedLink by androidx.compose.runtime.mutableStateOf<String?>(null)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (scans.hasPermission()) scans.scanNow() else scans.onPermissionDenied()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val factory = appViewModelFactory(container)
        // after a recreate, restore what the viewer showed (null if the user closed it); first launch reads the link
        sharedLink = if (savedInstanceState != null) savedInstanceState.getString(KEY_SHARED) else intent?.data?.toString()
        consumeLink()
        setContent {
            WifiSenseTheme { WifiSenseApp(factory, onScan = ::requestScan, sharedLink = sharedLink, onCloseShared = { sharedLink = null }) }
        }
        container.exports.purgeOld()          // report files in the cache expire after 24 h
        // First run: the Diagnose welcome card explains why Location is needed and asks itself; later launches ask here as before.
        if (!scans.hasPermission() && container.uiSettings.introSeen.value) permissionLauncher.launch(WifiScanner.permissionsToRequest())
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.data?.let { sharedLink = it.toString() }
        setIntent(intent); consumeLink()
    }

    /** The link is handled once: clear it from the activity's intent so a recreate (rotation, process restore) does not reopen it. */
    private fun consumeLink() { setIntent(android.content.Intent(intent).setData(null)) }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SHARED, sharedLink)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) scans.shutdown()
    }

    private fun requestScan() {
        if (scans.hasPermission()) scans.scanNow() else permissionLauncher.launch(WifiScanner.permissionsToRequest())
    }

    private companion object { const val KEY_SHARED = "shared_link" }
}
