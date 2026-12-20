package com.systemlogs.tracker.data.db

import androidx.room.*
import com.systemlogs.tracker.data.model.LocationEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LocationEntry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<LocationEntry>)

    @Query("SELECT * FROM location_entries ORDER BY timestamp DESC")
    fun getAllLocations(): Flow<List<LocationEntry>>

    @Query("SELECT * FROM location_entries WHERE isSynced = 0 ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getUnsyncedLocations(limit: Int = 100): List<LocationEntry>

    @Query("SELECT COUNT(*) FROM location_entries WHERE isSynced = 0")
    suspend fun getUnsyncedCount(): Int

    @Query("SELECT COUNT(*) FROM location_entries")
    suspend fun getTotalCount(): Int

    @Query("UPDATE location_entries SET isSynced = 1 WHERE id IN (:ids)")
    suspend fun markAsSynced(ids: List<Long>)

    @Query("SELECT * FROM location_entries ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestLocation(): LocationEntry?

    @Query("DELETE FROM location_entries WHERE isSynced = 1 AND timestamp < :beforeTimestamp")
    suspend fun deleteSyncedOlderThan(beforeTimestamp: Long)
}
