package com.systemlogs.tracker.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.worker.LocationSyncWorker

class NetworkChangeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (NetworkUtil.isNetworkAvailable(context)) {
            Log.d("NetworkChangeReceiver", "Network available, triggering sync")
            LocationSyncWorker.triggerImmediateSync(context)
        }
    }
}
