package com.calmkb.ime

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.text.TextUtils
import com.calmkb.ime.data.SpellChecker
import com.calmkb.ime.data.MyWords
import android.widget.HorizontalScrollView
import android.view.inputmethod.ExtractedTextRequest
import android.text.style.SuggestionSpan
import android.text.SpannableString
import android.text.Spannable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.calmkb.ime.data.ClipboardEntry
import com.calmkb.ime.data.ClipboardHistoryStore
import com.calmkb.ime.data.KeyboardAppearancePrefs
import com.calmkb.ime.data.KeyboardStyle
import com.calmkb.ime.data.KeyboardTheme
import com.calmkb.ime.data.OfflineDictionary
import com.calmkb.ime.data.UserWordLearner
import com.calmkb.ime.ui.EdgeLightRibbonView
import com.calmkb.ime.ui.KeyPreviewPopup
import com.calmkb.ime.ui.KeyboardKeyView
import com.calmkb.ime.voice.MoonshineDictationEngine

/**
 * CalmKeys native InputMethodService.
 * - Matches reference frosted glass keyboard material across 8 PDF styles and 10 PDF themes.
 * - Applies separate portrait/landscape keyboard height (25%–55%) immediately.
 * - Displays lightweight flowing edge light ribbons reacting to voice volume during recording.
 * - Keeps Enter and "Copy transcript" disabled with a "Finishing..." spinner until ALL queued
 *   English audio is processed and the final text is committed into the text field.
 */
class CalmKeyboardService : InputMethodService() {

    private enum class PanelMode {
        QWERTY,
        NUMBER_PAD,
        SYMBOLS_1,
        SYMBOLS_2,
        EMOJI,
        EDIT_TOOLS,
        CLIPBOARD
    }

    private enum class NumberPadKind {
        NONE,
        PLAIN,
        DECIMAL,
        SIGNED,
        SIGNED_DECIMAL,
        PHONE,
        DATE,
        TIME,
        DATETIME
    }

    private enum class ShiftMode {
        OFF,
        SHIFT,
        CAPS_LOCK
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var clipboardStore: ClipboardHistoryStore
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var dictionary: OfflineDictionary
    private lateinit var wordLearner: UserWordLearner
    private lateinit var spellChecker: SpellChecker
    private lateinit var myWords: MyWords
    private lateinit var fixButton: TextView
    // Last "fix all", so a second press can put the original text back
    private var lastFix: Fix? = null
    private lateinit var appearancePrefs: KeyboardAppearancePrefs
    private lateinit var keyPopup: KeyPreviewPopup
    private lateinit var dictationEngine: MoonshineDictationEngine

    private lateinit var outerOverlay: FrameLayout
    private lateinit var rootContainer: LinearLayout
    private lateinit var ribbonView: EdgeLightRibbonView
    private lateinit var topBar: LinearLayout
    private lateinit var topBarCenter: LinearLayout
    private lateinit var micButton: TextView
    private lateinit var menuButton: TextView
    private lateinit var bodyContainer: FrameLayout

    private var currentStyle = KeyboardStyle.FROST_GLASS
    private var currentTheme = KeyboardTheme.MIDNIGHT_TEAL
    private var currentHeightPct = KeyboardAppearancePrefs.DEFAULT_PORTRAIT_PCT
    private var keyFontScale = 1f

    private var panelMode = PanelMode.QWERTY
    private var shiftMode = ShiftMode.OFF
    private var dictationState = MoonshineDictationEngine.State.IDLE
    private var lastDictationTranscript: String = ""
    private var topBarMessage: String = ""
    private var vibrationEnabled: Boolean = true
    private var suppressNextClipRecord: Boolean = false
    private var isPasswordField: Boolean = false
    // Passwords, email and web addresses: type exactly what is pressed
    private var isLiteralField: Boolean = false
    private var isEmailField: Boolean = false
    // Set when the keyboard closes mid-dictation, so late text never lands in another field
    private var dropDictationText: Boolean = false
    private var activeNumberPadKind: NumberPadKind = NumberPadKind.NONE

    private val letterKeys = ArrayList<KeyboardKeyView>()
    private val shiftKeyViews = ArrayList<KeyboardKeyView>()
    private var capsKeyView: KeyboardKeyView? = null
    private var enterKeyView: KeyboardKeyView? = null

    private val clearTopBarMessageRunnable = Runnable {
        topBarMessage = ""
        refreshTopBar()
    }

    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            performBackspace()
            mainHandler.postDelayed(this, 65L)
        }
    }

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (suppressNextClipRecord) {
            suppressNextClipRecord = false
            return@OnPrimaryClipChangedListener
        }
        val clip = clipboardManager.primaryClip ?: return@OnPrimaryClipChangedListener
        if (clip.description.label?.toString() == ClipboardHistoryStore.DICTATION_CLIP_LABEL) {
            return@OnPrimaryClipChangedListener
        }
        // Key is ClipDescription.EXTRA_IS_SENSITIVE (a constant only from API 33)
        if (clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) {
            return@OnPrimaryClipChangedListener
        }
        if (isPasswordField) return@OnPrimaryClipChangedListener
        if (clip.itemCount > 0) {
            val text = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
            if (text.isNotBlank()) {
                clipboardStore.add(text)
                if (panelMode == PanelMode.CLIPBOARD) renderCurrentPanel()
            }
        }
    }

    private val dictationListener = object : MoonshineDictationEngine.Listener {
        override fun onPartialSentence(activePartial: String) {
            if (dropDictationText) return
            val ic = currentInputConnection ?: return
            ic.setComposingText(activePartial, 1)
            refreshTopBar()
        }

        override fun onSentenceCommitted(sentence: String, fullTranscript: String) {
            if (!dropDictationText) currentInputConnection?.commitText("$sentence ", 1)
            if (fullTranscript.isNotEmpty()) {
                lastDictationTranscript = fullTranscript
            }
            refreshTopBar()
        }

        override fun onFinalTranscript(transcript: String) {
            // Final text is committed BEFORE MoonshineDictationEngine flips state back to IDLE
            if (!dropDictationText) currentInputConnection?.finishComposingText()
            if (transcript.isNotEmpty()) {
                lastDictationTranscript = transcript
            }
            updateAutoCapitalize()
        }

        override fun onAmplitude(level: Float) {
            ribbonView.setVoiceVolume(level)
        }

        override fun onStateChanged(state: MoonshineDictationEngine.State) {
            dictationState = state
            if (state == MoonshineDictationEngine.State.IDLE) dropDictationText = false
            when (state) {
                MoonshineDictationEngine.State.LISTENING -> ribbonView.setMode(EdgeLightRibbonView.Mode.LISTENING)
                MoonshineDictationEngine.State.DRAINING -> ribbonView.setMode(EdgeLightRibbonView.Mode.FINISHING)
                MoonshineDictationEngine.State.IDLE -> ribbonView.setMode(EdgeLightRibbonView.Mode.OFF)
            }
            enterKeyView?.isKeyDisabled = (state == MoonshineDictationEngine.State.DRAINING)
            updateMicButtonVisual()
            refreshTopBar()
        }

        override fun onError(message: String) {
            dictationState = MoonshineDictationEngine.State.IDLE
            ribbonView.setMode(EdgeLightRibbonView.Mode.OFF)
            enterKeyView?.isKeyDisabled = false
            updateMicButtonVisual()
            refreshTopBar()
            Toast.makeText(this@CalmKeyboardService, message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate() {
        super.onCreate()
        clipboardStore = ClipboardHistoryStore(this)
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.addPrimaryClipChangedListener(clipChangedListener)
        dictionary = OfflineDictionary(this)
        wordLearner = UserWordLearner(this)
        spellChecker = SpellChecker(this)
        myWords = MyWords(this)
        appearancePrefs = KeyboardAppearancePrefs(this)
        keyPopup = KeyPreviewPopup(this)
        dictationEngine = MoonshineDictationEngine(this)
        dictationEngine.warmUpInBackground()

        val prefs = getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
        vibrationEnabled = prefs.getBoolean(KEY_VIBRATION, true)
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        mainHandler.removeCallbacks(clearTopBarMessageRunnable)
        clipboardManager.removePrimaryClipChangedListener(clipChangedListener)
        keyPopup.dismiss()
        dictationEngine.release()
    }

    override fun onCreateInputView(): View {
        outerOverlay = FrameLayout(this)

        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }

        topBar = buildTopBar()
        rootContainer.addView(topBar)

        bodyContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        rootContainer.addView(bodyContainer)

        outerOverlay.addView(
            rootContainer,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // Lightweight edge ribbon overlay placed on top without intercepting touches
        ribbonView = EdgeLightRibbonView(this)
        outerOverlay.addView(
            ribbonView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        applyAppearanceSettings()
        renderCurrentPanel()
        refreshTopBar()
        return outerOverlay
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isPasswordField = checkIsPasswordField(info)
        isLiteralField = isPasswordField || checkIsAddressField(info)
        isEmailField = checkIsEmailField(info)
        lastFix = null
        activeNumberPadKind = detectNumberPadKind(info)
        dictationEngine.warmUpInBackground()
        applyAppearanceSettings()
        panelMode = if (activeNumberPadKind != NumberPadKind.NONE) {
            PanelMode.NUMBER_PAD
        } else {
            PanelMode.QWERTY
        }
        updateAutoCapitalize()
        updateMicButtonVisual()
        renderCurrentPanel()
        refreshTopBar()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        stopDictationOnClose()
        keyPopup.dismiss()
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        stopDictationOnClose()
    }

    private fun stopDictationOnClose() {
        if (dictationState == MoonshineDictationEngine.State.IDLE) return
        dropDictationText = true
        // Does nothing if recording has already stopped
        dictationEngine.stop(dictationListener)
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (dictationState == MoonshineDictationEngine.State.IDLE) {
            updateAutoCapitalize()
            refreshTopBar()
        }
    }

    private fun applyAppearanceSettings() {
        currentStyle = appearancePrefs.getStyle()
        currentTheme = appearancePrefs.getTheme()
        val isLandscape = appearancePrefs.isCurrentlyLandscape(this)
        currentHeightPct = appearancePrefs.getHeightPercent(isLandscape)

        val screenHeight = resources.displayMetrics.heightPixels
        val totalHeightPx = (screenHeight * currentHeightPct / 100f).toInt().coerceAtLeast(dp(200))
        keyFontScale = (currentHeightPct / 38f).coerceIn(0.76f, 1.26f)

        rootContainer.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(currentTheme.bgTop, currentTheme.bgBottom)
        )
        rootContainer.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            totalHeightPx
        )
        // The IME's parent frame needs margin-capable params; plain ViewGroup.LayoutParams crashes on measure
        outerOverlay.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            totalHeightPx
        )

        if (::menuButton.isInitialized) {
            updateMenuButtonVisual()
            updateMicButtonVisual()
        }
    }

    private fun checkIsPasswordField(info: EditorInfo?): Boolean {
        if (info == null) return false
        val inputType = info.inputType
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (cls) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    private fun checkIsEmailField(info: EditorInfo?): Boolean {
        val inputType = info?.inputType ?: return false
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
    }

    private fun checkIsAddressField(info: EditorInfo?): Boolean {
        val inputType = info?.inputType ?: return false
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI -> true
            else -> false
        }
    }

    private fun detectNumberPadKind(info: EditorInfo?): NumberPadKind {
        if (info == null) return NumberPadKind.NONE
        val inputType = info.inputType
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val flags = inputType and InputType.TYPE_MASK_FLAGS

        when (cls) {
            InputType.TYPE_CLASS_PHONE -> return NumberPadKind.PHONE
            InputType.TYPE_CLASS_DATETIME -> return when (variation) {
                InputType.TYPE_DATETIME_VARIATION_DATE -> NumberPadKind.DATE
                InputType.TYPE_DATETIME_VARIATION_TIME -> NumberPadKind.TIME
                else -> NumberPadKind.DATETIME
            }
            InputType.TYPE_CLASS_NUMBER -> {
                val hasDecimal = (flags and InputType.TYPE_NUMBER_FLAG_DECIMAL) != 0
                val hasSigned = (flags and InputType.TYPE_NUMBER_FLAG_SIGNED) != 0
                return when {
                    hasDecimal && hasSigned -> NumberPadKind.SIGNED_DECIMAL
                    hasDecimal -> NumberPadKind.DECIMAL
                    hasSigned -> NumberPadKind.SIGNED
                    else -> NumberPadKind.PLAIN
                }
            }
        }

        // Detect one-time code / OTP fields advertised via hint or autofill hints
        val hintText = info.hintText?.toString()?.lowercase().orEmpty()
        val autofill = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            info.extras?.getStringArray("androidx.autofill.hints")
                ?.joinToString(" ")?.lowercase().orEmpty()
        } else {
            ""
        }
        val combinedHints = "$hintText $autofill"
        val isOtpOrPinHint = combinedHints.contains("one-time") ||
            combinedHints.contains("onetime") ||
            combinedHints.contains("otp") ||
            combinedHints.contains("verification code") ||
            combinedHints.contains("passcode") ||
            Regex("\\bpin\\b").containsMatchIn(combinedHints)
        if (isOtpOrPinHint && cls == InputType.TYPE_CLASS_TEXT) {
            return NumberPadKind.PLAIN
        }

        return NumberPadKind.NONE
    }

    private fun buildTopBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(40)
            ).apply { bottomMargin = dp(4) }
            setPadding(dp(4), 0, dp(4), 0)
        }

        menuButton = TextView(this).apply {
            text = "⊞"
            setTextColor(currentTheme.glyphMutedColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(34))
            setOnClickListener {
                vibrateLight()
                panelMode = if (panelMode == PanelMode.EDIT_TOOLS || panelMode == PanelMode.CLIPBOARD) {
                    if (activeNumberPadKind != NumberPadKind.NONE) PanelMode.NUMBER_PAD else PanelMode.QWERTY
                } else {
                    PanelMode.EDIT_TOOLS
                }
                renderCurrentPanel()
                updateMenuButtonVisual()
            }
        }

        topBarCenter = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            setPadding(dp(6), 0, dp(6), 0)
        }

        micButton = TextView(this).apply {
            text = "🎙"
            setTextColor(currentTheme.glyphMutedColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(34))
            setOnClickListener {
                vibrateLight()
                handleMicToggle()
            }
        }

        bar.addView(menuButton)
        fixButton = TextView(this).apply {
            text = FIX_LABEL
            setTextColor(currentTheme.glyphMutedColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(34))
            setOnClickListener {
                vibrateLight()
                toggleFixAll()
            }
        }

        bar.addView(topBarCenter)
        bar.addView(fixButton)
        bar.addView(micButton)
        return bar
    }

    private fun updateMenuButtonVisual() {
        val active = panelMode == PanelMode.EDIT_TOOLS || panelMode == PanelMode.CLIPBOARD
        menuButton.setTextColor(if (active) currentTheme.enterFill else currentTheme.glyphMutedColor)
    }

    private fun updateMicButtonVisual() {
        if (isPasswordField) {
            micButton.visibility = View.GONE
            return
        }
        micButton.visibility = View.VISIBLE
        when (dictationState) {
            MoonshineDictationEngine.State.LISTENING -> {
                micButton.text = "■"
                micButton.setTextColor(currentTheme.enterFill)
                micButton.background = roundedBg(Color.argb(60, Color.red(currentTheme.enterFill), Color.green(currentTheme.enterFill), Color.blue(currentTheme.enterFill)), dp(10).toFloat())
            }
            MoonshineDictationEngine.State.DRAINING -> {
                micButton.text = "…"
                micButton.setTextColor(currentTheme.glyphMutedColor)
                micButton.background = null
            }
            MoonshineDictationEngine.State.IDLE -> {
                micButton.text = "🎙"
                micButton.setTextColor(currentTheme.glyphMutedColor)
                micButton.background = null
            }
        }
    }

    private fun refreshTopBar() {
        topBarCenter.removeAllViews()
        fixButton.visibility = if (isLiteralField) View.GONE else View.VISIBLE
        fixButton.text = if (lastFix == null) FIX_LABEL else UNDO_LABEL
        fixButton.setTextColor(currentTheme.glyphMutedColor)

        // Never show suggestions, transcript buttons, or mic in PIN / password fields
        if (isPasswordField) {
            micButton.visibility = View.GONE
            return
        }

        when (dictationState) {
            MoonshineDictationEngine.State.LISTENING -> {
                topBarCenter.addView(statusText(getString(R.string.listening)))
                return
            }
            MoonshineDictationEngine.State.DRAINING -> {
                // Show "Finishing..." with a small spinner and keep Copy transcript disabled until IDLE
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                row.addView(ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply {
                    indeterminateTintList = ColorStateList.valueOf(currentTheme.enterFill)
                    layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply {
                        marginEnd = dp(8)
                    }
                })
                row.addView(statusText("Finishing..."))
                topBarCenter.addView(row)
                return
            }
            MoonshineDictationEngine.State.IDLE -> Unit
        }

        if (topBarMessage.isNotEmpty()) {
            topBarCenter.addView(statusText(topBarMessage))
            return
        }

        if (showSpellingChips()) return
        if (isEmailField && showEmailChips()) return

        if (lastDictationTranscript.isNotEmpty()) {
            val copyBtn = TextView(this).apply {
                text = getString(R.string.copy_transcript)
                setTextColor(currentTheme.enterGlyph)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(5), dp(14), dp(5))
                background = roundedBg(currentTheme.enterFill, dp(999).toFloat())
                setOnClickListener {
                    if (dictationState == MoonshineDictationEngine.State.DRAINING) return@setOnClickListener
                    vibrateLight()
                    copyDictationTranscriptSeparately(lastDictationTranscript)
                    lastDictationTranscript = ""
                    refreshTopBar()
                }
            }
            topBarCenter.addView(copyBtn)
            return
        }

        val currentWord = getCurrentWordBeforeCursor()
        val suggestions = buildLearnedSuggestions(currentWord, limit = 3)
        suggestions.forEachIndexed { index, suggestion ->
            val chip = TextView(this).apply {
                text = suggestion
                setTextColor(
                    if (index == 0 && currentWord.isNotEmpty()) currentTheme.enterFill else currentTheme.glyphColor
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener {
                    vibrateLight()
                    applySuggestion(currentWord, suggestion)
                }
            }
            topBarCenter.addView(chip)
        }
    }

    private fun isMisspelled(word: String): Boolean =
        !isLiteralField && !spellChecker.isCorrect(word) && !myWords.contains(word)

    /** Replacement chips for a misspelled word at the cursor. Returns false if there is nothing to show. */
    private fun showSpellingChips(): Boolean {
        val ic = currentInputConnection ?: return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val before = TRAILING_WORD.find(ic.getTextBeforeCursor(32, 0) ?: "")?.value.orEmpty()
        val after = LEADING_WORD.find(ic.getTextAfterCursor(32, 0) ?: "")?.value.orEmpty()
        val word = before + after
        if (!isMisspelled(word)) return false
        // While still typing at the end of a word, leave completions alone
        if (after.isEmpty() && buildLearnedSuggestions(word, 1).isNotEmpty()) return false

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun chip(label: String, color: Int, onTap: () -> Unit) = row.addView(TextView(this).apply {
            text = label
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40))
            setOnClickListener {
                vibrateLight()
                onTap()
            }
        })
        chip("+ Save \"$word\"", currentTheme.enterFill) {
            myWords.add(word)
            refreshTopBar()
        }
        // The full search is only worth it once the cursor is inside the word or the word looks finished
        if (after.isNotEmpty() || before.length >= 4) {
            spellChecker.suggestions(word, 6).forEach { replacement ->
                chip(replacement, currentTheme.glyphColor) {
                    currentInputConnection?.let {
                        it.beginBatchEdit()
                        it.deleteSurroundingText(before.length, after.length)
                        it.commitText(replacement, 1)
                        it.endBatchEdit()
                    }
                    refreshTopBar()
                }
            }
        }
        topBarCenter.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
        return true
    }

    /** One-tap saved email addresses in email boxes. */
    private fun showEmailChips(): Boolean {
        val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        val typed = before.takeLastWhile { !it.isWhitespace() }
        val matches = myWords.emails()
            .filter { it.startsWith(typed, ignoreCase = true) && !it.equals(typed, ignoreCase = true) }
            .take(2)
        matches.forEach { email ->
            topBarCenter.addView(statusText(email).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener {
                    vibrateLight()
                    currentInputConnection?.let {
                        it.beginBatchEdit()
                        it.deleteSurroundingText(typed.length, 0)
                        it.commitText(email, 1)
                        it.endBatchEdit()
                    }
                    refreshTopBar()
                }
            })
        }
        return matches.isNotEmpty()
    }

    /** Re-commits the word before the cursor with a spelling underline (in apps that support it). */
    private fun underlineIfMisspelled(word: String) {
        if (!isMisspelled(word)) return
        val ic = currentInputConnection ?: return
        val span = SuggestionSpan(
            this,
            spellChecker.suggestions(word, SuggestionSpan.SUGGESTIONS_MAX_SIZE).toTypedArray(),
            SuggestionSpan.FLAG_MISSPELLED or SuggestionSpan.FLAG_EASY_CORRECT
        )
        val marked = SpannableString(word).apply {
            setSpan(span, 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(word.length, 0)
        ic.commitText(marked, 1)
        ic.endBatchEdit()
    }

    private class Fix(val start: Int, val original: String, val fixed: String, val edits: List<Edit>)

    private class Edit(val at: Int, val old: String, val new: String)

    /** First press corrects every misspelled word in the text box; the next press undoes it. */
    private fun toggleFixAll() {
        if (isLiteralField || dictationState != MoonshineDictationEngine.State.IDLE) return
        val ic = currentInputConnection ?: return
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted?.text == null) {
            showTransientTopBarMessage("This app doesn't allow Fix all")
            return
        }
        val text = extracted.text.toString()
        val start = extracted.startOffset

        val previous = lastFix
        lastFix = null
        if (previous != null && previous.start == start && previous.fixed == text) {
            // Positions of the new words in the corrected text
            var shift = 0
            val undo = previous.edits.map { edit ->
                Edit(edit.at + shift, edit.new, edit.old).also { shift += edit.new.length - edit.old.length }
            }
            applyEdits(start, text, undo)
            showTransientTopBarMessage("Undone")
            return
        }

        val edits = ANY_WORD.findAll(text).mapNotNull { match ->
            val word = match.value.trim('\'')
            val at = match.range.first + match.value.indexOf(word)
            // Capitalised words mid-sentence are usually names, so leave them
            val lead = text.substring(0, at).trimEnd()
            val startsSentence = lead.isEmpty() || lead.last() in ".!?" || text.getOrNull(at - 1) == '\n'
            if (word.isEmpty() || (word[0].isUpperCase() && !startsSentence) || !isMisspelled(word)) {
                null
            } else {
                spellChecker.suggestions(word, 1).firstOrNull()?.let { Edit(at, word, it) }
            }
        }.toList()

        if (edits.isEmpty()) {
            showTransientTopBarMessage("Nothing to fix")
            return
        }
        val fixed = StringBuilder(text)
        edits.asReversed().forEach { fixed.replace(it.at, it.at + it.old.length, it.new) }
        applyEdits(start, text, edits)
        lastFix = Fix(start, text, fixed.toString(), edits)
        showTransientTopBarMessage("Fixed ${edits.size}. Press ↶ to undo")
    }

    /** Replaces from the end backwards so earlier positions stay valid. */
    private fun applyEdits(start: Int, text: String, edits: List<Edit>) {
        val ic = currentInputConnection ?: return
        var end = start + text.length
        ic.beginBatchEdit()
        edits.asReversed().forEach { edit ->
            ic.setSelection(start + edit.at, start + edit.at + edit.old.length)
            ic.commitText(edit.new, 1)
            end += edit.new.length - edit.old.length
        }
        ic.setSelection(end, end)
        ic.endBatchEdit()
    }

    private fun buildLearnedSuggestions(currentWord: String, limit: Int): List<String> {
        val out = LinkedHashSet<String>()
        if (currentWord.isEmpty()) {
            val prevWord = getPreviousWordBeforeSpace()
            if (!isPasswordField) {
                wordLearner.suggestNextWords(prevWord, limit).forEach { out.add(it) }
            }
            if (out.size < limit) {
                dictionary.suggest("", limit).forEach {
                    out.add(it)
                    if (out.size >= limit) return@forEach
                }
            }
        } else {
            if (!isPasswordField) {
                wordLearner.suggestCompletions(currentWord, limit).forEach { out.add(it) }
            }
            if (out.size < limit) {
                dictionary.suggest(currentWord, limit).forEach {
                    out.add(it)
                    if (out.size >= limit) return@forEach
                }
            }
        }
        return out.toList().take(limit)
    }

    private fun statusText(label: String): TextView = TextView(this).apply {
        text = label
        setTextColor(currentTheme.glyphColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
    }

    private fun copyDictationTranscriptSeparately(transcript: String) {
        suppressNextClipRecord = true
        val clip = ClipData.newPlainText(ClipboardHistoryStore.DICTATION_CLIP_LABEL, transcript)
        clipboardManager.setPrimaryClip(clip)
    }

    private fun handleMicToggle() {
        if (isPasswordField) return
        when (dictationState) {
            MoonshineDictationEngine.State.IDLE -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    Toast.makeText(this, "Grant microphone permission in CalmKeys app", Toast.LENGTH_SHORT).show()
                    return
                }
                val selected = dictationEngine.getSelectedModel()
                if (!dictationEngine.isModelDownloaded(selected)) {
                    showTransientTopBarMessage("${selected.label} model not downloaded")
                    Toast.makeText(this, "${selected.label} model not downloaded", Toast.LENGTH_SHORT).show()
                    return
                }
                lastDictationTranscript = ""
                dictationEngine.start(dictationListener)
            }
            MoonshineDictationEngine.State.LISTENING -> {
                dictationEngine.stop(dictationListener)
            }
            MoonshineDictationEngine.State.DRAINING -> Unit
        }
    }

    private fun showTransientTopBarMessage(message: String) {
        mainHandler.removeCallbacks(clearTopBarMessageRunnable)
        topBarMessage = message
        refreshTopBar()
        mainHandler.postDelayed(clearTopBarMessageRunnable, 2600L)
    }

    private fun renderCurrentPanel() {
        bodyContainer.removeAllViews()
        letterKeys.clear()
        shiftKeyViews.clear()
        capsKeyView = null
        enterKeyView = null
        updateMenuButtonVisual()

        val view = when (panelMode) {
            PanelMode.QWERTY -> buildQwertyPanel()
            PanelMode.NUMBER_PAD -> buildNumberPadPanel(activeNumberPadKind)
            PanelMode.SYMBOLS_1 -> buildSymbolsPanel(page = 1)
            PanelMode.SYMBOLS_2 -> buildSymbolsPanel(page = 2)
            PanelMode.EMOJI -> buildEmojiPanel()
            PanelMode.EDIT_TOOLS -> buildEditToolsPanel()
            PanelMode.CLIPBOARD -> buildClipboardHistoryPanel()
        }
        bodyContainer.addView(view)
    }

    /**
     * Screenshot-matched number pad layout (number_pad.pdf):
     * - Left (3.15x): rounded glass 3x3 block for 1-9 with thin divider lines, plus bottom row with
     *   large 0 and context-only extra keys (+ * # for phone, . / - only where allowed, / and : for date/time).
     * - Right (1x): del (hold to repeat), tall solid theme-tinted enter, and ABC key to switch to letters.
     */
    private fun buildNumberPadPanel(kind: NumberPadKind): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 3.15f).apply {
                marginEnd = dp(6)
            }
        }

        val gridRadius = when (currentStyle) {
            KeyboardStyle.ONE_PANE -> 0f
            KeyboardStyle.PILL, KeyboardStyle.BUBBLE -> dp(22).toFloat()
            else -> dp(16).toFloat()
        }
        val dividerColor = if (currentTheme.isLight) {
            Color.argb(120, 59, 130, 246)
        } else {
            Color.argb(165, Color.red(currentTheme.enterFill), Color.green(currentTheme.enterFill), Color.blue(currentTheme.enterFill))
        }
        val gridBg = GradientDrawable().apply {
            setColor(
                if (currentStyle == KeyboardStyle.CRYSTAL_EDGE) {
                    Color.argb(if (currentTheme.isLight) 70 else 28, 255, 255, 255)
                } else {
                    currentTheme.letterKeyFill
                }
            )
            cornerRadius = gridRadius
            setStroke(dp(1), if (currentStyle == KeyboardStyle.CRYSTAL_EDGE) currentTheme.keyStroke else Color.argb(if (currentTheme.isLight) 70 else 44, 255, 255, 255))
        }

        // 3x3 block for 1-9 with thin inner divider lines
        val digitBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gridBg
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 3f).apply {
                bottomMargin = dp(6)
            }
        }

        val digitRows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9")
        )
        digitRows.forEachIndexed { rIdx, digits ->
            if (rIdx > 0) {
                digitBlock.addView(View(this).apply {
                    setBackgroundColor(dividerColor)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                })
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            digits.forEachIndexed { cIdx, d ->
                if (cIdx > 0) {
                    row.addView(View(this).apply {
                        setBackgroundColor(dividerColor)
                        layoutParams = LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT)
                    })
                }
                row.addView(createNumPadCell(d))
            }
            digitBlock.addView(row)
        }
        leftCol.addView(digitBlock)

        // Bottom row: wide 0 + strictly allowed extra keys per input type
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val bottomItems: List<Pair<String, Float>> = when (kind) {
            NumberPadKind.PHONE -> listOf("+" to 1f, "*" to 1f, "0" to 1.2f, "#" to 1f)
            NumberPadKind.DECIMAL -> listOf("." to 1f, "0" to 2f)
            NumberPadKind.SIGNED -> listOf("-" to 1f, "0" to 2f)
            NumberPadKind.SIGNED_DECIMAL -> listOf("-" to 1f, "0" to 1.2f, "." to 1f)
            NumberPadKind.DATE -> listOf("/" to 1f, "0" to 2f)
            NumberPadKind.TIME -> listOf(":" to 1f, "0" to 2f)
            NumberPadKind.DATETIME -> listOf("/" to 1f, "0" to 1.2f, ":" to 1f)
            else -> listOf("0" to 1f)
        }
        bottomItems.forEach { (label, w) ->
            bottomRow.addView(
                createCharKey(label, null, weight = w, isAlt = (label != "0")).apply {
                    fontScaleFactor = keyFontScale * (if (label == "0") 1.2f else 1.05f)
                }
            )
        }
        leftCol.addView(bottomRow)

        // Right rail: del (top), tall solid enter (middle, spans 2 rows), ABC (bottom)
        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }

        val delKey = createBackspaceKey(weight = 1f).apply {
            primaryText = "del"
            fontScaleFactor = keyFontScale * 0.95f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                bottomMargin = dp(4)
            }
        }
        rightCol.addView(delKey)

        val enterKey = createActionKey("enter", weight = 2f, accent = true) {
            if (dictationState != MoonshineDictationEngine.State.DRAINING) {
                handleEnterPress()
            }
        }.apply {
            isKeyDisabled = (dictationState == MoonshineDictationEngine.State.DRAINING)
            fontScaleFactor = keyFontScale * 0.95f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 2f).apply {
                topMargin = dp(2)
                bottomMargin = dp(4)
            }
        }
        enterKeyView = enterKey
        rightCol.addView(enterKey)

        val abcKey = createActionKey("ABC", weight = 1f, alt = true) {
            panelMode = PanelMode.QWERTY
            renderCurrentPanel()
        }.apply {
            fontScaleFactor = keyFontScale * 0.95f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(2)
            }
        }
        rightCol.addView(abcKey)

        root.addView(leftCol)
        root.addView(rightCol)
        return root
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createNumPadCell(digit: String): TextView = TextView(this).apply {
        text = digit
        setTextColor(currentTheme.glyphColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f * keyFontScale)
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    vibrateLight()
                    v.setBackgroundColor(Color.argb(45, 255, 255, 255))
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.background = null
                    commitText(digit)
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.background = null
                    true
                }
                else -> false
            }
        }
    }

    private fun buildQwertyPanel(): View {
        val keysCol = createKeyColumn()
        val isSplit = currentStyle == KeyboardStyle.SPLIT

        // Row 1: `, 1-0, Backspace
        keysCol.addView(createRow().apply {
            addView(createCharKey("`", "~", weight = 1f, isAlt = true))
            NUMBERS.forEachIndexed { i, num ->
                if (isSplit && i == 5) addView(splitGapView())
                addView(createCharKey(num, null, weight = 1f))
            }
            addView(createBackspaceKey(weight = 1.25f))
        })

        // Row 2: Tab, QWERTYUIOP, \ (°)
        keysCol.addView(createRow().apply {
            addView(createActionKey("⇥", weight = 1.0f, alt = true) { commitText("\t") })
            ROW_1.forEachIndexed { i, (ch, sym) ->
                if (isSplit && i == 5) addView(splitGapView())
                addView(createLetterKey(ch, sym))
            }
            addView(createCharKey("\\", "°", weight = 1.0f, isAlt = true))
        })

        // Row 3: Caps Lock, ASDFGHJKL, wide solid pill Enter
        keysCol.addView(createRow().apply {
            val capsKey = createActionKey("⇪", weight = 1.35f, alt = true, active = shiftMode == ShiftMode.CAPS_LOCK) {
                shiftMode = if (shiftMode == ShiftMode.CAPS_LOCK) ShiftMode.OFF else ShiftMode.CAPS_LOCK
                updateLetterKeyCase()
            }
            capsKeyView = capsKey
            addView(capsKey)

            ROW_2.forEachIndexed { i, (ch, sym) ->
                if (isSplit && i == 5) addView(splitGapView())
                addView(createLetterKey(ch, sym))
            }

            val enterKey = createActionKey("↵", weight = 1.85f, accent = true, pill = true) {
                if (dictationState != MoonshineDictationEngine.State.DRAINING) {
                    handleEnterPress()
                }
            }.apply {
                isKeyDisabled = (dictationState == MoonshineDictationEngine.State.DRAINING)
            }
            enterKeyView = enterKey
            addView(enterKey)
        })

        // Row 4: Left Shift, ZXCVBNM, comma, period, Right Shift
        keysCol.addView(createRow().apply {
            val leftShift = createActionKey("⇧", weight = 1.7f, alt = true, active = shiftMode == ShiftMode.SHIFT) {
                shiftMode = if (shiftMode == ShiftMode.SHIFT) ShiftMode.OFF else ShiftMode.SHIFT
                updateLetterKeyCase()
            }
            shiftKeyViews.add(leftShift)
            addView(leftShift)

            ROW_3.forEachIndexed { i, (ch, sym) ->
                if (isSplit && i == 4) addView(splitGapView())
                addView(createLetterKey(ch, sym))
            }
            addView(createCharKey(",", null, weight = 1.0f))
            addView(createCharKey(".", null, weight = 1.0f))

            val rightShift = createActionKey("⇧", weight = 1.25f, alt = true, active = shiftMode == ShiftMode.SHIFT) {
                shiftMode = if (shiftMode == ShiftMode.SHIFT) ShiftMode.OFF else ShiftMode.SHIFT
                updateLetterKeyCase()
            }
            shiftKeyViews.add(rightShift)
            addView(rightShift)
        })

        // Row 5: ?123, Emoji, wide Space (dual Space in Split), ◄, ►, ?123
        keysCol.addView(createRow().apply {
            addView(createActionKey("?123", weight = 1.25f, alt = true) {
                panelMode = PanelMode.SYMBOLS_1
                renderCurrentPanel()
            })
            addView(createActionKey("☺", weight = 1.2f, alt = true) {
                panelMode = PanelMode.EMOJI
                renderCurrentPanel()
            })
            if (isSplit) {
                addView(createActionKey("", weight = 3.1f, alt = false) { handleSpacePress() })
                addView(splitGapView())
                addView(createActionKey("", weight = 3.1f, alt = false) { handleSpacePress() })
            } else {
                addView(createActionKey("", weight = 6.4f, alt = false) { handleSpacePress() })
            }
            addView(createActionKey("◄", weight = 0.95f, alt = true) { moveCursor(KeyEvent.KEYCODE_DPAD_LEFT) })
            addView(createActionKey("►", weight = 0.95f, alt = true) { moveCursor(KeyEvent.KEYCODE_DPAD_RIGHT) })
            addView(createActionKey("?123", weight = 1.25f, alt = true) {
                panelMode = PanelMode.SYMBOLS_1
                renderCurrentPanel()
            })
        })

        if (currentStyle == KeyboardStyle.ONE_HANDED) {
            val wrapper = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val onLeft = appearancePrefs.isOneHandedLeft()
            val flipBtn = TextView(this).apply {
                text = if (onLeft) "›" else "‹"
                setTextColor(currentTheme.glyphMutedColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.18f)
                setOnClickListener {
                    vibrateLight()
                    appearancePrefs.setOneHandedLeft(!onLeft)
                    renderCurrentPanel()
                }
            }
            keysCol.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.82f)
            if (onLeft) {
                wrapper.addView(keysCol)
                wrapper.addView(flipBtn)
            } else {
                wrapper.addView(flipBtn)
                wrapper.addView(keysCol)
            }
            return wrapper
        }

        return keysCol
    }

    private fun splitGapView(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f)
    }

    private fun buildSymbolsPanel(page: Int): View {
        val column = createKeyColumn()
        val rows = if (page == 1) SYMBOLS_PAGE_1 else SYMBOLS_PAGE_2

        column.addView(createRow().apply {
            addView(createCharKey("`", "~", weight = 1f, isAlt = true))
            NUMBERS.forEach { num ->
                addView(createCharKey(num, null, weight = 1f))
            }
            addView(createBackspaceKey(weight = 1.25f))
        })

        rows.forEachIndexed { idx, items ->
            column.addView(createRow().apply {
                if (idx == 2) {
                    addView(createActionKey(if (page == 1) "=\\<" else "?123", weight = 1.4f, alt = true) {
                        panelMode = if (page == 1) PanelMode.SYMBOLS_2 else PanelMode.SYMBOLS_1
                        renderCurrentPanel()
                    })
                }
                items.forEach { sym ->
                    addView(createCharKey(sym, null, weight = 1f))
                }
                if (idx == 2) {
                    val enterKey = createActionKey("↵", weight = 1.4f, accent = true, pill = true) {
                        if (dictationState != MoonshineDictationEngine.State.DRAINING) handleEnterPress()
                    }.apply {
                        isKeyDisabled = (dictationState == MoonshineDictationEngine.State.DRAINING)
                    }
                    enterKeyView = enterKey
                    addView(enterKey)
                }
            })
        }

        column.addView(createRow().apply {
            addView(createActionKey("ABC", weight = 1.25f, alt = true) {
                panelMode = PanelMode.QWERTY
                renderCurrentPanel()
            })
            addView(createCharKey(",", null, weight = 0.9f))
            addView(createActionKey("", weight = 5.4f, alt = false) { commitText(" ") })
            addView(createCharKey(".", null, weight = 0.9f))
            addView(createActionKey("◄", weight = 0.9f, alt = true) { moveCursor(KeyEvent.KEYCODE_DPAD_LEFT) })
            addView(createActionKey("►", weight = 0.9f, alt = true) { moveCursor(KeyEvent.KEYCODE_DPAD_RIGHT) })
        })

        return column
    }

    private fun buildEmojiPanel(): View {
        val column = createKeyColumn()
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        EMOJIS.chunked(8).forEach { rowEmojis ->
            grid.addView(createRow(wrapHeight = true).apply {
                rowEmojis.forEach { emoji ->
                    addView(createCharKey(emoji, null, weight = 1f, heightDp = 42))
                }
            })
        }
        scroll.addView(grid)
        column.addView(scroll)

        column.addView(createRow(wrapHeight = true).apply {
            addView(createActionKey("ABC", weight = 1.5f, alt = true, heightDp = 42) {
                panelMode = PanelMode.QWERTY
                renderCurrentPanel()
            })
            addView(createActionKey("", weight = 3.2f, alt = false, heightDp = 42) { commitText(" ") })
            addView(createBackspaceKey(weight = 1.5f, heightDp = 42))
        })
        return column
    }

    private fun buildEditToolsPanel(): View {
        val column = createKeyColumn().apply { setPadding(dp(4), dp(4), dp(4), dp(4)) }

        column.addView(createRow().apply {
            addView(createActionKey("← ${getString(R.string.back)}", weight = 1.2f, alt = true) {
                panelMode = PanelMode.QWERTY
                renderCurrentPanel()
            })
            val vibLabel = "${getString(R.string.vibration)}: ${if (vibrationEnabled) "On" else "Off"}"
            addView(createActionKey(vibLabel, weight = 1.2f, alt = true, active = vibrationEnabled) {
                vibrationEnabled = !vibrationEnabled
                getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_VIBRATION, vibrationEnabled).apply()
                renderCurrentPanel()
            })
        })

        column.addView(createRow().apply {
            addView(createActionKey(getString(R.string.select_all), weight = 1f) {
                currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
            })
            addView(createActionKey(getString(R.string.copy), weight = 1f) { performNormalCopy() })
            addView(createActionKey(getString(R.string.cut), weight = 1f) { performNormalCut() })
        })

        column.addView(createRow().apply {
            addView(createActionKey(getString(R.string.paste), weight = 1f) {
                currentInputConnection?.performContextMenuAction(android.R.id.paste)
            })
            addView(createActionKey(getString(R.string.undo), weight = 1f) {
                currentInputConnection?.performContextMenuAction(android.R.id.undo)
            })
            addView(createActionKey(getString(R.string.redo), weight = 1f) {
                currentInputConnection?.performContextMenuAction(android.R.id.redo)
            })
        })

        column.addView(createRow().apply {
            addView(createActionKey(getString(R.string.clipboard_history), weight = 1f, accent = true, pill = true) {
                panelMode = PanelMode.CLIPBOARD
                renderCurrentPanel()
            })
        })

        return column
    }

    private fun buildClipboardHistoryPanel(): View {
        val column = createKeyColumn().apply { setPadding(dp(4), dp(4), dp(4), dp(4)) }

        column.addView(createRow(wrapHeight = true).apply {
            addView(createActionKey("← ${getString(R.string.back)}", weight = 1f, alt = true, heightDp = 40) {
                panelMode = PanelMode.EDIT_TOOLS
                renderCurrentPanel()
            })
            addView(TextView(this@CalmKeyboardService).apply {
                text = getString(R.string.clipboard_history)
                setTextColor(currentTheme.glyphColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 2.2f)
            })
        })

        val entries = clipboardStore.load()
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }

        if (entries.isEmpty()) {
            list.addView(TextView(this).apply {
                text = getString(R.string.empty_clipboard)
                setTextColor(currentTheme.glyphMutedColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(40), dp(12), dp(40))
            })
        } else {
            entries.forEach { entry -> list.addView(buildClipboardRow(entry)) }
        }

        scroll.addView(list)
        column.addView(scroll)
        return column
    }

    private fun buildClipboardRow(entry: ClipboardEntry): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(
                if (entry.pinned) Color.argb(70, Color.red(currentTheme.enterFill), Color.green(currentTheme.enterFill), Color.blue(currentTheme.enterFill))
                else currentTheme.letterKeyFill,
                dp(10).toFloat()
            )
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
            setOnClickListener {
                vibrateLight()
                commitText(entry.text)
                panelMode = PanelMode.QWERTY
                renderCurrentPanel()
            }
            setOnLongClickListener {
                vibrateLight()
                showClipboardEntryMenu(entry)
                true
            }
        }

        row.addView(TextView(this).apply {
            text = entry.text
            setTextColor(currentTheme.glyphColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })

        if (entry.pinned) {
            row.addView(TextView(this).apply {
                text = "Pinned"
                setTextColor(currentTheme.enterFill)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setPadding(dp(8), 0, 0, 0)
            })
        }
        return row
    }

    private fun showClipboardEntryMenu(entry: ClipboardEntry) {
        val pinLabel = getString(if (entry.pinned) R.string.unpin else R.string.pin)
        val options = arrayOf(pinLabel, getString(R.string.delete))
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> clipboardStore.togglePin(entry.id)
                    1 -> clipboardStore.delete(entry.id)
                }
                renderCurrentPanel()
            }
            .create()
        dialog.window?.let { window ->
            window.setType(android.view.WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG)
            val lp = window.attributes
            lp.token = rootContainer.windowToken
            window.attributes = lp
        }
        runCatching { dialog.show() }
    }

    private fun performNormalCopy() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString()
        ic.performContextMenuAction(android.R.id.copy)
        if (!isPasswordField && !selected.isNullOrBlank()) clipboardStore.add(selected)
    }

    private fun performNormalCut() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString()
        ic.performContextMenuAction(android.R.id.cut)
        if (!isPasswordField && !selected.isNullOrBlank()) clipboardStore.add(selected)
    }

    private fun createKeyColumn(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    private fun createRow(wrapHeight: Boolean = false): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = if (wrapHeight) {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        } else {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createLetterKey(baseChar: String, longPressSymbol: String): KeyboardKeyView {
        val label = if (shiftMode == ShiftMode.OFF) baseChar else baseChar.uppercase()
        val key = KeyboardKeyView(
            context = this,
            primaryText = label,
            secondarySymbol = longPressSymbol,
            keyboardStyle = currentStyle,
            keyboardTheme = currentTheme
        ).apply {
            fontScaleFactor = keyFontScale
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            tag = baseChar
        }
        var longPressed = false
        val longPressRunnable = Runnable {
            longPressed = true
            vibrateLight()
            keyPopup.show(key, longPressSymbol, highlightTeal = true)
            commitText(longPressSymbol)
        }
        key.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressed = false
                    key.isKeyPressed = true
                    vibrateLight()
                    val display = if (shiftMode == ShiftMode.OFF) baseChar else baseChar.uppercase()
                    keyPopup.show(key, display)
                    mainHandler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    key.isKeyPressed = false
                    keyPopup.dismiss()
                    if (!longPressed) {
                        val output = if (shiftMode == ShiftMode.OFF) baseChar else baseChar.uppercase()
                        commitText(output)
                        if (shiftMode == ShiftMode.SHIFT) {
                            shiftMode = ShiftMode.OFF
                            updateLetterKeyCase()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    key.isKeyPressed = false
                    keyPopup.dismiss()
                    true
                }
                else -> false
            }
        }
        letterKeys.add(key)
        return key
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createCharKey(
        primary: String,
        secondary: String?,
        weight: Float = 1f,
        heightDp: Int = 0,
        isAlt: Boolean = false
    ): KeyboardKeyView {
        val key = KeyboardKeyView(
            context = this,
            primaryText = primary,
            secondarySymbol = secondary,
            isAltStyle = isAlt,
            keyboardStyle = currentStyle,
            keyboardTheme = currentTheme
        ).apply {
            fontScaleFactor = keyFontScale
            layoutParams = LinearLayout.LayoutParams(
                0,
                if (heightDp > 0) dp(heightDp) else ViewGroup.LayoutParams.MATCH_PARENT,
                weight
            )
        }
        var longPressed = false
        val longPressRunnable = Runnable {
            if (!secondary.isNullOrEmpty()) {
                longPressed = true
                vibrateLight()
                keyPopup.show(key, secondary, highlightTeal = true)
                commitText(secondary)
            }
        }
        key.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressed = false
                    key.isKeyPressed = true
                    vibrateLight()
                    keyPopup.show(key, primary)
                    if (!secondary.isNullOrEmpty()) {
                        mainHandler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    key.isKeyPressed = false
                    keyPopup.dismiss()
                    if (!longPressed) {
                        if (primary == "." || primary == ",") {
                            val corrected = applyAutocorrectBeforeSeparator()
                            learnCommittedWord(corrected)
                            underlineIfMisspelled(corrected)
                        }
                        commitText(primary)
                        if (primary == ".") updateAutoCapitalize()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    key.isKeyPressed = false
                    keyPopup.dismiss()
                    true
                }
                else -> false
            }
        }
        return key
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createActionKey(
        label: String,
        weight: Float = 1f,
        alt: Boolean = false,
        accent: Boolean = false,
        active: Boolean = false,
        pill: Boolean = false,
        heightDp: Int = 0,
        onClick: () -> Unit
    ): KeyboardKeyView {
        val key = KeyboardKeyView(
            context = this,
            primaryText = label,
            isAltStyle = alt,
            isAccentStyle = accent,
            isActiveState = active,
            isPillShape = pill,
            keyboardStyle = currentStyle,
            keyboardTheme = currentTheme
        ).apply {
            fontScaleFactor = keyFontScale
            layoutParams = LinearLayout.LayoutParams(
                0,
                if (heightDp > 0) dp(heightDp) else ViewGroup.LayoutParams.MATCH_PARENT,
                weight
            )
        }
        key.setOnTouchListener { _, event ->
            if (key.isKeyDisabled) return@setOnTouchListener true
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    key.isKeyPressed = true
                    vibrateLight()
                    true
                }
                MotionEvent.ACTION_UP -> {
                    key.isKeyPressed = false
                    onClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    key.isKeyPressed = false
                    true
                }
                else -> false
            }
        }
        return key
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBackspaceKey(weight: Float, heightDp: Int = 0): KeyboardKeyView {
        val key = KeyboardKeyView(
            context = this,
            primaryText = "⌫",
            isAltStyle = true,
            keyboardStyle = currentStyle,
            keyboardTheme = currentTheme
        ).apply {
            fontScaleFactor = keyFontScale
            layoutParams = LinearLayout.LayoutParams(
                0,
                if (heightDp > 0) dp(heightDp) else ViewGroup.LayoutParams.MATCH_PARENT,
                weight
            )
        }
        key.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    key.isKeyPressed = true
                    vibrateLight()
                    performBackspace()
                    mainHandler.postDelayed(backspaceRepeatRunnable, 360L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    key.isKeyPressed = false
                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                    true
                }
                else -> false
            }
        }
        return key
    }

    private fun performBackspace() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(lastCharacterLength(ic.getTextBeforeCursor(32, 0)), 0)
        }
        refreshTopBar()
    }

    /** UTF-16 length of the last visible character, so emoji are deleted whole. */
    private fun lastCharacterLength(before: CharSequence?): Int {
        if (before.isNullOrEmpty()) return 1
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(before.toString())
        val end = iterator.last()
        val start = iterator.previous()
        return if (start == BreakIterator.DONE) 1 else end - start
    }

    private fun commitText(text: String) {
        currentInputConnection?.commitText(text, 1)
        refreshTopBar()
    }

    private fun handleSpacePress() {
        val committedWord = applyAutocorrectBeforeSeparator()
        learnCommittedWord(committedWord)
        underlineIfMisspelled(committedWord)
        commitText(" ")
        updateAutoCapitalize()
    }

    private fun handleEnterPress() {
        val committedWord = applyAutocorrectBeforeSeparator()
        learnCommittedWord(committedWord)
        underlineIfMisspelled(committedWord)
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val actionId = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val noEnterAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!noEnterAction && actionId != EditorInfo.IME_ACTION_NONE && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(actionId)
        } else {
            ic.commitText("\n", 1)
        }
        updateAutoCapitalize()
    }

    private fun moveCursor(keyCode: Int) {
        val ic = currentInputConnection ?: return
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun getCurrentWordBeforeCursor(): String {
        val before = currentInputConnection?.getTextBeforeCursor(32, 0)?.toString() ?: return ""
        return Regex("[A-Za-z']+$").find(before)?.value.orEmpty()
    }

    private fun getPreviousWordBeforeSpace(): String {
        val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: return ""
        return Regex("([A-Za-z']+)$").find(before.trimEnd())?.value.orEmpty()
    }

    private fun learnCommittedWord(word: String) {
        if (isLiteralField || word.isBlank()) return
        if (isMisspelled(word)) {
            myWords.noticeUnknown(word)
            return
        }
        val before = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        val withoutCurrent = before.removeSuffix(word).trimEnd()
        val prevWord = Regex("([A-Za-z']+)$").find(withoutCurrent)?.value.orEmpty()
        if (prevWord.isNotEmpty()) {
            wordLearner.learnPair(prevWord, word, isPasswordField = false)
        } else {
            wordLearner.learnWord(word, isPasswordField = false)
        }
    }

    private fun applySuggestion(currentWord: String, suggestion: String) {
        val ic = currentInputConnection ?: return
        if (currentWord.isNotEmpty()) ic.deleteSurroundingText(currentWord.length, 0)
        learnCommittedWord(suggestion)
        ic.commitText("$suggestion ", 1)
        updateAutoCapitalize()
        refreshTopBar()
    }

    private fun applyAutocorrectBeforeSeparator(): String {
        val word = getCurrentWordBeforeCursor()
        if (isLiteralField || word.length < 2 || myWords.contains(word)) return word
        val correction = dictionary.autocorrect(word) ?: return word
        if (correction != word) {
            val ic = currentInputConnection ?: return word
            ic.deleteSurroundingText(word.length, 0)
            ic.commitText(correction, 1)
            return correction
        }
        return word
    }

    private fun updateLetterKeyCase() {
        letterKeys.forEach { key ->
            val base = key.tag as? String ?: return@forEach
            key.updateLabel(if (shiftMode == ShiftMode.OFF) base else base.uppercase())
        }
        shiftKeyViews.forEach { it.updateLabel("⇧", active = shiftMode == ShiftMode.SHIFT) }
        capsKeyView?.updateLabel("⇪", active = shiftMode == ShiftMode.CAPS_LOCK)
    }

    private fun updateAutoCapitalize() {
        if (shiftMode == ShiftMode.CAPS_LOCK) return
        val before = currentInputConnection?.getTextBeforeCursor(4, 0)?.toString().orEmpty()
        val shouldCap = before.isEmpty() ||
            before.endsWith("\n") ||
            Regex("[.!?]\\s+$").containsMatchIn(before)
        val next = if (shouldCap && !isLiteralField) ShiftMode.SHIFT else ShiftMode.OFF
        if (shiftMode != next) {
            shiftMode = next
            updateLetterKeyCase()
        }
    }

    private fun vibrateLight() {
        if (!vibrationEnabled) return
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                it.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                it.vibrate(12)
            }
        }
    }

    private fun roundedBg(fillColor: Int, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(fillColor)
            cornerRadius = radiusPx
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    companion object {
        private const val PREFS_SETTINGS = "calmkeys_settings"
        private const val KEY_VIBRATION = "vibration_enabled"
        private const val LONG_PRESS_MS = 380L
        private const val FIX_LABEL = "✓A"
        private const val UNDO_LABEL = "↶"
        private val TRAILING_WORD = Regex("[\\p{L}\\p{M}']+$")
        private val LEADING_WORD = Regex("^[\\p{L}\\p{M}']+")
        private val ANY_WORD = Regex("(?<![\\p{L}\\p{M}\\p{N}@./_#'])[\\p{L}\\p{M}']+(?![\\p{L}\\p{M}\\p{N}@/_'])(?!\\.[\\p{L}\\p{N}])")

        private val NUMBERS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

        private val ROW_1 = listOf(
            "q" to "%", "w" to "\\", "e" to "|", "r" to "=", "t" to "[",
            "y" to "]", "u" to "<", "i" to ">", "o" to "{", "p" to "}"
        )
        private val ROW_2 = listOf(
            "a" to "@", "s" to "#", "d" to "$", "f" to "_", "g" to "&",
            "h" to "-", "j" to "+", "k" to "(", "l" to ")"
        )
        private val ROW_3 = listOf(
            "z" to "*", "x" to "\"", "c" to "'", "v" to ":", "b" to ";",
            "n" to "!", "m" to "?"
        )

        private val SYMBOLS_PAGE_1 = listOf(
            listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")"),
            listOf("-", "_", "=", "+", "[", "]", "{", "}", ";", ":"),
            listOf("\"", "'", "/", "\\", "?", "!")
        )

        private val SYMBOLS_PAGE_2 = listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "△"),
            listOf("£", "€", "¥", "¢", "^", "°", "=", "{", "}", "\\"),
            listOf("%", "©", "®", "™", "✓", "…")
        )

        private val EMOJIS = listOf(
            "😀", "😃", "😄", "😁", "😊", "😉", "😍", "🤔",
            "😎", "😇", "😴", "😅", "😂", "🥲", "😌", "🙏",
            "👍", "👎", "👏", "🙌", "🤝", "✌️", "👌", "💪",
            "❤️", "💙", "💚", "✨", "🎯", "🔥", "⭐", "🎉"
        )
    }
}
