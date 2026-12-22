package com.systemlogs.tracker.worker

import android.content.Context
import android.util.Log
import androidx.work.*
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import java.io.File
import java.util.concurrent.TimeUnit

class CallRecordingSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "CallRecSyncWorker"
        private const val WORK_NAME = "call_recording_sync_work"
        private const val MAX_FILE_SIZE = 50 * 1024 * 1024L // 50MB

        private val client = OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncWork = PeriodicWorkRequestBuilder<CallRecordingSyncWorker>(
                15, TimeUnit.MINUTES,
                5, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, syncWork
            )
            Log.d(TAG, "Call recording sync worker scheduled")
        }
    }

    override suspend fun doWork(): Result {
        val prefs = PreferenceManager(applicationContext)
        val baseUrl = prefs.syncBaseUrl.trimEnd('/')
        if (baseUrl.isBlank()) return Result.success()
        if (!NetworkUtil.isNetworkAvailable(applicationContext)) return Result.retry()

        val indexFile = File(applicationContext.filesDir, "call_recordings/index.json")
        if (!indexFile.exists()) return Result.success()

        try {
            val array = JSONArray(indexFile.readText())
            var synced = 0
            var modified = false

            for (i in 0 until array.length()) {
                val entry = array.getJSONObject(i)
                if (entry.optBoolean("isSynced", false)) continue

                val filePath = entry.getString("filePath")
                val file = File(filePath)
                if (!file.exists()) {
                    entry.put("isSynced", true)
                    modified = true
                    continue
                }

                if (file.length() > MAX_FILE_SIZE) {
                    Log.w(TAG, "Skipping large recording: ${file.name} (${file.length()} bytes)")
                    entry.put("isSynced", true)
                    modified = true
                    continue
                }

                val uploadUrl = "$baseUrl/api/v1/location-tracking/calls/recordings/upload"
                val requestBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("deviceId", prefs.deviceId)
                    .addFormDataPart("number", entry.getString("number"))
                    .addFormDataPart("type", entry.optString("type", "unknown"))
                    .addFormDataPart("duration", entry.optInt("duration", 0).toString())
                    .addFormDataPart("timestamp", entry.getLong("timestamp").toString())
                    .addFormDataPart("file", file.name, file.asRequestBody("audio/mp4".toMediaType()))
                    .build()

                val request = Request.Builder()
                    .url(uploadUrl)
                    .post(requestBody)
                    .build()

                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    entry.put("isSynced", true)
                    modified = true
                    synced++
                    Log.d(TAG, "Uploaded recording: ${file.name}")
                } else {
                    Log.e(TAG, "Upload failed for ${file.name}: HTTP ${response.code}")
                }
                response.close()
            }

            if (modified) {
                indexFile.writeText(array.toString())
            }

            Log.d(TAG, "Recording sync complete. Uploaded: $synced")
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Recording sync error", e)
            return Result.retry()
        }
    }
}
