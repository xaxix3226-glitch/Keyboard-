package com.calmkb.ime.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import com.calmkb.ime.data.KeyboardStyle
import com.calmkb.ime.data.KeyboardTheme

/**
 * Custom keyboard key view implementing the frosted glass material across all 8 PDF styles
 * and 10 PDF themes:
 * - Letter keys: semi-transparent frosted grey-white over background, large thin centered glyph,
 *   small bold symbol in top-right corner.
 * - Alt keys (Tab, Caps, Shift, Backspace, emoji, arrows, ?123): noticeably fainter.
 * - Enter key: wide solid theme-tinted pill (blue by default).
 * - Space key: long translucent glass bar.
 */
class KeyboardKeyView(
    context: Context,
    var primaryText: String,
    var secondarySymbol: String? = null,
    var isAltStyle: Boolean = false,
    var isAccentStyle: Boolean = false,
    var isActiveState: Boolean = false,
    var isPillShape: Boolean = false,
    var keyboardStyle: KeyboardStyle = KeyboardStyle.FROST_GLASS,
    var keyboardTheme: KeyboardTheme = KeyboardTheme.MIDNIGHT_TEAL
) : View(context) {

    private val rect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    }
    private val secondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }

    var isKeyPressed: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isKeyDisabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var fontScaleFactor: Float = 1f
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    fun updateLabel(text: String, active: Boolean = isActiveState) {
        primaryText = text
        isActiveState = active
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val (padX, padY) = when (keyboardStyle) {
            KeyboardStyle.ONE_PANE -> 0.5f to 0.5f
            KeyboardStyle.FLOATING -> 3.5f to 4f
            KeyboardStyle.BUBBLE -> 3f to 3.5f
            else -> 2f to 2.5f
        }
        rect.set(dp(padX), dp(padY), width - dp(padX), height - dp(padY))

        val radius = when {
            isPillShape || keyboardStyle == KeyboardStyle.PILL -> rect.height() / 2f
            keyboardStyle == KeyboardStyle.BUBBLE -> rect.height() / 2f
            keyboardStyle == KeyboardStyle.ONE_PANE -> 0f
            keyboardStyle == KeyboardStyle.FLOATING -> dp(11f)
            else -> dp(8f)
        }

        // Glass material tint
        val baseFill = when {
            isAccentStyle -> keyboardTheme.enterFill
            isActiveState -> Color.argb(
                90,
                Color.red(keyboardTheme.enterFill),
                Color.green(keyboardTheme.enterFill),
                Color.blue(keyboardTheme.enterFill)
            )
            keyboardStyle == KeyboardStyle.CRYSTAL_EDGE -> Color.argb(
                if (isAltStyle) 22 else 40,
                Color.red(keyboardTheme.letterKeyFill),
                Color.green(keyboardTheme.letterKeyFill),
                Color.blue(keyboardTheme.letterKeyFill)
            )
            isAltStyle -> keyboardTheme.altKeyFill
            else -> keyboardTheme.letterKeyFill
        }

        bgPaint.color = if (isKeyPressed && !isKeyDisabled) {
            brighten(baseFill, if (keyboardTheme.isLight) -24 else 42)
        } else {
            baseFill
        }
        if (isKeyDisabled) {
            bgPaint.alpha = (Color.alpha(bgPaint.color) * 0.4f).toInt()
        }

        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        // Subtle outline per style
        val showStroke = keyboardStyle == KeyboardStyle.CRYSTAL_EDGE ||
            keyboardStyle == KeyboardStyle.ONE_PANE ||
            keyboardStyle == KeyboardStyle.FROST_GLASS ||
            keyboardStyle == KeyboardStyle.FLOATING
        if (showStroke && !isAccentStyle) {
            strokePaint.strokeWidth = dp(if (keyboardStyle == KeyboardStyle.CRYSTAL_EDGE) 1.2f else 0.75f)
            strokePaint.color = when (keyboardStyle) {
                KeyboardStyle.CRYSTAL_EDGE -> keyboardTheme.keyStroke
                KeyboardStyle.ONE_PANE -> Color.argb(40, 255, 255, 255)
                else -> Color.argb(if (keyboardTheme.isLight) 60 else 36, 255, 255, 255)
            }
            canvas.drawRoundRect(rect, radius, radius, strokePaint)
        }

        // Small bold symbol in top-right corner
        secondarySymbol?.takeIf { it.isNotEmpty() }?.let { sym ->
            secondaryPaint.textSize = sp(9.5f * fontScaleFactor)
            secondaryPaint.color = if (isAltStyle) keyboardTheme.glyphMutedColor else keyboardTheme.glyphColor
            secondaryPaint.alpha = if (isKeyDisabled) 80 else (if (isAltStyle) 140 else 235)
            canvas.drawText(sym, rect.right - dp(4.5f), rect.top + dp(10.5f * fontScaleFactor), secondaryPaint)
        }

        // Centered thin primary glyph
        primaryPaint.color = when {
            isAccentStyle -> keyboardTheme.enterGlyph
            isAltStyle -> keyboardTheme.glyphMutedColor
            else -> keyboardTheme.glyphColor
        }
        if (isKeyDisabled) {
            primaryPaint.alpha = 110
        }
        primaryPaint.textSize = when {
            primaryText.length > 2 -> sp(11.5f * fontScaleFactor)
            primaryText.length == 2 -> sp(14f * fontScaleFactor)
            else -> sp(19.5f * fontScaleFactor)
        }
        val textY = rect.centerY() - (primaryPaint.descent() + primaryPaint.ascent()) / 2f
        canvas.drawText(primaryText, rect.centerX(), textY, primaryPaint)
    }

    private fun brighten(color: Int, delta: Int): Int {
        val a = (Color.alpha(color) + if (delta > 0) 30 else 0).coerceIn(0, 255)
        val r = (Color.red(color) + delta).coerceIn(0, 255)
        val g = (Color.green(color) + delta).coerceIn(0, 255)
        val b = (Color.blue(color) + delta).coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
