package com.example.dunbargraph.domain.relationship

/**
 * Pure Kotlin evaluation for the "Still your partner?" review prompt.
 * Zero Android dependencies.
 *
 * Rules:
 * - Prompts only if:
 *   1. type == "ROMANTIC_PARTNER"
 *   2. currentRing is 50, 150, or null (outside the rings)
 *   3. confirmedRing != currentRing
 */
object PartnerReviewPolicy {

    const val CONFIRMED_OUTER_RING: Int = -1

    /**
     * Determines whether a contact should show the "Review relationship type" prompt.
     *
     * @param type relationship type
     * @param currentRing current ring: 5, 15, 50, 150, or null for outside
     * @param confirmedRing ring at which the user previously confirmed partner status, or null/sentinel if not confirmed
     */
    fun shouldPromptPartnerReview(
        type: String,
        currentRing: Int?,
        confirmedRing: Int? = null
    ): Boolean {
        if (type != "ROMANTIC_PARTNER") return false
        val isTargetRing = currentRing == 50 || currentRing == 150 || currentRing == null
        if (!isTargetRing) return false

        return when {
            confirmedRing == null && currentRing == null -> true
            confirmedRing == CONFIRMED_OUTER_RING && currentRing == null -> false
            else -> confirmedRing != currentRing
        }
    }

    /**
     * Builds the neutral review message based on whether ring is non-null or null.
     */
    fun buildPartnerReviewMessage(ring: Int?): String {
        return if (ring != null) {
            "This contact is now in ring $ring. If the relationship has changed, you can update its type. This changes the silence rules used for this contact."
        } else {
            "This contact is now outside the rings. If the relationship has changed, you can update its type. This changes the silence rules used for this contact."
        }
    }
}

