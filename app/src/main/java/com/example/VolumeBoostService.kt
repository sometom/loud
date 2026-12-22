package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log

/**
 * Zero-dependency foreground service hosting a global non-root [LoudnessEnhancer] paired with
 * an explicit [DynamicsProcessing] safety limiter (API 28+) and an active [MediaSession] with
 * [Notification.MediaStyle] so controls appear reliably inside Android's lock-screen media player.
 */
class VolumeBoostService : Service() {

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var safetyLimiter: DynamicsProcessing? = null
    private var limiterUnavailable: Boolean = false
    private var mediaSession: MediaSession? = null
    private var currentLevel: BoostLevel = BoostLevel.NORMAL
    private var effectUnavailable: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        initAudioEffect()
        initMediaSession()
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

        updateMediaSession()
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

    override fun onDestroy() {
        restoreAndReleaseEffect()
        releaseMediaSession()
        super.onDestroy()
    }

    private fun initMediaSession() {
        if (mediaSession != null) return
        mediaSession = MediaSession(this, MEDIA_SESSION_TAG).apply {
            setCallback(object : MediaSession.Callback() {
                override fun onCustomAction(action: String, extras: Bundle?) {
                    handleMediaAction(action)
                }

                override fun onPause() {
                    restoreSystemAudioAndStop()
                }

                override fun onStop() {
                    restoreSystemAudioAndStop()
                }
            })
            isActive = true
        }
    }

    private fun handleMediaAction(action: String) {
        if (action == ACTION_EXIT) {
            restoreSystemAudioAndStop()
            return
        }
        val level = BoostLevel.fromAction(action) ?: return
        applyBoost(level)
        updateMediaSession()
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun hasSafetyLimiter(): Boolean = safetyLimiter != null && !limiterUnavailable

    private fun subtitleText(): String? =
        if (hasSafetyLimiter()) null else getString(R.string.media_subtitle_fallback)

    private fun updateMediaSession() {
        val session = mediaSession ?: return
        val statusText = statusText()
        val hasLimiter = hasSafetyLimiter()
        val subtitle = subtitleText()

        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, statusText)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, statusText)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, getString(R.string.app_name))
        if (subtitle != null) {
            metadataBuilder.putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
        }
        session.setMetadata(metadataBuilder.build())

        val stateBuilder = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1.0f)
            // No skip-next / skip-previous actions so Android 13+ exposes all 4 custom slots.
            .setActions(PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP)

        for (level in BoostLevel.activeLevels(hasLimiter)) {
            val iconRes = if (level == currentLevel) level.activeIconResId else level.iconResId
            stateBuilder.addCustomAction(
                PlaybackState.CustomAction.Builder(
                    level.action,
                    getString(level.labelResId),
                    iconRes
                ).build()
            )
        }
        stateBuilder.addCustomAction(
            PlaybackState.CustomAction.Builder(
                ACTION_EXIT,
                getString(R.string.boost_exit),
                R.drawable.ic_boost_exit
            ).build()
        )

        session.setPlaybackState(stateBuilder.build())
        session.isActive = true
    }

    private fun releaseMediaSession() {
        val session = mediaSession
        mediaSession = null
        if (session != null) {
            try {
                session.isActive = false
                session.release()
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to release MediaSession", e)
            }
        }
    }

    private fun initAudioEffect() {
        if (loudnessEnhancer == null) {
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

        if (safetyLimiter == null && !limiterUnavailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    STEREO_CHANNEL_COUNT,
                    false,
                    0,
                    false,
                    0,
                    false,
                    0,
                    true
                ).build()
                val limiter = DynamicsProcessing.Limiter(
                    true,
                    true,
                    0,
                    LIMITER_ATTACK_MS,
                    LIMITER_RELEASE_MS,
                    LIMITER_RATIO,
                    LIMITER_THRESHOLD_DB,
                    0.0f
                )
                config.setLimiterAllChannelsTo(limiter)
                safetyLimiter = DynamicsProcessing(0, GLOBAL_OUTPUT_MIX_SESSION, config).apply {
                    enabled = false
                }
                limiterUnavailable = false
            } catch (e: Throwable) {
                Log.w(TAG, "Global DynamicsProcessing limiter unavailable; clamping to 1/1.25/1.5", e)
                safetyLimiter = null
                limiterUnavailable = true
            }
        }
    }

    private fun applyBoost(requestedLevel: BoostLevel) {
        if ((loudnessEnhancer == null && !effectUnavailable) ||
            (safetyLimiter == null && !limiterUnavailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        ) {
            initAudioEffect()
        }

        var level = BoostLevel.clampForLimiter(requestedLevel, hasSafetyLimiter())
        val limiter = safetyLimiter
        if (limiter != null && !limiterUnavailable) {
            try {
                limiter.enabled = level.gainMb > 0
            } catch (e: Throwable) {
                Log.w(TAG, "Safety limiter failed; switching to 1/1.25/1.5 fallback", e)
                try {
                    limiter.release()
                } catch (_: Throwable) {
                }
                safetyLimiter = null
                limiterUnavailable = true
                level = BoostLevel.clampForLimiter(level, hasLimiter = false)
            }
        }

        currentLevel = level
        val enhancer = loudnessEnhancer
        if (enhancer != null) {
            try {
                enhancer.setTargetGain(level.gainMb)
                enhancer.enabled = level.gainMb > 0
                effectUnavailable = false
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to apply boost gain ${level.gainMb} mB", e)
                effectUnavailable = true
            }
        }
    }

    private fun restoreAndReleaseEffect() {
        val enhancer = loudnessEnhancer
        loudnessEnhancer = null
        val limiter = safetyLimiter
        safetyLimiter = null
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

        if (limiter != null) {
            try {
                limiter.enabled = false
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to disable DynamicsProcessing limiter", e)
            }
            try {
                limiter.release()
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to release DynamicsProcessing limiter", e)
            }
        }
    }

    private fun restoreSystemAudioAndStop() {
        restoreAndReleaseEffect()
        releaseMediaSession()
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
            for (legacyId in LEGACY_CHANNEL_IDS) {
                manager.deleteNotificationChannel(legacyId)
            }
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                // MediaStyle + active MediaSession stays visible on the lock screen even at
                // IMPORTANCE_LOW, keeping it completely silent with no heads-up banner.
                NotificationManager.IMPORTANCE_LOW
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

    private fun statusText(): String =
        if (effectUnavailable) {
            getString(R.string.status_unavailable)
        } else {
            getString(currentLevel.statusResId)
        }

    private fun buildNotification(): Notification {
        val session = mediaSession
        val hasLimiter = hasSafetyLimiter()
        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        if (session != null) {
            mediaStyle.setMediaSession(session.sessionToken)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setPriority(Notification.PRIORITY_LOW)
                .setSound(null)
                .setVibrate(longArrayOf(0L))
        }

        val subtitle = subtitleText()
        builder
            .setSmallIcon(R.drawable.ic_stat_volume_boost)
            .setContentTitle(statusText())
            .setColor(getColor(R.color.notif_accent))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setStyle(mediaStyle)
        if (subtitle != null) {
            builder.setContentText(subtitle)
        }

        // Pre-Android 13 fallback action buttons; Android 13+ reads MediaSession custom actions.
        for (level in BoostLevel.activeLevels(hasLimiter)) {
            val iconRes = if (level == currentLevel) level.activeIconResId else level.iconResId
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, iconRes),
                    getString(level.labelResId),
                    createServicePendingIntent(level.action, level.requestCode, useForeground = true)
                ).build()
            )
        }
        builder.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_boost_exit),
                getString(R.string.boost_exit),
                createServicePendingIntent(ACTION_EXIT, REQUEST_CODE_EXIT, useForeground = false)
            ).build()
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        return builder.build()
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
        private const val MEDIA_SESSION_TAG = "LoudBoostSession"
        private const val GLOBAL_OUTPUT_MIX_SESSION = 0
        private const val STEREO_CHANNEL_COUNT = 2
        private const val LIMITER_ATTACK_MS = 2.0f
        private const val LIMITER_RELEASE_MS = 60.0f
        private const val LIMITER_RATIO = 10.0f
        private const val LIMITER_THRESHOLD_DB = -1.0f
        private val LEGACY_CHANNEL_IDS = listOf("loudboost_controls", "loudboost_controls_v2")
        const val CHANNEL_ID = "loudboost_controls_v3"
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
