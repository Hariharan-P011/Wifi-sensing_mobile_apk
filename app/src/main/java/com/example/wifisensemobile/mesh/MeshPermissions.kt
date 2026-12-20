package com.example.wifisensemobile.mesh

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Runtime permissions for a multi-phone session, asked when the user first opens Host or Join. */
object MeshPermissions {
    /** [sdk] is the Android API level. Bluetooth and Wi-Fi-device permissions are runtime ones from 31 and 33; below 31 Nearby needs location. */
    fun needed(sdk: Int): List<String> = buildList {
        if (sdk >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_ADVERTISE); add(Manifest.permission.BLUETOOTH_CONNECT) }
        else add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (sdk >= 33) { add(Manifest.permission.NEARBY_WIFI_DEVICES); add(Manifest.permission.POST_NOTIFICATIONS) }
    }

    /** Notifications are asked for but optional (the session runs without the notification being visible). */
    fun required(sdk: Int): List<String> = needed(sdk) - Manifest.permission.POST_NOTIFICATIONS

    fun missing(context: Context, sdk: Int = Build.VERSION.SDK_INT): List<String> =
        needed(sdk).filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }

    const val REASON = "Multi-phone mapping finds the host and helper phones over Bluetooth (no Wi-Fi switch, so every phone stays on the network being measured). " +
        "Android groups this as \"Nearby devices\"; the notification permission shows the session while it runs."
}
