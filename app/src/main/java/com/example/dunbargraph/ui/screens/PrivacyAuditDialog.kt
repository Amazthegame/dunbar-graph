package com.example.dunbargraph.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dunbargraph.data.repository.DunbarPerson

@Composable
fun PrivacyAuditDialog(
    persons: List<DunbarPerson>,
    simulationDaysOffset: Int = 0,
    participantCode: String = "",
    remindersEnabled: Boolean = false,
    hasNotificationPermission: Boolean = true,
    onToggleReminders: (Boolean) -> Unit = {},
    onRequestNotificationPermission: () -> Unit = {},
    onResetParticipantCode: () -> Unit = {},
    onRequestExportResearchData: () -> Unit = {},
    onOpenAboutScience: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var showConsentDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenAboutScience()
                    },
                    modifier = Modifier.testTag("open_about_science_button")
                ) {
                    Text("About the Science")
                }
                TextButton(onClick = onDismiss) {
                    Text("Close Audit")
                }
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text("Academic Privacy & Ethics Audit", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        "Verification that Dunbar Graph strictly adheres to academic ethics, local-first isolation, and zero-PII leak standards:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                item {
                    AuditItem(
                        icon = Icons.Default.WifiOff,
                        title = "1. Zero Network / No Cloud API",
                        description = "android.permission.INTERNET is completely absent from AndroidManifest.xml. The OS physically prevents the app from opening network sockets or calling any remote server."
                    )
                }

                item {
                    AuditItem(
                        icon = Icons.Default.Lock,
                        title = "2. Encrypted Vault (vault.db)",
                        description = "Names, phone numbers and contact URIs are stored only in vault.db, encrypted with SQLCipher. The database passphrase is encrypted by an AES-GCM key held in the Android Keystore (hardware-backed where the device supports it) and stored in app-private preferences."
                    )
                }

                item {
                    AuditItem(
                        icon = Icons.Default.Security,
                        title = "3. Anonymized Graph (graph.db)",
                        description = "graph.db contains only anonymized mathematical metrics and cryptographic node_ids derived as 'node_' + first 16 hex chars of HMAC-SHA256(device key, uuid). Never contains PII."
                    )
                }

                item {
                    AuditItem(
                        icon = Icons.Default.CheckCircle,
                        title = "Backup disabled",
                        description = "android:allowBackup is false, so Android cloud backup and device-to-device transfer of app data are disabled. No backup or data-extraction rule files are used."
                    )
                }

                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        "Live Anonymized graph.db Sample (${persons.size} nodes):",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Notice: Only hashed node_ids, relationship tags, and numeric rings are stored in the graph database.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                items(persons.take(4)) { person ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                PrivacyAuditFormatter.formatNodeId(person),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                PrivacyAuditFormatter.formatRelationshipLine(person),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                            Text(
                                PrivacyAuditFormatter.formatStreaksLine(person),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "Research Data Export",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Export a local, pseudonymized research package (ZIP) containing coarsened contact cadence and Dunbar ring models for open-science verification.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (simulationDaysOffset != 0) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Export disabled while simulation is active ($simulationDaysOffset days). Reset simulation to export authentic baseline data.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { showConsentDialog = true },
                                enabled = simulationDaysOffset == 0,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("export_research_data_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SaveAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export research data")
                            }
                        }
                    }
                }

                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Pulse reminders",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        "Periodic, content-free notifications when relationships are due for a quick check-in.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = remindersEnabled && hasNotificationPermission,
                                    onCheckedChange = { checked ->
                                        if (checked && !hasNotificationPermission) {
                                            onRequestNotificationPermission()
                                        } else {
                                            onToggleReminders(checked)
                                        }
                                    },
                                    modifier = Modifier.testTag("pulse_reminders_switch")
                                )
                            }
                            if (!hasNotificationPermission) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Notification permission is denied. Notifications must be enabled in system settings to receive pulse reminders.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    )

    if (showConsentDialog) {
        AlertDialog(
            onDismissRequest = { showConsentDialog = false },
            title = {
                Text("Research Data Export Consent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "You are generating a local research data package for computational social science. Review the inclusions and privacy safeguards:",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Text(
                        "Inclusions:\n" +
                        "• nodes.csv: Pseudonymized node IDs, relationships, rings, streaks, drift state\n" +
                        "• touchpoints.csv: ISO week strings (YYYY-Www), channel, duration bucket, activity, tags\n" +
                        "• pulses.csv: ISO week, closeness rating (1-10), interval days, silence days\n" +
                        "• layer_history.csv: Ring moves, reasons, silence days, pulse state before move\n" +
                        "• summary.csv: Relationship type × Ring matrix (counts <5 suppressed to \"<5\")\n" +
                        "• parameter_provenance.json & README.txt dictionary",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                "Strict Privacy Guarantees:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "• Zero PII: No names, phone numbers, email addresses, or contact URIs\n" +
                                "• Zero free text: No notes, message excerpts, or raw contact details\n" +
                                "• No exact timestamps: Dates are coarsened to ISO calendar weeks (YYYY-Www)\n" +
                                "• Completely offline: Nothing is transmitted over any network\n" +
                                "• Full control: You choose the destination file location on your device",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                    Text(
                        "Participant Code (random UUID, stored locally):",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        participantCode.ifBlank { "Generated on export" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onResetParticipantCode,
                        modifier = Modifier.testTag("reset_participant_code_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset participant code")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConsentDialog = false
                        onRequestExportResearchData()
                    },
                    modifier = Modifier.testTag("confirm_export_research_button")
                ) {
                    Text("Save Research Archive")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConsentDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Pure helper for formatting audit panel records.
 * Can be called by tests and UI without duplicating string construction.
 */
object PrivacyAuditFormatter {
    fun formatNodeId(person: DunbarPerson): String = "node_id: ${person.nodeId}"
    fun formatRelationshipLine(person: DunbarPerson): String =
        "rel: ${person.relationshipType} • bio: ${person.isBiologicalKin} • ring: ${person.currentRing ?: "null"} • distance: ${person.distanceBucket}"
    fun formatStreaksLine(person: DunbarPerson): String =
        "streaks: promote=${person.promoteStreak}, demote=${person.demoteStreak} • drift_state=${person.evaluation.drift.driftState}"

    fun formatAuditRecord(person: DunbarPerson): String =
        "${formatNodeId(person)}\n${formatRelationshipLine(person)}\n${formatStreaksLine(person)}"
}

@Composable
private fun AuditItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(24.dp)
                    .padding(top = 2.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
