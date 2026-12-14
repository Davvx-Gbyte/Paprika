package com.example.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.physics.AudioSourceMode
import com.example.physics.NowPlayingTrack
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.MistSlate
import com.example.ui.theme.MutedNebula
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PrismCyan
import com.example.ui.theme.PrismGradientColors
import com.example.ui.theme.PrismMint
import com.example.ui.theme.PrismPeriwinkle
import com.example.ui.theme.PrismViolet
import com.example.ui.theme.StarlightWhite

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrismControlsSheet(
    state: PrismUiState,
    onDismiss: () -> Unit,
    onStartScreenAudio: () -> Unit,
    onStartMicAudio: () -> Unit,
    onStopAudio: () -> Unit,
    onOpenMediaListenerSettings: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onRushOverlayNow: () -> Unit,
    onToggleOverlayRush: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onDropMediaNow: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val prismBrush = remember { Brush.linearGradient(PrismGradientColors) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianBase,
        contentColor = StarlightWhite,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(GlassBorderSubtle),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 540.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header with generated translucent glass prism disc visual emblem
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_prism_orbit_1797014135097),
                        contentDescription = stringResource(R.string.cd_prism_disc),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, prismBrush, CircleShape),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sheet_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = StarlightWhite,
                        )
                        Text(
                            text = stringResource(R.string.sheet_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MistSlate,
                        )
                    }
                }

                // Audio Reactor section
                SectionHeader(text = stringResource(R.string.section_audio))
                GlassSectionCard {
                    val isScreenActive = state.audioMode == AudioSourceMode.SCREEN_AUDIO
                    ActionRow(
                        icon = Icons.Rounded.Cast,
                        iconTint = if (isScreenActive) PrismCyan else PrismPeriwinkle,
                        title = stringResource(R.string.control_screen_audio_title),
                        subtitle = if (state.permissions.supportsScreenAudio) {
                            stringResource(R.string.control_screen_audio_desc)
                        } else {
                            stringResource(R.string.control_screen_audio_unsupported)
                        },
                        buttonText = if (isScreenActive) {
                            stringResource(R.string.action_stop_audio)
                        } else {
                            stringResource(R.string.btn_start)
                        },
                        isHighlighted = isScreenActive,
                        enabled = state.permissions.supportsScreenAudio,
                        testTag = "sheet_screen_audio_button",
                        onClick = { if (isScreenActive) onStopAudio() else onStartScreenAudio() },
                    )
                    SectionDivider()
                    val isMicActive = state.audioMode == AudioSourceMode.MICROPHONE
                    ActionRow(
                        icon = Icons.Rounded.Mic,
                        iconTint = if (isMicActive) PrismCyan else PrismViolet,
                        title = stringResource(R.string.control_mic_audio_title),
                        subtitle = stringResource(R.string.control_mic_audio_desc),
                        buttonText = if (isMicActive) {
                            stringResource(R.string.action_stop_audio)
                        } else {
                            stringResource(R.string.btn_start)
                        },
                        isHighlighted = isMicActive,
                        testTag = "sheet_mic_audio_button",
                        onClick = { if (isMicActive) onStopAudio() else onStartMicAudio() },
                    )
                }

                // Now Playing Media Sprinkles section
                SectionHeader(text = stringResource(R.string.section_media))
                GlassSectionCard {
                    NowPlayingPreviewRow(
                        track = state.nowPlaying,
                        hasAccess = state.permissions.hasMediaListenerAccess,
                        onDropNow = onDropMediaNow,
                        onOpenSettings = onOpenMediaListenerSettings,
                    )
                    SectionDivider()
                    ActionRow(
                        icon = Icons.Rounded.MusicNote,
                        iconTint = if (state.permissions.hasMediaListenerAccess) PrismMint else PrismPeriwinkle,
                        title = stringResource(R.string.control_media_access_title),
                        subtitle = stringResource(R.string.control_media_access_desc),
                        buttonText = if (state.permissions.hasMediaListenerAccess) {
                            stringResource(R.string.btn_enabled)
                        } else {
                            stringResource(R.string.btn_open_settings)
                        },
                        isPositive = state.permissions.hasMediaListenerAccess,
                        testTag = "sheet_media_access_button",
                        onClick = onOpenMediaListenerSettings,
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        SectionDivider()
                        ActionRow(
                            icon = Icons.Rounded.NotificationsActive,
                            iconTint = if (state.permissions.hasPostNotifications) PrismMint else PrismViolet,
                            title = stringResource(R.string.control_post_notif_title),
                            subtitle = stringResource(R.string.control_post_notif_desc),
                            buttonText = if (state.permissions.hasPostNotifications) {
                                stringResource(R.string.btn_enabled)
                            } else {
                                stringResource(R.string.btn_grant)
                            },
                            isPositive = state.permissions.hasPostNotifications,
                            enabled = !state.permissions.hasPostNotifications,
                            testTag = "sheet_post_notif_button",
                            onClick = onRequestPostNotifications,
                        )
                    }
                }

                // Cross-App Overlay Rush section
                SectionHeader(text = stringResource(R.string.section_overlay))
                GlassSectionCard {
                    ActionRow(
                        icon = Icons.Rounded.Layers,
                        iconTint = if (state.permissions.canDrawOverlays) PrismMint else PrismCyan,
                        title = stringResource(R.string.control_overlay_perm_title),
                        subtitle = stringResource(R.string.control_overlay_perm_desc),
                        buttonText = if (state.permissions.canDrawOverlays) {
                            stringResource(R.string.btn_test_overlay)
                        } else {
                            stringResource(R.string.btn_open_settings)
                        },
                        isHighlighted = state.permissions.canDrawOverlays,
                        testTag = "sheet_overlay_perm_button",
                        onClick = {
                            if (state.permissions.canDrawOverlays) {
                                onRushOverlayNow()
                            } else {
                                onOpenOverlaySettings()
                            }
                        },
                    )
                    SectionDivider()
                    ToggleRow(
                        icon = Icons.Rounded.AutoAwesome,
                        iconTint = PrismPeriwinkle,
                        title = stringResource(R.string.control_overlay_rush_title),
                        subtitle = stringResource(R.string.control_overlay_rush_desc),
                        checked = state.settings.overlayRushEnabled,
                        testTag = "sheet_overlay_rush_switch",
                        onCheckedChange = onToggleOverlayRush,
                    )
                }

                // Feel & Motion Sensors section
                SectionHeader(text = stringResource(R.string.section_feel))
                GlassSectionCard {
                    ToggleRow(
                        icon = Icons.Rounded.Vibration,
                        iconTint = PrismViolet,
                        title = stringResource(R.string.control_haptics_title),
                        subtitle = stringResource(R.string.control_haptics_desc),
                        checked = state.settings.hapticsEnabled,
                        testTag = "sheet_haptics_switch",
                        onCheckedChange = onToggleHaptics,
                    )
                    SectionDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        IconBadge(icon = Icons.Rounded.ScreenRotation, tint = PrismCyan)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.control_sensors_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = StarlightWhite,
                            )
                            val sensorDesc = when {
                                state.hasGyroscope && state.hasAccelerometer ->
                                    stringResource(R.string.sensors_status_active)
                                state.hasAccelerometer ->
                                    stringResource(R.string.sensors_status_partial)
                                else ->
                                    stringResource(R.string.sensors_status_unavailable)
                            }
                            Text(
                                text = sensorDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MistSlate,
                            )
                        }
                        if (state.hasGyroscope || state.hasAccelerometer) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = PrismMint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingPreviewRow(
    track: NowPlayingTrack?,
    hasAccess: Boolean,
    onDropNow: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val artImage = remember(track?.albumArt) {
        track?.albumArt?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClick = {
                    when {
                        track != null -> onDropNow()
                        !hasAccess -> onOpenSettings()
                    }
                },
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (artImage != null) {
            Image(
                bitmap = artImage,
                contentDescription = stringResource(R.string.cd_album_thumb),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, Brush.linearGradient(PrismGradientColors), RoundedCornerShape(14.dp)),
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.img_prism_orbit_1797014135097),
                contentDescription = stringResource(R.string.cd_prism_disc),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp)),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when {
                    track != null -> track.title
                    hasAccess -> stringResource(R.string.media_waiting_title)
                    else -> stringResource(R.string.media_locked_title)
                },
                style = MaterialTheme.typography.titleMedium,
                color = StarlightWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = when {
                    track != null -> track.artist.ifBlank { stringResource(R.string.action_drop_media) }
                    hasAccess -> stringResource(R.string.media_waiting_desc)
                    else -> stringResource(R.string.media_locked_desc)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (track != null) PrismCyan else MistSlate,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (track != null) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = stringResource(R.string.action_drop_media),
                tint = PrismPeriwinkle,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.titleSmall,
        color = MutedNebula,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp),
    )
}

@Composable
private fun GlassSectionCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = ObsidianElevated,
        border = BorderStroke(1.dp, GlassBorderSubtle),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = GlassBorderSubtle.copy(alpha = 0.14f),
    )
}

@Composable
private fun IconBadge(icon: ImageVector, tint: Color) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    buttonText: String,
    testTag: String,
    onClick: () -> Unit,
    isHighlighted: Boolean = false,
    isPositive: Boolean = false,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(icon = icon, tint = iconTint)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = StarlightWhite,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MistSlate,
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        val container = when {
            isHighlighted -> PrismCyan
            isPositive -> PrismMint.copy(alpha = 0.18f)
            else -> ObsidianSurfaceHigh
        }
        val content = when {
            isHighlighted -> ObsidianVoid
            isPositive -> PrismMint
            else -> StarlightWhite
        }
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = container,
                contentColor = content,
                disabledContainerColor = container.copy(alpha = 0.65f),
                disabledContentColor = content.copy(alpha = 0.85f),
            ),
            modifier = Modifier
                .height(40.dp)
                .testTag(testTag),
        ) {
            Text(
                text = buttonText,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconBadge(icon = icon, tint = iconTint)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = StarlightWhite,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MistSlate,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianVoid,
                checkedTrackColor = PrismPeriwinkle,
                uncheckedThumbColor = MistSlate,
                uncheckedTrackColor = ObsidianSurfaceHigh,
                uncheckedBorderColor = GlassBorderSubtle,
            ),
        )
    }
}
