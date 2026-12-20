package com.systemlogs.tracker.data.repository

import com.systemlogs.tracker.data.db.LocationDao
import com.systemlogs.tracker.data.model.LocationEntry
import kotlinx.coroutines.flow.Flow

class LocationRepository(private val dao: LocationDao) {

    val allLocations: Flow<List<LocationEntry>> = dao.getAllLocations()

    suspend fun insert(entry: LocationEntry): Long = dao.insert(entry)

    suspend fun getUnsyncedLocations(limit: Int = 100) = dao.getUnsyncedLocations(limit)

    suspend fun getUnsyncedCount() = dao.getUnsyncedCount()

    suspend fun getTotalCount() = dao.getTotalCount()

    suspend fun markAsSynced(ids: List<Long>) = dao.markAsSynced(ids)

    suspend fun getLatestLocation() = dao.getLatestLocation()

    suspend fun cleanupOldSyncedData(daysToKeep: Int = 7) {
        val cutoff = System.currentTimeMillis() - (daysToKeep * 24 * 60 * 60 * 1000L)
        dao.deleteSyncedOlderThan(cutoff)
    }
}
