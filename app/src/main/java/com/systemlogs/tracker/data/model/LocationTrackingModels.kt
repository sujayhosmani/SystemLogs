package com.systemlogs.tracker.data.model

data class DeviceRegistrationRequest(val deviceId: String)

data class DeviceRegistrationResponse(val deviceId: String, val message: String)

data class LocationBatchRequest(
    val deviceId: String,
    val locations: List<LocationPayload>
)

data class LocationPayload(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val altitude: Double,
    val speed: Float,
    val bearing: Float,
    val provider: String,
    val batteryLevel: Int,
    val networkType: String,
    val timestamp: Long
)

data class SyncResponse(val count: Int)

data class DeviceHeartbeatRequest(
    val deviceId: String,
    val pendingLocationCount: Int,
    val pendingSmsCount: Int,
    val batteryLevel: Int,
    val networkType: String,
    val lastError: String?,
    val source: String?,
    val appVersion: String?,
    val osVersion: String?,
    val totalInboxSmsCount: Int? = null,
    val importedSmsCount: Int? = null,
    val isGpsEnabled: Boolean? = null,
    val isLocationPermissionGranted: Boolean? = null,
    val isSmsPermissionGranted: Boolean? = null,
    val isBatterySaverOn: Boolean? = null,
    val isBackgroundLocationGranted: Boolean? = null,
    val failedSmsImportCount: Int? = null,
    val smsImportFailureReason: String? = null,
    val pendingCallLogCount: Int? = null,
    val pendingCallRecordingCount: Int? = null,
    val totalCallLogCount: Int? = null,
    val importedCallLogCount: Int? = null,
    val isCallRecordingEnabled: Boolean? = null,
    val callRecordingError: String? = null,
    val isLocationUserEnabled: Boolean? = null,
    val isSmsUserEnabled: Boolean? = null,
    val isCallRecordingUserEnabled: Boolean? = null,
    val isLiveListenUserEnabled: Boolean? = null,
    val knownSettingsVersion: Int? = null
)

/** Authoritative per-feature flags returned by the server on each heartbeat. */
data class DeviceSettingsResponse(
    val location: Boolean,
    val sms: Boolean,
    val callRecording: Boolean,
    val liveListen: Boolean,
    val settingsVersion: Int
)

data class SmsImportResult(
    val imported: Int,
    val totalInbox: Int,
    val failedCount: Int = 0,
    val failureReason: String? = null
)

data class SmsBatchRequest(
    val deviceId: String,
    val messages: List<SmsPayload>
)

data class SmsPayload(
    val sender: String,
    val body: String,
    val timestamp: Long
)

data class CallLogBatchRequest(
    val deviceId: String,
    val calls: List<CallLogPayload>
)

data class CallLogPayload(
    val number: String,
    val type: String,
    val duration: Int,
    val timestamp: Long
)

data class CallLogImportResult(
    val imported: Int,
    val total: Int,
    val failedCount: Int = 0,
    val failureReason: String? = null
)

data class CallRecordingUploadRequest(
    val deviceId: String,
    val number: String,
    val type: String,
    val duration: Int,
    val timestamp: Long
)
