package com.systemlogs.tracker.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "location_entries")
data class LocationEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val altitude: Double,
    val speed: Float,
    val bearing: Float,
    val provider: String,
    val batteryLevel: Int,
    val networkType: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isSynced: Boolean = false
)
