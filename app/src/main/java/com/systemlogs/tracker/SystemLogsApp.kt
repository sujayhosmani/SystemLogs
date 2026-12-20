package com.systemlogs.tracker

import android.app.Application
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.worker.LocationSyncWorker
import java.util.UUID

class SystemLogsApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val prefs = PreferenceManager(this)

        if (prefs.deviceId.isBlank()) {
            prefs.deviceId = UUID.randomUUID().toString()
        }

        LocationSyncWorker.schedule(this)
    }
}
