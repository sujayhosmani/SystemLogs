package com.systemlogs.tracker.data.db

import androidx.room.*
import com.systemlogs.tracker.data.model.SmsEntry

@Dao
interface SmsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: SmsEntry): Long

    @Query("SELECT * FROM sms_entries WHERE isSynced = 0 ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getUnsyncedMessages(limit: Int = 100): List<SmsEntry>

    @Query("SELECT COUNT(*) FROM sms_entries WHERE isSynced = 0")
    suspend fun getUnsyncedCount(): Int

    @Query("UPDATE sms_entries SET isSynced = 1 WHERE id IN (:ids)")
    suspend fun markAsSynced(ids: List<Long>)

    @Query("DELETE FROM sms_entries WHERE isSynced = 1 AND timestamp < :beforeTimestamp")
    suspend fun deleteSyncedOlderThan(beforeTimestamp: Long)

    @Query("SELECT COUNT(*) FROM sms_entries")
    suspend fun getTotalCount(): Int

    @Query("SELECT COUNT(*) FROM sms_entries WHERE sender = :sender AND timestamp = :timestamp")
    suspend fun existsBySenderAndTimestamp(sender: String, timestamp: Long): Int

    @Query("SELECT MAX(timestamp) FROM sms_entries")
    suspend fun getMaxTimestamp(): Long?
}
