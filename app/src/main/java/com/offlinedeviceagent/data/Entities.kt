package com.offlinedeviceagent.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.offlinedeviceagent.core.StoredRow

@Entity(
    tableName = "notification",
    indices = [Index("time"), Index("from_name")],
)
data class NotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    @androidx.room.ColumnInfo(name = "from_name") val fromName: String,
    val message: String,
    @androidx.room.ColumnInfo(name = "source_app") val sourceApp: String,
) {
    fun asRow() = StoredRow(id, time, fromName, message, sourceApp)
}

@Entity(
    tableName = "sms",
    indices = [Index("time"), Index("from_name")],
)
data class SmsEntity(
    @PrimaryKey val id: Long,
    val time: Long,
    @androidx.room.ColumnInfo(name = "from_name") val fromName: String,
    val message: String,
) {
    fun asRow() = StoredRow(id, time, fromName, message)
}

@Entity(
    tableName = "call",
    indices = [Index("time"), Index("from_name")],
)
data class CallEntity(
    @PrimaryKey val id: Long,
    val time: Long,
    @androidx.room.ColumnInfo(name = "from_name") val fromName: String,
    @androidx.room.ColumnInfo(name = "duration_sec") val durationSec: Long,
    val status: String,
) {
    fun asRow() = StoredRow(id, time, fromName, durationSec = durationSec, status = status)
}
