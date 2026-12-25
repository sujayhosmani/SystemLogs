package com.systemlogs.tracker.service

import android.content.Context
import android.util.Log
import com.microsoft.signalr.HubConnection
import com.microsoft.signalr.HubConnectionBuilder
import com.microsoft.signalr.HubConnectionState
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.util.RemoteSettingsApplier
import io.reactivex.rxjava3.core.Single
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns the persistent SignalR connection to the backend's /hubs/live-listen relay. This connection
 * is the device's command channel: the server sends "StartStreaming"/"StopStreaming" over it, and
 * the device pushes microphone frames back through it.
 *
 * The connection is held here (a process-wide singleton) rather than in the microphone service so
 * it can stay alive continuously — brought up from the always-running, boot-restarted
 * [LocationTrackingService] — without keeping a microphone foreground service running. The
 * microphone service ([LiveListenService]) is only started on demand when "StartStreaming" arrives.
 */
object LiveListenManager {
    private const val TAG = "LiveListenManager"
    private const val RECONNECT_DELAY_MS = 5000L

    private val executor = Executors.newSingleThreadExecutor()
    private val connecting = AtomicBoolean(false)

    @Volatile private var hub: HubConnection? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var shouldRun = false

    /** Bring the hub up if it isn't already connected. Idempotent; safe to call repeatedly. */
    fun ensureConnected(context: Context) {
        appContext = context.applicationContext
        shouldRun = true
        if (!AuthManager.isLoggedIn()) return
        if (hub?.connectionState == HubConnectionState.CONNECTED) return
        if (!connecting.compareAndSet(false, true)) return
        executor.execute { connectBlocking() }
    }

    private fun connectBlocking() {
        try {
            val ctx = appContext ?: return
            val deviceId = PreferenceManager(ctx).deviceId
            if (deviceId.isBlank()) { Log.w(TAG, "No deviceId; skipping hub connect"); return }

            val baseUrl = AuthManager.getApiBaseUrl().trimEnd('/')
            val url = "$baseUrl/hubs/live-listen"

            val connection = HubConnectionBuilder.create(url)
                .withAccessTokenProvider(Single.defer { Single.just(AuthManager.getToken()) })
                .build()

            connection.on("StartStreaming") {
                Log.d(TAG, "StartStreaming received")
                appContext?.let { ctx ->
                    if (PreferenceManager(ctx).isLiveListenEnabled) {
                        LiveListenService.start(ctx)
                    } else {
                        Log.d(TAG, "Live listen disabled by user; ignoring StartStreaming")
                    }
                }
            }
            connection.on("StopStreaming") {
                Log.d(TAG, "StopStreaming received")
                appContext?.let { LiveListenService.stop(it) }
            }
            // Instant feature-flag push from the super admin (heartbeat is the fallback).
            connection.on("SettingsChanged", { settings ->
                Log.d(TAG, "SettingsChanged received (v${settings.settingsVersion})")
                appContext?.let { RemoteSettingsApplier.apply(it, settings) }
            }, com.systemlogs.tracker.data.model.DeviceSettingsResponse::class.java)
            connection.onClosed {
                Log.d(TAG, "Hub connection closed")
                hub = null
                if (shouldRun) scheduleReconnect()
            }

            connection.start().blockingAwait()
            connection.send("RegisterDevice", deviceId)
            hub = connection
            Log.d(TAG, "Hub connected; registered device $deviceId")
        } catch (e: Exception) {
            Log.e(TAG, "Hub connect failed", e)
            hub = null
            if (shouldRun) scheduleReconnect()
        } finally {
            connecting.set(false)
        }
    }

    private fun scheduleReconnect() {
        executor.execute {
            try { Thread.sleep(RECONNECT_DELAY_MS) } catch (_: InterruptedException) { return@execute }
            val ctx = appContext ?: return@execute
            if (shouldRun) ensureConnected(ctx)
        }
    }

    /** Send one base64-encoded PCM audio frame to the server. No-op if not connected. */
    fun pushAudio(base64Frame: String) {
        val h = hub ?: return
        if (h.connectionState != HubConnectionState.CONNECTED) return
        try {
            h.send("PushAudio", base64Frame)
        } catch (e: Exception) {
            Log.e(TAG, "pushAudio failed", e)
        }
    }

    /** Tell the listening super admin why the device could not stream its mic. No-op if offline. */
    fun reportStreamingError(reason: String) {
        val h = hub ?: return
        if (h.connectionState != HubConnectionState.CONNECTED) return
        try {
            h.send("StreamingError", reason)
        } catch (e: Exception) {
            Log.e(TAG, "reportStreamingError failed", e)
        }
    }

    /** Permanently stop the hub (e.g. on logout). */
    fun disconnect() {
        shouldRun = false
        executor.execute {
            try { hub?.stop()?.blockingAwait() } catch (_: Exception) { }
            hub = null
        }
    }
}
