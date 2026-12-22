package com.calmkb.ime.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.TypedValue
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/**
 * Lightweight, non-interactive edge ribbon glow rendered around all four edges of the
 * keyboard during offline voice recording.
 *
 * - Soft overlapping translucent waves in blue, green, pink, purple, and teal.
 * - Continuously drifts and swells with smoothed microphone RMS amplitude.
 * - Fades in on start, calms down during "Finishing...", and fades out to zero CPU usage on idle.
 * - Strictly confined to the outer edge band so it never covers key letters or blocks touches.
 */
class EdgeLightRibbonView(context: Context) : View(context) {

    enum class Mode {
        OFF,
        LISTENING,
        FINISHING
    }

    private var mode: Mode = Mode.OFF
    private var alphaFactor = 0f
    private var targetAlpha = 0f
    private var energy = 0.25f
    private var targetEnergy = 0.25f
    private var phase = 0f
    private var lastFrameMs = 0L

    private val path = Path()
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val colors = intArrayOf(
        Color.parseColor("#3B82F6"), // blue
        Color.parseColor("#22C55E"), // green
        Color.parseColor("#EC4899"), // pink
        Color.parseColor("#A855F7"), // purple
        Color.parseColor("#14B8A6")  // teal
    )

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setMode(newMode: Mode) {
        if (mode == newMode) return
        mode = newMode
        targetAlpha = when (newMode) {
            Mode.OFF -> 0f
            Mode.LISTENING -> 1f
            Mode.FINISHING -> 0.55f
        }
        if (newMode == Mode.FINISHING) {
            targetEnergy = 0.16f
        } else if (newMode == Mode.OFF) {
            targetEnergy = 0.0f
        }
        lastFrameMs = System.currentTimeMillis()
        postInvalidateOnAnimation()
    }

    fun setVoiceVolume(level: Float) {
        if (mode == Mode.LISTENING) {
            targetEnergy = level.coerceIn(0.18f, 1.0f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.currentTimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 64L)) / 1000f
        lastFrameMs = now

        alphaFactor += (targetAlpha - alphaFactor) * (dt * 4.5f).coerceAtMost(1f)
        energy += (targetEnergy - energy) * (dt * 6.5f).coerceAtMost(1f)

        if (alphaFactor < 0.01f && mode == Mode.OFF) {
            alphaFactor = 0f
            return
        }

        val speed = if (mode == Mode.FINISHING) 1.3f else 2.6f + energy * 1.6f
        phase += dt * speed

        val w = width.toFloat()
        val h = height.toFloat()
        val baseStroke = dp(4.5f)
        val maxAmp = dp(3.5f) + energy * dp(5.5f)

        // Draw 5 lightweight overlapping flowing waves hugging all 4 outer edges
        for (i in colors.indices) {
            val offset = i * (PI.toFloat() * 2f / colors.size)
            val baseAlpha = (85 + i * 10) * alphaFactor
            strokePaint.color = colors[i]
            strokePaint.alpha = baseAlpha.toInt().coerceIn(0, 180)
            strokePaint.strokeWidth = baseStroke + (i % 2) * dp(1.5f)

            drawEdgeWave(canvas, w, h, maxAmp * (0.65f + (i % 3) * 0.16f), phase + offset)
        }

        if (mode != Mode.OFF || alphaFactor > 0.01f) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawEdgeWave(canvas: Canvas, w: Float, h: Float, amp: Float, p: Float) {
        val inset = dp(2f)
        val segs = 12

        // Top edge
        path.reset()
        for (s in 0..segs) {
            val t = s.toFloat() / segs
            val x = t * w
            val y = inset + (sin(t * PI * 3.0 + p).toFloat() * 0.5f + 0.5f) * amp
            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, strokePaint)

        // Bottom edge
        path.reset()
        for (s in 0..segs) {
            val t = s.toFloat() / segs
            val x = t * w
            val y = h - inset - (sin(t * PI * 3.0 - p * 0.9).toFloat() * 0.5f + 0.5f) * amp
            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, strokePaint)

        // Left edge
        path.reset()
        for (s in 0..8) {
            val t = s.toFloat() / 8
            val x = inset + (sin(t * PI * 2.5 + p * 1.1).toFloat() * 0.5f + 0.5f) * amp
            val y = t * h
            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, strokePaint)

        // Right edge
        path.reset()
        for (s in 0..8) {
            val t = s.toFloat() / 8
            val x = w - inset - (sin(t * PI * 2.5 - p * 1.05).toFloat() * 0.5f + 0.5f) * amp
            val y = t * h
            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, strokePaint)
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
}
