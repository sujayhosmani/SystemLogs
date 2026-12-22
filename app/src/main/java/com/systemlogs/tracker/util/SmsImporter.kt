package com.systemlogs.tracker.util

import android.content.Context
import android.net.Uri
import android.util.Log
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.SmsEntry
import com.systemlogs.tracker.data.model.SmsImportResult

object SmsImporter {

    private const val TAG = "SmsImporter"
    private const val BATCH_SIZE = 500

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
        val prefs = PreferenceManager(context)
        var totalImported = 0
        var failedCount = 0
        var firstFailureReason: String? = null
        val totalInbox = getTotalInboxCount(context)

        var watermark = prefs.lastSmsImportTimestamp
        if (watermark == 0L) {
            val maxInRoom = smsDao.getMaxTimestamp()
            if (maxInRoom != null && maxInRoom > 0L) {
                watermark = maxInRoom
                prefs.lastSmsImportTimestamp = watermark
            }
        }

        try {
            while (true) {
                val selection = if (watermark > 0L) "date > ?" else null
                val selectionArgs = if (watermark > 0L) arrayOf(watermark.toString()) else null

                val cursor = context.contentResolver.query(
                    Uri.parse("content://sms/inbox"),
                    arrayOf("address", "body", "date"),
                    selection,
                    selectionArgs,
                    "date ASC LIMIT $BATCH_SIZE"
                )

                if (cursor == null) {
                    failedCount++
                    if (firstFailureReason == null) firstFailureReason = "Content provider unavailable"
                    break
                }

                val batchCount = cursor.use {
                    if (it.count == 0) return@use 0

                    val addressIdx = it.getColumnIndexOrThrow("address")
                    val bodyIdx = it.getColumnIndexOrThrow("body")
                    val dateIdx = it.getColumnIndexOrThrow("date")

                    var imported = 0
                    var batchMaxTimestamp = watermark
                    while (it.moveToNext()) {
                        val sender = it.getString(addressIdx) ?: "Unknown"
                        val body = it.getString(bodyIdx) ?: ""
                        val timestamp = it.getLong(dateIdx)

                        if (timestamp > batchMaxTimestamp) {
                            batchMaxTimestamp = timestamp
                        }

                        if (smsDao.existsBySenderAndTimestamp(sender, timestamp) > 0) continue

                        try {
                            smsDao.insert(SmsEntry(sender = sender, body = body, timestamp = timestamp))
                            imported++
                        } catch (e: Exception) {
                            failedCount++
                            if (firstFailureReason == null) {
                                firstFailureReason = "Insert failed: ${e.message ?: e.javaClass.simpleName}"
                            }
                            Log.e(TAG, "Failed to insert SMS from $sender at $timestamp", e)
                        }
                    }

                    watermark = batchMaxTimestamp
                    prefs.lastSmsImportTimestamp = watermark
                    imported
                }

                totalImported += batchCount
                Log.d(TAG, "Batch imported $batchCount new messages, $failedCount failed (watermark=$watermark)")

                if (cursor.count < BATCH_SIZE) break
            }

            Log.d(TAG, "Import complete. Imported: $totalImported, Failed: $failedCount, Total inbox: $totalInbox")
        } catch (e: Exception) {
            failedCount++
            if (firstFailureReason == null) {
                firstFailureReason = e.message ?: e.javaClass.simpleName
            }
            Log.e(TAG, "SMS import failed", e)
        }

        return SmsImportResult(
            imported = totalImported,
            totalInbox = totalInbox,
            failedCount = failedCount,
            failureReason = firstFailureReason
        )
    }
}
