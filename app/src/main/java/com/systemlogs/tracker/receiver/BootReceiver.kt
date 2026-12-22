package com.systemlogs.tracker.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.systemlogs.tracker.service.LocationTrackingService
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.worker.CallLogSyncWorker
import com.systemlogs.tracker.worker.CallRecordingSyncWorker
import com.systemlogs.tracker.worker.LocationSyncWorker
import com.systemlogs.tracker.worker.SmsInitialImportWorker
import com.systemlogs.tracker.worker.SmsSyncWorker

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON" ||
            intent.action == "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            Log.d("BootReceiver", "Device booted, checking tracking state")
            val prefs = PreferenceManager(context)
            if (prefs.isTrackingEnabled) {
                LocationTrackingService.startService(context)
                LocationSyncWorker.schedule(context)
                SmsInitialImportWorker.schedule(context)
                SmsSyncWorker.schedule(context)
                CallLogSyncWorker.schedule(context)
                CallRecordingSyncWorker.schedule(context)
                Log.d("BootReceiver", "Tracking, SMS, and call sync restarted after boot")
            }
        }
    }
}
