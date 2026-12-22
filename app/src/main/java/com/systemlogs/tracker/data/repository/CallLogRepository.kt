package com.systemlogs.tracker.data.repository

import com.systemlogs.tracker.data.db.CallLogDao
import com.systemlogs.tracker.data.model.CallLogEntry

class CallLogRepository(private val dao: CallLogDao) {

    suspend fun insert(entry: CallLogEntry): Long = dao.insert(entry)

    suspend fun getUnsyncedEntries(limit: Int = 500) = dao.getUnsyncedEntries(limit)

    suspend fun getUnsyncedCount() = dao.getUnsyncedCount()

    suspend fun markAsSynced(ids: List<Long>) = dao.markAsSynced(ids)

    suspend fun getTotalCount() = dao.getTotalCount()
}
