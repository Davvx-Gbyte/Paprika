package com.example.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import com.example.physics.MotionReadout
import kotlin.math.sqrt

class MotionSensorController(
    private val context: Context,
    private val onMotionUpdate: (MotionReadout, Float) -> Unit,
    private val onShake: (strength: Float, dirX: Float, dirY: Float) -> Unit,
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val gravitySensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val linearAccelSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val hasGyroscope: Boolean get() = gyroSensor != null
    val hasAccelerometer: Boolean get() = gravitySensor != null || accelerometer != null

    private var activeClients = 0
    private var lastGravityTimestampNs = 0L
    private var lastGyroTimestampNs = 0L
    private var lastShakeMs = 0L

    private var gx = 0f
    private var gy = 9.81f
    private var rawGravityFilterX = 0f
    private var rawGravityFilterY = 9.81f
    private var rawGravityFilterZ = 0f
    private var gyroX = 0f
    private var gyroY = 0f
    private var gyroZ = 0f
    private var upsideDown = false

    @Synchronized
    fun acquire() {
        activeClients++
        if (activeClients != 1) return
        val sm = sensorManager ?: return
        lastGravityTimestampNs = 0L
        lastGyroTimestampNs = 0L

        gyroSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        if (gravitySensor != null) {
            sm.registerListener(this, gravitySensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (linearAccelSensor != null) {
            sm.registerListener(this, linearAccelSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (gravitySensor == null || linearAccelSensor == null) {
            accelerometer?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
    }

    @Synchronized
    fun release() {
        if (activeClients <= 0) return
        activeClients--
        if (activeClients == 0) {
            sensorManager?.unregisterListener(this)
        }
    }

    fun currentReadout(): MotionReadout {
        return MotionReadout(
            gx = gx,
            gy = gy,
            gyroX = gyroX,
            gyroY = gyroY,
            gyroZ = gyroZ,
            isUpsideDown = upsideDown,
            hasGyroscope = hasGyroscope,
            hasAccelerometer = hasAccelerometer,
        )
    }

    override fun onSensorChanged(event: SensorEvent) {
        val rotation = currentDisplayRotation()
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                val (sx, sy) = mapToScreenGravity(event.values[0], event.values[1], rotation)
                updateGravityAndEmit(sx, sy, event.timestamp)
            }

            Sensor.TYPE_GYROSCOPE -> {
                val dt = computeDt(event.timestamp, lastGyroTimestampNs)
                lastGyroTimestampNs = event.timestamp
                gyroX = event.values[0]
                gyroY = event.values[1]
                gyroZ = event.values[2]
                onMotionUpdate(currentReadout(), dt)
            }

            Sensor.TYPE_LINEAR_ACCELERATION -> {
                val (lx, ly) = mapToScreenGravity(event.values[0], event.values[1], rotation)
                evaluateShake(lx, ly, event.values[2])
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val alpha = 0.82f
                rawGravityFilterX = alpha * rawGravityFilterX + (1f - alpha) * event.values[0]
                rawGravityFilterY = alpha * rawGravityFilterY + (1f - alpha) * event.values[1]
                rawGravityFilterZ = alpha * rawGravityFilterZ + (1f - alpha) * event.values[2]

                if (gravitySensor == null) {
                    val (sx, sy) = mapToScreenGravity(rawGravityFilterX, rawGravityFilterY, rotation)
                    updateGravityAndEmit(sx, sy, event.timestamp)
                }
                if (linearAccelSensor == null) {
                    val linX = event.values[0] - rawGravityFilterX
                    val linY = event.values[1] - rawGravityFilterY
                    val linZ = event.values[2] - rawGravityFilterZ
                    val (slx, sly) = mapToScreenGravity(linX, linY, rotation)
                    evaluateShake(slx, sly, linZ)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun updateGravityAndEmit(screenGx: Float, screenGy: Float, timestampNs: Long) {
        val dt = computeDt(timestampNs, lastGravityTimestampNs)
        lastGravityTimestampNs = timestampNs
        gx = screenGx
        gy = screenGy

        // Hysteresis avoids rapid flickering near sideways orientation
        upsideDown = if (upsideDown) {
            gy < -3.6f
        } else {
            gy < -5.8f
        }
        onMotionUpdate(currentReadout(), dt)
    }

    private fun evaluateShake(linX: Float, linY: Float, linZ: Float) {
        val mag = sqrt(linX * linX + linY * linY + linZ * linZ)
        val threshold = 10.6f
        if (mag < threshold) return

        val now = SystemClock.uptimeMillis()
        if (now - lastShakeMs < 135L) return
        lastShakeMs = now

        val strength = ((mag - threshold) / 14f + 0.35f).coerceIn(0.35f, 1.8f)
        val norm = sqrt(linX * linX + linY * linY).coerceAtLeast(1f)
        onShake(strength, linX / norm, linY / norm)
    }

    private fun computeDt(nowNs: Long, prevNs: Long): Float {
        if (prevNs == 0L) return 0.016f
        return ((nowNs - prevNs) / 1_000_000_000f).coerceIn(0.002f, 0.05f)
    }

    private fun currentDisplayRotation(): Int {
        return displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
    }

    private fun mapToScreenGravity(sensorX: Float, sensorY: Float, rotation: Int): Pair<Float, Float> {
        return when (rotation) {
            Surface.ROTATION_90 -> Pair(sensorY, sensorX)
            Surface.ROTATION_180 -> Pair(sensorX, -sensorY)
            Surface.ROTATION_270 -> Pair(-sensorY, -sensorX)
            else -> Pair(-sensorX, sensorY)
        }
    }
}
