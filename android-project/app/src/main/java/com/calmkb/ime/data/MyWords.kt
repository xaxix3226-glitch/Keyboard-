package com.calmkb.ime.data

import android.content.Context

/**
 * The user's own words and phrases (slang, short forms, other languages).
 * Anything saved here is never autocorrected or marked as a spelling mistake.
 */
class MyWords(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("calmkeys_my_words", Context.MODE_PRIVATE)

    /** Saved entries, one word or phrase per line. */
    fun text(): String = prefs.getString(KEY, "").orEmpty()

    fun save(text: String) {
        val cleaned = text.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        prefs.edit().putString(KEY, cleaned.joinToString("\n")).apply()
    }

    fun add(word: String) = save(text() + "\n" + word)

    /** Saves an unknown word once it has been typed [USES_TO_SAVE] times, so one-off typos are not kept. */
    fun noticeUnknown(word: String) {
        val key = "count_" + word.lowercase()
        val uses = prefs.getInt(key, 0) + 1
        if (uses >= USES_TO_SAVE) {
            prefs.edit().remove(key).apply()
            add(word)
        } else {
            prefs.edit().putInt(key, uses).apply()
        }
    }

    fun emails(): List<String> = text().split('\n').filter { '@' in it && ' ' !in it }

    fun contains(word: String): Boolean {
        val target = word.lowercase()
        return WORD.findAll(text()).any { it.value.lowercase() == target }
    }

    private companion object {
        const val KEY = "entries"
        const val USES_TO_SAVE = 3
        val WORD = Regex("[\\p{L}\\p{M}']+")
    }
}
