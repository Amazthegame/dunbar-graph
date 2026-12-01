package com.example.dunbargraph.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dunbargraph.data.repository.DunbarPerson
import com.example.dunbargraph.domain.engine.DunbarEngine
import com.example.dunbargraph.domain.engine.EvaluationResult

@Composable
fun PulseResultDialog(
    person: DunbarPerson,
    result: EvaluationResult,
    onDismiss: () -> Unit
) {
    val verdictColor = when (result.verdict) {
        "PROMOTE" -> Color(0xFF2E7D32)
        "DECAY" -> Color(0xFFD32F2F)
        else -> MaterialTheme.colorScheme.primary
    }

    val verdictIcon = when (result.verdict) {
        "PROMOTE" -> Icons.Default.TrendingUp
        "DECAY" -> Icons.Default.TrendingDown
        else -> Icons.Default.CheckCircle
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done")
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = verdictIcon,
                    contentDescription = null,
                    tint = verdictColor,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = when (result.verdict) {
                        "PROMOTE" -> "Promotion Recorded!"
                        "DECAY" -> "Demotion Decay"
                        else -> "Relationship Stable"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Engine evaluation completed for ${person.displayName}:",
                    style = MaterialTheme.typography.bodyMedium
                )

                // Ring Transition Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        RingPill(label = "From", ring = result.fromRing)
                        Icon(
                            imageVector = Icons.Default.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        RingPill(label = "To", ring = result.toRing, isHighlighted = true)
                    }
                }

                // Streaks & Details
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DetailRow("Verdict", result.verdict)
                        DetailRow("Reason", result.reason)
                        DetailRow("Promote Streak", "${result.updatedStreaks.promoteStreak} of ${DunbarEngine.STREAK_REQUIRED} needed")
                        DetailRow("Demote Streak", "${result.updatedStreaks.demoteStreak} of ${DunbarEngine.STREAK_REQUIRED} needed")
                        DetailRow("Drift Alert", if (result.driftAlert) "Active ⚠️" else "None ✓")
                        DetailRow("Multiplier", "${result.multiplier}x")
                    }
                }

                if (result.capacityBlocked) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Promotion blocked: Destination ring is at maximum Dunbar capacity (${DunbarEngine.CAPACITY[result.pulse?.pulseRing ?: 5] ?: 0}).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun RingPill(label: String, ring: Int?, isHighlighted: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(4.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = ring?.let { "Ring $it" } ?: "Outer",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (isHighlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}
