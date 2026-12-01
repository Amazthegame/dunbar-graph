@file:OptIn(ExperimentalLayoutApi::class)

package com.example.dunbargraph.ui.timeview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dunbargraph.domain.timeview.TimeAggregation.ChannelPattern
import com.example.dunbargraph.domain.timeview.TimeAggregation.TimeWindow

// Accessible high-contrast colors paired with distinct patterns for channels
private fun colorForChannel(channel: String): Color {
    return when (channel) {
        "IN_PERSON" -> Color(0xFF0E7490)      // Deep Cyan-Teal
        "VIDEO_CALL" -> Color(0xFF2563EB)     // Royal Blue
        "PHONE_CALL" -> Color(0xFF7C3AED)     // Violet
        "VOICE_NOTE" -> Color(0xFFD97706)     // Amber
        "TEXT" -> Color(0xFF059669)           // Emerald
        "SOCIAL_REACTION" -> Color(0xFFDB2777)// Rose
        else -> Color(0xFF475569)             // Slate
    }
}

private fun colorForRing(ring: Int?): Color {
    return when (ring) {
        5 -> Color(0xFF0F766E)     // Deep Teal
        15 -> Color(0xFF0284C7)    // Cerulean
        50 -> Color(0xFF6366F1)    // Indigo
        150 -> Color(0xFFD97706)   // Warm Amber
        else -> Color(0xFF64748B)  // Cool Slate (Outside rings)
    }
}

@Composable
fun TimeScreen(
    model: TimeViewUiModel,
    simulationDaysOffset: Int,
    onWindowSelected: (TimeWindow) -> Unit,
    onToggleHallReference: (Boolean) -> Unit,
    onResetSimulation: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("time_screen_view"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Simulation notice banner (read-only)
        if (simulationDaysOffset > 0) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.HourglassTop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    "Simulation Mode: +$simulationDaysOffset days",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    "Window uses simulated date. Display only; no writes.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                        TextButton(onClick = onResetSimulation) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Reset simulation",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }
                }
            }
        }

        // Window selection chips
        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TimeWindow.entries.forEach { window ->
                    FilterChip(
                        selected = model.window == window,
                        onClick = { onWindowSelected(window) },
                        label = {
                            Text(
                                window.label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("time_window_chip_${window.name.lowercase()}")
                    )
                }
            }
        }

        // Ring Budget Stacked Horizontal Bar Card
        item {
            RingBudgetCard(model = model)
        }

        // Hall 2019 Reference Toggle (enabled only for All time)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = TimeViewCopy.HALL_TOGGLE_LABEL,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (model.window == TimeWindow.ALL_TIME) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            if (model.window != TimeWindow.ALL_TIME) {
                                Text(
                                    text = "Switch to All time to enable this reference.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = model.showHallReference,
                            onCheckedChange = onToggleHallReference,
                            enabled = model.window == TimeWindow.ALL_TIME,
                            modifier = Modifier.testTag("hall_reference_switch")
                        )
                    }

                    if (model.showHallReference) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hall_reference_card")
                        ) {
                            Text(
                                text = model.hallReferenceText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Channel Pattern Legend
        item {
            ChannelLegendCard(legendItems = model.legendItems)
        }

        // Optional Hour Axis with Hall 2019 reference ticks
        if (model.bars.isNotEmpty()) {
            item {
                HourAxisCard(
                    axisMaxHours = model.axisMaxHours,
                    showHallTicks = model.showHallReference
                )
            }
        }

        // Ranked Contact Bars (initials only, zero PII names)
        if (model.bars.isNotEmpty()) {
            items(model.bars, key = { it.nodeId }) { bar ->
                TimeBarRowCard(
                    bar = bar,
                    axisMaxHours = model.axisMaxHours,
                    showHallTicks = model.showHallReference
                )
            }
        }

        // Unlogged contacts count summary
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("no_logged_time_count")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = model.noLoggedTimeText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Mandatory Footnote
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .testTag("time_footnote_card")
            ) {
                Text(
                    text = model.footnoteText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun RingBudgetCard(model: TimeViewUiModel) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ring_budget_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ring Time Budget",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = model.totalHoursLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val segments = model.ringBudgetSegments
            if (segments == null) {
                Text(
                    text = TimeViewCopy.EMPTY_BUDGET_TEXT,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .testTag("empty_budget_text")
                )
            } else {
                val tickColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                val bgTrackColor = MaterialTheme.colorScheme.surfaceVariant
                val budgetDescription = buildString {
                    append("Ring budget: ")
                    append(segments.filter { it.fraction > 0.0 }.joinToString(", ") { "${it.label} ${it.percentageLabel}" })
                    append(". ${model.budgetReferenceText}")
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .semantics { contentDescription = budgetDescription }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val barTop = 10.dp.toPx()
                        val barHeight = 20.dp.toPx()
                        val w = size.width

                        // Track background
                        drawRect(
                            color = bgTrackColor,
                            topLeft = Offset(0f, barTop),
                            size = Size(w, barHeight)
                        )

                        // Segments in canonical ring order: 5, 15, 50, 150, Outside
                        var xCursor = 0f
                        segments.forEach { seg ->
                            val segWidth = (seg.fraction.toFloat() * w).coerceAtLeast(0f)
                            if (segWidth > 0.5f) {
                                drawRect(
                                    color = colorForRing(seg.ring),
                                    topLeft = Offset(xCursor, barTop),
                                    size = Size(segWidth, barHeight)
                                )
                                xCursor += segWidth
                            }
                        }

                        // Reference ticks at 40% and 60% of bar width
                        val tick40X = w * 0.40f
                        val tick60X = w * 0.60f
                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f)

                        drawLine(
                            color = tickColor,
                            start = Offset(tick40X, 2.dp.toPx()),
                            end = Offset(tick40X, barTop + barHeight + 6.dp.toPx()),
                            strokeWidth = 1.6.dp.toPx(),
                            pathEffect = dashEffect
                        )
                        drawLine(
                            color = tickColor,
                            start = Offset(tick60X, 2.dp.toPx()),
                            end = Offset(tick60X, barTop + barHeight + 6.dp.toPx()),
                            strokeWidth = 1.6.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }
                }

                // Tick labels & reference text
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "40% / 60% ticks",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (model.inner5ShareLabel != null && model.inner15CumulativeShareLabel != null) {
                        Text(
                            text = "Yours: inner 5 ${model.inner5ShareLabel}, inner 15 ${model.inner15CumulativeShareLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Text(
                    text = model.budgetReferenceText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Segment labels and percentages
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    segments.forEach { seg ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(colorForRing(seg.ring))
                            )
                            Text(
                                text = "${seg.label} ${seg.percentageLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelLegendCard(legendItems: List<TimeLegendItem>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Channels (color + pattern)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                legendItems.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val chColor = colorForChannel(item.channel)
                        Canvas(modifier = Modifier.size(width = 22.dp, height = 14.dp)) {
                            drawPatternedSegment(
                                left = 0f,
                                width = size.width,
                                height = size.height,
                                color = chColor,
                                pattern = item.pattern
                            )
                        }
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HourAxisCard(
    axisMaxHours: Double,
    showHallTicks: Boolean
) {
    val axisTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val hallCasualColor = Color(0xFF0284C7)
    val hallFriendColor = Color(0xFF7C3AED)
    val hallBestColor = Color(0xFF059669)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val ticks = TimeUiModelBuilder.formatAxisTicks(axisMaxHours)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ticks.forEach { tickLabel ->
                Text(
                    tickLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (showHallTicks) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
            ) {
                val w = size.width
                fun xForHours(h: Double): Float = ((h / axisMaxHours).toFloat().coerceIn(0f, 1f)) * w

                // Baseline axis
                drawLine(
                    color = axisTickColor,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(w, size.height / 2f),
                    strokeWidth = 1.dp.toPx()
                )
                // Hall 2019 brackets: casual 43-94, friend 57-164, good/best 119-219
                drawLine(
                    color = hallCasualColor,
                    start = Offset(xForHours(43.0), 2.dp.toPx()),
                    end = Offset(xForHours(94.0), 2.dp.toPx()),
                    strokeWidth = 2.5.dp.toPx()
                )
                drawLine(
                    color = hallFriendColor,
                    start = Offset(xForHours(57.0), size.height / 2f),
                    end = Offset(xForHours(164.0), size.height / 2f),
                    strokeWidth = 2.5.dp.toPx()
                )
                drawLine(
                    color = hallBestColor,
                    start = Offset(xForHours(119.0), size.height - 2.dp.toPx()),
                    end = Offset(xForHours(219.0), size.height - 2.dp.toPx()),
                    strokeWidth = 2.5.dp.toPx()
                )
            }
            Text(
                text = "Axis bands: Casual (43-94 h), Friend (57-164 h), Good/Best (119-219 h)",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TimeBarRowCard(
    bar: TimeBarUiModel,
    axisMaxHours: Double,
    showHallTicks: Boolean
) {
    val ringColor = colorForRing(bar.currentRing)
    val trackBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val hallTickColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = bar.contentDescription
            }
            .testTag("time_bar_${bar.nodeId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Initials badge ONLY (zero PII names)
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(ringColor.copy(alpha = 0.15f))
                            .border(1.5.dp, ringColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = bar.initials,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ringColor
                        )
                    }

                    // Ring chip
                    Surface(
                        color = ringColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = bar.ringChipLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ringColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                // Approximate hours label
                Text(
                    text = bar.hoursLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Stacked Channel Bar via Compose Canvas with distinct patterns
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(RoundedCornerShape(6.dp))
            ) {
                val fullW = size.width
                val h = size.height

                // Background track
                drawRect(color = trackBg, topLeft = Offset.Zero, size = Size(fullW, h))

                // Optional Hall 2019 boundary markers on bar track when toggled on
                if (showHallTicks && axisMaxHours > 0.0) {
                    val tickHours = listOf(43.0, 57.0, 94.0, 119.0, 164.0, 219.0)
                    for (th in tickHours) {
                        val tx = ((th / axisMaxHours).toFloat().coerceIn(0f, 1f)) * fullW
                        drawLine(
                            color = hallTickColor,
                            start = Offset(tx, 0f),
                            end = Offset(tx, h),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }

                // Channel segments
                var currentX = 0f
                val scaleMax = if (axisMaxHours > 0.0) axisMaxHours else 1.0
                bar.segments.forEach { seg ->
                    val segW = ((seg.hours / scaleMax).toFloat() * fullW).coerceAtLeast(0f)
                    if (segW > 0.5f) {
                        drawPatternedSegment(
                            left = currentX,
                            width = segW,
                            height = h,
                            color = colorForChannel(seg.channel),
                            pattern = seg.pattern
                        )
                        currentX += segW
                    }
                }
            }
        }
    }
}

/**
 * Draws a channel bar segment with both color AND a distinct geometric pattern
 * so color is never the sole visual encoding.
 */
private fun DrawScope.drawPatternedSegment(
    left: Float,
    width: Float,
    height: Float,
    color: Color,
    pattern: ChannelPattern
) {
    val right = (left + width).coerceAtMost(size.width)
    val clampedW = (right - left).coerceAtLeast(0f)
    if (clampedW <= 0f) return

    clipRect(left = left, top = 0f, right = right, bottom = height) {
        when (pattern) {
            ChannelPattern.SOLID -> {
                drawRect(
                    color = color,
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height)
                )
            }
            ChannelPattern.DIAGONAL -> {
                drawRect(
                    color = color.copy(alpha = 0.24f),
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height)
                )
                val step = 6.dp.toPx()
                val stroke = 2.dp.toPx()
                var x = left - height
                while (x < right + height) {
                    drawLine(
                        color = color,
                        start = Offset(x, height),
                        end = Offset(x + height, 0f),
                        strokeWidth = stroke
                    )
                    x += step
                }
                drawRect(
                    color = color,
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
            ChannelPattern.DOTS -> {
                drawRect(
                    color = color.copy(alpha = 0.20f),
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height)
                )
                val stepX = 7.dp.toPx()
                val stepY = 6.dp.toPx()
                val radius = 1.6.dp.toPx()
                var row = 0
                var y = 3.dp.toPx()
                while (y < height) {
                    var x = left + 3.dp.toPx() + (if (row % 2 == 1) stepX / 2f else 0f)
                    while (x < right) {
                        drawCircle(
                            color = color,
                            radius = radius,
                            center = Offset(x, y)
                        )
                        x += stepX
                    }
                    y += stepY
                    row++
                }
                drawRect(
                    color = color,
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
            ChannelPattern.CROSS -> {
                drawRect(
                    color = color.copy(alpha = 0.22f),
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height)
                )
                val step = 7.dp.toPx()
                val stroke = 1.5.dp.toPx()
                var x = left - height
                while (x < right + height) {
                    drawLine(
                        color = color,
                        start = Offset(x, height),
                        end = Offset(x + height, 0f),
                        strokeWidth = stroke
                    )
                    drawLine(
                        color = color,
                        start = Offset(x, 0f),
                        end = Offset(x + height, height),
                        strokeWidth = stroke
                    )
                    x += step
                }
                drawRect(
                    color = color,
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
            ChannelPattern.HORIZONTAL_LINES -> {
                drawRect(
                    color = color.copy(alpha = 0.20f),
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height)
                )
                val step = 4.5.dp.toPx()
                val stroke = 1.6.dp.toPx()
                var y = 2.5.dp.toPx()
                while (y < height) {
                    drawLine(
                        color = color,
                        start = Offset(left, y),
                        end = Offset(right, y),
                        strokeWidth = stroke
                    )
                    y += step
                }
                drawRect(
                    color = color,
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
            ChannelPattern.VERTICAL_LINES -> {
                drawRect(
                    color = color.copy(alpha = 0.20f),
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height)
                )
                val step = 5.dp.toPx()
                val stroke = 1.6.dp.toPx()
                var x = left + 2.5.dp.toPx()
                while (x < right) {
                    drawLine(
                        color = color,
                        start = Offset(x, 0f),
                        end = Offset(x, height),
                        strokeWidth = stroke
                    )
                    x += step
                }
                drawRect(
                    color = color,
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
            ChannelPattern.PLAIN_OUTLINE -> {
                val inset = 1.dp.toPx()
                drawRect(
                    color = Color.Transparent,
                    topLeft = Offset(left, 0f),
                    size = Size(clampedW, height)
                )
                drawRect(
                    color = color,
                    topLeft = Offset(left + inset / 2f, inset / 2f),
                    size = Size((clampedW - inset).coerceAtLeast(1f), (height - inset).coerceAtLeast(1f)),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}
