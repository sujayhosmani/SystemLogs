package com.systemlogs.tracker.data.repository

import com.systemlogs.tracker.data.db.SmsDao
import com.systemlogs.tracker.data.model.SmsEntry

class SmsRepository(private val dao: SmsDao) {

    suspend fun insert(entry: SmsEntry): Long = dao.insert(entry)

    suspend fun getUnsyncedMessages(limit: Int = 100) = dao.getUnsyncedMessages(limit)

    suspend fun getUnsyncedCount() = dao.getUnsyncedCount()

    suspend fun markAsSynced(ids: List<Long>) = dao.markAsSynced(ids)

    suspend fun cleanupOldSyncedData(daysToKeep: Int = 30) {
        val cutoff = System.currentTimeMillis() - (daysToKeep * 24 * 60 * 60 * 1000L)
        dao.deleteSyncedOlderThan(cutoff)
    }
}
