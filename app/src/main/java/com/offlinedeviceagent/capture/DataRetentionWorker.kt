package com.offlinedeviceagent.capture

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.offlinedeviceagent.data.DeviceDatabase

class DataRetentionWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("retention", Context.MODE_PRIVATE)
        val db = DeviceDatabase.get(applicationContext).deviceDao()
        val now = System.currentTimeMillis()
        val cutoffNotifications = cutoff(prefs.getInt("notification", 30), now)
        val cutoffSms = cutoff(prefs.getInt("sms", 30), now)
        val cutoffCalls = cutoff(prefs.getInt("call", 30), now)
        if (cutoffNotifications != null) db.deleteOldNotifications(cutoffNotifications)
        if (cutoffSms != null) db.deleteOldSms(cutoffSms)
        if (cutoffCalls != null) db.deleteOldCalls(cutoffCalls)
        ImportStore.import(applicationContext)
        return Result.success()
    }

    private fun cutoff(days: Int, now: Long): Long? =
        if (days <= 0) null else now - days.toLong() * 24L * 60L * 60L * 1000L
}
