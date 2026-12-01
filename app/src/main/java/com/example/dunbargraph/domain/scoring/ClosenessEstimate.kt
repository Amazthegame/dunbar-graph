package com.example.dunbargraph.domain.scoring

import java.time.Duration
import java.time.Instant

/**
 * Pure Kotlin closeness estimation model (version: "v1-assumed").
 * Strictly separate from DunbarEngine: descriptive/display only.
 * Does NOT change ring assignment, drift state, decay, promotion, or any engine output.
 * Takes "now" as a parameter so the simulation slider affects display only.
 */
object ClosenessEstimate {

    const val SCORING_MODEL_VERSION = "v1-assumed"

    data class TouchpointData(
        val timestamp: Instant,
        val channel: String = "UNSPECIFIED",
        val durationBucket: String? = null,
        val activity: String? = null,
        val episodeTags: List<String> = emptyList()
    )

    data class EstimateResult(
        val measuredCloseness: Double,
        val anchorTime: Instant,
        val estimatedCloseness: Double,
        val isStale: Boolean,
        val weightedHours: Double,
        val trailing90dHours: Double,
        val gain: Double,
        val decay: Double
    )

    /**
     * Duration in minutes mapped from coarse duration bucket:
     * LT5M: 3, 5_30M: 18, 30_120M: 75, 2_8H: 300, GT8H: 600, NULL: 5.
     */
    fun durationBucketMinutes(bucket: String?): Double {
        return when (bucket) {
            "LT5M" -> 3.0
            "5_30M" -> 18.0
            "30_120M" -> 75.0
            "2_8H" -> 300.0
            "GT8H" -> 600.0
            else -> 5.0
        }
    }

    /**
     * Channel weight:
     * IN_PERSON: 1.0, VIDEO_CALL: 0.9, PHONE_CALL: 0.5, VOICE_NOTE: 0.4,
     * TEXT: 0.3, SOCIAL_REACTION: 0.1, UNSPECIFIED: 0.3.
     */
    fun channelWeight(channel: String): Double {
        return when (channel.uppercase()) {
            "IN_PERSON" -> 1.0
            "VIDEO_CALL" -> 0.9
            "PHONE_CALL" -> 0.5
            "VOICE_NOTE" -> 0.4
            "TEXT" -> 0.3
            "SOCIAL_REACTION" -> 0.1
            else -> 0.3
        }
    }

    /**
     * Context weight: 0.5 if relationshipType is PROFESSIONAL / PROFESSIONAL_FUNCTIONAL, else 1.0.
     */
    fun contextWeight(relationshipType: String): Double {
        val rel = relationshipType.uppercase()
        return if (rel.startsWith("PROFESSIONAL")) 0.5 else 1.0
    }

    /**
     * Episode multiplier:
     * 1.5 if tags include any of CATCH_UP, JOKING, MEANINGFUL_TALK, AFFECTION.
     * 0.5 if the only tag is SMALL_TALK.
     * else 1.0.
     */
    fun episodeMultiplier(episodeTags: List<String>): Double {
        val upperTags = episodeTags.map { it.uppercase().trim() }.filter { it.isNotEmpty() }
        if (upperTags.isEmpty()) return 1.0

        val strivingTags = setOf("CATCH_UP", "JOKING", "MEANINGFUL_TALK", "AFFECTION")
        if (upperTags.any { it in strivingTags }) {
            return 1.5
        }
        if (upperTags.size == 1 && upperTags.first() == "SMALL_TALK") {
            return 0.5
        }
        return 1.0
    }

    /**
     * Computes the raw descriptive metric hours_90d:
     * unweighted sum of minutes / 60 over the trailing 90 days (now - 90 days < timestamp <= now).
     */
    fun computeTrailing90dHours(
        now: Instant,
        touchpoints: List<TouchpointData>
    ): Double {
        val windowStart = now.minus(Duration.ofDays(90))
        var totalMinutes = 0.0
        for (tp in touchpoints) {
            if (tp.timestamp.isAfter(windowStart) && !tp.timestamp.isAfter(now)) {
                totalMinutes += durationBucketMinutes(tp.durationBucket)
            }
        }
        return totalMinutes / 60.0
    }

    /**
     * Computes anchored closeness estimate.
     * If no anchor exists (anchorCloseness is null or anchorTime is null), returns null.
     */
    fun computeEstimate(
        now: Instant,
        anchorCloseness: Double?,
        anchorTime: Instant?,
        thresholdDays: Double?,
        silenceDays: Double,
        relationshipType: String,
        touchpoints: List<TouchpointData>
    ): EstimateResult? {
        if (anchorCloseness == null || anchorTime == null) {
            return null
        }

        // Count only touchpoints with anchorTime < timestamp <= now
        var weightedHours = 0.0
        val ctxWeight = contextWeight(relationshipType)

        for (tp in touchpoints) {
            if (tp.timestamp.isAfter(anchorTime) && !tp.timestamp.isAfter(now)) {
                val mins = durationBucketMinutes(tp.durationBucket)
                val chWeight = channelWeight(tp.channel)
                val epMult = episodeMultiplier(tp.episodeTags)
                weightedHours += (mins / 60.0) * chWeight * ctxWeight * epMult
            }
        }

        // G = min(2.0, 0.02 * weightedHours)
        val gain = Math.min(2.0, 0.02 * weightedHours)

        // overdueDays = max(0, silenceDays - thresholdDays) (0 if thresholdDays is null)
        val overdueDays = if (thresholdDays != null) {
            Math.max(0.0, silenceDays - thresholdDays)
        } else {
            0.0
        }

        // D = min(3.0, 0.5 * overdueDays / 30)
        val decay = Math.min(3.0, 0.5 * overdueDays / 30.0)

        // Estimate = clamp(A + G - D, 1, 10)
        val rawEstimate = anchorCloseness + gain - decay
        val clampedEstimate = Math.max(1.0, Math.min(10.0, rawEstimate))

        val daysSinceAnchor = Duration.between(anchorTime, now).toDays()
        val isStale = daysSinceAnchor > 180

        val trailing90dHours = computeTrailing90dHours(now, touchpoints)

        return EstimateResult(
            measuredCloseness = anchorCloseness,
            anchorTime = anchorTime,
            estimatedCloseness = clampedEstimate,
            isStale = isStale,
            weightedHours = weightedHours,
            trailing90dHours = trailing90dHours,
            gain = gain,
            decay = decay
        )
    }
}
