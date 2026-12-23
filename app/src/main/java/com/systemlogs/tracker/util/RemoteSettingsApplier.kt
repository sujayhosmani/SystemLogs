package com.systemlogs.tracker.util

import android.content.Context
import android.util.Log
import com.systemlogs.tracker.data.model.DeviceSettingsResponse
import com.systemlogs.tracker.service.LiveListenService
import com.systemlogs.tracker.service.LocationTrackingService

/**
 * Applies the authoritative per-feature flags the server returns on each heartbeat: writes them to
 * [PreferenceManager] and performs the immediate side-effects (start/stop the location service,
 * stop live capture). SMS and call-recording are enforced at the point of use, so they only need
 * the pref updated. Shared by all three sync workers.
 */
object RemoteSettingsApplier {
    private const val TAG = "RemoteSettings"

    fun apply(context: Context, settings: DeviceSettingsResponse) {
        val prefs = PreferenceManager(context)

        val locationWas = prefs.isLocationEnabled
        prefs.isLocationEnabled = settings.location
        prefs.isSmsEnabled = settings.sms
        prefs.isCallRecordingEnabled = settings.callRecording
        val liveListenWas = prefs.isLiveListenEnabled
        prefs.isLiveListenEnabled = settings.liveListen
        prefs.settingsVersion = settings.settingsVersion

        // Location: start/stop the foreground service to match the flag (respecting the master
        // tracking switch). Only act on a transition to avoid thrashing the service each heartbeat.
        if (locationWas != settings.location) {
            if (settings.location && prefs.isTrackingEnabled) {
                LocationTrackingService.startService(context)
                Log.d(TAG, "Location enabled by server; starting service")
            } else if (!settings.location) {
                LocationTrackingService.stopService(context)
                Log.d(TAG, "Location disabled by server; stopping service")
            }
        }

        // Live listen: if it was turned off, stop any in-progress capture immediately.
        if (liveListenWas && !settings.liveListen) {
            LiveListenService.stop(context)
        }
    }
}
