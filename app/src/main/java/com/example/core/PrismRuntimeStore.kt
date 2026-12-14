package com.example.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import com.example.R
import com.example.physics.AudioReactiveFrame
import com.example.physics.AudioSourceMode
import com.example.physics.HapticEngine
import com.example.physics.MotionReadout
import com.example.physics.NowPlayingTrack
import com.example.physics.PrismSettings
import com.example.physics.SprinklePhysicsEngine
import com.example.sensors.MotionSensorController
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object PrismRuntimeStore {

    const val CHANNEL_AUDIO = "prism_audio_reactor"
    const val CHANNEL_OVERLAY = "prism_sprinkle_overlay"
    const val NOTIF_ID_AUDIO = 4101
    const val NOTIF_ID_OVERLAY = 4102

    private const val PREFS_NAME = "prism_string_prefs"
    private const val KEY_OVERLAY_RUSH = "overlay_rush_enabled"
    private const val KEY_HAPTICS = "haptics_enabled"

    @Volatile
    private var initialized = false

    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences

    lateinit var haptics: HapticEngine
        private set
    lateinit var engine: SprinklePhysicsEngine
        private set
    lateinit var motion: MotionSensorController
        private set

    var fallbackDiscBitmap: Bitmap? = null
        private set

    private val _audioFrame = MutableStateFlow(AudioReactiveFrame())
    val audioFrame: StateFlow<AudioReactiveFrame> = _audioFrame.asStateFlow()

    private val _nowPlaying = MutableStateFlow<NowPlayingTrack?>(null)
    val nowPlaying: StateFlow<NowPlayingTrack?> = _nowPlaying.asStateFlow()

    private val _motionReadout = MutableStateFlow(MotionReadout())
    val motionReadout: StateFlow<MotionReadout> = _motionReadout.asStateFlow()

    private val _settings = MutableStateFlow(PrismSettings())
    val settings: StateFlow<PrismSettings> = _settings.asStateFlow()

    private val _isOverlayRunning = MutableStateFlow(false)
    val isOverlayRunning: StateFlow<Boolean> = _isOverlayRunning.asStateFlow()

    private val _mediaListenerConnected = MutableStateFlow(false)
    val mediaListenerConnected: StateFlow<Boolean> = _mediaListenerConnected.asStateFlow()

    private val _statusMessages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val statusMessages: SharedFlow<Int> = _statusMessages.asSharedFlow()

    @Volatile
    var isAppInForeground: Boolean = false

    private var lastSpawnedTrackKey: String? = null

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            appContext = context.applicationContext
            prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

            val savedSettings = PrismSettings(
                overlayRushEnabled = prefs.getBoolean(KEY_OVERLAY_RUSH, true),
                hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
            )
            _settings.value = savedSettings

            haptics = HapticEngine(appContext).apply {
                enabled = savedSettings.hapticsEnabled
            }
            engine = SprinklePhysicsEngine(haptics)
            motion = MotionSensorController(
                context = appContext,
                onMotionUpdate = { readout, dt ->
                    _motionReadout.value = readout
                    engine.applyMotion(readout, dt)
                },
                onShake = { strength, dirX, dirY ->
                    engine.onShakeImpulse(strength, dirX, dirY)
                },
            )
            _motionReadout.value = motion.currentReadout()

            fallbackDiscBitmap = decodeFallbackDisc(appContext)
            createNotificationChannels(appContext)
            initialized = true
        }
    }

    fun updateAudioFrame(frame: AudioReactiveFrame) {
        _audioFrame.value = frame
    }

    fun resetAudioOff() {
        _audioFrame.value = AudioReactiveFrame(source = AudioSourceMode.OFF)
    }

    fun postStatusMessage(stringResId: Int) {
        _statusMessages.tryEmit(stringResId)
    }

    fun setOverlayRunning(running: Boolean) {
        _isOverlayRunning.value = running
    }

    fun setMediaListenerConnected(connected: Boolean) {
        _mediaListenerConnected.value = connected
    }

    fun updateNowPlaying(track: NowPlayingTrack?) {
        val previous = _nowPlaying.value
        _nowPlaying.value = track
        if (track == null) return

        val keyChanged = track.key != lastSpawnedTrackKey
        val artworkArrived = track.key == previous?.key && previous.albumArt == null && track.albumArt != null
        if (track.isPlaying && (keyChanged || artworkArrived)) {
            lastSpawnedTrackKey = track.key
            engine.spawnTrackSprinkles(track, fallbackDiscBitmap)
        } else if (previous == null && track.artist.isNotBlank()) {
            lastSpawnedTrackKey = track.key
            engine.spawnTrackSprinkles(track, fallbackDiscBitmap)
        }
    }

    fun retriggerCurrentTrack(): Boolean {
        val track = _nowPlaying.value ?: return false
        lastSpawnedTrackKey = track.key
        engine.retriggerTrackSprinkles(track, fallbackDiscBitmap)
        return true
    }

    fun setOverlayRushEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OVERLAY_RUSH, enabled).apply()
        _settings.value = _settings.value.copy(overlayRushEnabled = enabled)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply()
        haptics.enabled = enabled
        _settings.value = _settings.value.copy(hapticsEnabled = enabled)
    }

    private fun decodeFallbackDisc(context: Context): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, R.drawable.img_prism_orbit_1797014135097, opts)
            var sample = 1
            while (opts.outWidth / sample > 512 && opts.outHeight / sample > 512) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeResource(context.resources, R.drawable.img_prism_orbit_1797014135097, decodeOpts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val audioChannel = NotificationChannel(
            CHANNEL_AUDIO,
            context.getString(R.string.notif_channel_audio_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_channel_audio_desc)
            setShowBadge(false)
        }

        val overlayChannel = NotificationChannel(
            CHANNEL_OVERLAY,
            context.getString(R.string.notif_channel_overlay_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_channel_overlay_desc)
            setShowBadge(false)
        }

        manager.createNotificationChannel(audioChannel)
        manager.createNotificationChannel(overlayChannel)
    }
}
