package com.systemlogs.tracker.worker

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.*
import com.google.gson.Gson
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.CallLogBatchRequest
import com.systemlogs.tracker.data.model.CallLogPayload
import com.systemlogs.tracker.data.model.DeviceHeartbeatRequest
import com.systemlogs.tracker.data.model.DeviceSettingsResponse
import com.systemlogs.tracker.data.repository.CallLogRepository
import com.systemlogs.tracker.data.repository.LocationRepository
import com.systemlogs.tracker.data.repository.SmsRepository
import com.systemlogs.tracker.util.CallLogImporter
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.util.RemoteSettingsApplier
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

class CallLogSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "CallLogSyncWorker"
        private const val WORK_NAME = "call_log_sync_work"

        private val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncWork = PeriodicWorkRequestBuilder<CallLogSyncWorker>(
                5, TimeUnit.MINUTES,
                2, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, syncWork
            )
            Log.d(TAG, "Call log sync worker scheduled")
        }
    }

    override suspend fun doWork(): Result {
        val prefs = PreferenceManager(applicationContext)
        val baseUrl = prefs.syncBaseUrl
        if (baseUrl.isBlank()) return Result.success()

        if (!NetworkUtil.isNetworkAvailable(applicationContext)) return Result.retry()

        // Import call log entries
        var totalCallCount = 0
        try {
            val importResult = CallLogImporter.importAll(applicationContext)
            totalCallCount = importResult.total
        } catch (e: Exception) {
            Log.e(TAG, "Call log import failed", e)
        }

        val db = AppDatabase.getInstance(applicationContext)
        val callLogDao = db.callLogDao()
        val repository = CallLogRepository(callLogDao)
        val trimmedUrl = baseUrl.trimEnd('/')
        val syncUrl = "$trimmedUrl/api/v1/location-tracking/calls/sync"

        var lastError: String? = null

        try {
            var totalSynced = 0
            while (true) {
                val unsynced = repository.getUnsyncedEntries(500)
                if (unsynced.isEmpty()) break

                val payload = CallLogBatchRequest(
                    deviceId = prefs.deviceId,
                    calls = unsynced.map { c ->
                        CallLogPayload(number = c.number, type = c.type, duration = c.duration, timestamp = c.timestamp)
                    }
                )

                val json = Gson().toJson(payload)
                val request = Request.Builder()
                    .url(syncUrl)
                    .post(json.toRequestBody("application/json".toMediaType()))
                    .build()

                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    repository.markAsSynced(unsynced.map { it.id })
                    totalSynced += unsynced.size
                    Log.d(TAG, "Synced ${unsynced.size} call logs")
                } else {
                    lastError = "Call log sync HTTP ${response.code}"
                    Log.e(TAG, lastError!!)
                    sendHeartbeat(trimmedUrl, prefs, lastError, totalCallCount)
                    return Result.retry()
                }
            }

            sendHeartbeat(trimmedUrl, prefs, null, totalCallCount)
            Log.d(TAG, "Call log sync complete. Total synced: $totalSynced")
            return Result.success()
        } catch (e: Exception) {
            lastError = "CallLog: ${e.message ?: e.javaClass.simpleName}"
            Log.e(TAG, "Call log sync error", e)
            sendHeartbeat(trimmedUrl, prefs, lastError, totalCallCount)
            return Result.retry()
        }
    }

    private suspend fun sendHeartbeat(baseUrl: String, prefs: PreferenceManager, error: String?, totalCallCount: Int) {
        try {
            val db = AppDatabase.getInstance(applicationContext)
            val locationRepository = LocationRepository(db.locationDao())
            val smsRepository = SmsRepository(db.smsDao())
            val callLogRepository = CallLogRepository(db.callLogDao())
            val importedCount = callLogRepository.getTotalCount()
            val pendingRecordings = countPendingRecordings()

            val heartbeat = DeviceHeartbeatRequest(
                deviceId = prefs.deviceId,
                pendingLocationCount = locationRepository.getUnsyncedCount(),
                pendingSmsCount = smsRepository.getUnsyncedCount(),
                batteryLevel = getBatteryLevel(),
                networkType = NetworkUtil.getNetworkType(applicationContext),
                lastError = error,
                source = "call_log",
                appVersion = getAppVersion(),
                osVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                isGpsEnabled = isGpsEnabled(),
                isLocationPermissionGranted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION),
                isSmsPermissionGranted = hasPermission(Manifest.permission.READ_SMS),
                isBatterySaverOn = isBatterySaverOn(),
                isBackgroundLocationGranted = hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                pendingCallLogCount = callLogRepository.getUnsyncedCount(),
                pendingCallRecordingCount = pendingRecordings,
                totalCallLogCount = totalCallCount,
                importedCallLogCount = importedCount,
                isCallRecordingEnabled = hasPermission(Manifest.permission.RECORD_AUDIO),
                callRecordingError = prefs.lastCallRecordingError,
                isLocationUserEnabled = prefs.isLocationEnabled,
                isSmsUserEnabled = prefs.isSmsEnabled,
                isCallRecordingUserEnabled = prefs.isCallRecordingEnabled,
                isLiveListenUserEnabled = prefs.isLiveListenEnabled,
                knownSettingsVersion = prefs.settingsVersion
            )
            val json = Gson().toJson(heartbeat)
            val request = Request.Builder()
                .url("$baseUrl/api/v1/location-tracking/heartbeat")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string()
                    if (!body.isNullOrBlank()) {
                        val settings = Gson().fromJson(body, DeviceSettingsResponse::class.java)
                        if (settings != null) RemoteSettingsApplier.apply(applicationContext, settings)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Heartbeat failed", e)
        }
    }

    private fun countPendingRecordings(): Int {
        return try {
            val indexFile = File(applicationContext.filesDir, "call_recordings/index.json")
            if (!indexFile.exists()) return 0
            val array = org.json.JSONArray(indexFile.readText())
            var count = 0
            for (i in 0 until array.length()) {
                if (!array.getJSONObject(i).optBoolean("isSynced", false)) count++
            }
            count
        } catch (_: Exception) { 0 }
    }

    private fun getBatteryLevel(): Int {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val battery = applicationContext.registerReceiver(null, filter) ?: return -1
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (scale > 0) (level * 100 / scale) else -1
    }

    private fun getAppVersion(): String = try {
        applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0).versionName ?: "unknown"
    } catch (_: Exception) { "unknown" }

    private fun isGpsEnabled(): Boolean {
        val lm = applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(applicationContext, permission) == PackageManager.PERMISSION_GRANTED

    private fun isBatterySaverOn(): Boolean {
        val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isPowerSaveMode
    }
}
