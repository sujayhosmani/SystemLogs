package com.systemlogs.tracker.util

import android.content.Context
import android.provider.CallLog
import android.util.Log
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.CallLogEntry
import com.systemlogs.tracker.data.model.CallLogImportResult

object CallLogImporter {

    private const val TAG = "CallLogImporter"
    private const val BATCH_SIZE = 500

    fun getTotalCallCount(context: Context): Int {
        val cursor = context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls._ID),
            null, null, null
        ) ?: return 0
        val count = cursor.count
        cursor.close()
        return count
    }

    suspend fun importAll(context: Context): CallLogImportResult {
        val db = AppDatabase.getInstance(context)
        val dao = db.callLogDao()
        val prefs = PreferenceManager(context)
        var totalImported = 0
        var failedCount = 0
        var firstFailureReason: String? = null
        val totalCalls = getTotalCallCount(context)

        var watermark = prefs.lastCallLogImportTimestamp
        if (watermark == 0L) {
            val maxInRoom = dao.getMaxTimestamp()
            if (maxInRoom != null && maxInRoom > 0L) {
                watermark = maxInRoom
                prefs.lastCallLogImportTimestamp = watermark
            }
        }

        try {
            while (true) {
                val selection = if (watermark > 0L) "${CallLog.Calls.DATE} > ?" else null
                val selectionArgs = if (watermark > 0L) arrayOf(watermark.toString()) else null

                val cursor = context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE),
                    selection,
                    selectionArgs,
                    "${CallLog.Calls.DATE} ASC LIMIT $BATCH_SIZE"
                )

                if (cursor == null) {
                    failedCount++
                    if (firstFailureReason == null) firstFailureReason = "Content provider unavailable"
                    break
                }

                val batchCount = cursor.use {
                    if (it.count == 0) return@use 0

                    val numberIdx = it.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                    val typeIdx = it.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                    val durationIdx = it.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                    val dateIdx = it.getColumnIndexOrThrow(CallLog.Calls.DATE)

                    var imported = 0
                    var batchMaxTimestamp = watermark
                    while (it.moveToNext()) {
                        val number = it.getString(numberIdx) ?: "Unknown"
                        val typeInt = it.getInt(typeIdx)
                        val type = mapCallType(typeInt)
                        val duration = it.getInt(durationIdx)
                        val timestamp = it.getLong(dateIdx)

                        if (timestamp > batchMaxTimestamp) {
                            batchMaxTimestamp = timestamp
                        }

                        if (dao.existsByNumberAndTimestamp(number, timestamp) > 0) continue

                        try {
                            dao.insert(CallLogEntry(number = number, type = type, duration = duration, timestamp = timestamp))
                            imported++
                        } catch (e: Exception) {
                            failedCount++
                            if (firstFailureReason == null) {
                                firstFailureReason = "Insert failed: ${e.message ?: e.javaClass.simpleName}"
                            }
                            Log.e(TAG, "Failed to insert call log $number at $timestamp", e)
                        }
                    }

                    watermark = batchMaxTimestamp
                    prefs.lastCallLogImportTimestamp = watermark
                    imported
                }

                totalImported += batchCount
                Log.d(TAG, "Batch imported $batchCount call logs, $failedCount failed (watermark=$watermark)")

                if (cursor.count < BATCH_SIZE) break
            }

            Log.d(TAG, "Import complete. Imported: $totalImported, Failed: $failedCount, Total: $totalCalls")
        } catch (e: Exception) {
            failedCount++
            if (firstFailureReason == null) {
                firstFailureReason = e.message ?: e.javaClass.simpleName
            }
            Log.e(TAG, "Call log import failed", e)
        }

        return CallLogImportResult(
            imported = totalImported,
            total = totalCalls,
            failedCount = failedCount,
            failureReason = firstFailureReason
        )
    }

    private fun mapCallType(type: Int): String = when (type) {
        CallLog.Calls.INCOMING_TYPE -> "incoming"
        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
        CallLog.Calls.MISSED_TYPE -> "missed"
        CallLog.Calls.REJECTED_TYPE -> "rejected"
        CallLog.Calls.BLOCKED_TYPE -> "blocked"
        else -> "unknown"
    }
}
