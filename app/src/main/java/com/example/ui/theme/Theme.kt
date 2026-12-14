package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PrismDarkColorScheme = darkColorScheme(
    primary = PrismPeriwinkle,
    onPrimary = ObsidianVoid,
    primaryContainer = ObsidianSurfaceHigh,
    onPrimaryContainer = StarlightWhite,
    secondary = PrismCyan,
    onSecondary = ObsidianVoid,
    secondaryContainer = ObsidianSurface,
    onSecondaryContainer = StarlightWhite,
    tertiary = PrismMagenta,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = StarlightWhite,
    surface = ObsidianBase,
    onSurface = StarlightWhite,
    surfaceVariant = ObsidianSurface,
    onSurfaceVariant = MistSlate,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianBase,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianSurface,
    surfaceContainerHighest = ObsidianSurfaceHigh,
    outline = GlassBorderSubtle,
    outlineVariant = MutedNebula,
)

private val PrismShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun PrismStringTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = PrismDarkColorScheme,
        typography = AppTypography,
        shapes = PrismShapes,
        content = content,
    )
}
