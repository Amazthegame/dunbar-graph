package com.example.dunbargraph.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Bottom sheet to log a touchpoint interaction recording HOW it happened.
 * Uses only coarse, content-free metadata:
 * - channel (required, 6 options)
 * - duration_bucket (optional, 5 options)
 * - activity (optional, single-choice, 6 options)
 * - episode_tags (optional, multi-select, 5 chips)
 * - Quick log button: logs UNSPECIFIED with no duration/activity/tags
 *
 * Never stores message content, subject, thread ID, location, or fine timestamps.
 * Disabled when simulationDaysOffset != 0.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LogTouchpointSheet(
    personName: String,
    isSimulationActive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (
        channel: String,
        durationBucket: String?,
        activity: String?,
        episodeTags: String?
    ) -> Unit
) {
    var selectedChannel by remember { mutableStateOf<String?>(null) }
    var selectedDuration by remember { mutableStateOf<String?>(null) }
    var selectedActivity by remember { mutableStateOf<String?>(null) }
    val selectedTags = remember { mutableStateListOf<String>() }

    val channelOptions = listOf(
        "IN_PERSON" to "In Person",
        "VIDEO_CALL" to "Video Call",
        "PHONE_CALL" to "Phone Call",
        "VOICE_NOTE" to "Voice Note",
        "TEXT" to "Text / Chat",
        "SOCIAL_REACTION" to "Social Reaction"
    )

    val durationOptions = listOf(
        "LT5M" to "< 5 min",
        "5_30M" to "5–30 min",
        "30_120M" to "30–120 min",
        "2_8H" to "2–8 hr",
        "GT8H" to "> 8 hr"
    )

    val activityOptions = listOf(
        "TALKING" to "Talking",
        "HANGING_OUT" to "Hanging Out / Meals",
        "SHARED_ACTIVITY" to "Shared Activity",
        "GROUP_ACTIVITY" to "Group Activity",
        "WORK_OR_SCHOOL" to "Work / School",
        "MEDIA" to "Media (TV / Games)"
    )

    val tagOptions = listOf(
        "CATCH_UP" to "Catch-Up",
        "JOKING" to "Joking",
        "MEANINGFUL_TALK" to "Meaningful Talk",
        "AFFECTION" to "Affection",
        "SMALL_TALK" to "Small Talk"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Log Touchpoint",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "With $personName",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Quick Log button (UNSPECIFIED)
                OutlinedButton(
                    onClick = {
                        onConfirm("UNSPECIFIED", null, null, null)
                        onDismiss()
                    },
                    enabled = !isSimulationActive,
                    modifier = Modifier.testTag("quick_log_touchpoint_button")
                ) {
                    Text("Quick Log")
                }
            }

            if (isSimulationActive) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "Touchpoint logging is disabled during time simulation. Reset simulation to log real touchpoints.",
                        modifier = Modifier.padding(10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            // 1. Channel (Required)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Channel (Required)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    channelOptions.forEach { (key, label) ->
                        val isSelected = selectedChannel == key
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedChannel = if (isSelected) null else key
                            },
                            label = { Text(label) },
                            enabled = !isSimulationActive,
                            modifier = Modifier.testTag("channel_chip_$key")
                        )
                    }
                }
            }

            // 2. Duration Bucket (Optional)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Duration Bucket (Optional)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    durationOptions.forEach { (key, label) ->
                        val isSelected = selectedDuration == key
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedDuration = if (isSelected) null else key
                            },
                            label = { Text(label) },
                            enabled = !isSimulationActive,
                            modifier = Modifier.testTag("duration_chip_$key")
                        )
                    }
                }
            }

            // 3. Activity (Optional, Single Choice)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Activity (Optional)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    activityOptions.forEach { (key, label) ->
                        val isSelected = selectedActivity == key
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedActivity = if (isSelected) null else key
                            },
                            label = { Text(label) },
                            enabled = !isSimulationActive,
                            modifier = Modifier.testTag("activity_chip_$key")
                        )
                    }
                }
            }

            // 4. Episode Tags (Optional, Multi-Select)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Episode Tags (Optional)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    tagOptions.forEach { (key, label) ->
                        val isSelected = selectedTags.contains(key)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                if (isSelected) {
                                    selectedTags.remove(key)
                                } else {
                                    selectedTags.add(key)
                                }
                            },
                            label = { Text(label) },
                            enabled = !isSimulationActive,
                            modifier = Modifier.testTag("episode_tag_chip_$key")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Save Touchpoint Button
            Button(
                onClick = {
                    val channel = selectedChannel ?: return@Button
                    val tagsString = if (selectedTags.isEmpty()) null else selectedTags.joinToString(",")
                    onConfirm(channel, selectedDuration, selectedActivity, tagsString)
                    onDismiss()
                },
                enabled = !isSimulationActive && selectedChannel != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_touchpoint_button")
            ) {
                Text("Record Touchpoint", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
