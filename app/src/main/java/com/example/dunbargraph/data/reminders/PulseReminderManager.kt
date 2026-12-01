package com.example.dunbargraph.data.reminders

import android.content.Context

/**
 * Manages pulse reminder opt-in state and last-notified day in app-private SharedPreferences.
 * Zero PII: stores boolean toggle and epoch day only.
 */
class PulseReminderManager(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isRemindersEnabled(): Boolean {
        return prefs.getBoolean(KEY_REMINDERS_ENABLED, false)
    }

    fun setRemindersEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REMINDERS_ENABLED, enabled).apply()
    }

    fun getLastNotifiedEpochDay(): Long {
        return prefs.getLong(KEY_LAST_NOTIFIED_EPOCH_DAY, 0L)
    }

    fun setLastNotifiedEpochDay(epochDay: Long) {
        prefs.edit().putLong(KEY_LAST_NOTIFIED_EPOCH_DAY, epochDay).apply()
    }

    companion object {
        const val PREFS_NAME = "dunbar_reminder_prefs"
        const val KEY_REMINDERS_ENABLED = "pulse_reminders_enabled"
        const val KEY_LAST_NOTIFIED_EPOCH_DAY = "pulse_reminders_last_notified_epoch_day"
    }
}
