package com.example.dunbargraph.data.export

import android.content.Context
import java.util.UUID

/**
 * Manages the anonymous research participant code.
 *
 * Stored in app-private SharedPreferences.
 * Never derived from any device identifier or hardware serial.
 * Can be reset at any time by the participant.
 */
class ParticipantCodeManager(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getParticipantCode(): String {
        var code = prefs.getString(KEY_PARTICIPANT_CODE, null)
        if (code == null) {
            code = resetParticipantCode()
        }
        return code
    }

    fun resetParticipantCode(): String {
        val newCode = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_PARTICIPANT_CODE, newCode).apply()
        return newCode
    }

    companion object {
        private const val PREFS_NAME = "dunbar_research_export_prefs"
        private const val KEY_PARTICIPANT_CODE = "research_participant_code"
    }
}
