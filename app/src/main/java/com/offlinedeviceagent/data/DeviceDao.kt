package com.offlinedeviceagent.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.RawQuery
import androidx.room.Query
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery

@Dao
interface DeviceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(row: NotificationEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSms(rows: List<SmsEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCalls(rows: List<CallEntity>)

    @Transaction
    suspend fun addNotification(row: NotificationEntity) {
        insertNotification(row)
    }

    @RawQuery
    suspend fun notificationRows(query: SupportSQLiteQuery): List<NotificationEntity>

    @RawQuery
    suspend fun smsRows(query: SupportSQLiteQuery): List<SmsEntity>

    @RawQuery
    suspend fun callRows(query: SupportSQLiteQuery): List<CallEntity>

    @RawQuery
    suspend fun count(query: SupportSQLiteQuery): Int

    @RawQuery
    suspend fun groupedValues(query: SupportSQLiteQuery): List<GroupValue>

    @Query("DELETE FROM notification WHERE time < :before")
    suspend fun deleteOldNotifications(before: Long): Int

    @Query("DELETE FROM sms WHERE time < :before")
    suspend fun deleteOldSms(before: Long): Int

    @Query("DELETE FROM `call` WHERE time < :before")
    suspend fun deleteOldCalls(before: Long): Int

    @Query("SELECT COUNT(*) FROM notification")
    suspend fun notificationCount(): Int

    @Query("SELECT COUNT(*) FROM sms")
    suspend fun smsCount(): Int

    @Query("SELECT COUNT(*) FROM `call`")
    suspend fun callCount(): Int

    @Query("SELECT * FROM notification ORDER BY time DESC LIMIT :limit")
    suspend fun newestNotifications(limit: Int): List<NotificationEntity>

    @Query("SELECT * FROM sms ORDER BY time DESC LIMIT :limit")
    suspend fun newestSms(limit: Int): List<SmsEntity>

    @Query("SELECT * FROM `call` ORDER BY time DESC LIMIT :limit")
    suspend fun newestCalls(limit: Int): List<CallEntity>
}

data class GroupValue(
    val value: String,
    val count: Int,
)
