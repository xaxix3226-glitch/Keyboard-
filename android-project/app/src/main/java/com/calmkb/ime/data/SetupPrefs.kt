package com.calmkb.ime.data

import android.content.Context

/**
 * Remembers first-time setup walkthrough progress locally so users resume where they left off
 * and can re-run setup anytime via "Run setup again".
 */
class SetupPrefs(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isCompleted(): Boolean = prefs.getBoolean(KEY_COMPLETED, false)

    fun setCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_COMPLETED, completed).apply()
    }

    fun getCurrentStep(): Int = prefs.getInt(KEY_STEP, 1).coerceIn(1, TOTAL_STEPS)

    fun setCurrentStep(step: Int) {
        prefs.edit().putInt(KEY_STEP, step.coerceIn(1, TOTAL_STEPS)).apply()
    }

    fun reset() {
        prefs.edit()
            .putBoolean(KEY_COMPLETED, false)
            .putInt(KEY_STEP, 1)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "calmkeys_setup"
        private const val KEY_COMPLETED = "setup_completed"
        private const val KEY_STEP = "setup_current_step"
        const val TOTAL_STEPS = 7
    }
}
