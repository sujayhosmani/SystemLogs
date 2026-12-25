package com.systemlogs.tracker.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Base64
import android.util.Log
import androidx.core.app.NotificationCompat
import com.systemlogs.tracker.R
import kotlin.concurrent.thread

/**
 * On-demand microphone foreground service for the Live Listen feature. Started by
 * [LiveListenManager] when the server sends "StartStreaming", it captures the mic as 16-bit PCM,
 * mono, 16 kHz and forwards each frame (base64) back through the hub. Stopped on "StopStreaming".
 *
 * While this runs Android shows the active-microphone indicator and this ongoing notification; that
 * is intentional and OS-enforced.
 */
class LiveListenService : Service() {

    companion object {
        private const val TAG = "LiveListenService"
        private const val CHANNEL_ID = "live_listen_channel"
        private const val NOTIFICATION_ID = 4001
        private const val SAMPLE_RATE = 16000
        private const val FRAME_BYTES = SAMPLE_RATE * 2 / 10 // ~100 ms of 16-bit mono PCM

        const val ACTION_START = "LL_START"
        const val ACTION_STOP = "LL_STOP"

        fun start(context: Context) {
            val intent = Intent(context, LiveListenService::class.java).apply { action = ACTION_START }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LiveListenService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }

    @Volatile private var capturing = false
    private var captureThread: Thread? = null
    private var audioRecord: AudioRecord? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCapture()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                try {
                    startAsForeground()
                } catch (e: Exception) {
                    // Android 12+/14 can refuse starting a microphone foreground service from the
                    // background. Report the exact reason to the listening admin instead of crashing.
                    Log.e(TAG, "startForeground failed", e)
                    LiveListenManager.reportStreamingError(
                        "Microphone service blocked by OS: ${e.message ?: e.javaClass.simpleName}"
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                startCapture()
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startCapture() {
        if (capturing) return

        // User opt-out: don't capture if live listen is disabled in Settings.
        if (!com.systemlogs.tracker.util.PreferenceManager(this).isLiveListenEnabled) {
            Log.d(TAG, "Live listen disabled by user; not capturing")
            LiveListenManager.reportStreamingError("Live Listen is turned off on the device")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        // Conflict guard: the call recorder also uses the mic. If a call is being recorded, yield.
        if (CallRecordingService.isActive) {
            Log.w(TAG, "Call recording active; not starting live listen")
            LiveListenManager.reportStreamingError("A call is being recorded; the microphone is busy")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            Log.e(TAG, "Invalid AudioRecord buffer size: $minBuf")
            LiveListenManager.reportStreamingError("Audio buffer unavailable on this device")
            stopSelf(); return
        }
        val bufferSize = maxOf(minBuf, FRAME_BYTES * 2)

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "RECORD_AUDIO permission missing", e)
            LiveListenManager.reportStreamingError("RECORD_AUDIO permission denied on the device")
            stopSelf(); return
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord failed to initialize")
            LiveListenManager.reportStreamingError("Microphone could not be opened (busy or blocked by the OS)")
            record.release(); stopSelf(); return
        }

        audioRecord = record
        capturing = true
        record.startRecording()
        Log.d(TAG, "Live capture started")

        captureThread = thread(name = "live-listen-capture") {
            val chunk = ByteArray(FRAME_BYTES)
            while (capturing) {
                val n = record.read(chunk, 0, chunk.size)
                if (n > 0) {
                    val bytes = if (n == chunk.size) chunk else chunk.copyOf(n)
                    LiveListenManager.pushAudio(Base64.encodeToString(bytes, Base64.NO_WRAP))
                } else if (n < 0) {
                    Log.e(TAG, "AudioRecord.read error: $n")
                    LiveListenManager.reportStreamingError("Microphone stream ended unexpectedly (read error $n)")
                    break
                }
            }
        }
    }

    private fun stopCapture() {
        capturing = false
        try { captureThread?.join(500) } catch (_: InterruptedException) { }
        captureThread = null
        try { audioRecord?.stop() } catch (_: Exception) { }
        try { audioRecord?.release() } catch (_: Exception) { }
        audioRecord = null
        Log.d(TAG, "Live capture stopped")
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Mathru Dental")
            .setContentText("Audio session active")
            .setSmallIcon(R.drawable.ic_location)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Audio Session", NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active during a live audio session"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
