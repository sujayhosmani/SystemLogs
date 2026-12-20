package com.systemlogs.tracker.worker

import android.content.Context
import android.util.Log
import androidx.work.*
import com.google.gson.Gson
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.SmsBatchRequest
import com.systemlogs.tracker.data.model.SmsPayload
import com.systemlogs.tracker.data.repository.SmsRepository
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class SmsSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "SmsSyncWorker"
        private const val WORK_NAME = "sms_sync_work"

        private val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncWork = PeriodicWorkRequestBuilder<SmsSyncWorker>(
                15, TimeUnit.MINUTES,
                5, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                syncWork
            )
            Log.d(TAG, "SMS sync worker scheduled")
        }
    }

    override suspend fun doWork(): Result {
        val prefs = PreferenceManager(applicationContext)

        val baseUrl = prefs.syncBaseUrl
        if (baseUrl.isBlank()) {
            Log.d(TAG, "No sync URL configured, skipping sync")
            return Result.success()
        }

        if (!NetworkUtil.isNetworkAvailable(applicationContext)) {
            Log.d(TAG, "Network unavailable, retrying later")
            return Result.retry()
        }

        val dao = AppDatabase.getInstance(applicationContext).smsDao()
        val repository = SmsRepository(dao)
        val trimmedUrl = baseUrl.trimEnd('/')
        val syncUrl = "$trimmedUrl/api/v1/location-tracking/sms/sync"

        try {
            var totalSynced = 0
            while (true) {
                val unsyncedMessages = repository.getUnsyncedMessages(100)
                if (unsyncedMessages.isEmpty()) break

                val payload = SmsBatchRequest(
                    deviceId = prefs.deviceId,
                    messages = unsyncedMessages.map { sms ->
                        SmsPayload(
                            sender = sms.sender,
                            body = sms.body,
                            timestamp = sms.timestamp
                        )
                    }
                )

                val json = Gson().toJson(payload)
                val request = Request.Builder()
                    .url(syncUrl)
                    .post(json.toRequestBody("application/json".toMediaType()))
                    .build()

                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    val ids = unsyncedMessages.map { it.id }
                    repository.markAsSynced(ids)
                    totalSynced += ids.size
                    Log.d(TAG, "Synced ${ids.size} messages")
                } else {
                    Log.e(TAG, "SMS sync failed: ${response.code}")
                    return Result.retry()
                }
            }

            repository.cleanupOldSyncedData()

            Log.d(TAG, "SMS sync complete. Total synced: $totalSynced")
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "SMS sync error", e)
            return Result.retry()
        }
    }
}
