package com.systemlogs.tracker.data.db

import androidx.room.*
import com.systemlogs.tracker.data.model.CallLogEntry

@Dao
interface CallLogDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: CallLogEntry): Long

    @Query("SELECT * FROM call_log_entries WHERE isSynced = 0 ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getUnsyncedEntries(limit: Int = 500): List<CallLogEntry>

    @Query("SELECT COUNT(*) FROM call_log_entries WHERE isSynced = 0")
    suspend fun getUnsyncedCount(): Int

    @Query("UPDATE call_log_entries SET isSynced = 1 WHERE id IN (:ids)")
    suspend fun markAsSynced(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM call_log_entries")
    suspend fun getTotalCount(): Int

    @Query("SELECT COUNT(*) FROM call_log_entries WHERE number = :number AND timestamp = :timestamp")
    suspend fun existsByNumberAndTimestamp(number: String, timestamp: Long): Int

    @Query("SELECT MAX(timestamp) FROM call_log_entries")
    suspend fun getMaxTimestamp(): Long?
}
