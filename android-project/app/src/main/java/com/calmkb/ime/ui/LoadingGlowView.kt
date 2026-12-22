package com.calmkb.ime.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight dark-glass ambient glow with soft flowing teal, blue, and purple pools.
 * Used only on MainActivity's initial loading overlay while startup state loads.
 * Stops animating immediately when stop() is called so zero CPU is used afterward.
 */
class LoadingGlowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var running = true
    private var phase = 0f
    private var lastFrameMs = System.currentTimeMillis()

    private val tealColor = Color.argb(115, 45, 212, 191)
    private val blueColor = Color.argb(105, 59, 130, 246)
    private val purpleColor = Color.argb(95, 168, 85, 247)

    fun stop() {
        running = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val now = System.currentTimeMillis()
        val dt = ((now - lastFrameMs).coerceIn(1L, 64L)) / 1000f
        lastFrameMs = now
        phase += dt * 1.4f

        val radius = maxOf(w, h) * 0.44f
        val cx = w * 0.5f
        val cy = h * 0.5f
        val drift = minOf(w, h) * 0.14f

        drawBlob(canvas, cx + sin(phase) * drift, cy - cos(phase * 0.8f) * drift, radius, tealColor)
        drawBlob(canvas, cx - cos(phase * 0.9f) * drift, cy + sin(phase * 0.7f) * drift, radius * 0.95f, blueColor)
        drawBlob(canvas, cx + sin(phase * 0.6f + 1.8f) * drift * 0.9f, cy + cos(phase * 0.85f) * drift, radius * 0.9f, purpleColor)

        if (running && visibility == VISIBLE) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawBlob(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int) {
        glowPaint.shader = RadialGradient(
            x,
            y,
            radius,
            color,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, radius, glowPaint)
    }
}
