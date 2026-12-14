package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.PrismRuntimeStore
import com.example.physics.AudioSourceMode
import com.example.service.AudioReactorService
import com.example.service.SprinkleOverlayService
import com.example.ui.PrismStageScreen
import com.example.ui.PrismViewModel
import com.example.ui.theme.PrismStringTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PrismViewModel by viewModels()
    private var sensorAcquired = false
    private var suppressNextOverlayRush = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PrismRuntimeStore.ensureInitialized(this)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        setContent {
            PrismStringTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }
                var pendingAudioIntent by remember { mutableStateOf<AudioSourceMode?>(null) }

                LaunchedEffect(Unit) {
                    viewModel.statusMessages.collect { resId ->
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            message = getString(resId),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }

                val mediaProjectionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult(),
                ) { result ->
                    if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                        AudioReactorService.startProjection(this, result.resultCode, result.data!!)
                    } else if (hasRecordAudioPermission()) {
                        // Graceful microphone fallback whenever screen sharing is skipped or cancelled
                        AudioReactorService.startMicrophone(this)
                        viewModel.notifyMessage(R.string.msg_mic_fallback_started)
                    } else {
                        viewModel.notifyMessage(R.string.msg_mic_permission_needed)
                    }
                }

                val launchScreenAudioCapture: () -> Unit = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val manager = getSystemService(MediaProjectionManager::class.java)
                        if (manager != null) {
                            suppressNextOverlayRush = true
                            mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
                        } else {
                            AudioReactorService.startMicrophone(this)
                        }
                    } else {
                        AudioReactorService.startMicrophone(this)
                    }
                }

                val recordAudioLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    viewModel.refreshPermissions()
                    val requested = pendingAudioIntent
                    pendingAudioIntent = null
                    if (!granted) {
                        viewModel.notifyMessage(R.string.msg_mic_permission_needed)
                        return@rememberLauncherForActivityResult
                    }
                    when (requested) {
                        AudioSourceMode.SCREEN_AUDIO -> launchScreenAudioCapture()
                        AudioSourceMode.MICROPHONE -> AudioReactorService.startMicrophone(this)
                        else -> Unit
                    }
                }

                val postNotificationsLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) {
                    viewModel.refreshPermissions()
                }

                val startScreenAudio: () -> Unit = {
                    if (hasRecordAudioPermission()) {
                        launchScreenAudioCapture()
                    } else {
                        pendingAudioIntent = AudioSourceMode.SCREEN_AUDIO
                        suppressNextOverlayRush = true
                        recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }

                val startMicAudio: () -> Unit = {
                    if (hasRecordAudioPermission()) {
                        AudioReactorService.startMicrophone(this)
                    } else {
                        pendingAudioIntent = AudioSourceMode.MICROPHONE
                        suppressNextOverlayRush = true
                        recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }

                PrismStageScreen(
                    uiState = uiState,
                    snackbarHostState = snackbarHostState,
                    onSyncHud = viewModel::syncHudSnapshot,
                    onPrimaryAudioClick = {
                        if (uiState.audioMode != AudioSourceMode.OFF) {
                            viewModel.stopAudio()
                        } else if (uiState.permissions.supportsScreenAudio) {
                            startScreenAudio()
                        } else {
                            startMicAudio()
                        }
                    },
                    onStartScreenAudio = startScreenAudio,
                    onStartMicAudio = startMicAudio,
                    onStopAudio = viewModel::stopAudio,
                    onTriggerBurst = viewModel::triggerManualBurst,
                    onClearSprinkles = viewModel::clearSprinkles,
                    onOpenControls = viewModel::openControlsSheet,
                    onCloseControls = viewModel::closeControlsSheet,
                    onOpenMediaListenerSettings = {
                        suppressNextOverlayRush = true
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    onRequestPostNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            suppressNextOverlayRush = true
                            postNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenOverlaySettings = {
                        suppressNextOverlayRush = true
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName"),
                        )
                        startActivity(intent)
                    },
                    onRushOverlayNow = {
                        if (!Settings.canDrawOverlays(this)) {
                            viewModel.notifyMessage(R.string.msg_overlay_permission_needed)
                        } else {
                            if (!PrismRuntimeStore.engine.hasUnclearedSprinkles()) {
                                PrismRuntimeStore.engine.triggerManualBurst()
                            }
                            viewModel.closeControlsSheet()
                            suppressNextOverlayRush = true
                            SprinkleOverlayService.startRush(this)
                            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            }
                            startActivity(homeIntent)
                        }
                    },
                    onToggleOverlayRush = viewModel::setOverlayRushEnabled,
                    onToggleHaptics = viewModel::setHapticsEnabled,
                    onDropMediaNow = viewModel::retriggerMediaSprinkles,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        PrismRuntimeStore.isAppInForeground = true
        SprinkleOverlayService.stop(this)
        if (!sensorAcquired) {
            PrismRuntimeStore.motion.acquire()
            sensorAcquired = true
        }
    }

    override fun onResume() {
        super.onResume()
        suppressNextOverlayRush = false
        viewModel.refreshPermissions()
    }

    override fun onStop() {
        super.onStop()
        PrismRuntimeStore.isAppInForeground = false
        val shouldRush = !suppressNextOverlayRush &&
            !isChangingConfigurations &&
            !isFinishing &&
            PrismRuntimeStore.settings.value.overlayRushEnabled &&
            Settings.canDrawOverlays(this) &&
            PrismRuntimeStore.engine.hasUnclearedSprinkles()

        if (shouldRush) {
            SprinkleOverlayService.startRush(this)
        }
        if (sensorAcquired) {
            PrismRuntimeStore.motion.release()
            sensorAcquired = false
        }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }
}
