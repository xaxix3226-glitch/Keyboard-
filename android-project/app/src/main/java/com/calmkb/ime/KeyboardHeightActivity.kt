package com.calmkb.ime

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.calmkb.ime.data.KeyboardAppearancePrefs
import com.calmkb.ime.ui.KeyboardKeyView

/**
 * Full-screen interactive Keyboard Height preview activity.
 * - Mock phone/tablet frame matching current device orientation with fake chat + input box.
 * - Real keyboard style, theme, and frosted glass material at bottom.
 * - Drag handle on the keyboard's top edge: drag up taller, drag down shorter (25%–55%).
 * - All rows, keys, and letters scale evenly; top bar stays usable.
 * - Saves separate portrait and landscape heights immediately.
 */
class KeyboardHeightActivity : AppCompatActivity() {

    private lateinit var prefs: KeyboardAppearancePrefs
    private var isLandscape = false
    private var currentPercent = KeyboardAppearancePrefs.DEFAULT_PORTRAIT_PCT

    private lateinit var screenFrame: LinearLayout
    private lateinit var keyboardPreviewBox: LinearLayout
    private lateinit var keyRowsContainer: LinearLayout
    private lateinit var percentBadge: TextView
    private val previewKeyViews = ArrayList<KeyboardKeyView>()

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = KeyboardAppearancePrefs(this)
        isLandscape = prefs.isCurrentlyLandscape(this)
        currentPercent = prefs.getHeightPercent(isLandscape)

        val style = prefs.getStyle()
        val theme = prefs.getTheme()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F1416"))
            setPadding(dp(16), dp(20), dp(16), dp(16))
        }

        // Top action bar: Cancel, live percentage, Reset, Save
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(46)
            ).apply { bottomMargin = dp(12) }
        }

        controls.addView(actionButton("Cancel", Color.parseColor("#8EA3AA")) {
            finish()
        })

        percentBadge = TextView(this).apply {
            text = "$currentPercent%"
            setTextColor(Color.parseColor("#2DD4BF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        controls.addView(percentBadge)

        controls.addView(actionButton("Reset", Color.parseColor("#8EA3AA")) {
            currentPercent = if (isLandscape) {
                KeyboardAppearancePrefs.DEFAULT_LANDSCAPE_PCT
            } else {
                KeyboardAppearancePrefs.DEFAULT_PORTRAIT_PCT
            }
            applyPreviewHeight()
        })

        controls.addView(actionButton("Save", Color.parseColor("#2DD4BF")) {
            prefs.setHeightPercent(isLandscape, currentPercent)
            finish()
        })

        root.addView(controls)

        // Mock device screen matching real orientation/shape
        screenFrame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#151C20"))
                cornerRadius = dp(20f)
                setStroke(dp(1), Color.parseColor("#27343A"))
            }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        // Fake chat area + text box above keyboard
        val chatArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(dp(16), dp(16), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        chatArea.addView(chatBubble("Drag the handle on top of the keyboard to resize.", false))
        chatArea.addView(chatBubble("Saved separately for portrait and landscape.", true))
        chatArea.addView(TextView(this).apply {
            text = "Type a message…"
            setTextColor(Color.parseColor("#667B82"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F1416"))
                cornerRadius = dp(12f)
                setStroke(dp(1), Color.parseColor("#27343A"))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        })
        screenFrame.addView(chatArea)

        // Drag handle directly on top edge of keyboard
        val handle = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(26)
            )
            setBackgroundColor(theme.bgTop)
        }
        val pillBar = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2DD4BF"))
                cornerRadius = dp(3f)
            }
            layoutParams = FrameLayout.LayoutParams(dp(48), dp(5), Gravity.CENTER)
        }
        handle.addView(pillBar)

        var startY = 0f
        var startPct = currentPercent
        handle.setOnTouchListener { _, event ->
            val containerHeight = screenFrame.height.coerceAtLeast(1)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    startPct = currentPercent
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaY = startY - event.rawY // dragging up = taller
                    val deltaPct = (deltaY / containerHeight * 100f).toInt()
                    currentPercent = (startPct + deltaPct).coerceIn(
                        KeyboardAppearancePrefs.MIN_HEIGHT_PCT,
                        KeyboardAppearancePrefs.MAX_HEIGHT_PCT
                    )
                    applyPreviewHeight()
                    true
                }
                else -> false
            }
        }
        screenFrame.addView(handle)

        // Live scaled keyboard preview using real style + theme
        keyboardPreviewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(theme.bgTop, theme.bgBottom)
            )
            setPadding(dp(4), dp(4), dp(4), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(240)
            )
        }

        // Top suggestion bar stays usable & clear
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(36)
            )
        }
        listOf("≡", "hello", "help", "hey", "🎙").forEach { label ->
            topBar.addView(TextView(this).apply {
                text = label
                setTextColor(theme.glyphMutedColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            })
        }
        keyboardPreviewBox.addView(topBar)

        keyRowsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val rows = listOf(
            listOf("`" to "~", "1" to null, "2" to null, "3" to null, "4" to null, "5" to null, "6" to null, "7" to null, "8" to null, "9" to null, "0" to null, "⌫" to null),
            listOf("⇥" to null, "q" to "%", "w" to "\\", "e" to "|", "r" to "=", "t" to "[", "y" to "]", "u" to "<", "i" to ">", "o" to "{", "p" to "}", "\\" to "°"),
            listOf("⇪" to null, "a" to "@", "s" to "#", "d" to "$", "f" to "_", "g" to "&", "h" to "-", "j" to "+", "k" to "(", "l" to ")", "↵" to null),
            listOf("⇧" to null, "z" to "*", "x" to "\"", "c" to "'", "v" to ":", "b" to ";", "n" to "!", "m" to "?", "," to null, "." to null, "⇧" to null),
            listOf("?123" to null, "☺" to null, "" to null, "◄" to null, "►" to null, "?123" to null)
        )

        rows.forEachIndexed { rIdx, items ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }
            items.forEach { (main, sym) ->
                val isEnter = main == "↵"
                val isAlt = main in setOf("`", "⌫", "⇥", "\\", "⇪", "⇧", "?123", "☺", "◄", "►")
                val weight = when {
                    main == "" -> 6.4f
                    isEnter -> 1.85f
                    main == "⇧" && rIdx == 3 -> 1.45f
                    main == "⇪" -> 1.35f
                    main == "⌫" -> 1.25f
                    else -> 1f
                }
                val kv = KeyboardKeyView(
                    context = this,
                    primaryText = main,
                    secondarySymbol = sym,
                    isAltStyle = isAlt,
                    isAccentStyle = isEnter,
                    isPillShape = isEnter,
                    keyboardStyle = style,
                    keyboardTheme = theme
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
                }
                previewKeyViews.add(kv)
                row.addView(kv)
            }
            keyRowsContainer.addView(row)
        }

        keyboardPreviewBox.addView(keyRowsContainer)
        screenFrame.addView(keyboardPreviewBox)
        root.addView(screenFrame)

        setContentView(root)
        screenFrame.post { applyPreviewHeight() }
    }

    private fun applyPreviewHeight() {
        percentBadge.text = "$currentPercent%"
        val totalHeight = screenFrame.height.coerceAtLeast(resources.displayMetrics.heightPixels)
        val kbHeight = (totalHeight * currentPercent / 100f).toInt()
        val lp = keyboardPreviewBox.layoutParams
        lp.height = kbHeight
        keyboardPreviewBox.layoutParams = lp

        // Scale letters smoothly with chosen height
        val scale = (currentPercent / 38f).coerceIn(0.76f, 1.26f)
        previewKeyViews.forEach { it.fontScaleFactor = scale }
    }

    private fun actionButton(label: String, textColor: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { onClick() }
        }

    private fun chatBubble(message: String, outgoing: Boolean): TextView =
        TextView(this).apply {
            text = message
            setTextColor(if (outgoing) Color.parseColor("#082421") else Color.parseColor("#E5EDEF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(if (outgoing) Color.parseColor("#2DD4BF") else Color.parseColor("#212C32"))
                cornerRadius = dp(12f)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = if (outgoing) Gravity.END else Gravity.START
                bottomMargin = dp(8)
            }
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
}
