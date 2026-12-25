package com.systemlogs.tracker.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.systemlogs.tracker.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class CallRecordingService : Service() {

    companion object {
        private const val TAG = "CallRecordingService"
        private const val CHANNEL_ID = "call_recording_channel"
        private const val NOTIFICATION_ID = 3001
        const val EXTRA_INCOMING_NUMBER = "incoming_number"

        /** True while a call is actively being recorded. Read by [LiveListenService] to avoid
         * grabbing the microphone during a call recording. */
        @Volatile
        var isActive: Boolean = false
            private set
    }

    private var recorder: MediaRecorder? = null
    private var isRecording = false
    private var currentFilePath: String? = null
    private var callStartTime: Long = 0
    private var currentNumber: String = "Unknown"
    private var currentCallType: String = "unknown"

    private var telephonyManager: TelephonyManager? = null
    private var phoneStateListener: PhoneStateListener? = null
    private var telephonyCallback: Any? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        registerCallStateListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val number = intent?.getStringExtra(EXTRA_INCOMING_NUMBER)
        if (number != null) currentNumber = number

        try {
            startForeground(NOTIFICATION_ID, buildNotification("Monitoring calls"))
        } catch (e: Exception) {
            // Android 12+/14 can refuse starting a microphone foreground service from the background
            // (this service is launched from the phone-state broadcast). Record why so the admin sees
            // the OS block instead of silence.
            Log.e(TAG, "startForeground failed", e)
            recordError("Microphone service blocked by OS: ${e.message ?: e.javaClass.simpleName}")
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopRecordingSafely()
        unregisterCallStateListener()
        super.onDestroy()
    }

    private fun registerCallStateListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            registerTelephonyCallback()
        } else {
            @Suppress("DEPRECATION")
            phoneStateListener = object : PhoneStateListener() {
                @Deprecated("Deprecated in API 31")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (phoneNumber != null && phoneNumber.isNotBlank()) currentNumber = phoneNumber
                    handleCallState(state)
                }
            }
            @Suppress("DEPRECATION")
            telephonyManager?.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerTelephonyCallback() {
        val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                handleCallState(state)
            }
        }
        telephonyCallback = callback
        telephonyManager?.registerTelephonyCallback(mainExecutor, callback)
    }

    private fun unregisterCallStateListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (telephonyCallback as? TelephonyCallback)?.let {
                telephonyManager?.unregisterTelephonyCallback(it)
            }
        } else {
            @Suppress("DEPRECATION")
            telephonyManager?.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE)
        }
    }

    private fun handleCallState(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (!isRecording) {
                    startRecording()
                }
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (isRecording) {
                    stopRecordingSafely()
                    stopSelf()
                }
            }
            TelephonyManager.CALL_STATE_RINGING -> {
                currentCallType = "incoming"
            }
        }
    }

    private fun startRecording() {
        if (!com.systemlogs.tracker.util.PreferenceManager(this).isCallRecordingEnabled) {
            Log.d(TAG, "Call recording disabled by user; not recording")
            return
        }
        try {
            // A call takes priority over a live-listen session; free the mic first.
            LiveListenService.stop(this)

            val dir = File(filesDir, "call_recordings")
            if (!dir.exists()) dir.mkdirs()

            val timestamp = System.currentTimeMillis()
            val sanitizedNumber = currentNumber.replace(Regex("[^0-9+]"), "")
            val fileName = "${timestamp}_${sanitizedNumber}.m4a"
            val file = File(dir, fileName)
            currentFilePath = file.absolutePath
            callStartTime = timestamp

            recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            val audioSource = selectAudioSource()
            recorder?.apply {
                setAudioSource(audioSource)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(64000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }

            isRecording = true
            isActive = true
            updateNotification("Recording call: $currentNumber")
            Log.d(TAG, "Recording started: $fileName (source=$audioSource)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start recording", e)
            recordError("Recorder failed to start: ${e.message ?: e.javaClass.simpleName}")
            isRecording = false
            recorder?.release()
            recorder = null
        }
    }

    /** Store (or clear, when null) the last call-recording failure reason for the next heartbeat. */
    private fun recordError(message: String?) {
        try {
            com.systemlogs.tracker.util.PreferenceManager(this).lastCallRecordingError = message
        } catch (e: Exception) {
            Log.e(TAG, "Failed to store recording error", e)
        }
    }

    private fun selectAudioSource(): Int {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_CALL,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            try {
                val testRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(this)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                val testFile = File.createTempFile("test_", ".tmp", cacheDir)
                testRecorder.setAudioSource(source)
                testRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                testRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                testRecorder.setOutputFile(testFile.absolutePath)
                testRecorder.prepare()
                testRecorder.release()
                testFile.delete()
                Log.d(TAG, "Using audio source: $source")
                return source
            } catch (_: Exception) {
                Log.d(TAG, "Audio source $source not available")
            }
        }
        return MediaRecorder.AudioSource.MIC
    }

    private fun stopRecordingSafely() {
        if (!isRecording) return
        try {
            recorder?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping recorder", e)
        }
        try {
            recorder?.release()
        } catch (_: Exception) {}
        recorder = null
        isRecording = false
        isActive = false

        val filePath = currentFilePath ?: return
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) {
            Log.w(TAG, "Recording file empty or missing, removing")
            file.delete()
            recordError("Recording produced no audio — the OS likely blocked call capture (Android 10+ restricts recording the other party for non-system apps).")
            return
        }

        val duration = ((System.currentTimeMillis() - callStartTime) / 1000).toInt()
        saveRecordingMetadata(currentNumber, currentCallType, duration, callStartTime, filePath, file.length())
        recordError(null) // a real recording was captured — clear any earlier failure
        Log.d(TAG, "Recording saved: ${file.name}, duration=${duration}s, size=${file.length()}")
    }

    private fun saveRecordingMetadata(number: String, type: String, duration: Int, timestamp: Long, filePath: String, fileSize: Long) {
        try {
            val indexFile = File(filesDir, "call_recordings/index.json")
            val array = if (indexFile.exists()) {
                JSONArray(indexFile.readText())
            } else {
                JSONArray()
            }

            val entry = JSONObject().apply {
                put("number", number)
                put("type", type)
                put("duration", duration)
                put("timestamp", timestamp)
                put("filePath", filePath)
                put("fileSize", fileSize)
                put("isSynced", false)
            }
            array.put(entry)
            indexFile.writeText(array.toString())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save recording metadata", e)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Call Recording",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active during call recording"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SystemLogs")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_location)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }
}
