package com.offlinedeviceagent.capture

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import android.provider.Telephony
import android.database.Cursor
import androidx.core.content.ContextCompat
import com.offlinedeviceagent.data.CallEntity
import com.offlinedeviceagent.data.DeviceDatabase
import com.offlinedeviceagent.data.SmsEntity
import com.offlinedeviceagent.core.DataRevision
import java.io.File

object ImportStore {
    var lastImportError: String = "Not imported yet"
        private set

    suspend fun import(context: Context): ImportResult {
        val imported = mutableListOf<String>()
        try {
            val db = DeviceDatabase.get(context)
            val dao = db.deviceDao()
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
                val rows = readSms(context.contentResolver)
                dao.insertSms(rows)
                imported += "${rows.size} SMS"
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
                val rows = readCalls(context.contentResolver)
                dao.insertCalls(rows)
                imported += "${rows.size} calls"
            }
            lastImportError = "Imported now: " + if (imported.isEmpty()) "no granted sources" else imported.joinToString(", ")
        } catch (error: Exception) {
            lastImportError = "Import error: ${error.javaClass.simpleName}: ${error.message ?: "unknown"}"
        }
        context.openFileOutput("last-import.txt", Context.MODE_PRIVATE).bufferedWriter().use { it.write(lastImportError) }
        DataRevision.changed()
        return ImportResult(lastImportError)
    }

    fun persistedImportStatus(context: Context): String =
        try {
            context.openFileInput("last-import.txt").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            lastImportError
        }

    private fun readSms(resolver: ContentResolver): List<SmsEntity> {
        val cutoff = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
        val result = mutableListOf<SmsEntity>()
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.DATE,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
        )
        resolver.query(
            Telephony.Sms.CONTENT_URI,
            projection,
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(cutoff.toString()),
            "${Telephony.Sms.DATE} DESC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
            val dateColumn = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val addressColumn = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyColumn = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
            while (cursor.moveToNext()) {
                val address = cursor.getString(addressColumn).orEmpty()
                result += SmsEntity(
                    id = cursor.getLong(idColumn),
                    time = cursor.getLong(dateColumn),
                    fromName = lookupContactName(resolver, address).takeIf { it.isNotBlank() } ?: address,
                    message = cursor.getString(bodyColumn).orEmpty(),
                )
            }
        }
        return result
    }

    private fun lookupContactName(resolver: ContentResolver, address: String): String {
        if (address.isBlank()) return ""
        val uri = android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI
            .buildUpon().appendPath(address).build()
        resolver.query(uri, arrayOf(android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0).orEmpty()
        }
        return ""
    }

    private fun readCalls(resolver: ContentResolver): List<CallEntity> {
        val cutoff = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
        val result = mutableListOf<CallEntity>()
        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.DATE,
            CallLog.Calls.NUMBER,
            CallLog.Calls.DURATION,
            CallLog.Calls.TYPE,
        )
        resolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            "${CallLog.Calls.DATE} >= ?",
            arrayOf(cutoff.toString()),
            "${CallLog.Calls.DATE} DESC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
            val dateColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
            val numberColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val durationColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            val typeColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            while (cursor.moveToNext()) {
                val number = cursor.getString(numberColumn).orEmpty()
                val type = cursor.getInt(typeColumn)
                result += CallEntity(
                    id = cursor.getLong(idColumn),
                    time = cursor.getLong(dateColumn),
                    fromName = lookupContactName(resolver, number).takeIf { it.isNotBlank() } ?: number,
                    durationSec = cursor.getLong(durationColumn),
                    status = callStatus(type),
                )
            }
        }
        return result
    }

    private fun callStatus(type: Int): String = when (type) {
        CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> "received"
        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
        CallLog.Calls.MISSED_TYPE -> "missed"
        CallLog.Calls.REJECTED_TYPE -> "rejected"
        CallLog.Calls.BLOCKED_TYPE -> "blocked"
        CallLog.Calls.VOICEMAIL_TYPE -> "voicemail"
        else -> "received"
    }
}

data class ImportResult(val message: String)
