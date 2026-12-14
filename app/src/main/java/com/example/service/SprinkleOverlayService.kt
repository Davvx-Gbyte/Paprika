package com.example.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.PrismRuntimeStore

class SprinkleOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: SprinkleOverlayView? = null
    private var sensorAcquired = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        PrismRuntimeStore.ensureInitialized(this)
        when (intent?.action) {
            ACTION_CLEAR_AND_STOP -> {
                PrismRuntimeStore.engine.clearAll()
                teardownAndStop()
                return START_NOT_STICKY
            }

            ACTION_STOP -> {
                teardownAndStop()
                return START_NOT_STICKY
            }

            ACTION_START_RUSH -> {
                if (!Settings.canDrawOverlays(this)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!PrismRuntimeStore.engine.hasUnclearedSprinkles()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startOverlayRush()
            }

            else -> {
                teardownAndStop()
            }
        }
        return START_NOT_STICKY
    }

    private fun startOverlayRush() {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(
                this,
                PrismRuntimeStore.NOTIF_ID_OVERLAY,
                buildNotification(),
                fgsType,
            )
        } catch (_: Throwable) {
            stopSelf()
            return
        }

        if (!sensorAcquired) {
            PrismRuntimeStore.motion.acquire()
            sensorAcquired = true
        }

        if (overlayView == null) {
            val wm = getSystemService(WindowManager::class.java) ?: run {
                teardownAndStop()
                return
            }
            windowManager = wm

            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            val view = SprinkleOverlayView(
                context = this,
                onClearRequested = { teardownAndStop() },
                onAllClearedNaturally = { teardownAndStop() },
            )
            try {
                wm.addView(view, params)
                overlayView = view
            } catch (_: Throwable) {
                teardownAndStop()
                return
            }
        }

        PrismRuntimeStore.setOverlayRunning(true)
        PrismRuntimeStore.engine.triggerOverlayRush()
    }

    private fun teardownAndStop() {
        overlayView?.let { view ->
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Throwable) {
            }
        }
        overlayView = null
        if (sensorAcquired) {
            PrismRuntimeStore.motion.release()
            sensorAcquired = false
        }
        PrismRuntimeStore.setOverlayRunning(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        overlayView?.let { view ->
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: Throwable) {
            }
        }
        overlayView = null
        if (sensorAcquired) {
            PrismRuntimeStore.motion.release()
            sensorAcquired = false
        }
        PrismRuntimeStore.setOverlayRunning(false)
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val clearIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, SprinkleOverlayService::class.java).setAction(ACTION_CLEAR_AND_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, PrismRuntimeStore.CHANNEL_OVERLAY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notif_overlay_title))
            .setContentText(getString(R.string.notif_overlay_body))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notif_action_clear_overlay), clearIntent)
            .build()
    }

    companion object {
        private const val ACTION_START_RUSH = "com.example.action.START_OVERLAY_RUSH"
        private const val ACTION_STOP = "com.example.action.STOP_OVERLAY"
        private const val ACTION_CLEAR_AND_STOP = "com.example.action.CLEAR_AND_STOP_OVERLAY"

        fun startRush(context: Context) {
            val intent = Intent(context, SprinkleOverlayService::class.java).apply {
                action = ACTION_START_RUSH
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (!PrismRuntimeStore.isOverlayRunning.value) return
            val intent = Intent(context, SprinkleOverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
