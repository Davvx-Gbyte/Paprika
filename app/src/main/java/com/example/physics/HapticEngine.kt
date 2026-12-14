package com.example.physics

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticEngine(context: Context) {

    @Volatile
    var enabled: Boolean = true

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var lastBurstMs = 0L
    private var lastSwipeMs = 0L
    private var lastFunnelMs = 0L
    private var lastPluckMs = 0L
    private var lastBeatMs = 0L

    fun playStringPluck(intensity: Float) {
        if (!canVibrate()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPluckMs < 65L) return
        lastPluckMs = now

        val clamped = intensity.coerceIn(0.25f, 1f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped * 0.85f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, clamped * 0.55f, 18)
                .compose()
            vibrateSafe(effect)
        } else {
            vibrateOneShot((18 + clamped * 20).toLong(), (90 + clamped * 150).toInt())
        }
    }

    fun playSprinkleBurst(intensity: Float, count: Int) {
        if (!canVibrate()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastBurstMs < 85L) return
        lastBurstMs = now

        val clamped = intensity.coerceIn(0.2f, 1f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val ticks = (count / 3).coerceIn(2, 5)
            val comp = VibrationEffect.startComposition()
            for (i in 0 until ticks) {
                val scale = (clamped * (1f - i * 0.14f)).coerceIn(0.18f, 0.95f)
                val primitive = if (i == 0) {
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                } else {
                    VibrationEffect.Composition.PRIMITIVE_TICK
                }
                comp.addPrimitive(primitive, scale, if (i == 0) 0 else 16 + i * 5)
            }
            vibrateSafe(comp.compose())
        } else {
            vibrateOneShot((16 + clamped * 26).toLong(), (85 + clamped * 155).toInt())
        }
    }

    fun playAlbumDrop() {
        if (!canVibrate()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.9f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.55f, 24)
                .compose()
            vibrateSafe(effect)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.95f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.7f, 28)
                .compose()
            vibrateSafe(effect)
        } else {
            vibrateOneShot(40L, 210)
        }
    }

    fun playLetterTick() {
        if (!canVibrate()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.42f)
                .compose()
            vibrateSafe(effect)
        } else {
            vibrateOneShot(9L, 75)
        }
    }

    fun playFunnelDrain() {
        if (!canVibrate()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastFunnelMs < 46L) return
        lastFunnelMs = now

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.36f)
                .compose()
            vibrateSafe(effect)
        } else {
            vibrateOneShot(8L, 65)
        }
    }

    fun playSwipeTick(speedFactor: Float) {
        if (!canVibrate()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastSwipeMs < 38L) return
        lastSwipeMs = now

        val clamped = speedFactor.coerceIn(0.25f, 0.9f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped * 0.55f)
                .compose()
            vibrateSafe(effect)
        } else {
            vibrateOneShot(10L, (70 + clamped * 90).toInt())
        }
    }

    fun playBeatPulse(strength: Float) {
        if (!canVibrate()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastBeatMs < 150L) return
        lastBeatMs = now

        val clamped = strength.coerceIn(0.25f, 0.8f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, clamped * 0.6f)
                .compose()
            vibrateSafe(effect)
        } else {
            vibrateOneShot(10L, (65 + clamped * 80).toInt())
        }
    }

    fun playClearAll() {
        if (!canVibrate()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.65f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.45f, 20)
                .compose()
            vibrateSafe(effect)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.7f)
                .compose()
            vibrateSafe(effect)
        } else {
            vibrateOneShot(22L, 140)
        }
    }

    private fun canVibrate(): Boolean {
        return enabled && vibrator?.hasVibrator() == true
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrateSafe(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
        } else {
            @Suppress("DEPRECATION")
            try {
                vibrator?.vibrate(durationMs)
            } catch (_: SecurityException) {
            }
        }
    }

    private fun vibrateSafe(effect: VibrationEffect) {
        try {
            vibrator?.vibrate(effect)
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }
    }
}
