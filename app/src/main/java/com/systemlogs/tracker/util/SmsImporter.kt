package com.systemlogs.tracker.util

import android.content.Context
import android.net.Uri
import android.util.Log
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.SmsEntry
import com.systemlogs.tracker.data.model.SmsImportResult

object SmsImporter {

    private const val TAG = "SmsImporter"
    private const val BATCH_SIZE = 300

    fun getTotalInboxCount(context: Context): Int {
        val cursor = context.contentResolver.query(
            Uri.parse("content://sms/inbox"),
            arrayOf("_id"),
            null,
            null,
            null
        ) ?: return 0
        val count = cursor.count
        cursor.close()
        return count
    }

    suspend fun importAll(context: Context): SmsImportResult {
        val db = AppDatabase.getInstance(context)
        val smsDao = db.smsDao()
        var totalImported = 0
        var offset = 0
        val totalInbox = getTotalInboxCount(context)

        try {
            while (true) {
                val cursor = context.contentResolver.query(
                    Uri.parse("content://sms/inbox"),
                    arrayOf("address", "body", "date"),
                    null,
                    null,
                    "date ASC LIMIT $BATCH_SIZE OFFSET $offset"
                ) ?: break

                val batchCount = cursor.use {
                    if (it.count == 0) return@use 0

                    val addressIdx = it.getColumnIndexOrThrow("address")
                    val bodyIdx = it.getColumnIndexOrThrow("body")
                    val dateIdx = it.getColumnIndexOrThrow("date")

                    var imported = 0
                    while (it.moveToNext()) {
                        val sender = it.getString(addressIdx) ?: "Unknown"
                        val body = it.getString(bodyIdx) ?: ""
                        val timestamp = it.getLong(dateIdx)

                        if (smsDao.existsBySenderAndTimestamp(sender, timestamp) > 0) continue

                        smsDao.insert(SmsEntry(sender = sender, body = body, timestamp = timestamp))
                        imported++
                    }
                    imported
                }

                totalImported += batchCount
                Log.d(TAG, "Batch at offset $offset: imported $batchCount new messages")

                if (cursor.count < BATCH_SIZE) break
                offset += BATCH_SIZE
            }

            Log.d(TAG, "Import complete. Total imported: $totalImported, Total inbox: $totalInbox")
        } catch (e: Exception) {
            Log.e(TAG, "SMS import failed at offset $offset", e)
        }

        return SmsImportResult(imported = totalImported, totalInbox = totalInbox)
    }
}
