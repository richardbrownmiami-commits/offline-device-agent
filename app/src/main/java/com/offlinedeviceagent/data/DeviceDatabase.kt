package com.offlinedeviceagent.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [NotificationEntity::class, SmsEntity::class, CallEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class DeviceDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao

    companion object {
        @Volatile
        private var instance: DeviceDatabase? = null

        fun get(context: Context): DeviceDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DeviceDatabase::class.java,
                    "offline-device-agent.db",
                ).build().also { instance = it }
            }
    }
}
