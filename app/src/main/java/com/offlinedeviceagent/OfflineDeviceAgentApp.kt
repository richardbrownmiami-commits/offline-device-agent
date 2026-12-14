package com.offlinedeviceagent

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.offlinedeviceagent.capture.CrashReporter
import com.offlinedeviceagent.capture.ImportScheduler

class OfflineDeviceAgentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        ImportScheduler.schedule(this)
    }
}
