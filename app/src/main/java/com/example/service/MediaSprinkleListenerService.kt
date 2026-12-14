package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.core.PrismRuntimeStore
import com.example.physics.NowPlayingTrack

class MediaSprinkleListenerService : NotificationListenerService() {

    private var mediaSessionManager: MediaSessionManager? = null
    private val trackedControllers = LinkedHashMap<MediaSession.Token, MediaController>()

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            bindControllers(controllers.orEmpty())
            publishBestTrack(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            refreshFromSystem()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            refreshFromSystem()
        }

        override fun onSessionDestroyed() {
            refreshFromSystem()
        }
    }

    override fun onCreate() {
        super.onCreate()
        PrismRuntimeStore.ensureInitialized(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        PrismRuntimeStore.ensureInitialized(this)
        PrismRuntimeStore.setMediaListenerConnected(true)
        attachSessionListener()
        refreshFromSystem()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        PrismRuntimeStore.setMediaListenerConnected(false)
        detachSessionListener()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn?.notification?.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) {
            refreshFromSystem()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn?.notification?.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) {
            refreshFromSystem()
        }
    }

    override fun onDestroy() {
        detachSessionListener()
        super.onDestroy()
    }

    private fun attachSessionListener() {
        detachSessionListener()
        val manager = getSystemService(MediaSessionManager::class.java) ?: return
        mediaSessionManager = manager
        val component = ComponentName(this, MediaSprinkleListenerService::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            val current = manager.getActiveSessions(component)
            bindControllers(current)
        } catch (_: SecurityException) {
            PrismRuntimeStore.setMediaListenerConnected(false)
        }
    }

    private fun detachSessionListener() {
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Throwable) {
        }
        trackedControllers.values.forEach { controller ->
            try {
                controller.unregisterCallback(controllerCallback)
            } catch (_: Throwable) {
            }
        }
        trackedControllers.clear()
    }

    private fun bindControllers(controllers: List<MediaController>) {
        val nextTokens = controllers.map { it.sessionToken }.toSet()
        val toRemove = trackedControllers.keys.filter { it !in nextTokens }
        for (token in toRemove) {
            try {
                trackedControllers.remove(token)?.unregisterCallback(controllerCallback)
            } catch (_: Throwable) {
            }
        }
        for (controller in controllers) {
            if (!trackedControllers.containsKey(controller.sessionToken)) {
                try {
                    controller.registerCallback(controllerCallback)
                    trackedControllers[controller.sessionToken] = controller
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun refreshFromSystem() {
        val component = ComponentName(this, MediaSprinkleListenerService::class.java)
        val controllers = try {
            mediaSessionManager?.getActiveSessions(component).orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        bindControllers(controllers)
        if (!publishBestTrack(controllers)) {
            publishFromActiveNotifications()
        }
    }

    private fun publishBestTrack(controllers: List<MediaController>): Boolean {
        if (controllers.isEmpty()) return false
        val preferred = controllers.firstOrNull { isControllerPlaying(it) && hasUsefulMetadata(it) }
            ?: controllers.firstOrNull { hasUsefulMetadata(it) }
            ?: return false

        val metadata = preferred.metadata ?: return false
        val title = metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: metadata.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?.takeIf { it.isNotBlank() }
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty().trim()

        if (title.isBlank() && artist.isBlank()) return false

        val rawArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: findNotificationArt(preferred.packageName)

        val scaledArt = rawArt?.let { scaleSquareBitmap(it, 288) }
        val key = "${preferred.packageName}|${artist.lowercase()}|${title.lowercase()}"
        PrismRuntimeStore.updateNowPlaying(
            NowPlayingTrack(
                key = key,
                title = title.ifBlank { artist },
                artist = artist,
                albumArt = scaledArt,
                isPlaying = isControllerPlaying(preferred),
            ),
        )
        return true
    }

    private fun publishFromActiveNotifications() {
        val notifications: List<StatusBarNotification> = try {
            activeNotifications?.toList().orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        val mediaNotif = notifications.firstOrNull {
            it.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        } ?: return

        val extras = mediaNotif.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        if (title.isBlank() && artist.isBlank()) return

        val art = extractIconBitmap(mediaNotif.notification)?.let { scaleSquareBitmap(it, 288) }
        val key = "${mediaNotif.packageName}|${artist.lowercase()}|${title.lowercase()}"
        PrismRuntimeStore.updateNowPlaying(
            NowPlayingTrack(
                key = key,
                title = title.ifBlank { artist },
                artist = artist,
                albumArt = art,
                isPlaying = true,
            ),
        )
    }

    private fun findNotificationArt(packageName: String): Bitmap? {
        val list: List<StatusBarNotification> = try {
            activeNotifications?.toList().orEmpty()
        } catch (_: SecurityException) {
            return null
        }
        val match = list.firstOrNull {
            it.packageName == packageName &&
                it.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        } ?: return null
        return extractIconBitmap(match.notification)
    }

    private fun extractIconBitmap(notification: Notification): Bitmap? {
        val largeIcon = notification.getLargeIcon()
        if (largeIcon != null) {
            val drawable = largeIcon.loadDrawable(this) ?: return null
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                return drawable.bitmap
            }
            val w = drawable.intrinsicWidth.coerceIn(64, 512)
            val h = drawable.intrinsicHeight.coerceIn(64, 512)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            return bmp
        }
        return null
    }

    private fun hasUsefulMetadata(controller: MediaController): Boolean {
        val m = controller.metadata ?: return false
        val title = m.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        return !title.isNullOrBlank() || !artist.isNullOrBlank()
    }

    private fun isControllerPlaying(controller: MediaController): Boolean {
        return controller.playbackState?.state == PlaybackState.STATE_PLAYING
    }

    private fun scaleSquareBitmap(source: Bitmap, maxSize: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source
        val scale = minOf(1f, maxSize.toFloat() / maxOf(w, h).toFloat())
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    companion object {
        fun isNotificationAccessEnabled(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ).orEmpty()
            val expected = ComponentName(context, MediaSprinkleListenerService::class.java).flattenToString()
            return enabledListeners.split(':').any {
                it.equals(expected, ignoreCase = true) ||
                    it.contains(context.packageName, ignoreCase = true) &&
                    it.contains("MediaSprinkleListenerService", ignoreCase = true)
            }
        }

        fun requestServiceRebind(context: Context) {
            if (!isNotificationAccessEnabled(context)) return
            try {
                requestRebind(ComponentName(context, MediaSprinkleListenerService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}
