package com.systemlogs.tracker

import android.app.Application
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.worker.CallLogSyncWorker
import com.systemlogs.tracker.worker.CallRecordingSyncWorker
import com.systemlogs.tracker.worker.LocationSyncWorker
import com.systemlogs.tracker.worker.SmsSyncWorker
import java.util.UUID

class SystemLogsApp : Application() {

    override fun onCreate() {
        super.onCreate()

        AuthManager.init(this)
        val savedUrl = AuthManager.getApiBaseUrl()
        if (savedUrl.isNotBlank()) {
            ApiClient.init(savedUrl)
        }

        val prefs = PreferenceManager(this)
        if (prefs.deviceId.isBlank()) {
            prefs.deviceId = UUID.randomUUID().toString()
        }

        LocationSyncWorker.schedule(this)
        SmsSyncWorker.schedule(this)
        CallLogSyncWorker.schedule(this)
        CallRecordingSyncWorker.schedule(this)
    }
}
