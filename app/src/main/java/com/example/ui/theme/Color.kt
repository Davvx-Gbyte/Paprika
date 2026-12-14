package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Chromatic Obsidian surface palette
val ObsidianVoid = Color(0xFF05060C)
val ObsidianBase = Color(0xFF080A14)
val ObsidianElevated = Color(0xFF101426)
val ObsidianSurface = Color(0xFF151A30)
val ObsidianSurfaceHigh = Color(0xFF1D2440)
val GlassBorderSubtle = Color(0x2EFFFFFF)
val GlassBorderActive = Color(0x66A78BFA)

// Text & icon ink hierarchy
val StarlightWhite = Color(0xFFF5F7FF)
val MistSlate = Color(0xFFB3BBD6)
val MutedNebula = Color(0xFF7B85A8)

// Iridescent prismatic accents (indigo -> cobalt -> electric cyan -> violet -> magenta -> rose)
val PrismCobalt = Color(0xFF4285F4)
val PrismCyan = Color(0xFF38BDF8)
val PrismPeriwinkle = Color(0xFF818CF8)
val PrismViolet = Color(0xFFA855F7)
val PrismMagenta = Color(0xFFEC4899)
val PrismRose = Color(0xFFFB7185)
val PrismMint = Color(0xFF2DD4BF)

val PrismGradientColors = listOf(
    PrismCobalt,
    PrismCyan,
    PrismPeriwinkle,
    PrismViolet,
    PrismMagenta,
    PrismRose,
)

// Native ARGB int gradient palettes shared by the Compose stage and system overlay canvas
object PrismPalettes {
    val stringSpectrum = intArrayOf(
        0xFF3B82F6.toInt(),
        0xFF38BDF8.toInt(),
        0xFF818CF8.toInt(),
        0xFFA855F7.toInt(),
        0xFFEC4899.toInt(),
        0xFFFB7185.toInt(),
        0xFF3B82F6.toInt(),
    )

    val sprinklePairs: Array<IntArray> = arrayOf(
        intArrayOf(0xFF4285F4.toInt(), 0xFF38BDF8.toInt(), 0xFF818CF8.toInt()),
        intArrayOf(0xFF6366F1.toInt(), 0xFFA855F7.toInt(), 0xFFEC4899.toInt()),
        intArrayOf(0xFF38BDF8.toInt(), 0xFF818CF8.toInt(), 0xFFC084FC.toInt()),
        intArrayOf(0xFF8B5CF6.toInt(), 0xFFD946EF.toInt(), 0xFFFB7185.toInt()),
        intArrayOf(0xFF2563EB.toInt(), 0xFF22D3EE.toInt(), 0xFFA78BFA.toInt()),
        intArrayOf(0xFF7C3AED.toInt(), 0xFF3B82F6.toInt(), 0xFF38BDF8.toInt()),
        intArrayOf(0xFFEC4899.toInt(), 0xFFA855F7.toInt(), 0xFF60A5FA.toInt()),
        intArrayOf(0xFF2DD4BF.toInt(), 0xFF38BDF8.toInt(), 0xFF8B5CF6.toInt()),
    )

    val glowColors: IntArray = intArrayOf(
        0xFF38BDF8.toInt(),
        0xFFA855F7.toInt(),
        0xFF818CF8.toInt(),
        0xFFEC4899.toInt(),
        0xFF22D3EE.toInt(),
        0xFF60A5FA.toInt(),
        0xFFD946EF.toInt(),
        0xFF38BDF8.toInt(),
    )

    const val BG_TOP = 0xFF05060C.toInt()
    const val BG_MID = 0xFF0A0D1C.toInt()
    const val BG_BOTTOM = 0xFF060710.toInt()
}
