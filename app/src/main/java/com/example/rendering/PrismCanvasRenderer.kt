package com.example.rendering

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.physics.Sprinkle
import com.example.physics.SprinkleKind
import com.example.physics.SprinklePhysicsEngine
import com.example.ui.theme.PrismPalettes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class PrismCanvasRenderer(context: Context) {

    private val displayTypeface: Typeface =
        Typeface.create(
            ResourcesCompat.getFont(context, R.font.space_grotesk) ?: Typeface.SANS_SERIF,
            Typeface.BOLD,
        )

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val auroraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val letterBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xD80D1124.toInt()
    }
    private val letterTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF7F8FF.toInt()
        textAlign = Paint.Align.CENTER
        typeface = displayTypeface
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val stringPath = Path()
    private val sparkPath = Path()
    private val clipPath = Path()
    private val rectF = RectF()
    private val srcRect = Rect()
    private val shaderMatrix = Matrix()

    private val capsuleShaders: Array<LinearGradient> = Array(PrismPalettes.sprinklePairs.size) { i ->
        LinearGradient(
            -24f, -10f, 24f, 10f,
            PrismPalettes.sprinklePairs[i],
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private val sweepShader = SweepGradient(
        0f,
        0f,
        PrismPalettes.stringSpectrum,
        floatArrayOf(0f, 0.16f, 0.34f, 0.52f, 0.70f, 0.86f, 1f),
    )

    private var cachedBgHeight = -1f
    private var cachedStringWidth = -1f
    private var stringShader: LinearGradient? = null

    fun draw(
        canvas: Canvas,
        engine: SprinklePhysicsEngine,
        showBackground: Boolean,
        showString: Boolean,
    ) {
        engine.withReadLock { state ->
            val w = canvas.width.toFloat()
            val h = canvas.height.toFloat()
            val d = state.density
            val t = state.elapsedTimeSec

            if (showBackground) {
                drawBackdrop(canvas, w, h, state, t)
            }

            drawCameraDotAperture(canvas, state, d, t, isOverlay = !showBackground)
            drawBurstRings(canvas, state)

            if (showString) {
                drawElasticString(canvas, state, d, t)
            }

            // Draw smaller sprinkles first, letters next, and big hero album cover on top
            val list = state.sprinkles
            for (i in 0 until list.size) {
                val s = list[i]
                if (s.kind != SprinkleKind.ALBUM_COVER && s.kind != SprinkleKind.LETTER) {
                    drawDecorativeSprinkle(canvas, s, d, t)
                }
            }
            for (i in 0 until list.size) {
                val s = list[i]
                if (s.kind == SprinkleKind.LETTER) {
                    drawLetterSprinkle(canvas, s, d, t)
                }
            }
            for (i in 0 until list.size) {
                val s = list[i]
                if (s.kind == SprinkleKind.ALBUM_COVER) {
                    drawAlbumCoverSprinkle(canvas, s, state.albumArtBitmap, state.activeTrackInitial, d, t)
                }
            }

            drawSwipeTrail(canvas, state, d, t)
        }
    }

    private fun drawBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        state: SprinklePhysicsEngine,
        t: Float,
    ) {
        if (cachedBgHeight != h) {
            cachedBgHeight = h
            bgPaint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(PrismPalettes.BG_TOP, PrismPalettes.BG_MID, PrismPalettes.BG_BOTTOM),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Reactive aurora behind elastic string
        val bloomBoost = (state.audioGlow * 0.65f + state.stringEnergy * 0.42f).coerceIn(0f, 1.15f)
        val centerAlpha = (28 + bloomBoost * 54).toInt().coerceIn(22, 92)
        val driftX = sin(t * 0.45f) * w * 0.08f
        val radius = (w * (0.62f + bloomBoost * 0.16f)).coerceAtLeast(100f)
        auroraPaint.shader = RadialGradient(
            w * 0.5f + driftX,
            state.stringBaseY,
            radius,
            intArrayOf(
                Color.argb(centerAlpha, 129, 140, 248),
                Color.argb((centerAlpha * 0.52f).toInt(), 168, 85, 247),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, state.stringBaseY - radius, w, state.stringBaseY + radius, auroraPaint)

        // Subtle atmospheric dot-emitter halo near top cutout
        val dotBoost = (state.emitterPulse * 0.7f + state.funnelStrength * 0.85f).coerceIn(0f, 1.25f)
        val dotAlpha = (26 + dotBoost * 68).toInt().coerceIn(20, 110)
        val dotGlowR = (130f + dotBoost * 95f) * state.density
        auroraPaint.shader = RadialGradient(
            state.cameraDotX,
            state.cameraDotY,
            dotGlowR,
            intArrayOf(
                Color.argb(dotAlpha, 56, 189, 248),
                Color.argb((dotAlpha * 0.42f).toInt(), 236, 72, 153),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(state.cameraDotX, state.cameraDotY, dotGlowR, auroraPaint)
    }

    private fun drawCameraDotAperture(
        canvas: Canvas,
        state: SprinklePhysicsEngine,
        d: Float,
        t: Float,
        isOverlay: Boolean,
    ) {
        val cx = state.cameraDotX
        val cy = state.cameraDotY
        val baseR = state.cameraDotRadius
        val pulse = state.emitterPulse
        val funnel = state.funnelStrength

        if (isOverlay && pulse < 0.05f && funnel < 0.05f) return

        canvas.save()
        canvas.translate(cx, cy)

        // Swirling funnel vortex arcs when turned upside down
        if (funnel > 0.04f) {
            val vortexAlpha = (funnel * 210f).toInt().coerceIn(0, 220)
            shaderMatrix.setRotate(-t * 210f)
            sweepShader.setLocalMatrix(shaderMatrix)
            strokePaint.shader = sweepShader

            for (ringIdx in 1..3) {
                val expand = ((t * 1.4f + ringIdx * 0.33f) % 1f)
                val r = baseR + (1f - expand) * 96f * d * funnel
                strokePaint.alpha = (vortexAlpha * sin(expand * PI.toFloat())).toInt().coerceIn(0, 220)
                strokePaint.strokeWidth = (2.8f - ringIdx * 0.5f) * d
                val sweepDeg = 135f
                val startDeg = ringIdx * 115f - t * (190f + ringIdx * 45f)
                rectF.set(-r, -r, r, r)
                canvas.drawArc(rectF, startDeg, sweepDeg, false, strokePaint)
            }

            // Funnel pull guide rays
            strokePaint.shader = null
            for (k in 0 until 6) {
                val angle = (k * 60f + t * 110f) * (PI.toFloat() / 180f)
                val inner = baseR + 6f * d
                val outer = baseR + (38f + funnel * 44f) * d
                strokePaint.color = Color.argb((funnel * 95f).toInt(), 125, 211, 252)
                strokePaint.strokeWidth = 1.6f * d
                canvas.drawLine(
                    cos(angle) * inner,
                    sin(angle) * inner,
                    cos(angle) * outer,
                    sin(angle) * outer,
                    strokePaint,
                )
            }
        }

        // Optical dark lens core (blends natively beneath hardware punch-hole, visible when none exists)
        if (!isOverlay) {
            fillPaint.shader = null
            fillPaint.color = 0xFF03040A.toInt()
            fillPaint.alpha = 235
            canvas.drawCircle(0f, 0f, baseR * 0.86f, fillPaint)
        }

        // Iridescent rim hugging the camera dot
        val rimRadius = baseR + pulse * 4.5f * d
        shaderMatrix.setRotate(t * (75f + pulse * 180f + funnel * 240f))
        sweepShader.setLocalMatrix(shaderMatrix)
        strokePaint.shader = sweepShader
        strokePaint.strokeWidth = (1.9f + pulse * 2.2f + funnel * 1.8f) * d
        strokePaint.alpha = (118 + pulse * 135f + funnel * 120f).toInt().coerceIn(90, 255)
        canvas.drawCircle(0f, 0f, rimRadius, strokePaint)

        // Subtle soft halo around aperture when bursting
        if (pulse > 0.05f) {
            glowPaint.shader = null
            glowPaint.color = 0xFF38BDF8.toInt()
            glowPaint.alpha = (pulse * 64f).toInt().coerceIn(0, 90)
            canvas.drawCircle(0f, 0f, rimRadius + 10f * d * pulse, glowPaint)
        }

        strokePaint.shader = null
        canvas.restore()
    }

    private fun drawElasticString(
        canvas: Canvas,
        state: SprinklePhysicsEngine,
        d: Float,
        t: Float,
    ) {
        val leftX = state.stringLeftX
        val rightX = state.stringRightX
        val span = (rightX - leftX).coerceAtLeast(1f)
        val baseY = state.stringBaseY
        val nodes = state.stringNodes

        stringPath.reset()
        stringPath.moveTo(leftX, baseY + nodes[0].offsetY)
        for (i in 1 until nodes.size - 1) {
            val x1 = leftX + nodes[i].fraction * span
            val y1 = baseY + nodes[i].offsetY
            val x2 = leftX + nodes[i + 1].fraction * span
            val y2 = baseY + nodes[i + 1].offsetY
            stringPath.quadTo(x1, y1, (x1 + x2) * 0.5f, (y1 + y2) * 0.5f)
        }
        stringPath.lineTo(rightX, baseY + nodes[nodes.size - 1].offsetY)

        if (cachedStringWidth != span || stringShader == null) {
            cachedStringWidth = span
            stringShader = LinearGradient(
                0f, 0f, span, 0f,
                PrismPalettes.stringSpectrum,
                null,
                Shader.TileMode.MIRROR,
            )
        }
        val activeShader = stringShader ?: return
        val phaseShift = (t * (135f + state.audioGlow * 220f)) % span
        shaderMatrix.setTranslate(leftX - phaseShift, 0f)
        activeShader.setLocalMatrix(shaderMatrix)

        val energyBoost = (state.stringEnergy * 0.8f + state.audioGlow * 0.9f).coerceIn(0f, 1.4f)

        // Wide diffused prismatic aura
        strokePaint.shader = activeShader
        strokePaint.strokeWidth = (22f + energyBoost * 16f) * d
        strokePaint.alpha = (38 + energyBoost * 42f).toInt().coerceIn(30, 96)
        canvas.drawPath(stringPath, strokePaint)

        // Mid chromatic ribbon glow
        strokePaint.strokeWidth = (10f + energyBoost * 6f) * d
        strokePaint.alpha = (108 + energyBoost * 75f).toInt().coerceIn(95, 200)
        canvas.drawPath(stringPath, strokePaint)

        // Crisp luminous gradient core
        strokePaint.strokeWidth = (4.1f + energyBoost * 1.8f) * d
        strokePaint.alpha = 255
        canvas.drawPath(stringPath, strokePaint)

        // Hairline white-cyan specular filament
        strokePaint.shader = null
        strokePaint.color = 0xFFF8FAFF.toInt()
        strokePaint.strokeWidth = (1.5f + energyBoost * 0.65f) * d
        strokePaint.alpha = (210 + energyBoost * 45f).toInt().coerceIn(190, 255)
        canvas.drawPath(stringPath, strokePaint)

        // Glowing edge anchors
        fillPaint.shader = null
        fillPaint.color = 0xFF60A5FA.toInt()
        fillPaint.alpha = 215
        canvas.drawCircle(leftX, baseY, 4.5f * d, fillPaint)
        fillPaint.color = 0xFFEC4899.toInt()
        canvas.drawCircle(rightX, baseY, 4.5f * d, fillPaint)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(leftX, baseY, 2.1f * d, fillPaint)
        canvas.drawCircle(rightX, baseY, 2.1f * d, fillPaint)
    }

    private fun drawDecorativeSprinkle(
        canvas: Canvas,
        s: Sprinkle,
        d: Float,
        t: Float,
    ) {
        val alphaInt = (s.alpha * 255f).toInt().coerceIn(0, 255)
        if (alphaInt <= 2 || s.scale <= 0.05f) return

        val pIdx = s.paletteIndex % capsuleShaders.size
        val shader = capsuleShaders[pIdx]
        shaderMatrix.setRotate((s.gradientPhase * 360f + t * 38f) % 360f)
        shader.setLocalMatrix(shaderMatrix)

        canvas.save()
        canvas.translate(s.x, s.y)
        canvas.rotate(s.rotationDeg)
        canvas.scale(s.scale, s.scale)

        when (s.kind) {
            SprinkleKind.CAPSULE -> {
                val hl = s.halfLength
                val ht = s.halfThickness
                // Soft ambient glow
                glowPaint.shader = null
                glowPaint.color = PrismPalettes.glowColors[pIdx]
                glowPaint.alpha = (alphaInt * 0.28f).toInt()
                rectF.set(-hl - 2.6f * d, -ht - 2.6f * d, hl + 2.6f * d, ht + 2.6f * d)
                canvas.drawRoundRect(rectF, ht + 2.6f * d, ht + 2.6f * d, glowPaint)

                // Vibrant glossy Gemini capsule body
                fillPaint.shader = shader
                fillPaint.alpha = alphaInt
                rectF.set(-hl, -ht, hl, ht)
                canvas.drawRoundRect(rectF, ht, ht, fillPaint)

                // Crisp specular glass streak along top bevel
                sheenPaint.alpha = (alphaInt * 0.56f).toInt()
                val sheenLen = hl * 0.56f
                val sheenH = ht * 0.28f
                rectF.set(-sheenLen, -ht * 0.64f, sheenLen, -ht * 0.64f + sheenH * 2f)
                canvas.drawRoundRect(rectF, sheenH, sheenH, sheenPaint)
            }

            SprinkleKind.SPARK -> {
                val r = s.baseRadius
                val inner = r * 0.30f
                sparkPath.reset()
                sparkPath.moveTo(0f, -r)
                sparkPath.quadTo(inner * 0.45f, -inner * 0.45f, r, 0f)
                sparkPath.quadTo(inner * 0.45f, inner * 0.45f, 0f, r)
                sparkPath.quadTo(-inner * 0.45f, inner * 0.45f, -r, 0f)
                sparkPath.quadTo(-inner * 0.45f, -inner * 0.45f, 0f, -r)
                sparkPath.close()

                glowPaint.shader = null
                glowPaint.color = PrismPalettes.glowColors[pIdx]
                glowPaint.alpha = (alphaInt * 0.35f).toInt()
                canvas.drawCircle(0f, 0f, r * 0.82f, glowPaint)

                fillPaint.shader = shader
                fillPaint.alpha = alphaInt
                canvas.drawPath(sparkPath, fillPaint)

                sheenPaint.alpha = (alphaInt * 0.85f).toInt()
                canvas.drawCircle(0f, 0f, r * 0.22f, sheenPaint)
            }

            SprinkleKind.BEAD -> {
                val r = s.baseRadius
                glowPaint.shader = null
                glowPaint.color = PrismPalettes.glowColors[pIdx]
                glowPaint.alpha = (alphaInt * 0.34f).toInt()
                canvas.drawCircle(0f, 0f, r * 1.45f, glowPaint)

                fillPaint.shader = shader
                fillPaint.alpha = alphaInt
                canvas.drawCircle(0f, 0f, r, fillPaint)

                sheenPaint.alpha = (alphaInt * 0.68f).toInt()
                canvas.drawCircle(-r * 0.30f, -r * 0.30f, r * 0.28f, sheenPaint)
            }

            else -> Unit
        }

        fillPaint.shader = null
        canvas.restore()
    }

    private fun drawLetterSprinkle(
        canvas: Canvas,
        s: Sprinkle,
        d: Float,
        t: Float,
    ) {
        val letter = s.letter?.toString() ?: return
        val alphaInt = (s.alpha * 255f).toInt().coerceIn(0, 255)
        if (alphaInt <= 2 || s.scale <= 0.05f) return

        val pIdx = s.paletteIndex % capsuleShaders.size
        val shader = capsuleShaders[pIdx]
        shaderMatrix.setRotate((s.gradientPhase * 360f + t * 50f) % 360f)
        shader.setLocalMatrix(shaderMatrix)

        val r = s.baseRadius
        val corner = r * 0.56f

        canvas.save()
        canvas.translate(s.x, s.y)
        canvas.rotate(s.rotationDeg)
        canvas.scale(s.scale, s.scale)

        // Outer neon halo
        glowPaint.shader = null
        glowPaint.color = PrismPalettes.glowColors[pIdx]
        glowPaint.alpha = (alphaInt * 0.34f).toInt()
        rectF.set(-r - 3f * d, -r - 3f * d, r + 3f * d, r + 3f * d)
        canvas.drawRoundRect(rectF, corner + 3f * d, corner + 3f * d, glowPaint)

        // Deep frosted glass pill core
        letterBgPaint.alpha = (alphaInt * 0.88f).toInt()
        rectF.set(-r, -r, r, r)
        canvas.drawRoundRect(rectF, corner, corner, letterBgPaint)

        // Delicate translucent gradient wash inside pill
        fillPaint.shader = shader
        fillPaint.alpha = (alphaInt * 0.28f).toInt()
        canvas.drawRoundRect(rectF, corner, corner, fillPaint)
        fillPaint.shader = null

        // Crisp iridescent rim
        strokePaint.shader = shader
        strokePaint.strokeWidth = 2.4f * d
        strokePaint.alpha = alphaInt
        canvas.drawRoundRect(rectF, corner, corner, strokePaint)
        strokePaint.shader = null

        // Specular top bevel glint
        sheenPaint.alpha = (alphaInt * 0.30f).toInt()
        rectF.set(-r * 0.56f, -r * 0.76f, r * 0.56f, -r * 0.54f)
        canvas.drawRoundRect(rectF, r * 0.11f, r * 0.11f, sheenPaint)

        // Bold geometric Space Grotesk letter
        letterTextPaint.textSize = r * 1.18f
        letterTextPaint.alpha = alphaInt
        val baseline = -(letterTextPaint.descent() + letterTextPaint.ascent()) * 0.5f
        canvas.drawText(letter, 0f, baseline, letterTextPaint)

        canvas.restore()
    }

    private fun drawAlbumCoverSprinkle(
        canvas: Canvas,
        s: Sprinkle,
        bitmap: Bitmap?,
        initial: Char?,
        d: Float,
        t: Float,
    ) {
        val alphaInt = (s.alpha * 255f).toInt().coerceIn(0, 255)
        if (alphaInt <= 2 || s.scale <= 0.05f) return

        val r = s.baseRadius
        val corner = r * 0.36f

        canvas.save()
        canvas.translate(s.x, s.y)
        canvas.rotate(s.rotationDeg)
        canvas.scale(s.scale, s.scale)

        // Wide iridescent glow cradling the hero album tile
        shaderMatrix.setRotate(t * 68f)
        sweepShader.setLocalMatrix(shaderMatrix)
        strokePaint.shader = sweepShader
        strokePaint.strokeWidth = 10f * d
        strokePaint.alpha = (alphaInt * 0.34f).toInt()
        rectF.set(-r - 2f * d, -r - 2f * d, r + 2f * d, r + 2f * d)
        canvas.drawRoundRect(rectF, corner + 2f * d, corner + 2f * d, strokePaint)

        // Clipped artwork interior
        rectF.set(-r, -r, r, r)
        clipPath.reset()
        clipPath.addRoundRect(rectF, corner, corner, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)
        if (bitmap != null && !bitmap.isRecycled) {
            val bw = bitmap.width
            val bh = bitmap.height
            val side = minOf(bw, bh)
            val left = (bw - side) / 2
            val top = (bh - side) / 2
            srcRect.set(left, top, left + side, top + side)
            bitmapPaint.alpha = alphaInt
            canvas.drawBitmap(bitmap, srcRect, rectF, bitmapPaint)
        } else {
            val shader = capsuleShaders[s.paletteIndex % capsuleShaders.size]
            fillPaint.shader = shader
            fillPaint.alpha = alphaInt
            canvas.drawRect(rectF, fillPaint)
            fillPaint.shader = null
            if (initial != null) {
                letterTextPaint.textSize = r * 0.9f
                letterTextPaint.alpha = alphaInt
                val baseline = -(letterTextPaint.descent() + letterTextPaint.ascent()) * 0.5f
                canvas.drawText(initial.toString(), 0f, baseline, letterTextPaint)
            }
        }

        // Subtle glass top highlight sheen
        sheenPaint.shader = LinearGradient(
            -r, -r, r * 0.25f, r * 0.35f,
            intArrayOf(
                Color.argb((alphaInt * 0.36f).toInt(), 255, 255, 255),
                Color.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(-r, -r, r, r * 0.35f, sheenPaint)
        sheenPaint.shader = null
        canvas.restore()

        // Crisp rotating iridescent prism rim
        strokePaint.shader = sweepShader
        strokePaint.strokeWidth = 3.4f * d
        strokePaint.alpha = alphaInt
        canvas.drawRoundRect(rectF, corner, corner, strokePaint)
        strokePaint.shader = null

        canvas.restore()
    }

    private fun drawSwipeTrail(
        canvas: Canvas,
        state: SprinklePhysicsEngine,
        d: Float,
        t: Float,
    ) {
        val pts = state.swipeTrail
        if (pts.size < 2) return

        val last = pts[pts.size - 1]
        val first = pts[0]
        strokePaint.shader = LinearGradient(
            first.x, first.y, last.x, last.y,
            PrismPalettes.stringSpectrum,
            null,
            Shader.TileMode.CLAMP,
        )
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val progress = i.toFloat() / pts.size.toFloat()
            val life = b.life.coerceIn(0f, 1f)
            strokePaint.strokeWidth = (2f + progress * 10f) * life * d
            strokePaint.alpha = (progress * life * 175f).toInt().coerceIn(0, 210)
            canvas.drawLine(a.x, a.y, b.x, b.y, strokePaint)
        }

        // Crisp starlight glint at swipe tip
        if (last.life > 0.35f) {
            val pulse = 1f + sin(t * 25f) * 0.12f
            sheenPaint.alpha = (last.life * 190f).toInt().coerceIn(0, 220)
            canvas.drawCircle(last.x, last.y, 4.2f * last.life * pulse * d, sheenPaint)
        }
        strokePaint.shader = null
    }

    private fun drawBurstRings(canvas: Canvas, state: SprinklePhysicsEngine) {
        val rings = state.burstRings
        if (rings.isEmpty()) return
        for (i in 0 until rings.size) {
            val ring = rings[i]
            val color = PrismPalettes.glowColors[ring.paletteIndex % PrismPalettes.glowColors.size]
            strokePaint.shader = null
            strokePaint.color = color
            strokePaint.alpha = (ring.alpha * 255f).toInt().coerceIn(0, 255)
            strokePaint.strokeWidth = ring.strokeWidth * ring.alpha.coerceAtLeast(0.25f)
            canvas.drawCircle(ring.x, ring.y, ring.radius, strokePaint)
        }
    }
}
