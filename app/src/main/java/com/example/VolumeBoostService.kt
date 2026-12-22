package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.widget.RemoteViews

/**
 * Zero-dependency foreground service hosting the non-root global LoudnessEnhancer effect
 * and rendering the persistent, lock-screen-visible 4-button notification UI.
 */
class VolumeBoostService : Service() {

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentLevel: BoostLevel = BoostLevel.NORMAL
    private var effectUnavailable: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        initAudioEffect()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        if (action == ACTION_EXIT) {
            restoreSystemAudioAndStop()
            return START_NOT_STICKY
        }

        val requestedLevel = BoostLevel.fromAction(action)
        if (requestedLevel != null) {
            applyBoost(requestedLevel)
        } else if (currentLevel == BoostLevel.NORMAL) {
            applyBoost(BoostLevel.NORMAL)
        }

        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: RuntimeException) {
            Log.e(TAG, "Unable to start foreground service", e)
            restoreSystemAudioAndStop()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep running in background notification even if launcher task is swiped away.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        restoreAndReleaseEffect()
        super.onDestroy()
    }

    private fun initAudioEffect() {
        if (loudnessEnhancer != null) return
        try {
            loudnessEnhancer = LoudnessEnhancer(GLOBAL_OUTPUT_MIX_SESSION).apply {
                setTargetGain(0)
                enabled = false
            }
            effectUnavailable = false
        } catch (e: Throwable) {
            Log.w(TAG, "Global LoudnessEnhancer unavailable on this device", e)
            loudnessEnhancer = null
            effectUnavailable = true
        }
    }

    private fun applyBoost(level: BoostLevel) {
        currentLevel = level
        if (loudnessEnhancer == null && !effectUnavailable) {
            initAudioEffect()
        }
        val enhancer = loudnessEnhancer ?: return
        try {
            enhancer.setTargetGain(level.gainMb)
            enhancer.enabled = level.gainMb > 0
            effectUnavailable = false
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to apply boost gain ${level.gainMb} mB", e)
            effectUnavailable = true
        }
    }

    private fun restoreAndReleaseEffect() {
        val enhancer = loudnessEnhancer
        loudnessEnhancer = null
        currentLevel = BoostLevel.NORMAL
        if (enhancer != null) {
            try {
                enhancer.setTargetGain(0)
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to reset target gain to 0", e)
            }
            try {
                enhancer.enabled = false
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to disable LoudnessEnhancer", e)
            }
            try {
                enhancer.release()
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to release LoudnessEnhancer", e)
            }
        }
    }

    private fun restoreSystemAudioAndStop() {
        restoreAndReleaseEffect()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            // Remove older channel so users don't see duplicates in system settings.
            manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                // IMPORTANCE_HIGH with null sound & no vibration avoids being hidden
                // by lock-screen policies that filter out low/default-silent channels.
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notification_channel_description)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val publicNotification = createBaseBuilder()
            .build()
        return createBaseBuilder()
            .setPublicVersion(publicNotification)
            .build()
    }

    private fun createBaseBuilder(): Notification.Builder {
        val compactView = RemoteViews(packageName, R.layout.notification_volume_boost).also {
            bindButtons(it)
        }
        val statusText = if (effectUnavailable) {
            getString(R.string.status_unavailable)
        } else {
            getString(currentLevel.statusResId)
        }
        val expandedView = RemoteViews(packageName, R.layout.notification_volume_boost_expanded).also {
            bindButtons(it)
            it.setTextViewText(R.id.txt_boost_status, statusText)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setPriority(Notification.PRIORITY_HIGH)
                .setSound(null)
                .setVibrate(longArrayOf(0L))
        }

        builder
            .setSmallIcon(R.drawable.ic_stat_volume_boost)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(compactView)
            .setCustomBigContentView(expandedView)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        return builder
    }

    private fun bindButtons(views: RemoteViews) {
        bindLevelButton(views, R.id.btn_boost_1, BoostLevel.NORMAL)
        bindLevelButton(views, R.id.btn_boost_125, BoostLevel.BOOST_125)
        bindLevelButton(views, R.id.btn_boost_15, BoostLevel.BOOST_15)

        views.setOnClickPendingIntent(
            R.id.btn_boost_exit,
            createServicePendingIntent(ACTION_EXIT, REQUEST_CODE_EXIT, useForeground = false)
        )
    }

    private fun bindLevelButton(views: RemoteViews, viewId: Int, level: BoostLevel) {
        val isActive = currentLevel == level
        views.setInt(
            viewId,
            "setBackgroundResource",
            if (isActive) R.drawable.bg_notif_btn_active else R.drawable.bg_notif_btn_idle
        )
        val textColor = getColor(
            if (isActive) R.color.notif_btn_active_text else R.color.notif_btn_idle_text
        )
        views.setTextColor(viewId, textColor)
        views.setOnClickPendingIntent(
            viewId,
            createServicePendingIntent(level.action, level.requestCode, useForeground = true)
        )
    }

    private fun createServicePendingIntent(
        action: String,
        requestCode: Int,
        useForeground: Boolean
    ): PendingIntent {
        val intent = Intent(this, VolumeBoostService::class.java).apply {
            this.action = action
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (useForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    companion object {
        private const val TAG = "VolumeBoostService"
        private const val GLOBAL_OUTPUT_MIX_SESSION = 0
        private const val LEGACY_CHANNEL_ID = "loudboost_controls"
        const val CHANNEL_ID = "loudboost_controls_v2"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.example.action.START"
        const val ACTION_EXIT = "com.example.action.EXIT"
        private const val REQUEST_CODE_EXIT = 999

        fun start(context: Context) {
            val intent = Intent(context, VolumeBoostService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
