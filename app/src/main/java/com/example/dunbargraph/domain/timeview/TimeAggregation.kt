package com.example.dunbargraph.domain.timeview

import com.example.dunbargraph.domain.scoring.ClosenessEstimate
import java.time.Duration
import java.time.Instant
import java.util.Locale

/**
 * Pure Kotlin aggregation for the Time view (unweighted logged hours per contact & ring budget).
 * Zero Android dependencies. Display-only; never uses closeness weights or scores.
 */
object TimeAggregation {

    enum class TimeWindow(val days: Int?, val label: String, val descriptionPhrase: String) {
        DAYS_30(30, "30 days", "in the last 30 days"),
        DAYS_90(90, "90 days", "in the last 90 days"),
        ALL_TIME(null, "All time", "all time")
    }

    enum class ChannelPattern {
        SOLID,
        DIAGONAL,
        DOTS,
        CROSS,
        HORIZONTAL_LINES,
        VERTICAL_LINES,
        PLAIN_OUTLINE
    }

    data class NodeInput(
        val nodeId: String,
        val initials: String,
        val currentRing: Int?
    )

    data class TouchpointInput(
        val nodeId: String,
        val timestamp: Instant,
        val channel: String,
        val durationBucket: String?
    )

    data class NodeTimeSummary(
        val nodeId: String,
        val initials: String,
        val currentRing: Int?,
        val totalMinutes: Double,
        val hours: Double,
        val minutesByChannel: Map<String, Double>
    )

    data class RingBudgetSegment(
        val ring: Int?,
        val label: String,
        val minutes: Double,
        val fraction: Double
    )

    data class RingBudget(
        val totalMinutes: Double,
        val segments: List<RingBudgetSegment>,
        val fractionsByRing: Map<Int?, Double>,
        val inner5Fraction: Double,
        val inner15CumulativeFraction: Double
    )

    data class Result(
        val window: TimeWindow,
        val entries: List<NodeTimeSummary>,
        val noLoggedTimeCount: Int,
        val totalMinutes: Double,
        val totalHours: Double,
        val ringBudget: RingBudget?
    )

    val CANONICAL_RINGS: List<Int?> = listOf(5, 15, 50, 150, null)

    val CANONICAL_CHANNELS: List<String> = listOf(
        "IN_PERSON",
        "VIDEO_CALL",
        "PHONE_CALL",
        "VOICE_NOTE",
        "TEXT",
        "SOCIAL_REACTION",
        "UNSPECIFIED"
    )

    /**
     * Reuses ClosenessEstimate's exact bucket-to-minutes mapping without duplication.
     */
    fun minutesForBucket(bucket: String?): Double {
        return ClosenessEstimate.durationBucketMinutes(bucket)
    }

    fun normalizeChannel(channel: String): String {
        val upper = channel.trim().uppercase(Locale.US)
        return if (upper in CANONICAL_CHANNELS) upper else "UNSPECIFIED"
    }

    fun patternForChannel(channel: String): ChannelPattern {
        return when (normalizeChannel(channel)) {
            "IN_PERSON" -> ChannelPattern.SOLID
            "VIDEO_CALL" -> ChannelPattern.DIAGONAL
            "PHONE_CALL" -> ChannelPattern.DOTS
            "VOICE_NOTE" -> ChannelPattern.CROSS
            "TEXT" -> ChannelPattern.HORIZONTAL_LINES
            "SOCIAL_REACTION" -> ChannelPattern.VERTICAL_LINES
            else -> ChannelPattern.PLAIN_OUTLINE
        }
    }

    fun channelDisplayLabel(channel: String): String {
        return when (normalizeChannel(channel)) {
            "IN_PERSON" -> "In Person"
            "VIDEO_CALL" -> "Video Call"
            "PHONE_CALL" -> "Phone Call"
            "VOICE_NOTE" -> "Voice Note"
            "TEXT" -> "Text"
            "SOCIAL_REACTION" -> "Social Reaction"
            else -> "Unspecified"
        }
    }

    fun channelSpeechLabel(channel: String): String {
        return when (normalizeChannel(channel)) {
            "IN_PERSON" -> "in person"
            "VIDEO_CALL" -> "video call"
            "PHONE_CALL" -> "phone"
            "VOICE_NOTE" -> "voice note"
            "TEXT" -> "text"
            "SOCIAL_REACTION" -> "social reaction"
            else -> "unspecified"
        }
    }

    fun ringLabel(ring: Int?): String {
        return when (ring) {
            5, 15, 50, 150 -> "Ring $ring"
            null -> "Outside rings"
            else -> "Ring $ring"
        }
    }

    fun isWithinWindow(
        timestamp: Instant,
        now: Instant,
        window: TimeWindow
    ): Boolean {
        if (timestamp.isAfter(now)) return false
        val windowDays = window.days ?: return true
        val windowStart = now.minus(Duration.ofDays(windowDays.toLong()))
        return !timestamp.isBefore(windowStart)
    }

    fun aggregate(
        nodes: List<NodeInput>,
        touchpoints: List<TouchpointInput>,
        now: Instant,
        window: TimeWindow
    ): Result {
        val nodeMap = nodes.associateBy { it.nodeId }
        val minutesPerNode = mutableMapOf<String, Double>()
        val channelMinutesPerNode = mutableMapOf<String, MutableMap<String, Double>>()

        for (tp in touchpoints) {
            if (!nodeMap.containsKey(tp.nodeId)) continue
            if (!isWithinWindow(tp.timestamp, now, window)) continue

            val mins = minutesForBucket(tp.durationBucket)
            val normChannel = normalizeChannel(tp.channel)

            minutesPerNode[tp.nodeId] = (minutesPerNode[tp.nodeId] ?: 0.0) + mins
            val nodeChannels = channelMinutesPerNode.getOrPut(tp.nodeId) { mutableMapOf() }
            nodeChannels[normChannel] = (nodeChannels[normChannel] ?: 0.0) + mins
        }

        val entries = mutableListOf<NodeTimeSummary>()
        var noLoggedTimeCount = 0
        val minutesByRing = mutableMapOf<Int?, Double>()
        for (ring in CANONICAL_RINGS) {
            minutesByRing[ring] = 0.0
        }

        for (node in nodes) {
            val totalMins = minutesPerNode[node.nodeId] ?: 0.0
            if (totalMins <= 0.0) {
                noLoggedTimeCount++
            } else {
                val channels = channelMinutesPerNode[node.nodeId]?.toMap() ?: emptyMap()
                entries.add(
                    NodeTimeSummary(
                        nodeId = node.nodeId,
                        initials = node.initials,
                        currentRing = node.currentRing,
                        totalMinutes = totalMins,
                        hours = totalMins / 60.0,
                        minutesByChannel = channels
                    )
                )
                val ringKey = if (node.currentRing in listOf(5, 15, 50, 150)) node.currentRing else null
                minutesByRing[ringKey] = (minutesByRing[ringKey] ?: 0.0) + totalMins
            }
        }

        // Sort by hours descending, ties by nodeId
        val sortedEntries = entries.sortedWith(
            compareByDescending<NodeTimeSummary> { it.hours }
                .thenBy { it.nodeId }
        )

        val totalMinutes = sortedEntries.sumOf { it.totalMinutes }
        val ringBudget = if (totalMinutes > 0.0) {
            val fractions = mutableMapOf<Int?, Double>()
            val segments = CANONICAL_RINGS.map { ring ->
                val mins = minutesByRing[ring] ?: 0.0
                val frac = mins / totalMinutes
                fractions[ring] = frac
                RingBudgetSegment(
                    ring = ring,
                    label = ringLabel(ring),
                    minutes = mins,
                    fraction = frac
                )
            }
            val inner5Frac = fractions[5] ?: 0.0
            val inner15Frac = inner5Frac + (fractions[15] ?: 0.0)
            RingBudget(
                totalMinutes = totalMinutes,
                segments = segments,
                fractionsByRing = fractions,
                inner5Fraction = inner5Frac,
                inner15CumulativeFraction = inner15Frac
            )
        } else {
            null
        }

        return Result(
            window = window,
            entries = sortedEntries,
            noLoggedTimeCount = noLoggedTimeCount,
            totalMinutes = totalMinutes,
            totalHours = totalMinutes / 60.0,
            ringBudget = ringBudget
        )
    }

    fun formatApproximateHoursLabel(hours: Double): String {
        return String.format(Locale.US, "≈ %.1f h", hours)
    }

    fun formatChannelHoursCompact(hours: Double): String {
        val formatted = String.format(Locale.US, "%.2f", hours)
        return if (formatted.endsWith("0") && !formatted.endsWith(".0")) {
            formatted.dropLast(1)
        } else {
            formatted
        }
    }

    /**
     * Accessibility description for each contact's bar, e.g.:
     * "SJ, ring 50, about 6.3 hours in the last 90 days: in person 5.0, phone 1.25, text 0.05"
     */
    fun buildBarContentDescription(
        entry: NodeTimeSummary,
        window: TimeWindow
    ): String {
        val ringPhrase = if (entry.currentRing != null) {
            "ring ${entry.currentRing}"
        } else {
            "outside the rings"
        }
        val approxHours = String.format(Locale.US, "%.1f", entry.hours)
        val sortedChannels = entry.minutesByChannel.entries
            .filter { it.value > 0.0 }
            .sortedWith(
                compareByDescending<Map.Entry<String, Double>> { it.value }
                    .thenBy { CANONICAL_CHANNELS.indexOf(it.key).let { idx -> if (idx == -1) Int.MAX_VALUE else idx } }
            )
            .joinToString(", ") { (ch, mins) ->
                "${channelSpeechLabel(ch)} ${formatChannelHoursCompact(mins / 60.0)}"
            }

        val prefix = "${entry.initials}, $ringPhrase, about $approxHours hours ${window.descriptionPhrase}"
        return if (sortedChannels.isNotEmpty()) "$prefix: $sortedChannels" else prefix
    }
}
