package com.systemlogs.tracker.worker

import android.content.Context
import android.util.Log
import androidx.work.*
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.LocationBatchRequest
import com.systemlogs.tracker.data.model.LocationPayload
import com.systemlogs.tracker.data.repository.LocationRepository
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import java.util.concurrent.TimeUnit

class LocationSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "LocationSyncWorker"
        private const val WORK_NAME = "location_sync_work"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncWork = PeriodicWorkRequestBuilder<LocationSyncWorker>(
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

        val baseUrl = AuthManager.getApiBaseUrl()
        if (baseUrl.isBlank()) {
            Log.d(TAG, "No API base URL configured, skipping sync")
            return Result.success()
        }

        if (!NetworkUtil.isNetworkAvailable(applicationContext)) {
            Log.d(TAG, "Network unavailable, retrying later")
            return Result.retry()
        }

        ApiClient.init(baseUrl)

        val dao = AppDatabase.getInstance(applicationContext).locationDao()
        val repository = LocationRepository(dao)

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

                val response = ApiClient.locationTrackingApi().syncLocations(payload)
                if (response.isSuccessful) {
                    val ids = unsyncedLocations.map { it.id }
                    repository.markAsSynced(ids)
                    totalSynced += ids.size
                    Log.d(TAG, "Synced ${ids.size} locations")
                } else {
                    Log.e(TAG, "Sync failed: ${response.code()}")
                    return Result.retry()
                }
            }

            if (totalSynced > 0) {
                prefs.lastSyncTime = System.currentTimeMillis()
            }

            repository.cleanupOldSyncedData()

            Log.d(TAG, "Sync complete. Total synced: $totalSynced")
            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Sync error", e)
            return Result.retry()
        }
    }
}
