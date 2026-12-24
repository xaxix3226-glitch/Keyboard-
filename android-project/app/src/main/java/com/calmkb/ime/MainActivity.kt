package com.calmkb.ime

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.calmkb.ime.data.KeyboardAppearancePrefs
import com.calmkb.ime.data.KeyboardStyle
import com.calmkb.ime.data.KeyboardTheme
import com.calmkb.ime.data.LineStore
import com.calmkb.ime.data.MyWords
import com.calmkb.ime.data.SetupPrefs
import com.calmkb.ime.data.UserWordLearner
import com.calmkb.ime.databinding.ActivityMainBinding
import com.calmkb.ime.voice.MoonshineDictationEngine
import com.calmkb.ime.voice.VoiceModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.lang.ref.WeakReference

class MainActivity : AppCompatActivity() {

    // Shared across activity instances so a running download survives rotation
    private companion object {
        var downloadingModelId: String? = null
        var downloadProgressPct: Int = 0
        var visibleScreen: WeakReference<MainActivity>? = null
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var dictationEngine: MoonshineDictationEngine
    private lateinit var wordLearner: UserWordLearner
    private lateinit var appearancePrefs: KeyboardAppearancePrefs
    private lateinit var setupPrefs: SetupPrefs

    private var isSetupVisible: Boolean = false
    private var setupStep: Int = 1
    private var appReady: Boolean = false

    private val requestMicPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        updateMicButtonState(granted)
        if (isSetupVisible && setupStep == 4) {
            renderSetupStep()
        }
        if (!granted) {
            Toast.makeText(this, "Microphone permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Load preferences and initial state off the main thread while showing the dark-glass loading screen.
        // No fake delay: fades immediately as soon as startup finishes.
        Thread({
            val engine = MoonshineDictationEngine(this)
            val learner = UserWordLearner(this)
            val appearance = KeyboardAppearancePrefs(this)
            val setup = SetupPrefs(this)
            val completed = setup.isCompleted()
            val savedStep = setup.getCurrentStep()
            val enabled = isThisKeyboardEnabled()
            val selected = isThisKeyboardSelected()
            val micOk = hasMicPermission()

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                dictationEngine = engine
                wordLearner = learner
                appearancePrefs = appearance
                setupPrefs = setup
                setupStep = savedStep
                isSetupVisible = !completed

                wireMainListeners()
                wireSetupListeners()

                if (isSetupVisible) {
                    binding.mainContent.visibility = View.GONE
                    binding.setupContainer.visibility = View.VISIBLE
                    renderSetupStep()
                } else {
                    binding.setupContainer.visibility = View.GONE
                    binding.mainContent.visibility = View.VISIBLE
                }

                updateKeyboardSetupButtons(enabled, selected)
                updateMicButtonState(micOk)
                refreshModelCard()
                refreshAppearanceCards()
                appReady = true
                visibleScreen = WeakReference(this)

                binding.loadingOverlay.animate()
                    .alpha(0f)
                    .setDuration(220L)
                    .withEndAction {
                        binding.loadingGlowView.stop()
                        binding.loadingOverlay.visibility = View.GONE
                    }
                    .start()
            }
        }, "CalmKeysInit").start()
    }

    override fun onResume() {
        super.onResume()
        if (!appReady) return
        refreshAllStates()
        if (isSetupVisible) {
            renderSetupStep()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && appReady) {
            updateKeyboardSetupButtons()
            if (isSetupVisible && (setupStep == 2 || setupStep == 3)) {
                renderSetupStep()
            }
        }
    }

    private fun wireMainListeners() {
        binding.btnEnableKeyboard.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        binding.btnSelectKeyboard.setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        binding.btnMicPermission.setOnClickListener {
            if (hasMicPermission()) {
                updateMicButtonState(true)
            } else {
                requestMicPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        binding.styleCard.setOnClickListener { showStyleChooser() }
        binding.themeCard.setOnClickListener { showThemeChooser() }
        binding.keyboardHeightCard.setOnClickListener {
            startActivity(Intent(this, KeyboardHeightActivity::class.java))
        }

        binding.btnMyWords.setOnClickListener { showMyWords() }
        binding.btnPhrases.setOnClickListener {
            showLineList(LineStore.PHRASES, "Quick phrases", "One phrase per line")
        }
        binding.btnShortForms.setOnClickListener {
            showLineList(LineStore.SHORT_FORMS, "Short forms", "One per line, e.g. omw=on my way")
        }

        binding.btnClearLearnedWords.setOnClickListener {
            wordLearner.clear()
            Toast.makeText(this, getString(R.string.learned_words_cleared), Toast.LENGTH_SHORT).show()
        }

        binding.btnRunSetupAgain.setOnClickListener {
            setupPrefs.reset()
            setupStep = 1
            isSetupVisible = true
            binding.mainContent.visibility = View.GONE
            binding.setupContainer.visibility = View.VISIBLE
            renderSetupStep()
        }

        binding.modelCard.setOnClickListener { showModelChooser() }

        binding.btnModelAction.setOnClickListener {
            val chosen = dictationEngine.getSelectedModel()
            if (downloadingModelId == chosen.id) return@setOnClickListener
            if (dictationEngine.isModelDownloaded(chosen)) {
                dictationEngine.deleteModel(chosen)
                refreshModelCard()
            } else {
                startModelDownload(chosen)
            }
        }
    }

    private fun showMyWords() {
        val store = MyWords(this)
        editList(getString(R.string.my_words), "One word or phrase per line, e.g. idk", store.text(), store::save)
    }

    private fun showLineList(name: String, title: String, hint: String) {
        val store = LineStore(this, name)
        editList(title, hint, store.text(), store::save)
    }

    private fun editList(title: String, hint: String, current: String, save: (String) -> Unit) {
        val input = EditText(this).apply {
            this.hint = hint
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            gravity = Gravity.TOP or Gravity.START
            minLines = 6
            maxLines = 10
            setText(current)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("Save") { _, _ -> save(input.text.toString()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun wireSetupListeners() {
        binding.btnSetupBack.setOnClickListener {
            if (setupStep > 1) {
                setupStep -= 1
                setupPrefs.setCurrentStep(setupStep)
                renderSetupStep()
            }
        }

        binding.btnSetupSkip.setOnClickListener {
            if (setupStep == 5 || setupStep == 6) {
                setupStep += 1
                setupPrefs.setCurrentStep(setupStep)
                renderSetupStep()
            }
        }

        binding.btnSetupNext.setOnClickListener {
            if (setupStep < SetupPrefs.TOTAL_STEPS) {
                setupStep += 1
                setupPrefs.setCurrentStep(setupStep)
                renderSetupStep()
            } else {
                setupPrefs.setCompleted(true)
                setupPrefs.setCurrentStep(1)
                isSetupVisible = false
                binding.setupContainer.visibility = View.GONE
                binding.mainContent.visibility = View.VISIBLE
                refreshAllStates()
            }
        }
    }

    private fun renderSetupStep() {
        binding.setupProgressBar.max = SetupPrefs.TOTAL_STEPS
        binding.setupProgressBar.setProgressCompat(setupStep, true)
        binding.txtSetupStepCounter.text = "Step $setupStep of ${SetupPrefs.TOTAL_STEPS}"

        binding.btnSetupBack.visibility = if (setupStep == 1) View.INVISIBLE else View.VISIBLE
        binding.btnSetupSkip.visibility = if (setupStep == 5 || setupStep == 6) View.VISIBLE else View.GONE
        binding.btnSetupNext.text = if (setupStep == SetupPrefs.TOTAL_STEPS) {
            getString(R.string.finish)
        } else {
            getString(R.string.next)
        }

        val body = binding.setupStepBody
        body.removeAllViews()

        when (setupStep) {
            1 -> {
                val iconBox = FrameLayout(this).apply {
                    background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_glass_icon)
                    layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                        bottomMargin = dp(22)
                    }
                    addView(ImageView(this@MainActivity).apply {
                        setImageResource(R.drawable.ic_keyboard)
                        layoutParams = FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER)
                    })
                }
                body.addView(iconBox)
                body.addView(stepTitle("Welcome to CalmKeys"))
                body.addView(stepSubtitle("A calm, private keyboard with offline English voice typing. Let's set it up in a few quick steps."))
            }
            2 -> {
                val enabled = isThisKeyboardEnabled()
                body.addView(stepTitle(if (enabled) "✓  Enable the keyboard" else "Enable the keyboard"))
                body.addView(stepSubtitle("Turn on CalmKeys inside Android's keyboard settings so you can use it in any app."))
                body.addView(setupActionButton(
                    label = if (enabled) "✓  Keyboard enabled" else "Open keyboard settings",
                    done = enabled
                ) {
                    startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                })
            }
            3 -> {
                val selected = isThisKeyboardSelected()
                body.addView(stepTitle(if (selected) "✓  Switch to CalmKeys" else "Switch to CalmKeys"))
                body.addView(stepSubtitle("Open the keyboard picker and select CalmKeys as your active keyboard."))
                body.addView(setupActionButton(
                    label = if (selected) "✓  CalmKeys selected" else "Open keyboard picker",
                    done = selected
                ) {
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showInputMethodPicker()
                })
            }
            4 -> {
                val granted = hasMicPermission()
                body.addView(stepTitle(if (granted) "✓  Allow the microphone" else "Allow the microphone"))
                body.addView(stepSubtitle("Used only for on-device English voice dictation. Audio never leaves your device."))
                body.addView(setupActionButton(
                    label = if (granted) "✓  Microphone allowed" else "Allow microphone",
                    done = granted
                ) {
                    if (!granted) requestMicPermission.launch(Manifest.permission.RECORD_AUDIO)
                })
            }
            5 -> {
                val anyDownloaded = VoiceModel.entries.any { dictationEngine.isModelDownloaded(it) }
                body.addView(stepTitle(if (anyDownloaded) "✓  Download a voice model" else "Download a voice model"))
                body.addView(stepSubtitle("Choose an offline English model. You can skip this and download later."))
                VoiceModel.entries.forEach { model ->
                    body.addView(buildSetupModelCard(model))
                }
            }
            6 -> {
                body.addView(stepTitle("Style, theme and height"))
                body.addView(stepSubtitle("Customize how CalmKeys looks and feels. You can skip or change this anytime."))
                body.addView(setupSettingRow("Style", appearancePrefs.getStyle().label) {
                    showStyleChooser { renderSetupStep() }
                })
                body.addView(setupSettingRow("Theme", appearancePrefs.getTheme().label) {
                    showThemeChooser { renderSetupStep() }
                })
                val isLandscape = appearancePrefs.isCurrentlyLandscape(this)
                body.addView(setupSettingRow("Keyboard height", "${appearancePrefs.getHeightPercent(isLandscape)}%") {
                    startActivity(Intent(this, KeyboardHeightActivity::class.java))
                })
            }
            7 -> {
                body.addView(stepTitle("Try typing and voice"))
                body.addView(stepSubtitle("Tap the box below to open CalmKeys, type a few words, or tap the mic to test dictation."))
                body.addView(EditText(this).apply {
                    hint = getString(R.string.test_input_hint)
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                    setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_hint))
                    background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_test_input)
                    gravity = Gravity.TOP or Gravity.START
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(150)
                    ).apply { topMargin = dp(18) }
                })
            }
        }
    }

    private fun buildSetupModelCard(model: VoiceModel): View {
        val isSelected = dictationEngine.getSelectedModel() == model
        val isDownloaded = dictationEngine.isModelDownloaded(model)
        val isDownloading = downloadingModelId == model.id

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_test_input)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }

            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val info = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(this@MainActivity).apply {
                text = if (isDownloaded) "✓  ${model.label}" else model.label
                setTextColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (isDownloaded) R.color.accent_teal else R.color.text_primary
                    )
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            info.addView(TextView(this@MainActivity).apply {
                text = when {
                    isDownloading -> "${model.sizeLabel} · $downloadProgressPct%"
                    isDownloaded -> "${model.sizeLabel} · Downloaded"
                    isSelected -> "${model.sizeLabel} · Selected"
                    else -> model.sizeLabel
                }
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            })
            row.addView(info)

            row.addView(MaterialButton(this@MainActivity).apply {
                text = when {
                    isDownloading -> "$downloadProgressPct%"
                    isDownloaded -> "Ready"
                    else -> getString(R.string.download_model)
                }
                isEnabled = !isDownloading && !isDownloaded
                isAllCaps = false
                setTextColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (isDownloaded) R.color.accent_teal else R.color.text_on_teal
                    )
                )
                backgroundTintList = ContextCompat.getColorStateList(
                    this@MainActivity,
                    if (isDownloaded) R.color.accent_teal_soft else R.color.accent_teal
                )
                cornerRadius = dp(10)
                setOnClickListener {
                    dictationEngine.setSelectedModel(model)
                    startModelDownload(model)
                }
            })
            addView(row)

            if (isDownloading) {
                addView(LinearProgressIndicator(this@MainActivity).apply {
                    max = 100
                    progress = downloadProgressPct
                    setIndicatorColor(ContextCompat.getColor(this@MainActivity, R.color.accent_teal))
                    trackColor = ContextCompat.getColor(this@MainActivity, R.color.bg_canvas)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(8) }
                })
            }

            setOnClickListener {
                dictationEngine.setSelectedModel(model)
                refreshModelCard()
                renderSetupStep()
            }
        }
    }

    private fun stepTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun stepSubtitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setLineSpacing(dp(3).toFloat(), 1f)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
    }

    private fun setupActionButton(label: String, done: Boolean, onClick: () -> Unit): MaterialButton =
        MaterialButton(this).apply {
            text = label
            isAllCaps = false
            setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (done) R.color.accent_teal else R.color.text_on_teal
                )
            )
            backgroundTintList = ContextCompat.getColorStateList(
                this@MainActivity,
                if (done) R.color.accent_teal_soft else R.color.accent_teal
            )
            cornerRadius = dp(14)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52)
            ).apply { topMargin = dp(22) }
            setOnClickListener { onClick() }
        }

    private fun setupSettingRow(title: String, value: String, onClick: () -> Unit): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_test_input)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }

            addView(TextView(this@MainActivity).apply {
                text = title
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(this@MainActivity).apply {
                text = value
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.accent_teal))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            })
            setOnClickListener { onClick() }
        }

    private fun refreshAllStates() {
        updateKeyboardSetupButtons()
        updateMicButtonState(hasMicPermission())
        refreshModelCard()
        refreshAppearanceCards()
    }

    private fun refreshAppearanceCards() {
        binding.txtStyleValue.text = appearancePrefs.getStyle().label
        binding.txtThemeValue.text = appearancePrefs.getTheme().label
        val isLandscape = appearancePrefs.isCurrentlyLandscape(this)
        val pct = appearancePrefs.getHeightPercent(isLandscape)
        binding.txtKeyboardHeightValue.text = "$pct%"
    }

    private fun showStyleChooser(onChanged: (() -> Unit)? = null) {
        val styles = KeyboardStyle.entries.toTypedArray()
        val current = appearancePrefs.getStyle()
        val labels = styles.map { it.label }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Keyboard style")
            .setSingleChoiceItems(labels, styles.indexOf(current)) { dialog, which ->
                appearancePrefs.setStyle(styles[which])
                refreshAppearanceCards()
                onChanged?.invoke()
                dialog.dismiss()
            }
            .show()
    }

    private fun showThemeChooser(onChanged: (() -> Unit)? = null) {
        val themes = KeyboardTheme.entries.toTypedArray()
        val current = appearancePrefs.getTheme()
        val labels = themes.map { it.label }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Keyboard theme")
            .setSingleChoiceItems(labels, themes.indexOf(current)) { dialog, which ->
                appearancePrefs.setTheme(themes[which])
                refreshAppearanceCards()
                onChanged?.invoke()
                dialog.dismiss()
            }
            .show()
    }

    private fun updateKeyboardSetupButtons(
        enabled: Boolean = isThisKeyboardEnabled(),
        selected: Boolean = isThisKeyboardSelected()
    ) {
        binding.btnEnableKeyboard.text = if (enabled) {
            "✓  ${getString(R.string.enable_keyboard)}"
        } else {
            getString(R.string.enable_keyboard)
        }
        binding.btnEnableKeyboard.backgroundTintList = ContextCompat.getColorStateList(
            this,
            if (enabled) R.color.accent_teal_soft else R.color.accent_teal
        )
        binding.btnEnableKeyboard.setTextColor(
            ContextCompat.getColor(
                this,
                if (enabled) R.color.accent_teal else R.color.text_on_teal
            )
        )

        binding.btnSelectKeyboard.text = if (selected) {
            "✓  ${getString(R.string.select_keyboard)}"
        } else {
            getString(R.string.select_keyboard)
        }
        binding.btnSelectKeyboard.setTextColor(
            ContextCompat.getColor(
                this,
                if (selected) R.color.accent_teal else R.color.text_primary
            )
        )
        binding.btnSelectKeyboard.strokeColor = ContextCompat.getColorStateList(
            this,
            if (selected) R.color.accent_teal_dark else R.color.stroke_subtle
        )
    }

    private fun isThisKeyboardEnabled(): Boolean {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        return imm.enabledInputMethodList.any { it.packageName == packageName }
    }

    private fun isThisKeyboardSelected(): Boolean {
        val defaultIme = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return defaultIme?.startsWith("$packageName/") == true
    }

    private fun showModelChooser() {
        val models = VoiceModel.entries.toTypedArray()
        val current = dictationEngine.getSelectedModel()
        val labels = models.map { model ->
            val downloaded = if (dictationEngine.isModelDownloaded(model)) " · Downloaded" else ""
            "${model.label} (${model.sizeLabel}, English)$downloaded"
        }.toTypedArray()

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(R.string.choose_voice_model)
            .setSingleChoiceItems(labels, models.indexOf(current)) { dialog, which ->
                dictationEngine.setSelectedModel(models[which])
                refreshModelCard()
                dialog.dismiss()
            }
            .show()
    }

    private fun startModelDownload(model: VoiceModel) {
        if (downloadingModelId != null) {
            Toast.makeText(this, "Wait for the current download to finish", Toast.LENGTH_SHORT).show()
            return
        }
        downloadingModelId = model.id
        downloadProgressPct = 0
        showDownloadState()

        dictationEngine.downloadModel(
            model = model,
            onProgress = { pct ->
                downloadProgressPct = pct
                visibleScreen?.get()?.showDownloadState()
            },
            onComplete = {
                downloadingModelId = null
                downloadProgressPct = 0
                visibleScreen?.get()?.showDownloadState()
            },
            onError = { message ->
                downloadingModelId = null
                downloadProgressPct = 0
                visibleScreen?.get()?.let { screen ->
                    screen.showDownloadState()
                    Toast.makeText(screen, message, Toast.LENGTH_LONG).show()
                }
            }
        )
    }

    private fun showDownloadState() {
        if (isDestroyed) return
        refreshModelCard()
        if (isSetupVisible && setupStep == 5) renderSetupStep()
    }

    private fun refreshModelCard() {
        val chosen = dictationEngine.getSelectedModel()
        val isDownloaded = dictationEngine.isModelDownloaded(chosen)
        val isDownloading = downloadingModelId == chosen.id

        binding.txtModelName.text = chosen.label
        binding.txtModelMeta.text = when {
            isDownloading -> "${chosen.sizeLabel} · Downloading…"
            isDownloaded -> "${chosen.sizeLabel} · Downloaded"
            else -> chosen.sizeLabel
        }

        binding.modelProgress.visibility = if (isDownloading) View.VISIBLE else View.GONE
        if (isDownloading) binding.modelProgress.setProgressCompat(downloadProgressPct, false)
        binding.btnModelAction.isEnabled = !isDownloading

        if (isDownloaded) {
            binding.btnModelAction.text = getString(R.string.delete_model)
            binding.btnModelAction.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            binding.btnModelAction.strokeColor =
                ContextCompat.getColorStateList(this, R.color.stroke_subtle)
        } else {
            binding.btnModelAction.text = getString(R.string.download_model)
            binding.btnModelAction.setTextColor(ContextCompat.getColor(this, R.color.accent_teal))
            binding.btnModelAction.strokeColor =
                ContextCompat.getColorStateList(this, R.color.accent_teal_dark)
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    private fun updateMicButtonState(granted: Boolean) {
        binding.btnMicPermission.text = if (granted) {
            "✓  ${getString(R.string.mic_permission)}"
        } else {
            getString(R.string.mic_permission)
        }
        if (granted) {
            binding.btnMicPermission.setTextColor(ContextCompat.getColor(this, R.color.accent_teal))
            binding.btnMicPermission.strokeColor =
                ContextCompat.getColorStateList(this, R.color.accent_teal_dark)
        } else {
            binding.btnMicPermission.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            binding.btnMicPermission.strokeColor =
                ContextCompat.getColorStateList(this, R.color.stroke_subtle)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}
