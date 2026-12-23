package com.systemlogs.tracker.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.*
import com.systemlogs.tracker.R
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.model.LocationEntry
import com.systemlogs.tracker.data.repository.LocationRepository
import com.systemlogs.tracker.ui.MainActivity
import com.systemlogs.tracker.util.BatteryUtil
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import kotlinx.coroutines.launch

class LocationTrackingService : LifecycleService() {

    companion object {
        private const val TAG = "LocationService"
        const val NOTIFICATION_ID = 1001
        const val CHANNEL_ID = "location_tracking_channel"

        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"

        fun startService(context: Context) {
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun stopService(context: Context) {
            val intent = Intent(context, LocationTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private lateinit var repository: LocationRepository
    private lateinit var preferenceManager: PreferenceManager
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        val dao = AppDatabase.getInstance(this).locationDao()
        repository = LocationRepository(dao)
        preferenceManager = PreferenceManager(this)
        createNotificationChannel()
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        when (intent?.action) {
            ACTION_STOP -> {
                stopLocationUpdates()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                // Keep the Live Listen hub connection alive regardless (it's the command channel).
                LiveListenManager.ensureConnected(applicationContext)
                // Respect the Location feature flag (super admin / device toggle): if disabled, don't
                // collect location — but stay a foreground service briefly so we can stop cleanly.
                if (!preferenceManager.isLocationEnabled) {
                    startForeground(NOTIFICATION_ID, createNotification("Location paused"))
                    stopLocationUpdates()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForeground(NOTIFICATION_ID, createNotification("Tracking location..."))
                startLocationUpdates()
            }
        }

        return START_STICKY
    }

    private fun startLocationUpdates() {
        val intervalMs = (preferenceManager.intervalSeconds * 1000).toLong()

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY, intervalMs
        ).apply {
            setMinUpdateIntervalMillis(intervalMs / 2)
            setWaitForAccurateLocation(false)
            setMaxUpdateDelayMillis(intervalMs * 2)
        }.build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    lifecycleScope.launch {
                        val entry = LocationEntry(
                            latitude = location.latitude,
                            longitude = location.longitude,
                            accuracy = location.accuracy,
                            altitude = location.altitude,
                            speed = location.speed,
                            bearing = location.bearing,
                            provider = location.provider ?: "unknown",
                            batteryLevel = BatteryUtil.getBatteryLevel(this@LocationTrackingService),
                            networkType = NetworkUtil.getNetworkType(this@LocationTrackingService),
                            timestamp = location.time,
                            isSynced = false
                        )
                        repository.insert(entry)
                        updateNotification(entry)
                        Log.d(TAG, "Location saved: ${entry.latitude}, ${entry.longitude}")
                    }
                }
            }
        }

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
            Log.d(TAG, "Location updates started with interval: ${intervalMs}ms")
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing location permission", e)
        }
    }

    private fun stopLocationUpdates() {
        if (::locationCallback.isInitialized) {
            fusedLocationClient.removeLocationUpdates(locationCallback)
        }
        releaseWakeLock()
    }

    private fun updateNotification(entry: LocationEntry) {
        val notification = createNotification(
            "Lat: ${"%.4f".format(entry.latitude)}, Lng: ${"%.4f".format(entry.longitude)}"
        )
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotification(contentText: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LocationTrackingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Mathru Dental Active")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_location)
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.ic_stop, "Stop", stopIntent)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Location Tracking",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent notification for location tracking"
            setShowBadge(false)
        }
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "SystemLogs::LocationWakeLock"
        ).apply {
            acquire(10 * 60 * 60 * 1000L) // 10 hours max
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
    }

    override fun onDestroy() {
        stopLocationUpdates()
        super.onDestroy()
        // Restart only if tracking is on AND the Location feature isn't disabled by server/device.
        if (preferenceManager.isTrackingEnabled && preferenceManager.isLocationEnabled) {
            startService(this)
        }
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }
}
