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
import com.systemlogs.tracker.data.model.DeviceHeartbeatRequest
import com.systemlogs.tracker.data.model.DeviceSettingsResponse
import com.systemlogs.tracker.data.model.SmsBatchRequest
import com.systemlogs.tracker.data.model.SmsPayload
import com.systemlogs.tracker.data.repository.LocationRepository
import com.systemlogs.tracker.data.repository.SmsRepository
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.util.RemoteSettingsApplier
import com.systemlogs.tracker.util.SmsImporter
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
                5, TimeUnit.MINUTES,
                2, TimeUnit.MINUTES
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
                ExistingPeriodicWorkPolicy.UPDATE,
                syncWork
            )
            Log.d(TAG, "SMS sync worker scheduled")
        }
    }

    override suspend fun doWork(): Result {
        val prefs = PreferenceManager(applicationContext)

        if (!prefs.isInitialSmsImportDone) {
            Log.d(TAG, "Initial SMS import not done yet, skipping periodic sync")
            return Result.success()
        }

        val baseUrl = prefs.syncBaseUrl
        if (baseUrl.isBlank()) {
            Log.d(TAG, "No sync URL configured, skipping sync")
            return Result.success()
        }

        if (!NetworkUtil.isNetworkAvailable(applicationContext)) {
            Log.d(TAG, "Network unavailable, retrying later")
            return Result.retry()
        }

        // If the Messages feature is disabled, don't import or upload SMS — but still heartbeat so
        // the device learns when the server re-enables it.
        if (!prefs.isSmsEnabled) {
            val dao0 = AppDatabase.getInstance(applicationContext).smsDao()
            sendHeartbeat(prefs.syncBaseUrl.trimEnd('/'), prefs, SmsRepository(dao0), null)
            return Result.success()
        }

        // Import new inbox messages since last watermark
        var totalInboxCount = 0
        var importFailedCount = 0
        var importFailureReason: String? = null
        try {
            val importResult = SmsImporter.importAll(applicationContext)
            totalInboxCount = importResult.totalInbox
            importFailedCount = importResult.failedCount
            importFailureReason = importResult.failureReason
        } catch (e: Exception) {
            Log.e(TAG, "SMS re-import failed", e)
            importFailedCount = 1
            importFailureReason = e.message ?: e.javaClass.simpleName
        }

        val dao = AppDatabase.getInstance(applicationContext).smsDao()
        val repository = SmsRepository(dao)
        val trimmedUrl = baseUrl.trimEnd('/')
        val syncUrl = "$trimmedUrl/api/v1/location-tracking/sms/sync"

        var lastError: String? = null

        try {
            var totalSynced = 0
            while (true) {
                val unsyncedMessages = repository.getUnsyncedMessages(500)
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
                    lastError = "SMS sync HTTP ${response.code}"
                    Log.e(TAG, "SMS sync failed: ${response.code}")
                    val importedCount = try { dao.getTotalCount() } catch (_: Exception) { 0 }
                    sendHeartbeat(trimmedUrl, prefs, repository, lastError, totalInboxCount, importedCount, importFailedCount, importFailureReason)
                    return Result.retry()
                }
            }

            val importedCount = dao.getTotalCount()
            sendHeartbeat(trimmedUrl, prefs, repository, null, totalInboxCount, importedCount, importFailedCount, importFailureReason)

            Log.d(TAG, "SMS sync complete. Total synced: $totalSynced")
            return Result.success()
        } catch (e: Exception) {
            lastError = "SMS: ${e.message ?: e.javaClass.simpleName}"
            Log.e(TAG, "SMS sync error", e)
            val importedCount = try { dao.getTotalCount() } catch (_: Exception) { 0 }
            sendHeartbeat(trimmedUrl, prefs, repository, lastError, totalInboxCount, importedCount, importFailedCount, importFailureReason)
            return Result.retry()
        }
    }

    private suspend fun sendHeartbeat(
        baseUrl: String,
        prefs: PreferenceManager,
        smsRepository: SmsRepository,
        error: String?,
        totalInboxSmsCount: Int = 0,
        importedSmsCount: Int = 0,
        failedSmsImportCount: Int = 0,
        smsImportFailureReason: String? = null
    ) {
        try {
            val locationDao = AppDatabase.getInstance(applicationContext).locationDao()
            val locationRepository = LocationRepository(locationDao)
            val heartbeat = DeviceHeartbeatRequest(
                deviceId = prefs.deviceId,
                pendingLocationCount = locationRepository.getUnsyncedCount(),
                pendingSmsCount = smsRepository.getUnsyncedCount(),
                batteryLevel = getBatteryLevel(),
                networkType = NetworkUtil.getNetworkType(applicationContext),
                lastError = error,
                source = "sms",
                appVersion = getAppVersion(),
                osVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                totalInboxSmsCount = totalInboxSmsCount,
                importedSmsCount = importedSmsCount,
                isGpsEnabled = isGpsEnabled(),
                isLocationPermissionGranted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION),
                isSmsPermissionGranted = hasPermission(Manifest.permission.READ_SMS),
                isBatterySaverOn = isBatterySaverOn(),
                isBackgroundLocationGranted = hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                failedSmsImportCount = failedSmsImportCount,
                smsImportFailureReason = smsImportFailureReason,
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

    private fun getBatteryLevel(): Int {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val battery = applicationContext.registerReceiver(null, filter) ?: return -1
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (scale > 0) (level * 100 / scale) else -1
    }

    private fun getAppVersion(): String {
        return try {
            applicationContext.packageManager
                .getPackageInfo(applicationContext.packageName, 0).versionName ?: "unknown"
        } catch (_: Exception) { "unknown" }
    }

    private fun isGpsEnabled(): Boolean {
        val lm = applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(applicationContext, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun isBatterySaverOn(): Boolean {
        val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isPowerSaveMode
    }
}
