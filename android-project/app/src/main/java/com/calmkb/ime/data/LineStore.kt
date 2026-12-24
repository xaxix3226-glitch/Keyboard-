package com.calmkb.ime.data

import android.content.Context

/** A user-edited list kept on the phone, one entry per line. */
class LineStore(context: Context, name: String) {

    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun text(): String = prefs.getString("entries", "").orEmpty()

    fun lines(): List<String> = text().split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    fun save(text: String) {
        prefs.edit().putString("entries", text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")).apply()
    }

    fun add(entry: String) = save(text() + "\n" + entry.replace('\n', ' '))

    fun remove(entry: String) = save(lines().filter { it != entry }.joinToString("\n"))

    /** Entries written as "short=long form". */
    fun shortForms(): Map<String, String> = lines().mapNotNull { line ->
        val short = line.substringBefore('=', "").trim().lowercase()
        val long = line.substringAfter('=', "").trim()
        if (short.isEmpty() || long.isEmpty()) null else short to long
    }.toMap()

    companion object {
        const val PHRASES = "calmkeys_quick_phrases"
        const val SHORT_FORMS = "calmkeys_short_forms"
    }
}
