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
import com.systemlogs.tracker.data.model.LocationBatchRequest
import com.systemlogs.tracker.data.model.LocationPayload
import com.systemlogs.tracker.data.repository.LocationRepository
import com.systemlogs.tracker.data.repository.SmsRepository
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.util.RemoteSettingsApplier
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class LocationSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "LocationSyncWorker"
        private const val WORK_NAME = "location_sync_work"

        private val client = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncWork = PeriodicWorkRequestBuilder<LocationSyncWorker>(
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
            Log.d(TAG, "Sync worker scheduled")
        }

        fun triggerImmediateSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncWork = OneTimeWorkRequestBuilder<LocationSyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueue(syncWork)
            Log.d(TAG, "Immediate sync triggered")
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

        val dao = AppDatabase.getInstance(applicationContext).locationDao()
        val repository = LocationRepository(dao)
        val trimmedUrl = baseUrl.trimEnd('/')
        val syncUrl = "$trimmedUrl/api/v1/location-tracking/sync"
        var lastError: String? = null

        // If the Location feature is disabled, don't upload points — but still heartbeat so the
        // device learns when the server re-enables it.
        if (!prefs.isLocationEnabled) {
            sendHeartbeat(trimmedUrl, prefs, repository, null)
            return Result.success()
        }

        try {
            var totalSynced = 0
            while (true) {
                val unsyncedLocations = repository.getUnsyncedLocations(100)
                if (unsyncedLocations.isEmpty()) break

                val payload = LocationBatchRequest(
                    deviceId = prefs.deviceId,
                    locations = unsyncedLocations.map { loc ->
                        LocationPayload(
                            latitude = loc.latitude,
                            longitude = loc.longitude,
                            accuracy = loc.accuracy,
                            altitude = loc.altitude,
                            speed = loc.speed,
                            bearing = loc.bearing,
                            provider = loc.provider,
                            batteryLevel = loc.batteryLevel,
                            networkType = loc.networkType,
                            timestamp = loc.timestamp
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
                    val ids = unsyncedLocations.map { it.id }
                    repository.markAsSynced(ids)
                    totalSynced += ids.size
                    Log.d(TAG, "Synced ${ids.size} locations")
                } else {
                    lastError = "HTTP ${response.code}"
                    Log.e(TAG, "Sync failed: ${response.code}")
                    sendHeartbeat(trimmedUrl, prefs, repository, lastError)
                    return Result.retry()
                }
            }

            if (totalSynced > 0) {
                prefs.lastSyncTime = System.currentTimeMillis()
            }

            repository.cleanupOldSyncedData()
            sendHeartbeat(trimmedUrl, prefs, repository, null)

            Log.d(TAG, "Sync complete. Total synced: $totalSynced")
            return Result.success()
        } catch (e: Exception) {
            lastError = e.message ?: e.javaClass.simpleName
            Log.e(TAG, "Sync error", e)
            sendHeartbeat(trimmedUrl, prefs, repository, lastError)
            return Result.retry()
        }
    }

    private suspend fun sendHeartbeat(
        baseUrl: String,
        prefs: PreferenceManager,
        repository: LocationRepository,
        error: String?
    ) {
        try {
            val pendingCount = repository.getUnsyncedCount()
            val smsDao = AppDatabase.getInstance(applicationContext).smsDao()
            val smsRepository = SmsRepository(smsDao)
            val pendingSmsCount = smsRepository.getUnsyncedCount()
            val heartbeat = DeviceHeartbeatRequest(
                deviceId = prefs.deviceId,
                pendingLocationCount = pendingCount,
                pendingSmsCount = pendingSmsCount,
                batteryLevel = getBatteryLevel(),
                networkType = NetworkUtil.getNetworkType(applicationContext),
                lastError = error,
                source = "location",
                appVersion = getAppVersion(),
                osVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                isGpsEnabled = isGpsEnabled(),
                isLocationPermissionGranted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION),
                isSmsPermissionGranted = hasPermission(Manifest.permission.READ_SMS),
                isBatterySaverOn = isBatterySaverOn(),
                isBackgroundLocationGranted = hasPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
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
