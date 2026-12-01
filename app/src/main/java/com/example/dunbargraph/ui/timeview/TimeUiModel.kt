package com.example.dunbargraph.ui.timeview

import com.example.dunbargraph.domain.timeview.TimeAggregation
import com.example.dunbargraph.domain.timeview.TimeAggregation.ChannelPattern
import com.example.dunbargraph.domain.timeview.TimeAggregation.TimeWindow
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

data class TimeBarChannelSegment(
    val channel: String,
    val label: String,
    val pattern: ChannelPattern,
    val minutes: Double,
    val hours: Double
)

data class TimeBarUiModel(
    val nodeId: String,
    val initials: String,
    val currentRing: Int?,
    val ringChipLabel: String,
    val hours: Double,
    val hoursLabel: String,
    val segments: List<TimeBarChannelSegment>,
    val contentDescription: String
)

data class TimeRingBudgetSegmentUiModel(
    val ring: Int?,
    val label: String,
    val percentageLabel: String,
    val fraction: Double
)

data class TimeLegendItem(
    val channel: String,
    val label: String,
    val pattern: ChannelPattern
)

data class TimeViewUiModel(
    val window: TimeWindow,
    val showHallReference: Boolean,
    val bars: List<TimeBarUiModel>,
    val axisMaxHours: Double,
    val noLoggedTimeCount: Int,
    val noLoggedTimeText: String,
    val totalHoursLabel: String,
    val ringBudgetSegments: List<TimeRingBudgetSegmentUiModel>?,
    val inner5ShareLabel: String?,
    val inner15CumulativeShareLabel: String?,
    val legendItems: List<TimeLegendItem>,
    val budgetReferenceText: String,
    val hallReferenceText: String,
    val footnoteText: String
)

object TimeViewCopy {
    const val EMPTY_BUDGET_TEXT = "No logged time in this window"
    const val BUDGET_REFERENCE_TEXT =
        "Dunbar 2018 population reference: inner 5 about 40%, inner 15 about 60%"
    const val HALL_TOGGLE_LABEL = "Show Hall 2019 reference"
    const val HALL_REFERENCE_TEXT =
        "Hall 2019, two studies of new friendships (students about 3 weeks after meeting; adults about 3 months, retrospective). Hours at which the modelled chance of the higher label first passes 50%: casual friend vs acquaintance 43-94, friend vs casual friend 57-164, good or best friend vs friend 119-219. The author considers the larger figures likely inflated. Your logged hours start when you began logging. Not ring cut-offs."
    const val FOOTNOTE_TEXT =
        "Logged time only. Durations are bucketed, so hours are approximate. Time with household or family is often not logged. Bars show where logged time went, not the value of a relationship."
}

object TimeUiModelBuilder {

    fun ringChipLabel(ring: Int?): String {
        return when (ring) {
            5, 15, 50, 150 -> "Ring $ring"
            else -> "Outside"
        }
    }

    /**
     * Formats 3 axis tick labels (0, half, max).
     * When the largest value is under 10 hours, labels use 1 decimal (e.g., "0.0 h", "0.1 h", "0.2 h").
     * From 10 hours up, labels use whole hours (e.g., "0 h", "110 h", "220 h").
     */
    fun formatAxisTicks(axisMaxHours: Double): List<String> {
        val values = listOf(0.0, axisMaxHours * 0.5, axisMaxHours)
        return if (axisMaxHours < 10.0) {
            values.map { String.format(Locale.US, "%.1f h", it) }
        } else {
            values.map { String.format(Locale.US, "%.0f h", it) }
        }
    }

    fun build(
        result: TimeAggregation.Result,
        showHallReference: Boolean
    ): TimeViewUiModel {
        val hallActive = showHallReference && result.window == TimeWindow.ALL_TIME

        val bars = result.entries.map { entry ->
            val orderedSegments = entry.minutesByChannel.entries
                .filter { it.value > 0.0 }
                .sortedWith(
                    compareBy<Map.Entry<String, Double>> {
                        TimeAggregation.CANONICAL_CHANNELS.indexOf(it.key).let { idx ->
                            if (idx == -1) Int.MAX_VALUE else idx
                        }
                    }.thenBy { it.key }
                )
                .map { (ch, mins) ->
                    TimeBarChannelSegment(
                        channel = ch,
                        label = TimeAggregation.channelDisplayLabel(ch),
                        pattern = TimeAggregation.patternForChannel(ch),
                        minutes = mins,
                        hours = mins / 60.0
                    )
                }

            TimeBarUiModel(
                nodeId = entry.nodeId,
                initials = entry.initials,
                currentRing = entry.currentRing,
                ringChipLabel = ringChipLabel(entry.currentRing),
                hours = entry.hours,
                hoursLabel = TimeAggregation.formatApproximateHoursLabel(entry.hours),
                segments = orderedSegments,
                contentDescription = TimeAggregation.buildBarContentDescription(entry, result.window)
            )
        }

        val maxBarHours = bars.maxOfOrNull { it.hours } ?: 0.0
        val axisMaxHours = if (hallActive) {
            max(maxBarHours, 220.0)
        } else if (maxBarHours > 0.0) {
            maxBarHours
        } else {
            1.0
        }

        val ringBudgetSegments = result.ringBudget?.segments?.map { seg ->
            val pct = (seg.fraction * 100.0).roundToInt()
            TimeRingBudgetSegmentUiModel(
                ring = seg.ring,
                label = seg.label,
                percentageLabel = "$pct%",
                fraction = seg.fraction
            )
        }

        val inner5Label = result.ringBudget?.let {
            "${(it.inner5Fraction * 100.0).roundToInt()}%"
        }
        val inner15Label = result.ringBudget?.let {
            "${(it.inner15CumulativeFraction * 100.0).roundToInt()}%"
        }

        val legendItems = TimeAggregation.CANONICAL_CHANNELS.map { ch ->
            TimeLegendItem(
                channel = ch,
                label = TimeAggregation.channelDisplayLabel(ch),
                pattern = TimeAggregation.patternForChannel(ch)
            )
        }

        val totalHoursLabel = String.format(Locale.US, "≈ %.1f h total", result.totalHours)

        return TimeViewUiModel(
            window = result.window,
            showHallReference = hallActive,
            bars = bars,
            axisMaxHours = axisMaxHours,
            noLoggedTimeCount = result.noLoggedTimeCount,
            noLoggedTimeText = "${result.noLoggedTimeCount} contacts with no logged time",
            totalHoursLabel = totalHoursLabel,
            ringBudgetSegments = ringBudgetSegments,
            inner5ShareLabel = inner5Label,
            inner15CumulativeShareLabel = inner15Label,
            legendItems = legendItems,
            budgetReferenceText = TimeViewCopy.BUDGET_REFERENCE_TEXT,
            hallReferenceText = TimeViewCopy.HALL_REFERENCE_TEXT,
            footnoteText = TimeViewCopy.FOOTNOTE_TEXT
        )
    }
}
