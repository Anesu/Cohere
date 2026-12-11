package com.cohere.flow.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.MainActivity
import com.cohere.flow.R
import com.cohere.flow.integration.FlowAccessibilityService
import com.cohere.flow.integration.TriggerActivity
import com.cohere.flow.overlay.FloatingOverlayManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keep-Warm Resident Foreground Service for Galaxy S26 Ultra (16 GB RAM).
 * - Keeps the loaded Cohere Transcribe 2 ONNX sessions hot in RAM for instant <10ms dictation start
 * - Hosts & manages the over-the-top FloatingOverlayManager pill
 * - Automatically switches foreground service type between DATA_SYNC (idle) and MICROPHONE (recording)
 */
class FlowEngineService : Service() {

    companion object {
        private const val CHANNEL_ID = "cohere_flow_engine"
        private const val NOTIFICATION_ID = 2026

        const val ACTION_START_RESIDENT = "com.cohere.flow.service.START_RESIDENT"
        const val ACTION_RECORDING_FOREGROUND = "com.cohere.flow.service.RECORDING_FOREGROUND"
        const val ACTION_IDLE_FOREGROUND = "com.cohere.flow.service.IDLE_FOREGROUND"
        const val ACTION_SHOW_OVERLAY = "com.cohere.flow.service.SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.cohere.flow.service.HIDE_OVERLAY"
        const val ACTION_TOGGLE_OVERLAY = "com.cohere.flow.service.TOGGLE_OVERLAY"
        const val ACTION_STOP_SERVICE = "com.cohere.flow.service.STOP_SERVICE"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var isOverlayVisible: Boolean = false
            private set

        fun startResident(context: Context) {
            val intent = Intent(context, FlowEngineService::class.java).apply {
                action = ACTION_START_RESIDENT
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startRecordingForeground(context: Context) {
            val intent = Intent(context, FlowEngineService::class.java).apply {
                action = ACTION_RECORDING_FOREGROUND
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun downgradeToIdleForeground(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, FlowEngineService::class.java).apply {
                action = ACTION_IDLE_FOREGROUND
            }
            context.startService(intent)
        }

        fun toggleOverlay(context: Context) {
            val intent = Intent(context, FlowEngineService::class.java).apply {
                action = ACTION_TOGGLE_OVERLAY
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun setOverlayVisible(context: Context, visible: Boolean) {
            val intent = Intent(context, FlowEngineService::class.java).apply {
                action = if (visible) ACTION_SHOW_OVERLAY else ACTION_HIDE_OVERLAY
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FlowEngineService::class.java))
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var overlayManager: FloatingOverlayManager

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        overlayManager = FloatingOverlayManager(this, CohereFlowApp.instance.coordinator)

        startForegroundCompat(
            notification = buildNotification("Cohere Transcribe 2 ready • Tap bubble or Side Button"),
            withMic = false
        )

        observeStateAndOverlay()

        // Warm up model in 16 GB RAM if enabled
        serviceScope.launch {
            val settings = CohereFlowApp.instance.preferences.current()
            if (settings.keepModelWarmInRam) {
                CohereFlowApp.instance.coordinator.warmUpActiveModel()
            }
            if (settings.overlayEnabled && Settings.canDrawOverlays(this@FlowEngineService)) {
                overlayManager.show()
                isOverlayVisible = true
            }
        }
    }

    private fun observeStateAndOverlay() {
        val app = CohereFlowApp.instance

        // 1. Low-frequency notification updates ONLY on state/model transitions (eliminates 30fps Binder IPC!)
        serviceScope.launch {
            combine(
                app.coordinator.sessionState,
                app.preferences.settingsFlow
            ) { session, settings ->
                when (session) {
                    is FlowSessionState.Recording ->
                        if (session.isCommandMode) "Listening for Voice Command..." else "Listening · ${settings.selectedModel.family.paramCount}"
                    is FlowSessionState.Transcribing -> session.statusText
                    is FlowSessionState.Completed -> "Inserted (${session.latencyMs}ms · ${"%.1f".format(session.rtfx)}×)"
                    is FlowSessionState.Error -> session.message
                    FlowSessionState.Idle -> "${settings.selectedModel.displayName} · Ready"
                }
            }.collect { subtitle ->
                if (subtitle != lastNotificationSubtitle) {
                    lastNotificationSubtitle = subtitle
                    updateNotification(subtitle)
                }
            }
        }

        // 2. Overlay visibility, 30fps waveform rendering, and live VAD streaming preview caption
        serviceScope.launch {
            combine(
                app.coordinator.sessionState,
                app.coordinator.audioTelemetry,
                app.preferences.settingsFlow,
                FlowAccessibilityService.isTextFieldFocused,
                app.coordinator.livePartialPreview
            ) { session, telemetry, settings, fieldFocused, livePreview ->
                OverlayRenderFrame(session, telemetry, settings, fieldFocused, livePreview)
            }.collect { (session, telemetry, settings, fieldFocused, livePreview) ->
                if (settings.overlayEnabled && Settings.canDrawOverlays(this@FlowEngineService)) {
                    val shouldShow = !settings.autoShowOverlayOnFocus ||
                        fieldFocused ||
                        session !is FlowSessionState.Idle
                    if (shouldShow && !overlayManager.isShowing) {
                        overlayManager.show()
                        isOverlayVisible = true
                    } else if (!shouldShow && overlayManager.isShowing) {
                        overlayManager.hide()
                        isOverlayVisible = false
                    }
                }
                if (overlayManager.isShowing) {
                    overlayManager.render(session, telemetry, settings, livePreview)
                }
            }
        }
    }

    private data class OverlayRenderFrame(
        val session: FlowSessionState,
        val telemetry: com.cohere.flow.asr.AudioCaptureEngine.LiveAudioTelemetry,
        val settings: com.cohere.flow.data.FlowSettings,
        val fieldFocused: Boolean,
        val livePreview: String
    )

    private var lastNotificationSubtitle: String = ""

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RECORDING_FOREGROUND -> {
                startForegroundCompat(
                    notification = buildNotification("Recording voice with Cohere Transcribe 2..."),
                    withMic = true
                )
            }
            ACTION_IDLE_FOREGROUND -> {
                startForegroundCompat(
                    notification = buildNotification("Cohere Transcribe 2 warm in RAM • Ready"),
                    withMic = false
                )
            }
            ACTION_SHOW_OVERLAY -> {
                if (Settings.canDrawOverlays(this)) {
                    overlayManager.show()
                    isOverlayVisible = true
                }
            }
            ACTION_HIDE_OVERLAY -> {
                overlayManager.hide()
                isOverlayVisible = false
            }
            ACTION_TOGGLE_OVERLAY -> {
                if (overlayManager.isShowing) {
                    overlayManager.hide()
                    isOverlayVisible = false
                } else if (Settings.canDrawOverlays(this)) {
                    overlayManager.show()
                    isOverlayVisible = true
                }
            }
            ACTION_STOP_SERVICE -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        isOverlayVisible = false
        overlayManager.hide()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification, withMic: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (withMic && CohereFlowApp.instance.coordinator.hasMicPermission()) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Cohere Engine & Pill",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps Cohere Transcribe 2 warm in memory and powers the over-the-top dictation pill."
            setShowBadge(false)
        }
        mgr.createNotificationChannel(channel)
    }

    private fun updateNotification(subtitle: String) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(NOTIFICATION_ID, buildNotification(subtitle))
    }

    private fun buildNotification(subtitle: String): Notification {
        val openAppPi = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val dictatePi = PendingIntent.getActivity(
            this,
            2,
            Intent(this, TriggerActivity::class.java).apply {
                action = TriggerActivity.ACTION_TOGGLE_DICTATION
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val toggleOverlayPi = PendingIntent.getService(
            this,
            3,
            Intent(this, FlowEngineService::class.java).apply { action = ACTION_TOGGLE_OVERLAY },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_flow_mic)
            .setContentTitle("Cohere")
            .setContentText(subtitle)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppPi)
            .addAction(R.drawable.ic_flow_mic, "Dictate", dictatePi)
            .addAction(R.drawable.ic_flow_bubble, "Pill", toggleOverlayPi)
            .build()
    }
}
