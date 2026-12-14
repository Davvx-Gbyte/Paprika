package com.example.physics

import android.graphics.Bitmap

enum class SprinkleKind {
    CAPSULE,
    SPARK,
    BEAD,
    LETTER,
    ALBUM_COVER,
}

data class Sprinkle(
    val id: Long,
    val kind: SprinkleKind,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val baseRadius: Float,
    val halfLength: Float,
    val halfThickness: Float,
    var rotationDeg: Float,
    var angularVelocity: Float,
    val mass: Float,
    val paletteIndex: Int,
    val gradientPhase: Float,
    val letter: Char? = null,
    val trackKey: String? = null,
    var scale: Float = 0.2f,
    var targetScale: Float = 1f,
    var alpha: Float = 1f,
    var isSwipedAway: Boolean = false,
    var swipeFadeSec: Float = 0f,
    var isFunneling: Boolean = false,
    var ageSec: Float = 0f,
)

data class StringNode(
    val fraction: Float,
    var offsetY: Float = 0f,
    var velocityY: Float = 0f,
)

data class SwipeTrailPoint(
    val x: Float,
    val y: Float,
    var life: Float = 1f,
)

data class BurstRing(
    val x: Float,
    val y: Float,
    var radius: Float,
    val maxRadius: Float,
    var alpha: Float,
    val strokeWidth: Float,
    val paletteIndex: Int,
)

data class QueuedLetterSpawn(
    val letter: Char,
    val trackKey: String,
    val paletteIndex: Int,
    var delaySec: Float,
)

enum class AudioSourceMode {
    OFF,
    SCREEN_AUDIO,
    MICROPHONE,
}

data class AudioReactiveFrame(
    val amplitude: Float = 0f,
    val bass: Float = 0f,
    val beatStrength: Float = 0f,
    val bands: FloatArray = FloatArray(12),
    val source: AudioSourceMode = AudioSourceMode.OFF,
    val timestampMs: Long = 0L,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioReactiveFrame) return false
        return amplitude == other.amplitude &&
            bass == other.bass &&
            beatStrength == other.beatStrength &&
            bands.contentEquals(other.bands) &&
            source == other.source &&
            timestampMs == other.timestampMs
    }

    override fun hashCode(): Int {
        var result = amplitude.hashCode()
        result = 31 * result + bass.hashCode()
        result = 31 * result + beatStrength.hashCode()
        result = 31 * result + bands.contentHashCode()
        result = 31 * result + source.hashCode()
        result = 31 * result + timestampMs.hashCode()
        return result
    }
}

data class NowPlayingTrack(
    val key: String,
    val title: String,
    val artist: String,
    val albumArt: Bitmap?,
    val isPlaying: Boolean,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

data class MotionReadout(
    val gx: Float = 0f,
    val gy: Float = 9.81f,
    val gyroX: Float = 0f,
    val gyroY: Float = 0f,
    val gyroZ: Float = 0f,
    val isUpsideDown: Boolean = false,
    val hasGyroscope: Boolean = false,
    val hasAccelerometer: Boolean = false,
)

data class PrismSettings(
    val overlayRushEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
)

data class EngineHudSnapshot(
    val sprinkleCount: Int = 0,
    val isUpsideDown: Boolean = false,
    val funneledTotal: Int = 0,
    val hasInteracted: Boolean = false,
)
