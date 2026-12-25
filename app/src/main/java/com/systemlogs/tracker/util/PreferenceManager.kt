package com.systemlogs.tracker.util

import android.content.Context
import android.content.SharedPreferences

class PreferenceManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("systemlogs_prefs", Context.MODE_PRIVATE)

    companion object {
        const val DEFAULT_BASE_URL = "https://clinicapi.jaylabs.in"

        private const val KEY_TRACKING_ENABLED = "tracking_enabled"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_INTERVAL_SECONDS = "interval_seconds"
        private const val KEY_LAST_SYNC_TIME = "last_sync_time"
        private const val KEY_DEVICE_REGISTERED = "device_registered"
        private const val KEY_SYNC_BASE_URL = "sync_base_url"
        private const val KEY_SMS_IMPORTED = "sms_imported"
        private const val KEY_LAST_SMS_IMPORT_TIMESTAMP = "last_sms_import_timestamp"
        private const val KEY_INITIAL_SMS_IMPORT_DONE = "initial_sms_import_done"
        private const val KEY_LAST_CALL_LOG_IMPORT_TIMESTAMP = "last_call_log_import_timestamp"
        private const val KEY_INITIAL_CALL_LOG_IMPORT_DONE = "initial_call_log_import_done"
        private const val KEY_CALL_RECORDING_ENABLED = "call_recording_enabled"
        private const val KEY_LIVE_LISTEN_ENABLED = "live_listen_enabled"
        private const val KEY_LOCATION_ENABLED = "location_feature_enabled"
        private const val KEY_SMS_ENABLED = "sms_feature_enabled"
        private const val KEY_SETTINGS_VERSION = "settings_version"
        private const val KEY_LAST_CALL_RECORDING_ERROR = "last_call_recording_error"
    }

    var isTrackingEnabled: Boolean
        get() = prefs.getBoolean(KEY_TRACKING_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_TRACKING_ENABLED, value).apply()

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL
        set(value) = prefs.edit().putString(KEY_SERVER_URL, value).apply()

    var deviceId: String
        get() = prefs.getString(KEY_DEVICE_ID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DEVICE_ID, value).apply()

    var intervalSeconds: Int
        get() = prefs.getInt(KEY_INTERVAL_SECONDS, 30)
        set(value) = prefs.edit().putInt(KEY_INTERVAL_SECONDS, value).apply()

    var lastSyncTime: Long
        get() = prefs.getLong(KEY_LAST_SYNC_TIME, 0)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC_TIME, value).apply()

    var isDeviceRegistered: Boolean
        get() = prefs.getBoolean(KEY_DEVICE_REGISTERED, false)
        set(value) = prefs.edit().putBoolean(KEY_DEVICE_REGISTERED, value).apply()

    var syncBaseUrl: String
        get() = prefs.getString(KEY_SYNC_BASE_URL, DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL
        set(value) = prefs.edit().putString(KEY_SYNC_BASE_URL, value).apply()

    var isSmsImported: Boolean
        get() = prefs.getBoolean(KEY_SMS_IMPORTED, false)
        set(value) = prefs.edit().putBoolean(KEY_SMS_IMPORTED, value).apply()

    var lastSmsImportTimestamp: Long
        get() = prefs.getLong(KEY_LAST_SMS_IMPORT_TIMESTAMP, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SMS_IMPORT_TIMESTAMP, value).apply()

    var isInitialSmsImportDone: Boolean
        get() = prefs.getBoolean(KEY_INITIAL_SMS_IMPORT_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_INITIAL_SMS_IMPORT_DONE, value).apply()

    var lastCallLogImportTimestamp: Long
        get() = prefs.getLong(KEY_LAST_CALL_LOG_IMPORT_TIMESTAMP, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_CALL_LOG_IMPORT_TIMESTAMP, value).apply()

    var isInitialCallLogImportDone: Boolean
        get() = prefs.getBoolean(KEY_INITIAL_CALL_LOG_IMPORT_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_INITIAL_CALL_LOG_IMPORT_DONE, value).apply()

    // User opt-out toggles (Settings). Both default to enabled; the user must explicitly disable.
    var isCallRecordingEnabled: Boolean
        get() = prefs.getBoolean(KEY_CALL_RECORDING_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_CALL_RECORDING_ENABLED, value).apply()

    var isLiveListenEnabled: Boolean
        get() = prefs.getBoolean(KEY_LIVE_LISTEN_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_LIVE_LISTEN_ENABLED, value).apply()

    var isLocationEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOCATION_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_LOCATION_ENABLED, value).apply()

    var isSmsEnabled: Boolean
        get() = prefs.getBoolean(KEY_SMS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SMS_ENABLED, value).apply()

    // Last settings version the device has seen from the server (for the heartbeat merge).
    var settingsVersion: Int
        get() = prefs.getInt(KEY_SETTINGS_VERSION, 0)
        set(value) = prefs.edit().putInt(KEY_SETTINGS_VERSION, value).apply()

    // Last reason call recording failed (blank clears it). Reported to the server on the next
    // call-source heartbeat so the admin can see why recordings are missing.
    var lastCallRecordingError: String?
        get() = prefs.getString(KEY_LAST_CALL_RECORDING_ERROR, null)?.ifBlank { null }
        set(value) = prefs.edit().putString(KEY_LAST_CALL_RECORDING_ERROR, value ?: "").apply()
}
