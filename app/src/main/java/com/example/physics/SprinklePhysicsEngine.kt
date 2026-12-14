package com.example.physics

import android.graphics.Bitmap
import com.example.ui.theme.PrismPalettes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class SprinklePhysicsEngine(
    private val haptics: HapticEngine,
) {
    private val lock = Any()

    val sprinkles = ArrayList<Sprinkle>(180)
    val stringNodes = Array(STRING_NODE_COUNT) { idx ->
        StringNode(fraction = idx.toFloat() / (STRING_NODE_COUNT - 1).toFloat())
    }
    val swipeTrail = ArrayList<SwipeTrailPoint>(48)
    val burstRings = ArrayList<BurstRing>(24)
    private val queuedLetters = ArrayList<QueuedLetterSpawn>(40)

    var viewportWidth: Float = 1080f
        private set
    var viewportHeight: Float = 2200f
        private set
    var density: Float = 2.75f
        private set

    var cameraDotX: Float = 540f
        private set
    var cameraDotY: Float = 96f
        private set
    var cameraDotRadius: Float = 36f
        private set
    private var hasExplicitCutout: Boolean = false

    var stringBaseY: Float = 900f
        private set
    var stringLeftX: Float = 44f
        private set
    var stringRightX: Float = 1036f
        private set

    var albumArtBitmap: Bitmap? = null
        private set
    var activeTrackKey: String? = null
        private set
    var activeTrackInitial: Char? = null
        private set

    var elapsedTimeSec: Float = 0f
        private set
    var funnelStrength: Float = 0f
        private set
    var emitterPulse: Float = 0f
        private set
    var audioGlow: Float = 0f
        private set
    var stringEnergy: Float = 0f
        private set
    var isUpsideDown: Boolean = false
        private set
    var funneledTotal: Int = 0
        private set
    var hasInteracted: Boolean = false
        private set

    private var gravityX: Float = 0f
    private var gravityY: Float = 9.81f
    private var grabbedNodeIndex: Int = -1
    private var lastTouchX: Float = Float.NaN
    private var lastTouchY: Float = Float.NaN
    private var lastAudioBeatTimestampMs: Long = 0L
    private var nextId: Long = 1L

    fun updateViewport(width: Float, height: Float, density: Float) {
        if (width <= 0f || height <= 0f) return
        synchronized(lock) {
            val prevW = viewportWidth
            val prevH = viewportHeight
            viewportWidth = width
            viewportHeight = height
            this.density = density.coerceAtLeast(1f)

            val horizontalInset = 12f * this.density
            stringLeftX = horizontalInset
            stringRightX = (width - horizontalInset).coerceAtLeast(horizontalInset + 100f)
            stringBaseY = height * 0.41f

            if (!hasExplicitCutout) {
                cameraDotX = width * 0.5f
                cameraDotY = 30f * this.density
                cameraDotRadius = 14f * this.density
            } else {
                cameraDotX = cameraDotX.coerceIn(24f * this.density, width - 24f * this.density)
                cameraDotY = cameraDotY.coerceIn(14f * this.density, height * 0.22f)
            }

            if (prevW > 0f && prevH > 0f && (abs(prevW - width) > 2f || abs(prevH - height) > 2f)) {
                val scaleX = width / prevW
                val scaleY = height / prevH
                for (i in 0 until sprinkles.size) {
                    val s = sprinkles[i]
                    s.x = (s.x * scaleX).coerceIn(s.baseRadius, max(s.baseRadius, width - s.baseRadius))
                    s.y = (s.y * scaleY).coerceIn(s.baseRadius, max(s.baseRadius, height - s.baseRadius))
                }
            }
        }
    }

    fun updateCameraDot(centerX: Float, centerY: Float, radius: Float, fromHardwareCutout: Boolean) {
        synchronized(lock) {
            hasExplicitCutout = fromHardwareCutout
            cameraDotX = centerX
            cameraDotY = centerY
            cameraDotRadius = radius.coerceIn(10f * density, 34f * density)
        }
    }

    fun applyMotion(readout: MotionReadout, dtSec: Float) {
        val clampedDt = dtSec.coerceIn(0.001f, 0.05f)
        synchronized(lock) {
            gravityX = readout.gx
            gravityY = readout.gy
            isUpsideDown = readout.isUpsideDown

            val gyroMag = hypot(readout.gyroX, readout.gyroY) + abs(readout.gyroZ)
            if (gyroMag > 0.18f) {
                val impulseScale = density * 38f * clampedDt
                val swirlZ = readout.gyroZ * impulseScale
                val tiltX = readout.gyroY * impulseScale * 0.85f
                val tiltY = readout.gyroX * impulseScale * 0.7f
                val midX = viewportWidth * 0.5f
                val midY = viewportHeight * 0.5f

                for (i in 0 until sprinkles.size) {
                    val s = sprinkles[i]
                    if (s.isSwipedAway) continue
                    val rx = (s.x - midX) / max(1f, viewportWidth)
                    val ry = (s.y - midY) / max(1f, viewportHeight)
                    val invMass = 1f / s.mass
                    s.vx += (tiltX - ry * swirlZ * 2.4f) * invMass
                    s.vy += (tiltY + rx * swirlZ * 2.4f) * invMass
                    s.angularVelocity += readout.gyroZ * 42f * clampedDt
                }

                // Feed rotational wave flex into the elastic string
                for (i in 1 until STRING_NODE_COUNT - 1) {
                    val f = stringNodes[i].fraction
                    val harmonic = sin(f * PI.toFloat() * 2f)
                    val arch = sin(f * PI.toFloat())
                    stringNodes[i].velocityY +=
                        (readout.gyroX * arch * 165f + readout.gyroZ * harmonic * 145f) *
                        density * clampedDt
                }
            }
        }
    }

    fun onShakeImpulse(strength: Float, dirX: Float, dirY: Float) {
        val clamped = strength.coerceIn(0.25f, 1.8f)
        synchronized(lock) {
            hasInteracted = true
            val phase = Random.nextFloat() * (PI.toFloat() * 2f)
            for (i in 1 until STRING_NODE_COUNT - 1) {
                val f = stringNodes[i].fraction
                val envelope = sin(f * PI.toFloat())
                val ripple = sin(f * PI.toFloat() * 3f + phase) * 0.55f + 0.85f
                stringNodes[i].velocityY +=
                    envelope * ripple * (950f + clamped * 1150f) * density *
                    if (dirY >= 0f) 1f else -1f
            }

            for (i in 0 until sprinkles.size) {
                val s = sprinkles[i]
                if (s.isSwipedAway) continue
                val invMass = 1f / s.mass
                s.vx += (dirX * 360f + Random.nextFloat() * 440f - 220f) * clamped * density * invMass
                s.vy += (-abs(dirY) * 260f - 240f - Random.nextFloat() * 340f) * clamped * density * invMass
                s.angularVelocity += (Random.nextFloat() - 0.5f) * 520f * clamped
            }

            val dotCount = (6 + (clamped * 8f).toInt()).coerceIn(6, 18)
            val stringCount = (4 + (clamped * 6f).toInt()).coerceIn(4, 14)
            emitFromCameraDotLocked(dotCount, clamped)
            emitAlongStringLocked(stringCount, clamped)
            haptics.playSprinkleBurst(clamped, dotCount + stringCount)
        }
    }

    fun triggerManualBurst() {
        val dirX = (Random.nextFloat() - 0.5f) * 1.4f
        onShakeImpulse(strength = 0.95f, dirX = dirX, dirY = 1f)
    }

    fun applyAudioFrame(frame: AudioReactiveFrame, dtSec: Float) {
        val clampedDt = dtSec.coerceIn(0.001f, 0.05f)
        synchronized(lock) {
            if (frame.source == AudioSourceMode.OFF) {
                audioGlow = (audioGlow - clampedDt * 2.5f).coerceAtLeast(0f)
                return
            }

            val targetGlow = (frame.amplitude * 0.9f + frame.bass * 0.8f).coerceIn(0f, 1.35f)
            audioGlow += (targetGlow - audioGlow) * min(1f, clampedDt * 14f)

            val bands = frame.bands
            val bandCount = bands.size.coerceAtLeast(1)
            for (i in 1 until STRING_NODE_COUNT - 1) {
                val f = stringNodes[i].fraction
                val envelope = sin(f * PI.toFloat())
                val bandIdx = (f * (bandCount - 1)).toInt().coerceIn(0, bandCount - 1)
                val bandEnergy = bands[bandIdx]
                val waveSign = sin(elapsedTimeSec * (18f + bandIdx * 2.2f) + f * 9f)
                val drive = (bandEnergy * 1100f + frame.bass * 720f) * envelope * waveSign
                stringNodes[i].velocityY += drive * density * clampedDt
            }

            if (frame.beatStrength > 0.24f && frame.timestampMs != lastAudioBeatTimestampMs) {
                lastAudioBeatTimestampMs = frame.timestampMs
                val punch = frame.beatStrength.coerceIn(0.24f, 1.25f)
                emitterPulse = max(emitterPulse, punch * 0.85f)

                // Jump existing sprinkles on every real beat hit
                for (i in 0 until sprinkles.size) {
                    val s = sprinkles[i]
                    if (s.isSwipedAway || s.isFunneling) continue
                    val invMass = (1f / s.mass).coerceIn(0.45f, 1.2f)
                    val jumpSpeed = (280f + punch * 560f + Random.nextFloat() * 190f) * density * invMass
                    val jitterX = (Random.nextFloat() - 0.5f) * 260f * punch * density * invMass
                    val gravLen = hypot(gravityX, gravityY).coerceAtLeast(0.5f)
                    val upX = -gravityX / gravLen
                    val upY = -gravityY / gravLen
                    s.vx += upX * jumpSpeed + jitterX
                    s.vy += upY * jumpSpeed
                    s.angularVelocity += (Random.nextFloat() - 0.5f) * 340f * punch
                }

                // Kick string outward cleanly
                val kickDir = if (Random.nextBoolean()) 1f else -1f
                for (i in 1 until STRING_NODE_COUNT - 1) {
                    val f = stringNodes[i].fraction
                    val env = sin(f * PI.toFloat())
                    stringNodes[i].velocityY += env * kickDir * punch * 760f * density
                }

                if (punch > 0.58f && !isUpsideDown) {
                    emitFromCameraDotLocked(count = (2 + (punch * 3).toInt()).coerceAtMost(5), energy = punch * 0.72f)
                }
                haptics.playBeatPulse(punch)
            }
        }
    }

    fun spawnTrackSprinkles(track: NowPlayingTrack, fallbackDiscBitmap: Bitmap?) {
        synchronized(lock) {
            hasInteracted = true
            val isSameTrack = activeTrackKey == track.key
            val resolvedBitmap = track.albumArt ?: fallbackDiscBitmap
            val existingAlbum = sprinkles.firstOrNull {
                it.kind == SprinkleKind.ALBUM_COVER && !it.isSwipedAway
            }

            albumArtBitmap = resolvedBitmap
            activeTrackKey = track.key
            activeTrackInitial = track.title.trim().firstOrNull()?.uppercaseChar()
                ?: track.artist.trim().firstOrNull()?.uppercaseChar()

            if (isSameTrack && existingAlbum != null) {
                // Only artwork refreshed asynchronously — give it a subtle happy pop
                existingAlbum.targetScale = 1.04f
                emitterPulse = max(emitterPulse, 0.7f)
                return
            }

            // Fade out prior track's cover & queued letters cleanly
            for (i in 0 until sprinkles.size) {
                val s = sprinkles[i]
                if (s.kind == SprinkleKind.ALBUM_COVER) {
                    s.isSwipedAway = true
                    s.swipeFadeSec = 0.01f
                }
            }
            queuedLetters.clear()

            // Launch BIG album cover sprinkle right out of the camera dot
            val coverRadius = 46f * density
            val angleRad = Math.toRadians((90.0 + (Random.nextDouble() - 0.5) * 28.0))
            val speed = (210f + Random.nextFloat() * 90f) * density
            sprinkles.add(
                Sprinkle(
                    id = nextId++,
                    kind = SprinkleKind.ALBUM_COVER,
                    x = cameraDotX,
                    y = cameraDotY + cameraDotRadius * 0.45f,
                    vx = (cos(angleRad) * speed).toFloat(),
                    vy = (sin(angleRad) * speed).toFloat(),
                    baseRadius = coverRadius,
                    halfLength = coverRadius,
                    halfThickness = coverRadius,
                    rotationDeg = (Random.nextFloat() - 0.5f) * 18f,
                    angularVelocity = (Random.nextFloat() - 0.5f) * 65f,
                    mass = 3.2f,
                    paletteIndex = Random.nextInt(PrismPalettes.sprinklePairs.size),
                    gradientPhase = Random.nextFloat(),
                    trackKey = track.key,
                    scale = 0.16f,
                    targetScale = 1f,
                ),
            )

            burstRings.add(
                BurstRing(
                    x = cameraDotX,
                    y = cameraDotY,
                    radius = cameraDotRadius * 0.8f,
                    maxRadius = 135f * density,
                    alpha = 0.92f,
                    strokeWidth = 4.5f * density,
                    paletteIndex = 1,
                ),
            )
            emitterPulse = 1.25f

            // Queue artist name letters sequentially pouring out of the camera dot
            val artistClean = track.artist.trim().take(28)
            if (artistClean.isNotEmpty()) {
                var delay = 0.14f
                var colorCursor = Random.nextInt(PrismPalettes.sprinklePairs.size)
                for (ch in artistClean) {
                    if (ch.isWhitespace()) {
                        delay += 0.11f
                        continue
                    }
                    queuedLetters.add(
                        QueuedLetterSpawn(
                            letter = ch.uppercaseChar(),
                            trackKey = track.key,
                            paletteIndex = colorCursor % PrismPalettes.sprinklePairs.size,
                            delaySec = delay,
                        ),
                    )
                    delay += 0.075f
                    colorCursor++
                }
            }

            // Plus a halo of shimmering decorative sprinkles following the drop
            emitFromCameraDotLocked(count = 8, energy = 0.8f)
            haptics.playAlbumDrop()
        }
    }

    fun retriggerTrackSprinkles(track: NowPlayingTrack, fallbackDiscBitmap: Bitmap?) {
        synchronized(lock) {
            activeTrackKey = null
        }
        spawnTrackSprinkles(track, fallbackDiscBitmap)
    }

    fun triggerOverlayRush() {
        synchronized(lock) {
            if (sprinkles.none { !it.isSwipedAway } && queuedLetters.isEmpty()) return
            hasInteracted = true
            emitterPulse = 1.35f

            var index = 0
            val activeCount = sprinkles.count { !it.isSwipedAway }.coerceAtLeast(1)
            for (i in 0 until sprinkles.size) {
                val s = sprinkles[i]
                if (s.isSwipedAway) continue
                val spreadT = if (activeCount <= 1) 0f else (index.toFloat() / (activeCount - 1)) * 2f - 1f
                val angleDeg = 90f + spreadT * 58f + (Random.nextFloat() - 0.5f) * 14f
                val angleRad = Math.toRadians(angleDeg.toDouble())
                val speed = when (s.kind) {
                    SprinkleKind.ALBUM_COVER -> (280f + Random.nextFloat() * 110f) * density
                    SprinkleKind.LETTER -> (320f + Random.nextFloat() * 240f) * density
                    else -> (360f + Random.nextFloat() * 440f) * density
                }
                s.x = cameraDotX + (Random.nextFloat() - 0.5f) * cameraDotRadius
                s.y = cameraDotY + (Random.nextFloat() * 0.4f) * cameraDotRadius
                s.vx = (cos(angleRad) * speed).toFloat()
                s.vy = (sin(angleRad) * speed).toFloat()
                s.scale = 0.25f
                s.targetScale = 1f
                s.isFunneling = false
                s.angularVelocity = (Random.nextFloat() - 0.5f) * 420f
                index++
            }

            burstRings.add(
                BurstRing(
                    x = cameraDotX,
                    y = cameraDotY,
                    radius = cameraDotRadius,
                    maxRadius = 170f * density,
                    alpha = 0.95f,
                    strokeWidth = 5f * density,
                    paletteIndex = 0,
                ),
            )
            haptics.playSprinkleBurst(1.0f, min(14, activeCount))
        }
    }

    fun onPointerDown(x: Float, y: Float, interactWithString: Boolean) {
        synchronized(lock) {
            hasInteracted = true
            lastTouchX = x
            lastTouchY = y
            swipeTrail.add(SwipeTrailPoint(x, y, life = 1f))
            trimSwipeTrailLocked()

            if (interactWithString && x in (stringLeftX - 24f * density)..(stringRightX + 24f * density)) {
                val nodeIdx = nearestStringNodeLocked(x)
                val nodeY = stringBaseY + stringNodes[nodeIdx].offsetY
                if (abs(y - nodeY) <= 58f * density) {
                    grabbedNodeIndex = nodeIdx
                }
            }
        }
    }

    fun onPointerMove(x: Float, y: Float, vx: Float, vy: Float, interactWithString: Boolean) {
        synchronized(lock) {
            hasInteracted = true
            val prevX = if (lastTouchX.isNaN()) x else lastTouchX
            val prevY = if (lastTouchY.isNaN()) y else lastTouchY
            lastTouchX = x
            lastTouchY = y

            swipeTrail.add(SwipeTrailPoint(x, y, life = 1f))
            trimSwipeTrailLocked()

            val moveDx = x - prevX
            val moveDy = y - prevY
            val speed = hypot(vx, vy).coerceAtLeast(hypot(moveDx, moveDy) * 60f)

            if (interactWithString) {
                if (grabbedNodeIndex in 1 until STRING_NODE_COUNT - 1) {
                    val pullY = y - stringBaseY
                    val maxPull = 128f * density
                    if (abs(pullY) > maxPull) {
                        // Snap released with vibrant harmonic burst!
                        releaseGrabbedStringLocked(snapBonus = 1.45f)
                    } else {
                        applyStringGrabLocked(grabbedNodeIndex, pullY)
                    }
                } else if (x in stringLeftX..stringRightX) {
                    val nodeIdx = nearestStringNodeLocked(x)
                    val nodeY = stringBaseY + stringNodes[nodeIdx].offsetY
                    val crossedDown = prevY <= nodeY && y >= nodeY
                    val crossedUp = prevY >= nodeY && y <= nodeY
                    if (crossedDown || crossedUp) {
                        val intensity = (speed / (1800f * density)).coerceIn(0.32f, 1.35f)
                        val sign = if (crossedDown) 1f else -1f
                        pluckNodeLocked(nodeIdx, sign * (780f + intensity * 950f) * density)
                        emitFromPointLocked(x, nodeY, count = (3 + (intensity * 5).toInt()).coerceAtMost(9), energy = intensity, biasY = sign)
                        emitFromCameraDotLocked(count = (2 + (intensity * 3).toInt()).coerceAtMost(6), energy = intensity * 0.85f)
                        haptics.playStringPluck(intensity)
                    }
                }
            }

            // Swipe sprinkles away smoothly along touch segment
            val brushRadius = 64f * density
            val swipeDismissSpeed = 420f * density
            var swipedAny = false

            for (i in 0 until sprinkles.size) {
                val s = sprinkles[i]
                if (s.isSwipedAway) continue
                val dist = distanceToSegment(s.x, s.y, prevX, prevY, x, y)
                val hitRadius = brushRadius + s.baseRadius * 0.85f
                if (dist <= hitRadius) {
                    val proximity = 1f - (dist / hitRadius).coerceIn(0f, 1f)
                    val invLen = 1f / hypot(vx, vy).coerceAtLeast(1f)
                    val dirX = if (speed > 80f) vx * invLen else (s.x - x) / max(1f, hypot(s.x - x, s.y - y))
                    val dirY = if (speed > 80f) vy * invLen else (s.y - y) / max(1f, hypot(s.x - x, s.y - y))

                    val boost = max(speed * 1.15f, 680f * density) * (0.55f + proximity * 0.7f)
                    s.vx = s.vx * 0.25f + dirX * boost
                    s.vy = s.vy * 0.25f + dirY * boost
                    s.angularVelocity += (dirX * 520f + (Random.nextFloat() - 0.5f) * 260f)

                    if (speed >= swipeDismissSpeed || proximity > 0.52f) {
                        s.isSwipedAway = true
                        s.swipeFadeSec = 0.001f
                        swipedAny = true
                        if (s.kind == SprinkleKind.ALBUM_COVER || s.kind == SprinkleKind.LETTER) {
                            burstRings.add(
                                BurstRing(
                                    x = s.x,
                                    y = s.y,
                                    radius = s.baseRadius * 0.5f,
                                    maxRadius = s.baseRadius * 1.85f,
                                    alpha = 0.75f,
                                    strokeWidth = 3f * density,
                                    paletteIndex = s.paletteIndex,
                                ),
                            )
                        }
                    }
                }
            }

            if (swipedAny) {
                haptics.playSwipeTick((speed / (2200f * density)).coerceIn(0.25f, 0.9f))
            }
        }
    }

    fun onPointerUp() {
        synchronized(lock) {
            if (grabbedNodeIndex != -1) {
                releaseGrabbedStringLocked(snapBonus = 1f)
            }
            lastTouchX = Float.NaN
            lastTouchY = Float.NaN
        }
    }

    fun clearAll() {
        synchronized(lock) {
            if (sprinkles.isNotEmpty() || queuedLetters.isNotEmpty()) {
                val step = max(1, sprinkles.size / 6)
                var i = 0
                while (i < sprinkles.size && burstRings.size < 18) {
                    val s = sprinkles[i]
                    burstRings.add(
                        BurstRing(
                            x = s.x,
                            y = s.y,
                            radius = s.baseRadius * 0.4f,
                            maxRadius = s.baseRadius * 2.4f + 26f * density,
                            alpha = 0.65f,
                            strokeWidth = 2.6f * density,
                            paletteIndex = s.paletteIndex,
                        ),
                    )
                    i += step
                }
            }
            sprinkles.clear()
            queuedLetters.clear()
            haptics.playClearAll()
        }
    }

    fun hasUnclearedSprinkles(): Boolean {
        synchronized(lock) {
            return queuedLetters.isNotEmpty() || sprinkles.any { !it.isSwipedAway }
        }
    }

    fun hasVisibleSprinkles(): Boolean {
        synchronized(lock) {
            return queuedLetters.isNotEmpty() || sprinkles.isNotEmpty() || burstRings.isNotEmpty()
        }
    }

    fun getHudSnapshot(): EngineHudSnapshot {
        synchronized(lock) {
            var active = queuedLetters.size
            for (i in 0 until sprinkles.size) {
                if (!sprinkles[i].isSwipedAway) active++
            }
            return EngineHudSnapshot(
                sprinkleCount = active,
                isUpsideDown = isUpsideDown,
                funneledTotal = funneledTotal,
                hasInteracted = hasInteracted,
            )
        }
    }

    fun step(dtRawSec: Float, simulateString: Boolean = true) {
        val dt = dtRawSec.coerceIn(0.001f, 0.033f)
        synchronized(lock) {
            elapsedTimeSec += dt
            emitterPulse = (emitterPulse - dt * 2.6f).coerceAtLeast(0f)

            val targetFunnel = if (isUpsideDown) 1f else 0f
            funnelStrength += (targetFunnel - funnelStrength) * min(1f, dt * 6.5f)

            processQueuedLettersLocked(dt)
            if (simulateString) {
                stepStringLocked(dt)
            }
            stepSprinklesLocked(dt, collideWithString = simulateString)
            stepCollisionsLocked()
            stepEffectsLocked(dt)
        }
    }

    inline fun <T> withReadLock(block: (SprinklePhysicsEngine) -> T): T {
        return synchronized(lockRef) {
            block(this)
        }
    }

    @PublishedApi
    internal val lockRef: Any
        get() = lock

    private fun processQueuedLettersLocked(dt: Float) {
        if (queuedLetters.isEmpty()) return
        val iter = queuedLetters.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            item.delaySec -= dt
            if (item.delaySec <= 0f) {
                iter.remove()
                spawnLetterSprinkleLocked(item)
            }
        }
    }

    private fun spawnLetterSprinkleLocked(item: QueuedLetterSpawn) {
        val r = 20f * density
        val angleDeg = 90f + (Random.nextFloat() - 0.5f) * 66f
        val angleRad = Math.toRadians(angleDeg.toDouble())
        val speed = (240f + Random.nextFloat() * 190f) * density
        sprinkles.add(
            Sprinkle(
                id = nextId++,
                kind = SprinkleKind.LETTER,
                x = cameraDotX + (Random.nextFloat() - 0.5f) * cameraDotRadius * 0.7f,
                y = cameraDotY + cameraDotRadius * 0.45f,
                vx = (cos(angleRad) * speed).toFloat(),
                vy = (sin(angleRad) * speed).toFloat(),
                baseRadius = r,
                halfLength = r * 1.05f,
                halfThickness = r * 1.05f,
                rotationDeg = (Random.nextFloat() - 0.5f) * 28f,
                angularVelocity = (Random.nextFloat() - 0.5f) * 140f,
                mass = 1.35f,
                paletteIndex = item.paletteIndex,
                gradientPhase = Random.nextFloat(),
                letter = item.letter,
                trackKey = item.trackKey,
                scale = 0.18f,
                targetScale = 1f,
            ),
        )
        emitterPulse = max(emitterPulse, 0.78f)
        haptics.playLetterTick()
        enforceCapacityLocked()
    }

    private fun emitFromCameraDotLocked(count: Int, energy: Float) {
        val clamped = energy.coerceIn(0.25f, 1.5f)
        emitterPulse = max(emitterPulse, (0.65f + clamped * 0.45f).coerceAtMost(1.4f))

        for (i in 0 until count) {
            val spread = 90f + (Random.nextFloat() - 0.5f) * 112f
            val angleRad = Math.toRadians(spread.toDouble())
            val speed = (220f + Random.nextFloat() * 440f) * (0.7f + clamped * 0.45f) * density
            val spawnX = cameraDotX + (Random.nextFloat() - 0.5f) * cameraDotRadius * 0.8f
            val spawnY = cameraDotY + cameraDotRadius * 0.35f
            sprinkles.add(
                createDecorativeSprinkle(
                    x = spawnX,
                    y = spawnY,
                    vx = (cos(angleRad) * speed).toFloat(),
                    vy = (sin(angleRad) * speed).toFloat(),
                ),
            )
        }

        burstRings.add(
            BurstRing(
                x = cameraDotX,
                y = cameraDotY,
                radius = cameraDotRadius * 0.7f,
                maxRadius = (66f + clamped * 58f) * density,
                alpha = (0.55f + clamped * 0.3f).coerceAtMost(0.92f),
                strokeWidth = 3.2f * density,
                paletteIndex = Random.nextInt(PrismPalettes.sprinklePairs.size),
            ),
        )
        enforceCapacityLocked()
    }

    private fun emitAlongStringLocked(count: Int, energy: Float) {
        val span = stringRightX - stringLeftX
        for (i in 0 until count) {
            val f = 0.1f + Random.nextFloat() * 0.8f
            val x = stringLeftX + span * f
            val idx = (f * (STRING_NODE_COUNT - 1)).toInt().coerceIn(0, STRING_NODE_COUNT - 1)
            val y = stringBaseY + stringNodes[idx].offsetY
            val vx = (Random.nextFloat() - 0.5f) * 460f * energy * density
            val vy = (-240f - Random.nextFloat() * 420f) * energy * density
            sprinkles.add(createDecorativeSprinkle(x, y, vx, vy))
        }
        enforceCapacityLocked()
    }

    private fun emitFromPointLocked(x: Float, y: Float, count: Int, energy: Float, biasY: Float) {
        for (i in 0 until count) {
            val vx = (Random.nextFloat() - 0.5f) * 420f * energy * density
            val vy = (biasY * (180f + Random.nextFloat() * 340f) - 90f) * energy * density
            sprinkles.add(createDecorativeSprinkle(x, y, vx, vy))
        }
        burstRings.add(
            BurstRing(
                x = x,
                y = y,
                radius = 8f * density,
                maxRadius = (52f + energy * 38f) * density,
                alpha = 0.72f,
                strokeWidth = 2.6f * density,
                paletteIndex = Random.nextInt(PrismPalettes.sprinklePairs.size),
            ),
        )
        enforceCapacityLocked()
    }

    private fun createDecorativeSprinkle(x: Float, y: Float, vx: Float, vy: Float): Sprinkle {
        val roll = Random.nextFloat()
        val kind = when {
            roll < 0.70f -> SprinkleKind.CAPSULE
            roll < 0.87f -> SprinkleKind.SPARK
            else -> SprinkleKind.BEAD
        }
        return when (kind) {
            SprinkleKind.CAPSULE -> {
                val halfLen = (10f + Random.nextFloat() * 8.5f) * density
                val halfThick = (4.2f + Random.nextFloat() * 2.5f) * density
                Sprinkle(
                    id = nextId++,
                    kind = kind,
                    x = x,
                    y = y,
                    vx = vx,
                    vy = vy,
                    baseRadius = halfLen * 0.72f,
                    halfLength = halfLen,
                    halfThickness = halfThick,
                    rotationDeg = Random.nextFloat() * 360f,
                    angularVelocity = (Random.nextFloat() - 0.5f) * 440f,
                    mass = 0.85f + Random.nextFloat() * 0.35f,
                    paletteIndex = Random.nextInt(PrismPalettes.sprinklePairs.size),
                    gradientPhase = Random.nextFloat(),
                    scale = 0.25f,
                    targetScale = 1f,
                )
            }
            SprinkleKind.SPARK -> {
                val r = (7.5f + Random.nextFloat() * 5.5f) * density
                Sprinkle(
                    id = nextId++,
                    kind = kind,
                    x = x,
                    y = y,
                    vx = vx,
                    vy = vy,
                    baseRadius = r,
                    halfLength = r,
                    halfThickness = r,
                    rotationDeg = Random.nextFloat() * 90f,
                    angularVelocity = (Random.nextFloat() - 0.5f) * 280f,
                    mass = 0.65f,
                    paletteIndex = Random.nextInt(PrismPalettes.sprinklePairs.size),
                    gradientPhase = Random.nextFloat(),
                    scale = 0.2f,
                    targetScale = 1f,
                )
            }
            else -> {
                val r = (4.5f + Random.nextFloat() * 3.8f) * density
                Sprinkle(
                    id = nextId++,
                    kind = SprinkleKind.BEAD,
                    x = x,
                    y = y,
                    vx = vx,
                    vy = vy,
                    baseRadius = r,
                    halfLength = r,
                    halfThickness = r,
                    rotationDeg = 0f,
                    angularVelocity = 0f,
                    mass = 0.55f,
                    paletteIndex = Random.nextInt(PrismPalettes.sprinklePairs.size),
                    gradientPhase = Random.nextFloat(),
                    scale = 0.2f,
                    targetScale = 1f,
                )
            }
        }
    }

    private fun enforceCapacityLocked() {
        var decorativeCount = 0
        var letterCount = 0
        for (i in 0 until sprinkles.size) {
            when (sprinkles[i].kind) {
                SprinkleKind.ALBUM_COVER -> Unit
                SprinkleKind.LETTER -> letterCount++
                else -> decorativeCount++
            }
        }
        var idx = 0
        while (decorativeCount > MAX_DECORATIVE_SPRINKLES && idx < sprinkles.size) {
            val k = sprinkles[idx].kind
            if (k != SprinkleKind.ALBUM_COVER && k != SprinkleKind.LETTER) {
                sprinkles.removeAt(idx)
                decorativeCount--
            } else {
                idx++
            }
        }
        idx = 0
        while (letterCount > MAX_LETTER_SPRINKLES && idx < sprinkles.size) {
            if (sprinkles[idx].kind == SprinkleKind.LETTER) {
                sprinkles.removeAt(idx)
                letterCount--
            } else {
                idx++
            }
        }
    }

    private fun stepStringLocked(dt: Float) {
        val tension = 165f
        val neighborSpread = 420f
        val damping = 3.6f
        val gravitySag = gravityY.coerceIn(-12f, 12f) * 2.1f * density

        val subSteps = 3
        val subDt = dt / subSteps
        var energyAccum = 0f

        repeat(subSteps) {
            for (i in 1 until STRING_NODE_COUNT - 1) {
                if (i == grabbedNodeIndex) continue
                val node = stringNodes[i]
                val left = stringNodes[i - 1]
                val right = stringNodes[i + 1]
                val sagTarget = gravitySag * sin(node.fraction * PI.toFloat())
                val springForce = -tension * (node.offsetY - sagTarget)
                val neighborForce = neighborSpread * ((left.offsetY + right.offsetY) * 0.5f - node.offsetY)
                val ambientBreath = sin(elapsedTimeSec * 2.4f + node.fraction * PI.toFloat() * 2f) *
                    18f * density * sin(node.fraction * PI.toFloat())
                val accel = springForce + neighborForce + ambientBreath
                node.velocityY += accel * subDt
                node.velocityY *= (1f - damping * subDt).coerceAtLeast(0f)
            }
            for (i in 1 until STRING_NODE_COUNT - 1) {
                if (i == grabbedNodeIndex) continue
                val node = stringNodes[i]
                node.offsetY += node.velocityY * subDt
                val limit = 160f * density
                node.offsetY = node.offsetY.coerceIn(-limit, limit)
                energyAccum += abs(node.offsetY) + abs(node.velocityY) * 0.08f
            }
        }

        stringNodes[0].offsetY = 0f
        stringNodes[0].velocityY = 0f
        stringNodes[STRING_NODE_COUNT - 1].offsetY = 0f
        stringNodes[STRING_NODE_COUNT - 1].velocityY = 0f

        val normalized = energyAccum / (STRING_NODE_COUNT * subSteps * 42f * density)
        stringEnergy = normalized.coerceIn(0f, 1.5f)
    }

    private fun stepSprinklesLocked(dt: Float, collideWithString: Boolean) {
        val gravityPixelsPerSec2 = 162f * density
        val axBase = gravityX * gravityPixelsPerSec2
        val ayBase = gravityY * gravityPixelsPerSec2
        val airDrag = (1f - 0.55f * dt).coerceAtLeast(0.85f)
        val funnelPullRadius = viewportHeight * 0.72f
        val funnelMouthRadius = cameraDotRadius + 16f * density
        val maxSpeed = 2400f * density
        val span = (stringRightX - stringLeftX).coerceAtLeast(1f)

        var i = sprinkles.size - 1
        while (i >= 0) {
            val s = sprinkles[i]
            s.ageSec += dt

            if (s.isSwipedAway) {
                s.swipeFadeSec += dt
                s.x += s.vx * dt
                s.y += s.vy * dt
                s.rotationDeg += s.angularVelocity * dt
                val progress = (s.swipeFadeSec / 0.34f).coerceIn(0f, 1f)
                s.alpha = 1f - progress
                s.scale = s.targetScale * (1f - progress * 0.38f)
                val outMargin = 140f * density
                if (progress >= 1f ||
                    s.x < -outMargin || s.x > viewportWidth + outMargin ||
                    s.y < -outMargin || s.y > viewportHeight + outMargin
                ) {
                    sprinkles.removeAt(i)
                }
                i--
                continue
            }

            // Pop-in scale easing
            s.scale += (s.targetScale - s.scale) * min(1f, dt * 11f)
            if (s.targetScale > 1.001f) {
                s.targetScale += (1f - s.targetScale) * min(1f, dt * 5f)
            }

            // Gravity force
            s.vx += axBase * dt
            s.vy += ayBase * dt

            // Upside-down camera-dot vortex funnel
            if (funnelStrength > 0.08f) {
                val dx = cameraDotX - s.x
                val dy = cameraDotY - s.y
                val dist = hypot(dx, dy).coerceAtLeast(1f)
                if (dist < funnelPullRadius) {
                    val norm = 1f - (dist / funnelPullRadius)
                    val pull = (620f + norm * norm * 3100f) * funnelStrength * density
                    val dirX = dx / dist
                    val dirY = dy / dist
                    // Gentle swirling tangent pulls particles gracefully like a drain vortex
                    val swirl = (260f * norm * (1f - norm * 0.65f)) * funnelStrength * density
                    s.vx += (dirX * pull - dirY * swirl) * dt
                    s.vy += (dirY * pull + dirX * swirl) * dt
                    s.angularVelocity += (220f + norm * 480f) * funnelStrength * dt

                    if (dist < funnelMouthRadius * 3.1f) {
                        s.isFunneling = true
                        val shrinkT = ((dist - funnelMouthRadius * 0.45f) / (funnelMouthRadius * 2.65f))
                            .coerceIn(0.12f, 1f)
                        s.targetScale = shrinkT
                    }

                    if (dist < funnelMouthRadius) {
                        funneledTotal++
                        emitterPulse = max(emitterPulse, 0.72f)
                        haptics.playFunnelDrain()
                        sprinkles.removeAt(i)
                        i--
                        continue
                    }
                }
            } else if (s.isFunneling) {
                s.isFunneling = false
                s.targetScale = 1f
            }

            s.vx *= airDrag
            s.vy *= airDrag
            s.angularVelocity *= (1f - 1.15f * dt).coerceAtLeast(0.8f)

            val speed = hypot(s.vx, s.vy)
            if (speed > maxSpeed) {
                val ratio = maxSpeed / speed
                s.vx *= ratio
                s.vy *= ratio
            }

            val prevY = s.y
            s.x += s.vx * dt
            s.y += s.vy * dt
            s.rotationDeg += s.angularVelocity * dt

            // Elastic bounce off the vibrating string
            if (collideWithString && s.ageSec > 0.16f && !s.isFunneling && s.x in stringLeftX..stringRightX) {
                val f = ((s.x - stringLeftX) / span).coerceIn(0f, 1f)
                val nodeIdx = (f * (STRING_NODE_COUNT - 1)).toInt().coerceIn(1, STRING_NODE_COUNT - 2)
                val node = stringNodes[nodeIdx]
                val wireY = stringBaseY + node.offsetY
                val hitR = s.baseRadius * s.scale * 0.86f
                val relVy = s.vy - node.velocityY

                val hitFromAbove = prevY <= wireY && s.y + hitR >= wireY && relVy > 0f
                val hitFromBelow = prevY >= wireY && s.y - hitR <= wireY && relVy < 0f
                if (hitFromAbove) {
                    s.y = wireY - hitR
                    val bounce = if (s.kind == SprinkleKind.ALBUM_COVER) 0.56f else 0.62f
                    s.vy = -abs(relVy) * bounce + node.velocityY * 1.15f
                    node.velocityY += (relVy * 0.16f * s.mass).coerceIn(-620f * density, 620f * density)
                    s.angularVelocity += (s.vx * 0.25f)
                } else if (hitFromBelow) {
                    s.y = wireY + hitR
                    val bounce = if (s.kind == SprinkleKind.ALBUM_COVER) 0.56f else 0.62f
                    s.vy = abs(relVy) * bounce + node.velocityY * 1.15f
                    node.velocityY += (relVy * 0.16f * s.mass).coerceIn(-620f * density, 620f * density)
                }
            }

            // Viewport wall collisions
            val r = (s.baseRadius * s.scale).coerceAtLeast(3f * density)
            val restitution = when (s.kind) {
                SprinkleKind.ALBUM_COVER -> 0.52f
                SprinkleKind.LETTER -> 0.56f
                else -> 0.60f
            }
            val floorFriction = 0.88f

            if (s.x < r) {
                s.x = r
                s.vx = abs(s.vx) * restitution
                s.angularVelocity += s.vy * 0.08f
            } else if (s.x > viewportWidth - r) {
                s.x = viewportWidth - r
                s.vx = -abs(s.vx) * restitution
                s.angularVelocity -= s.vy * 0.08f
            }

            val topFloor = if (s.isFunneling) 0f else r
            if (s.y < topFloor && !s.isFunneling) {
                if (s.ageSec > 0.25f) {
                    s.y = topFloor
                    s.vy = abs(s.vy) * restitution
                    s.vx *= floorFriction
                }
            } else if (s.y > viewportHeight - r) {
                s.y = viewportHeight - r
                s.vy = -abs(s.vy) * restitution
                s.vx *= floorFriction
                s.angularVelocity *= 0.84f
                if (abs(s.vy) < 18f * density) s.vy = 0f
            }

            i--
        }
    }

    private fun stepCollisionsLocked() {
        val count = sprinkles.size
        if (count < 2) return
        val restitution = 0.34f
        for (i in 0 until count) {
            val a = sprinkles[i]
            if (a.isSwipedAway || a.isFunneling) continue
            val ra = a.baseRadius * a.scale * 0.88f
            for (j in i + 1 until count) {
                val b = sprinkles[j]
                if (b.isSwipedAway || b.isFunneling) continue
                val rb = b.baseRadius * b.scale * 0.88f
                val minDist = ra + rb
                val dx = b.x - a.x
                if (abs(dx) >= minDist) continue
                val dy = b.y - a.y
                if (abs(dy) >= minDist) continue
                val distSq = dx * dx + dy * dy
                if (distSq >= minDist * minDist || distSq < 0.0001f) continue

                val dist = kotlin.math.sqrt(distSq)
                val nx = dx / dist
                val ny = dy / dist
                val overlap = minDist - dist
                val invMassA = 1f / a.mass
                val invMassB = 1f / b.mass
                val invMassSum = invMassA + invMassB

                val sep = overlap * 0.72f / invMassSum
                a.x -= nx * sep * invMassA
                a.y -= ny * sep * invMassA
                b.x += nx * sep * invMassB
                b.y += ny * sep * invMassB

                val rvx = b.vx - a.vx
                val rvy = b.vy - a.vy
                val velAlongNormal = rvx * nx + rvy * ny
                if (velAlongNormal < 0f) {
                    val impulse = -(1f + restitution) * velAlongNormal / invMassSum
                    a.vx -= impulse * nx * invMassA
                    a.vy -= impulse * ny * invMassA
                    b.vx += impulse * nx * invMassB
                    b.vy += impulse * ny * invMassB
                }
            }
        }
    }

    private fun stepEffectsLocked(dt: Float) {
        var i = swipeTrail.size - 1
        while (i >= 0) {
            val p = swipeTrail[i]
            p.life -= dt * 4.2f
            if (p.life <= 0f) swipeTrail.removeAt(i)
            i--
        }

        i = burstRings.size - 1
        while (i >= 0) {
            val ring = burstRings[i]
            ring.radius += (ring.maxRadius - ring.radius) * min(1f, dt * 8.5f)
            ring.alpha -= dt * 2.4f
            if (ring.alpha <= 0.01f) burstRings.removeAt(i)
            i--
        }
    }

    private fun nearestStringNodeLocked(x: Float): Int {
        val f = ((x - stringLeftX) / (stringRightX - stringLeftX).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return (f * (STRING_NODE_COUNT - 1)).toInt().coerceIn(1, STRING_NODE_COUNT - 2)
    }

    private fun applyStringGrabLocked(centerIdx: Int, pullY: Float) {
        for (i in 1 until STRING_NODE_COUNT - 1) {
            val t = if (i <= centerIdx) {
                i.toFloat() / centerIdx.toFloat()
            } else {
                (STRING_NODE_COUNT - 1 - i).toFloat() / (STRING_NODE_COUNT - 1 - centerIdx).toFloat()
            }
            val smooth = sin(t * PI.toFloat() * 0.5f)
            stringNodes[i].offsetY = pullY * smooth
            stringNodes[i].velocityY = 0f
        }
    }

    private fun releaseGrabbedStringLocked(snapBonus: Float) {
        val idx = grabbedNodeIndex
        grabbedNodeIndex = -1
        if (idx !in 1 until STRING_NODE_COUNT - 1) return

        val pull = stringNodes[idx].offsetY
        val intensity = (abs(pull) / (96f * density)).coerceIn(0.25f, 1.4f) * snapBonus
        val snapSign = if (pull >= 0f) -1f else 1f
        pluckNodeLocked(idx, snapSign * (860f + intensity * 1040f) * density)

        val x = stringLeftX + stringNodes[idx].fraction * (stringRightX - stringLeftX)
        val y = stringBaseY + pull
        emitFromPointLocked(x, y, count = (4 + (intensity * 6).toInt()).coerceAtMost(12), energy = intensity, biasY = snapSign)
        emitFromCameraDotLocked(count = (3 + (intensity * 5).toInt()).coerceAtMost(10), energy = intensity)
        haptics.playStringPluck(intensity)
    }

    private fun pluckNodeLocked(centerIdx: Int, velocityImpulse: Float) {
        for (i in 1 until STRING_NODE_COUNT - 1) {
            val dist = abs(i - centerIdx).toFloat() / (STRING_NODE_COUNT * 0.36f)
            if (dist < 1f) {
                val weight = cos(dist * PI.toFloat() * 0.5f)
                stringNodes[i].velocityY += velocityImpulse * weight
            }
        }
    }

    private fun trimSwipeTrailLocked() {
        while (swipeTrail.size > MAX_TRAIL_POINTS) {
            swipeTrail.removeAt(0)
        }
    }

    private fun distanceToSegment(
        px: Float,
        py: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq < 0.001f) return hypot(px - x1, py - y1)
        val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = x1 + t * dx
        val projY = y1 + t * dy
        return hypot(px - projX, py - projY)
    }

    companion object {
        const val STRING_NODE_COUNT = 32
        private const val MAX_DECORATIVE_SPRINKLES = 132
        private const val MAX_LETTER_SPRINKLES = 34
        private const val MAX_TRAIL_POINTS = 32
    }
}
