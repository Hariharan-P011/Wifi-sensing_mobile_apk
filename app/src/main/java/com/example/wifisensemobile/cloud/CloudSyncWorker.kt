package com.example.wifisensemobile.cloud

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.wifisensemobile.WifiSenseApplication
import java.util.concurrent.TimeUnit

/** Opt-in background sync: runs about daily, only on an unmetered network while charging. */
class CloudSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        (applicationContext as WifiSenseApplication).container.cloudController.doSync()
        Result.success()
    } catch (e: CloudCryptoException) {
        Result.failure()          // not signed in / no key / nothing enabled: retrying would not help
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        private const val NAME = "cloud-sync"
        fun schedule(context: Context, on: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!on) { wm.cancelUniqueWork(NAME); return }
            val req = PeriodicWorkRequestBuilder<CloudSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).build()).build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
