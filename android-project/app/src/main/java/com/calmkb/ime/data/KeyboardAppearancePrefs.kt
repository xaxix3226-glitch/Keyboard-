package com.calmkb.ime.data

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

enum class KeyboardStyle(val id: String, val label: String) {
    FROST_GLASS("frost_glass", "Frost Glass"),
    CRYSTAL_EDGE("crystal_edge", "Crystal Edge"),
    PILL("pill", "Pill"),
    BUBBLE("bubble", "Bubble"),
    ONE_PANE("one_pane", "One Pane"),
    FLOATING("floating", "Floating"),
    SPLIT("split", "Split"),
    ONE_HANDED("one_handed", "One-Handed");

    companion object {
        fun fromId(id: String?): KeyboardStyle =
            entries.firstOrNull { it.id == id } ?: FROST_GLASS
    }
}

enum class KeyboardTheme(
    val id: String,
    val label: String,
    val bgTop: Int,
    val bgBottom: Int,
    val letterKeyFill: Int,
    val altKeyFill: Int,
    val keyStroke: Int,
    val glyphColor: Int,
    val glyphMutedColor: Int,
    val enterFill: Int,
    val enterGlyph: Int,
    val isLight: Boolean = false
) {
    ROSE_GOLD(
        id = "rose_gold", label = "Rose Gold",
        bgTop = Color.parseColor("#8E5F5A"), bgBottom = Color.parseColor("#D8A684"),
        letterKeyFill = Color.parseColor("#47FFFFFF"), altKeyFill = Color.parseColor("#24FFFFFF"),
        keyStroke = Color.parseColor("#66FFE0C8"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#B3FFFFFF"),
        enterFill = Color.parseColor("#F5C97B"), enterGlyph = Color.parseColor("#2D1E10")
    ),
    MIDNIGHT_TEAL(
        id = "midnight_teal", label = "Midnight Teal",
        bgTop = Color.parseColor("#0B1F23"), bgBottom = Color.parseColor("#18484E"),
        letterKeyFill = Color.parseColor("#3DFFFFFF"), altKeyFill = Color.parseColor("#1CFFFFFF"),
        keyStroke = Color.parseColor("#662DD4BF"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#99FFFFFF"),
        enterFill = Color.parseColor("#2563EB"), enterGlyph = Color.WHITE
    ),
    DEEP_OCEAN(
        id = "deep_ocean", label = "Deep Ocean",
        bgTop = Color.parseColor("#0B2147"), bgBottom = Color.parseColor("#1B4F9A"),
        letterKeyFill = Color.parseColor("#3FFFFFFF"), altKeyFill = Color.parseColor("#1EFFFFFF"),
        keyStroke = Color.parseColor("#7360A5FA"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#99FFFFFF"),
        enterFill = Color.parseColor("#3B82F6"), enterGlyph = Color.WHITE
    ),
    AURORA(
        id = "aurora", label = "Aurora",
        bgTop = Color.parseColor("#0F2D36"), bgBottom = Color.parseColor("#276E67"),
        letterKeyFill = Color.parseColor("#3DFFFFFF"), altKeyFill = Color.parseColor("#1CFFFFFF"),
        keyStroke = Color.parseColor("#66A78BFA"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#99FFFFFF"),
        enterFill = Color.parseColor("#A78BFA"), enterGlyph = Color.parseColor("#1A1333")
    ),
    LAVENDER_MIST(
        id = "lavender_mist", label = "Lavender Mist",
        bgTop = Color.parseColor("#4B3F72"), bgBottom = Color.parseColor("#7E73B5"),
        letterKeyFill = Color.parseColor("#44FFFFFF"), altKeyFill = Color.parseColor("#22FFFFFF"),
        keyStroke = Color.parseColor("#73EDE9FE"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#A8FFFFFF"),
        enterFill = Color.parseColor("#C4B5FD"), enterGlyph = Color.parseColor("#241942")
    ),
    EMERALD(
        id = "emerald", label = "Emerald",
        bgTop = Color.parseColor("#0A3327"), bgBottom = Color.parseColor("#166B4E"),
        letterKeyFill = Color.parseColor("#3DFFFFFF"), altKeyFill = Color.parseColor("#1CFFFFFF"),
        keyStroke = Color.parseColor("#6634D399"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#99FFFFFF"),
        enterFill = Color.parseColor("#6EE7B7"), enterGlyph = Color.parseColor("#052E1C")
    ),
    RUBY(
        id = "ruby", label = "Ruby",
        bgTop = Color.parseColor("#420D1A"), bgBottom = Color.parseColor("#7D1F34"),
        letterKeyFill = Color.parseColor("#3FFFFFFF"), altKeyFill = Color.parseColor("#1EFFFFFF"),
        keyStroke = Color.parseColor("#66FB7185"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#99FFFFFF"),
        enterFill = Color.parseColor("#FB7185"), enterGlyph = Color.parseColor("#3B0A14")
    ),
    PEARL(
        id = "pearl", label = "Pearl (light)",
        bgTop = Color.parseColor("#E6ECF4"), bgBottom = Color.parseColor("#F5F8FC"),
        letterKeyFill = Color.parseColor("#CCFFFFFF"), altKeyFill = Color.parseColor("#73DCE4EE"),
        keyStroke = Color.parseColor("#80CBD5E1"), glyphColor = Color.parseColor("#1E293B"), glyphMutedColor = Color.parseColor("#7A334155"),
        enterFill = Color.parseColor("#3B82F6"), enterGlyph = Color.WHITE,
        isLight = true
    ),
    GRAPHITE(
        id = "graphite", label = "Graphite",
        bgTop = Color.parseColor("#181B20"), bgBottom = Color.parseColor("#2C323B"),
        letterKeyFill = Color.parseColor("#3BFFFFFF"), altKeyFill = Color.parseColor("#1BFFFFFF"),
        keyStroke = Color.parseColor("#59CBD5E1"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#99FFFFFF"),
        enterFill = Color.parseColor("#CBD5E1"), enterGlyph = Color.parseColor("#111827")
    ),
    BERRY_DUSK(
        id = "berry_dusk", label = "Berry Dusk",
        bgTop = Color.parseColor("#2F1636"), bgBottom = Color.parseColor("#6E2D62"),
        letterKeyFill = Color.parseColor("#3FFFFFFF"), altKeyFill = Color.parseColor("#1EFFFFFF"),
        keyStroke = Color.parseColor("#66F472B6"), glyphColor = Color.WHITE, glyphMutedColor = Color.parseColor("#99FFFFFF"),
        enterFill = Color.parseColor("#F472B6"), enterGlyph = Color.parseColor("#380C24")
    );

    companion object {
        fun fromId(id: String?): KeyboardTheme =
            entries.firstOrNull { it.id == id } ?: MIDNIGHT_TEAL
    }
}

class KeyboardAppearancePrefs(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getStyle(): KeyboardStyle =
        KeyboardStyle.fromId(prefs.getString(KEY_STYLE, KeyboardStyle.FROST_GLASS.id))

    fun setStyle(style: KeyboardStyle) {
        prefs.edit().putString(KEY_STYLE, style.id).apply()
    }

    fun getTheme(): KeyboardTheme =
        KeyboardTheme.fromId(prefs.getString(KEY_THEME, KeyboardTheme.MIDNIGHT_TEAL.id))

    fun setTheme(theme: KeyboardTheme) {
        prefs.edit().putString(KEY_THEME, theme.id).apply()
    }

    fun isOneHandedLeft(): Boolean = prefs.getBoolean(KEY_ONE_HANDED_LEFT, false)

    fun setOneHandedLeft(left: Boolean) {
        prefs.edit().putBoolean(KEY_ONE_HANDED_LEFT, left).apply()
    }

    fun getHeightPercent(isLandscape: Boolean): Int {
        val key = if (isLandscape) KEY_HEIGHT_LANDSCAPE else KEY_HEIGHT_PORTRAIT
        val defaultPct = if (isLandscape) DEFAULT_LANDSCAPE_PCT else DEFAULT_PORTRAIT_PCT
        return prefs.getInt(key, defaultPct).coerceIn(MIN_HEIGHT_PCT, MAX_HEIGHT_PCT)
    }

    fun setHeightPercent(isLandscape: Boolean, percent: Int) {
        val key = if (isLandscape) KEY_HEIGHT_LANDSCAPE else KEY_HEIGHT_PORTRAIT
        prefs.edit().putInt(key, percent.coerceIn(MIN_HEIGHT_PCT, MAX_HEIGHT_PCT)).apply()
    }

    fun resetHeightPercent(isLandscape: Boolean): Int {
        val defaultPct = if (isLandscape) DEFAULT_LANDSCAPE_PCT else DEFAULT_PORTRAIT_PCT
        setHeightPercent(isLandscape, defaultPct)
        return defaultPct
    }

    fun isCurrentlyLandscape(context: Context): Boolean =
        context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    companion object {
        private const val PREFS_NAME = "calmkeys_appearance"
        private const val KEY_STYLE = "keyboard_style"
        private const val KEY_THEME = "keyboard_theme"
        private const val KEY_ONE_HANDED_LEFT = "one_handed_left"
        private const val KEY_HEIGHT_PORTRAIT = "height_pct_portrait"
        private const val KEY_HEIGHT_LANDSCAPE = "height_pct_landscape"

        const val MIN_HEIGHT_PCT = 25
        const val MAX_HEIGHT_PCT = 55
        const val DEFAULT_PORTRAIT_PCT = 38
        const val DEFAULT_LANDSCAPE_PCT = 45
    }
}
