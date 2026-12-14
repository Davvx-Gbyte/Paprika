package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.view.Choreographer
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.WindowInsets
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.core.PrismRuntimeStore
import com.example.rendering.PrismCanvasRenderer
import com.example.ui.theme.PrismPalettes

@SuppressLint("ViewConstructor")
class SprinkleOverlayView(
    context: Context,
    private val onClearRequested: () -> Unit,
    private val onAllClearedNaturally: () -> Unit,
) : View(context), Choreographer.FrameCallback {

    private val renderer = PrismCanvasRenderer(context)
    private val density = resources.displayMetrics.density
    private val clearLabel = context.getString(R.string.overlay_clear_pill)

    private var velocityTracker: VelocityTracker? = null
    private var lastFrameNs: Long = 0L
    private var emptyElapsedSec: Float = 0f
    private var running: Boolean = false
    private var bottomInsetPx: Float = 28f * density
    private var downInsideClearPill = false

    private val pillRect = RectF()
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xD9101426.toInt()
    }
    private val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }
    private val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF5F7FF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = 14f * density
        typeface = Typeface.create(
            ResourcesCompat.getFont(context, R.font.space_grotesk) ?: Typeface.SANS_SERIF,
            Typeface.BOLD,
        )
    }

    init {
        isClickable = true
        isFocusable = false
        setBackgroundColor(Color.TRANSPARENT)
        setWillNotDraw(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        lastFrameNs = 0L
        emptyElapsedSec = 0f
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val nav = insets.getInsets(WindowInsets.Type.navigationBars())
            bottomInsetPx = nav.bottom.toFloat().coerceAtLeast(24f * density)
            val cutout = insets.displayCutout
            val topRect = cutout?.boundingRects?.minByOrNull { it.top }
            if (topRect != null && topRect.top < height.coerceAtLeast(600) * 0.25f) {
                PrismRuntimeStore.engine.updateCameraDot(
                    centerX = topRect.exactCenterX(),
                    centerY = topRect.exactCenterY(),
                    radius = (maxOf(topRect.width(), topRect.height()) * 0.5f),
                    fromHardwareCutout = true,
                )
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            bottomInsetPx = insets.systemWindowInsetBottom.toFloat().coerceAtLeast(24f * density)
            val cutout = insets.displayCutout
            val topRect = cutout?.boundingRects?.minByOrNull { it.top }
            if (topRect != null) {
                PrismRuntimeStore.engine.updateCameraDot(
                    centerX = topRect.exactCenterX(),
                    centerY = topRect.exactCenterY(),
                    radius = (maxOf(topRect.width(), topRect.height()) * 0.5f),
                    fromHardwareCutout = true,
                )
            }
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            PrismRuntimeStore.engine.updateViewport(w.toFloat(), h.toFloat(), density)
            updateClearPillBounds(w.toFloat(), h.toFloat())
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val dt = if (lastFrameNs == 0L) {
            0.016f
        } else {
            ((frameTimeNanos - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
        }
        lastFrameNs = frameTimeNanos

        val engine = PrismRuntimeStore.engine
        engine.applyAudioFrame(PrismRuntimeStore.audioFrame.value, dt)
        engine.step(dt, simulateString = false)

        if (!engine.hasVisibleSprinkles()) {
            emptyElapsedSec += dt
            if (emptyElapsedSec >= 0.35f) {
                running = false
                onAllClearedNaturally()
                return
            }
        } else {
            emptyElapsedSec = 0f
        }

        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderer.draw(
            canvas = canvas,
            engine = PrismRuntimeStore.engine,
            showBackground = false,
            showString = false,
        )
        drawClearPill(canvas)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downInsideClearPill = pillRect.contains(x, y)
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                if (!downInsideClearPill) {
                    PrismRuntimeStore.engine.onPointerDown(x, y, interactWithString = false)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                val vy = velocityTracker?.yVelocity ?: 0f
                if (!downInsideClearPill || !pillRect.contains(x, y)) {
                    downInsideClearPill = false
                    PrismRuntimeStore.engine.onPointerMove(x, y, vx, vy, interactWithString = false)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (downInsideClearPill && pillRect.contains(x, y)) {
                    downInsideClearPill = false
                    velocityTracker?.recycle()
                    velocityTracker = null
                    PrismRuntimeStore.engine.clearAll()
                    onClearRequested()
                    return true
                }
                downInsideClearPill = false
                PrismRuntimeStore.engine.onPointerUp()
                velocityTracker?.recycle()
                velocityTracker = null
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                downInsideClearPill = false
                PrismRuntimeStore.engine.onPointerUp()
                velocityTracker?.recycle()
                velocityTracker = null
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateClearPillBounds(w: Float, h: Float) {
        val textW = pillTextPaint.measureText(clearLabel)
        val pillW = (textW + 56f * density).coerceAtLeast(156f * density)
        val pillH = 48f * density
        val left = (w - pillW) * 0.5f
        val bottom = h - bottomInsetPx - 18f * density
        pillRect.set(left, bottom - pillH, left + pillW, bottom)
        pillBorderPaint.shader = LinearGradient(
            pillRect.left,
            pillRect.top,
            pillRect.right,
            pillRect.bottom,
            PrismPalettes.stringSpectrum,
            null,
            Shader.TileMode.CLAMP,
        )
    }

    private fun drawClearPill(canvas: Canvas) {
        if (pillRect.width() <= 0f) {
            updateClearPillBounds(width.toFloat(), height.toFloat())
        }
        val radius = pillRect.height() * 0.5f
        canvas.drawRoundRect(pillRect, radius, radius, pillBgPaint)
        canvas.drawRoundRect(pillRect, radius, radius, pillBorderPaint)
        val baseline = pillRect.centerY() - (pillTextPaint.descent() + pillTextPaint.ascent()) * 0.5f
        canvas.drawText(clearLabel, pillRect.centerX(), baseline, pillTextPaint)
    }
}
