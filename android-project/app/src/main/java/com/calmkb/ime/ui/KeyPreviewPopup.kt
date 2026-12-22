package com.calmkb.ime.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.calmkb.ime.R

/**
 * Displays a crisp key-press preview popup directly above the pressed key.
 */
class KeyPreviewPopup(private val context: Context) {

    private val label = TextView(context).apply {
        setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            setColor(ContextCompat.getColor(context, R.color.bg_popup))
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), ContextCompat.getColor(context, R.color.stroke_subtle))
        }
    }

    private val popup = PopupWindow(
        label,
        dp(52),
        dp(56),
        false
    ).apply {
        isTouchable = false
        isOutsideTouchable = false
        elevation = dp(8).toFloat()
        setBackgroundDrawable(GradientDrawable().apply { setColor(Color.TRANSPARENT) })
    }

    fun show(anchor: View, text: String, highlightTeal: Boolean = false) {
        if (text.isEmpty() || anchor.windowToken == null) return
        label.text = text
        label.setTextColor(
            ContextCompat.getColor(
                context,
                if (highlightTeal) R.color.accent_teal else R.color.text_primary
            )
        )
        val width = (anchor.width + dp(12)).coerceAtLeast(dp(48))
        val height = dp(54)
        popup.width = width
        popup.height = height

        val location = IntArray(2)
        anchor.getLocationInWindow(location)
        val x = location[0] + (anchor.width - width) / 2
        val y = (location[1] - height - dp(6)).coerceAtLeast(0)

        if (popup.isShowing) {
            popup.update(x, y, width, height)
        } else {
            runCatching {
                popup.showAtLocation(anchor.rootView, Gravity.NO_GRAVITY, x, y)
            }
        }
    }

    fun dismiss() {
        if (popup.isShowing) {
            runCatching { popup.dismiss() }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
}
