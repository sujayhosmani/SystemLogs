package com.systemlogs.tracker.util

import android.content.Context
import android.net.Uri
import android.util.Log
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.SmsEntry

object SmsImporter {

    private const val TAG = "SmsImporter"

    suspend fun importAll(context: Context): Int {
        val db = AppDatabase.getInstance(context)
        val smsDao = db.smsDao()
        var imported = 0

        try {
            val cursor = context.contentResolver.query(
                Uri.parse("content://sms/inbox"),
                arrayOf("address", "body", "date"),
                null,
                null,
                "date ASC"
            ) ?: return 0

            cursor.use {
                val addressIdx = it.getColumnIndexOrThrow("address")
                val bodyIdx = it.getColumnIndexOrThrow("body")
                val dateIdx = it.getColumnIndexOrThrow("date")

                val batch = mutableListOf<SmsEntry>()

                while (it.moveToNext()) {
                    val sender = it.getString(addressIdx) ?: "Unknown"
                    val body = it.getString(bodyIdx) ?: ""
                    val timestamp = it.getLong(dateIdx)

                    if (smsDao.existsBySenderAndTimestamp(sender, timestamp) > 0) continue

                    batch.add(SmsEntry(sender = sender, body = body, timestamp = timestamp))

                    if (batch.size >= 500) {
                        for (entry in batch) smsDao.insert(entry)
                        imported += batch.size
                        batch.clear()
                    }
                }

                if (batch.isNotEmpty()) {
                    for (entry in batch) smsDao.insert(entry)
                    imported += batch.size
                }
            }

            Log.d(TAG, "Imported $imported existing SMS from inbox")
        } catch (e: Exception) {
            Log.e(TAG, "SMS import failed", e)
        }

        return imported
    }
}
