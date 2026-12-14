package com.offlinedeviceagent.capture

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object ImportScheduler {
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<DataRetentionWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "offline-device-retention",
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}
