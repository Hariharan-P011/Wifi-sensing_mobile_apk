package com.example.wifisensemobile.mesh

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.example.wifisensemobile.MainActivity
import com.example.wifisensemobile.WifiSenseApplication

/** Foreground service that keeps a multi-phone session alive (connectedDevice | location) and shows a notification with Stop. */
class MeshService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            (application as WifiSenseApplication).container.mesh.stop()
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Multi-phone session", NotificationManager.IMPORTANCE_LOW))
        val flagsPi = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val stop = PendingIntent.getService(this, 1, Intent(this, MeshService::class.java).setAction(ACTION_STOP), flagsPi)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), flagsPi)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Wi-Fi Sense: multi-phone session running")
            .setContentText("Tap to open. Stop ends the session for everyone.")
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        // Location type only when location is granted (API 31+ refuses it otherwise); a refusal retries without it. startForeground must always succeed, or the system kills the app.
        val location = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        val device = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, if (location) device or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else device)
            else startForeground(ID, n)
        } catch (e: SecurityException) {
            try { if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, device) else throw e }
            catch (e2: SecurityException) { stopSelf() }   // nothing allowed: the session still runs while the app is open
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "mesh"
        private const val ID = 4201
        const val ACTION_STOP = "com.example.wifisensemobile.mesh.STOP"

        fun setRunning(context: Context, on: Boolean) {
            val i = Intent(context, MeshService::class.java)
            try { if (on) context.startForegroundService(i) else context.stopService(i) } catch (e: Exception) { /* not allowed from here (e.g. background start): the session still works in the app */ }
        }
    }
}
