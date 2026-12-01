package com.example.dunbargraph.data.relationship

import android.content.Context
import com.example.dunbargraph.domain.relationship.PartnerReviewPolicy

/**
 * Manages partner review confirmation state in app-private SharedPreferences.
 * Zero PII: keyed strictly by cryptographic node_id.
 */
class PartnerReviewManager(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getConfirmedRing(nodeId: String): Int? {
        if (!prefs.contains(nodeId)) return null
        val stored = prefs.getInt(nodeId, PartnerReviewPolicy.CONFIRMED_OUTER_RING)
        return if (stored == PartnerReviewPolicy.CONFIRMED_OUTER_RING) null else stored
    }

    fun hasConfirmed(nodeId: String): Boolean {
        return prefs.contains(nodeId)
    }

    fun confirmPartner(nodeId: String, currentRing: Int?) {
        val toStore = currentRing ?: PartnerReviewPolicy.CONFIRMED_OUTER_RING
        prefs.edit().putInt(nodeId, toStore).apply()
    }

    fun clearConfirmation(nodeId: String) {
        prefs.edit().remove(nodeId).apply()
    }

    companion object {
        const val PREFS_NAME = "partner_review_prefs"
    }
}
