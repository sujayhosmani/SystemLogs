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
import com.systemlogs.tracker.data.model.SmsBatchRequest
import com.systemlogs.tracker.data.model.SmsPayload
import com.systemlogs.tracker.data.repository.LocationRepository
import com.systemlogs.tracker.data.repository.SmsRepository
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.util.SmsImporter
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class SmsInitialImportWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "SmsInitialImportWorker"
        private const val WORK_NAME = "sms_initial_import"
        private const val SYNC_BATCH_SIZE = 500

        private val client = OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val work = OneTimeWorkRequestBuilder<SmsInitialImportWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.KEEP,
                work
            )
            Log.d(TAG, "Initial SMS import worker scheduled")
        }
    }

    override suspend fun doWork(): Result {
        val prefs = PreferenceManager(applicationContext)

        if (prefs.isInitialSmsImportDone) {
            Log.d(TAG, "Initial import already done, skipping")
            return Result.success()
        }

        val baseUrl = prefs.syncBaseUrl
        if (baseUrl.isBlank()) {
            Log.d(TAG, "No sync URL configured, skipping")
            return Result.success()
        }

        if (!NetworkUtil.isNetworkAvailable(applicationContext)) {
            Log.d(TAG, "Network unavailable, retrying later")
            return Result.retry()
        }

        val dao = AppDatabase.getInstance(applicationContext).smsDao()
        val repository = SmsRepository(dao)
        val trimmedUrl = baseUrl.trimEnd('/')

        // If the Messages feature is disabled, don't do the bulk import yet; heartbeat and retry
        // later (success keeps the one-time worker from being marked done).
        if (!prefs.isSmsEnabled) {
            sendHeartbeat(trimmedUrl, prefs, repository, null, 0, 0, 0, null)
            return Result.retry()
        }

        // Send early heartbeat with total inbox count before import starts
        val totalInboxCount = SmsImporter.getTotalInboxCount(applicationContext)
        Log.d(TAG, "Total inbox messages on device: $totalInboxCount")
        sendHeartbeat(trimmedUrl, prefs, repository, null, totalInboxCount, 0, 0, null)

        // Phase 1: Import ALL inbox messages into Room
        var importFailedCount = 0
        var importFailureReason: String? = null
        try {
            val importResult = SmsImporter.importAll(applicationContext)
            importFailedCount = importResult.failedCount
            importFailureReason = importResult.failureReason
            Log.d(TAG, "Import complete: ${importResult.imported} new, ${importResult.failedCount} failed, ${importResult.totalInbox} total inbox")
        } catch (e: Exception) {
            Log.e(TAG, "SMS import failed", e)
            sendHeartbeat(trimmedUrl, prefs, repository, "Import: ${e.message}", totalInboxCount, 0, 1, e.message)
            return Result.retry()
        }

        // Phase 2: Sync ALL unsynced messages to backend in batches
        val syncUrl = "$trimmedUrl/api/v1/location-tracking/sms/sync"
        try {
            var totalSynced = 0
            while (true) {
                val unsyncedMessages = repository.getUnsyncedMessages(SYNC_BATCH_SIZE)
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
                    Log.d(TAG, "Synced batch of ${ids.size} messages (total: $totalSynced)")
                } else {
                    Log.e(TAG, "Sync failed: HTTP ${response.code}")
                    val importedCount = try { dao.getTotalCount() } catch (_: Exception) { 0 }
                    sendHeartbeat(trimmedUrl, prefs, repository, "Sync HTTP ${response.code}", totalInboxCount, importedCount, importFailedCount, importFailureReason)
                    return Result.retry()
                }
            }

            prefs.isInitialSmsImportDone = true
            val importedCount = dao.getTotalCount()
            sendHeartbeat(trimmedUrl, prefs, repository, null, totalInboxCount, importedCount, importFailedCount, importFailureReason)

            Log.d(TAG, "Initial import+sync complete. Total synced: $totalSynced")
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Sync error", e)
            val importedCount = try { dao.getTotalCount() } catch (_: Exception) { 0 }
            sendHeartbeat(trimmedUrl, prefs, repository, "Sync: ${e.message}", totalInboxCount, importedCount, importFailedCount, importFailureReason)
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
                smsImportFailureReason = smsImportFailureReason
            )
            val json = Gson().toJson(heartbeat)
            val request = Request.Builder()
                .url("$baseUrl/api/v1/location-tracking/heartbeat")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().close()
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
