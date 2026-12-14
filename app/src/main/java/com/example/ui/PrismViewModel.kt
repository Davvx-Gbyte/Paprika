package com.example.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.core.PrismRuntimeStore
import com.example.physics.AudioSourceMode
import com.example.physics.EngineHudSnapshot
import com.example.physics.NowPlayingTrack
import com.example.physics.PrismSettings
import com.example.service.AudioReactorService
import com.example.service.MediaSprinkleListenerService
import com.example.service.SprinkleOverlayService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class PermissionSnapshot(
    val hasRecordAudio: Boolean = false,
    val hasPostNotifications: Boolean = true,
    val hasMediaListenerAccess: Boolean = false,
    val canDrawOverlays: Boolean = false,
    val supportsScreenAudio: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
)

data class PrismUiState(
    val hud: EngineHudSnapshot = EngineHudSnapshot(),
    val audioMode: AudioSourceMode = AudioSourceMode.OFF,
    val audioLevel: Float = 0f,
    val nowPlaying: NowPlayingTrack? = null,
    val settings: PrismSettings = PrismSettings(),
    val permissions: PermissionSnapshot = PermissionSnapshot(),
    val hasGyroscope: Boolean = false,
    val hasAccelerometer: Boolean = false,
    val isOverlayRunning: Boolean = false,
    val isControlsSheetOpen: Boolean = false,
) {
    val isOverlayArmed: Boolean
        get() = permissions.canDrawOverlays && settings.overlayRushEnabled && hud.sprinkleCount > 0

    val hasUnconfiguredSetup: Boolean
        get() = !permissions.hasMediaListenerAccess || !permissions.canDrawOverlays
}

class PrismViewModel(application: Application) : AndroidViewModel(application) {

    init {
        PrismRuntimeStore.ensureInitialized(application)
    }

    private val hudState = MutableStateFlow(PrismRuntimeStore.engine.getHudSnapshot())
    private val permissionState = MutableStateFlow(readPermissions())
    private val sheetOpenState = MutableStateFlow(false)

    val statusMessages = PrismRuntimeStore.statusMessages

    private val coreFlows = combine(
        hudState,
        PrismRuntimeStore.audioFrame,
        PrismRuntimeStore.nowPlaying,
        PrismRuntimeStore.settings,
        permissionState,
    ) { hud, audio, track, settings, perms ->
        PrismUiState(
            hud = hud,
            audioMode = audio.source,
            audioLevel = audio.amplitude.coerceIn(0f, 1f),
            nowPlaying = track,
            settings = settings,
            permissions = perms,
        )
    }

    val uiState: StateFlow<PrismUiState> = combine(
        coreFlows,
        PrismRuntimeStore.motionReadout,
        PrismRuntimeStore.isOverlayRunning,
        sheetOpenState,
    ) { base, motion, overlayRunning, sheetOpen ->
        base.copy(
            hasGyroscope = motion.hasGyroscope,
            hasAccelerometer = motion.hasAccelerometer,
            isOverlayRunning = overlayRunning,
            isControlsSheetOpen = sheetOpen,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PrismUiState(
            permissions = readPermissions(),
            hasGyroscope = PrismRuntimeStore.motion.hasGyroscope,
            hasAccelerometer = PrismRuntimeStore.motion.hasAccelerometer,
            settings = PrismRuntimeStore.settings.value,
        ),
    )

    fun refreshPermissions() {
        val perms = readPermissions()
        permissionState.value = perms
        if (perms.hasMediaListenerAccess && !PrismRuntimeStore.mediaListenerConnected.value) {
            MediaSprinkleListenerService.requestServiceRebind(getApplication())
        }
        syncHudSnapshot()
    }

    fun syncHudSnapshot() {
        val next = PrismRuntimeStore.engine.getHudSnapshot()
        if (next != hudState.value) {
            hudState.value = next
        }
    }

    fun openControlsSheet() {
        refreshPermissions()
        sheetOpenState.value = true
    }

    fun closeControlsSheet() {
        sheetOpenState.value = false
    }

    fun triggerManualBurst() {
        PrismRuntimeStore.engine.triggerManualBurst()
        syncHudSnapshot()
    }

    fun clearSprinkles() {
        PrismRuntimeStore.engine.clearAll()
        SprinkleOverlayService.stop(getApplication())
        syncHudSnapshot()
    }

    fun retriggerMediaSprinkles() {
        if (PrismRuntimeStore.retriggerCurrentTrack()) {
            syncHudSnapshot()
            PrismRuntimeStore.postStatusMessage(R.string.msg_media_retriggered)
        }
    }

    fun stopAudio() {
        AudioReactorService.stop(getApplication())
    }

    fun setOverlayRushEnabled(enabled: Boolean) {
        PrismRuntimeStore.setOverlayRushEnabled(enabled)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        PrismRuntimeStore.setHapticsEnabled(enabled)
    }

    fun notifyMessage(resId: Int) {
        PrismRuntimeStore.postStatusMessage(resId)
    }

    private fun readPermissions(): PermissionSnapshot {
        val ctx = getApplication<Application>()
        val hasAudio = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return PermissionSnapshot(
            hasRecordAudio = hasAudio,
            hasPostNotifications = hasNotif,
            hasMediaListenerAccess = MediaSprinkleListenerService.isNotificationAccessEnabled(ctx),
            canDrawOverlays = Settings.canDrawOverlays(ctx),
            supportsScreenAudio = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
        )
    }
}
