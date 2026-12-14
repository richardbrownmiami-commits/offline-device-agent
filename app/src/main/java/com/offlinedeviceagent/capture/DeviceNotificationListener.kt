package com.offlinedeviceagent.capture

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.offlinedeviceagent.data.DeviceDatabase
import com.offlinedeviceagent.data.NotificationEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.telecom.TelecomManager
import android.provider.Telephony

class DeviceNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(Dispatchers.IO)
    private var smsObserver: ContentObserver? = null
    private var callObserver: ContentObserver? = null
    private val recentKeys = mutableMapOf<String, Pair<Long, String>>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        smsObserver = registerObserver(android.provider.Telephony.Sms.CONTENT_URI)
        callObserver = registerObserver(android.provider.CallLog.Calls.CONTENT_URI)
        scope.launch { ImportStore.import(this@DeviceNotificationListener) }
    }

    override fun onListenerDisconnected() {
        smsObserver?.let { contentResolver.unregisterContentObserver(it) }
        callObserver?.let { contentResolver.unregisterContentObserver(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notification = sbn.notification
        if ((notification.flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) != 0) return
        val extras = notification.extras
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()
            ?: sbn.packageName
        val text = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT)?.toString()
            ?: ""
        val packageName = sbn.packageName
        val defaultSms = Telephony.Sms.getDefaultSmsPackage(this)
        val defaultDialer = (getSystemService(TELECOM_SERVICE) as? TelecomManager)?.defaultDialerPackage
        if (packageName == defaultSms || packageName == defaultDialer) return
        val key = sbn.key
        val now = notification.`when`.takeIf { it > 0 } ?: System.currentTimeMillis()
        val recent = recentKeys[key]
        if (recent != null && recent.first >= now - 60_000 &&
            recent.first <= now + 60_000 && recent.second == "$title\u0000$text"
        ) return
        recentKeys[key] = now to "$title\u0000$text"
        recentKeys.entries.removeAll { (_, value) -> value.first < now - 60_000 }

        val appLabel = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (_: Exception) {
            packageName
        }
        scope.launch {
            val dao = DeviceDatabase.get(this@DeviceNotificationListener).deviceDao()
            val recent = dao.newestNotifications(20)
            if (recent.any {
                    it.time >= now - 60_000 &&
                        it.time <= now + 60_000 &&
                        it.fromName == title &&
                        it.message == text
                }) return@launch
            dao.addNotification(
                NotificationEntity(
                    time = now,
                    fromName = title,
                    message = text,
                    sourceApp = appLabel,
                ),
            )
        }
    }

    private fun registerObserver(uri: android.net.Uri): ContentObserver {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scope.launch { ImportStore.import(this@DeviceNotificationListener) }
            }
        }
        contentResolver.registerContentObserver(uri, true, observer)
        return observer
    }
}
