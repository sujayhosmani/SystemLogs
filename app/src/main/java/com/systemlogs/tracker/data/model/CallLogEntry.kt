package com.systemlogs.tracker.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "call_log_entries")
data class CallLogEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val number: String,
    val type: String,
    val duration: Int,
    val timestamp: Long,
    val isSynced: Boolean = false
)
