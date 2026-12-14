package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import com.example.R
import com.example.core.PrismRuntimeStore
import com.example.physics.AudioSourceMode
import com.example.physics.NowPlayingTrack
import com.example.rendering.PrismCanvasRenderer
import com.example.ui.theme.GlassBorderActive
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.MistSlate
import com.example.ui.theme.MutedNebula
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.PrismCyan
import com.example.ui.theme.PrismGradientColors
import com.example.ui.theme.PrismPeriwinkle
import com.example.ui.theme.PrismViolet
import com.example.ui.theme.StarlightWhite

@Composable
fun PrismStageScreen(
    uiState: PrismUiState,
    snackbarHostState: SnackbarHostState,
    onSyncHud: () -> Unit,
    onPrimaryAudioClick: () -> Unit,
    onStartScreenAudio: () -> Unit,
    onStartMicAudio: () -> Unit,
    onStopAudio: () -> Unit,
    onTriggerBurst: () -> Unit,
    onClearSprinkles: () -> Unit,
    onOpenControls: () -> Unit,
    onCloseControls: () -> Unit,
    onOpenMediaListenerSettings: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRushOverlayNow: () -> Unit,
    onToggleOverlayRush: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onDropMediaNow: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current.density
    val renderer = remember(context) { PrismCanvasRenderer(context) }
    val engine = remember { PrismRuntimeStore.engine }
    val prismBrush = remember { Brush.linearGradient(PrismGradientColors) }
    var frameTick by remember { mutableLongStateOf(0L) }

    // Align the camera-dot emitter/funnel directly with the hardware display cutout if present
    DisposableEffect(view, density) {
        val applyCutout: () -> Unit = {
            val rootInsets = ViewCompat.getRootWindowInsets(view)
            val cutout = rootInsets?.displayCutout
            val topRect = cutout?.boundingRects?.minByOrNull { it.top }
            val viewHeight = view.height.coerceAtLeast(600)
            if (topRect != null && topRect.top < viewHeight * 0.25f) {
                engine.updateCameraDot(
                    centerX = topRect.exactCenterX(),
                    centerY = topRect.exactCenterY(),
                    radius = maxOf(topRect.width(), topRect.height()) * 0.5f,
                    fromHardwareCutout = true,
                )
            } else if (view.width > 0) {
                val statusTop = rootInsets?.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.statusBars(),
                )?.top ?: 0
                val fallbackY = (if (statusTop > 0) statusTop * 0.52f else 28f * density)
                    .coerceAtLeast(22f * density)
                engine.updateCameraDot(
                    centerX = view.width * 0.5f,
                    centerY = fallbackY,
                    radius = 13f * density,
                    fromHardwareCutout = false,
                )
            }
        }
        applyCutout()
        val layoutListener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyCutout()
        }
        view.addOnLayoutChangeListener(layoutListener)
        onDispose {
            view.removeOnLayoutChangeListener(layoutListener)
        }
    }

    // Native refresh-rate simulation loop without triggering full Compose tree recomposition
    LaunchedEffect(Unit) {
        var lastNs = 0L
        var hudAccumSec = 0f
        while (true) {
            withFrameNanos { frameNs ->
                val dt = if (lastNs == 0L) {
                    0.016f
                } else {
                    ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
                }
                lastNs = frameNs
                engine.applyAudioFrame(PrismRuntimeStore.audioFrame.value, dt)
                engine.step(dt, simulateString = true)
                frameTick = frameNs

                hudAccumSec += dt
                if (hudAccumSec >= 0.10f) {
                    hudAccumSec = 0f
                    onSyncHud()
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Full-bleed interactive elastic string + sprinkle canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("prism_physics_canvas")
                .pointerInput(engine) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        engine.onPointerDown(down.position.x, down.position.y, interactWithString = true)

                        var activeId = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == activeId }
                                ?: event.changes.firstOrNull()
                                ?: break
                            activeId = change.id
                            if (!change.pressed) {
                                engine.onPointerUp()
                                onSyncHud()
                                break
                            }
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val vel = tracker.calculateVelocity()
                            engine.onPointerMove(
                                x = change.position.x,
                                y = change.position.y,
                                vx = vel.x,
                                vy = vel.y,
                                interactWithString = true,
                            )
                        }
                    }
                },
        ) {
            // Subscribe draw scope strictly to animation frame ticks
            val unusedTick = frameTick
            if (unusedTick >= 0L) {
                engine.updateViewport(size.width, size.height, this.density)
                drawIntoCanvas { composeCanvas ->
                    renderer.draw(
                        canvas = composeCanvas.nativeCanvas,
                        engine = engine,
                        showBackground = true,
                        showString = true,
                    )
                }
            }
        }

        // Top flanking HUD leaving the top-center camera punch-hole unobstructed
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StatusPill(
                isUpsideDown = uiState.hud.isUpsideDown,
                audioMode = uiState.audioMode,
                audioLevel = uiState.audioLevel,
                onClick = onOpenControls,
            )

            Spacer(modifier = Modifier.width(64.dp))

            Box {
                Surface(
                    shape = CircleShape,
                    color = ObsidianElevated.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, GlassBorderSubtle),
                ) {
                    IconButton(
                        onClick = onOpenControls,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_controls_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.cd_open_controls),
                            tint = StarlightWhite,
                        )
                    }
                }
                if (uiState.hasUnconfiguredSetup) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .align(Alignment.TopEnd)
                            .background(PrismCyan, CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.background, CircleShape),
                    )
                }
            }
        }

        // Subtle first-launch gesture cue resting cleanly beneath the elastic string
        AnimatedVisibility(
            visible = !uiState.hud.hasInteracted && uiState.hud.sprinkleCount == 0,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 112.dp, start = 32.dp, end = 32.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.hint_interact),
                    style = MaterialTheme.typography.titleMedium,
                    color = StarlightWhite.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.hint_upside_down),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedNebula,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Bottom stack: snackbar feedback, active media pill, floating glass action dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.widthIn(max = 460.dp),
            )

            AnimatedVisibility(
                visible = uiState.nowPlaying != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                uiState.nowPlaying?.let { track ->
                    NowPlayingFloatingChip(
                        track = track,
                        prismBrush = prismBrush,
                        onClick = onDropMediaNow,
                    )
                }
            }

            // Bottom floating glass dock
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp),
                shape = CircleShape,
                color = ObsidianElevated.copy(alpha = 0.80f),
                border = BorderStroke(1.dp, GlassBorderSubtle),
                shadowElevation = 12.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val audioActive = uiState.audioMode != AudioSourceMode.OFF
                    Surface(
                        onClick = onPrimaryAudioClick,
                        shape = CircleShape,
                        color = if (audioActive) PrismCyan.copy(alpha = 0.22f) else ObsidianSurface,
                        border = BorderStroke(
                            1.dp,
                            if (audioActive) PrismCyan.copy(alpha = 0.7f) else GlassBorderSubtle,
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("audio_toggle_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = when (uiState.audioMode) {
                                    AudioSourceMode.SCREEN_AUDIO -> Icons.Rounded.GraphicEq
                                    AudioSourceMode.MICROPHONE -> Icons.Rounded.Mic
                                    AudioSourceMode.OFF -> Icons.Rounded.Cast
                                },
                                contentDescription = stringResource(R.string.cd_toggle_audio),
                                tint = if (audioActive) PrismCyan else MistSlate,
                                modifier = Modifier.size(19.dp),
                            )
                            Text(
                                text = if (audioActive) {
                                    stringResource(R.string.action_stop_audio)
                                } else {
                                    stringResource(R.string.action_audio)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (audioActive) StarlightWhite else MistSlate,
                                maxLines = 1,
                            )
                        }
                    }

                    // Primary iridescent Shake / Burst button
                    Surface(
                        onClick = onTriggerBurst,
                        shape = CircleShape,
                        color = ObsidianSurfaceHigh,
                        border = BorderStroke(1.6.dp, prismBrush),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("burst_sprinkles_button"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            PrismPeriwinkle.copy(alpha = 0.26f),
                                            PrismViolet.copy(alpha = 0.26f),
                                            PrismCyan.copy(alpha = 0.22f),
                                        ),
                                    ),
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = stringResource(R.string.cd_trigger_burst),
                                tint = StarlightWhite,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = stringResource(R.string.action_burst),
                                style = MaterialTheme.typography.labelLarge,
                                color = StarlightWhite,
                                maxLines = 1,
                            )
                        }
                    }

                    // Tap-to-clear pill (disarms cross-app overlay rush)
                    val hasSprinkles = uiState.hud.sprinkleCount > 0
                    Surface(
                        onClick = onClearSprinkles,
                        enabled = hasSprinkles,
                        shape = CircleShape,
                        color = if (uiState.isOverlayArmed) {
                            PrismViolet.copy(alpha = 0.22f)
                        } else {
                            ObsidianSurface
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                uiState.isOverlayArmed -> GlassBorderActive
                                hasSprinkles -> GlassBorderSubtle
                                else -> Color.Transparent
                            },
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("clear_sprinkles_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear_sprinkles),
                                tint = if (hasSprinkles) StarlightWhite else MutedNebula,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (hasSprinkles) {
                                    "${stringResource(R.string.action_clear)} ${uiState.hud.sprinkleCount}"
                                } else {
                                    stringResource(R.string.action_clear)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (hasSprinkles) StarlightWhite else MutedNebula,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.isControlsSheetOpen) {
        PrismControlsSheet(
            state = uiState,
            onDismiss = onCloseControls,
            onStartScreenAudio = onStartScreenAudio,
            onStartMicAudio = onStartMicAudio,
            onStopAudio = onStopAudio,
            onOpenMediaListenerSettings = onOpenMediaListenerSettings,
            onRequestPostNotifications = onRequestPostNotifications,
            onOpenOverlaySettings = onOpenOverlaySettings,
            onRushOverlayNow = onRushOverlayNow,
            onToggleOverlayRush = onToggleOverlayRush,
            onToggleHaptics = onToggleHaptics,
            onDropMediaNow = onDropMediaNow,
        )
    }
}

@Composable
private fun StatusPill(
    isUpsideDown: Boolean,
    audioMode: AudioSourceMode,
    audioLevel: Float,
    onClick: () -> Unit,
) {
    val label = when {
        isUpsideDown -> stringResource(R.string.status_funnel_active)
        audioMode == AudioSourceMode.SCREEN_AUDIO -> stringResource(R.string.status_audio_system)
        audioMode == AudioSourceMode.MICROPHONE -> stringResource(R.string.status_audio_mic)
        else -> stringResource(R.string.status_audio_idle)
    }
    val dotColor = when {
        isUpsideDown -> PrismCyan
        audioMode == AudioSourceMode.SCREEN_AUDIO -> PrismCyan
        audioMode == AudioSourceMode.MICROPHONE -> PrismViolet
        else -> MutedNebula
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = ObsidianElevated.copy(alpha = 0.72f),
        border = BorderStroke(
            1.dp,
            if (isUpsideDown || audioMode != AudioSourceMode.OFF) {
                dotColor.copy(alpha = 0.6f)
            } else {
                GlassBorderSubtle
            },
        ),
        modifier = Modifier
            .height(40.dp)
            .testTag("status_indicator_pill"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isUpsideDown) {
                Icon(
                    imageVector = Icons.Rounded.FilterAlt,
                    contentDescription = stringResource(R.string.cd_funnel_icon),
                    tint = PrismCyan,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                val sizeDp = (7f + audioLevel * 4f).dp
                Box(
                    modifier = Modifier
                        .size(sizeDp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = StarlightWhite,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NowPlayingFloatingChip(
    track: NowPlayingTrack,
    prismBrush: Brush,
    onClick: () -> Unit,
) {
    val bitmap = remember(track.albumArt) {
        track.albumArt?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    Surface(
        shape = CircleShape,
        color = ObsidianElevated.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, prismBrush),
        modifier = Modifier
            .widthIn(max = 320.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("now_playing_chip"),
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = stringResource(R.string.cd_album_thumb),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape),
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_prism_orbit_1797014135097),
                    contentDescription = stringResource(R.string.cd_prism_disc),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape),
                )
            }
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = StarlightWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.artist.isNotBlank()) {
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = MistSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = stringResource(R.string.action_drop_media),
                tint = PrismCyan,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
