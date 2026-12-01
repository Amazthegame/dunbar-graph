package com.example.dunbargraph.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

data class ProvenanceEntry(
    val key: String,
    val value: String,
    val status: String,
    val sources: List<String>,
    val note: String
)

data class SourceItem(
    val key: String,
    val citation: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScienceDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val provenanceData = remember(context) { loadProvenanceData(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_about_science_button")
            ) {
                Text("Close")
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text("About the Science", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header Note (Mandatory copy)
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "Descriptive aid, not a diagnosis. Statuses mark what is sourced versus assumed.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                // Reference Averages Section
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Reference Averages",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        provenanceData.refLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                provenanceData.refText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Parameter Provenance Registry List
                item {
                    Text(
                        "Parameter Provenance Registry (${provenanceData.entries.size} parameters):",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(provenanceData.entries) { entry ->
                    ProvenanceCard(entry)
                }

                // Sourced Literature Citations
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        "Primary Literature Sources:",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(provenanceData.sources) { src ->
                    Column(modifier = Modifier.padding(vertical = 2.dp)) {
                        Text(
                            "[${src.key}]",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            src.citation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun ProvenanceCard(entry: ProvenanceEntry) {
    val statusColor = when (entry.status) {
        "SOURCED_AVERAGE" -> MaterialTheme.colorScheme.primary
        "ADAPTED" -> MaterialTheme.colorScheme.secondary
        "MIXED" -> MaterialTheme.colorScheme.tertiteraryOrSecondary()
        else -> MaterialTheme.colorScheme.outline
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    entry.key,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = statusColor.copy(alpha = 0.15f)
                ) {
                    Text(
                        entry.status,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Value: ${entry.value}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (entry.sources.isNotEmpty()) {
                    Text(
                        "Sources: ${entry.sources.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                entry.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ColorScheme.tertiteraryOrSecondary() = tertiary

private data class ProvenanceData(
    val entries: List<ProvenanceEntry>,
    val sources: List<SourceItem>,
    val refText: String,
    val refLabel: String
)

private fun loadProvenanceData(context: Context): ProvenanceData {
    val jsonString = try {
        context.assets.open("parameter_provenance.json").bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        "{}"
    }

    val root = JSONObject(jsonString)
    val entriesList = mutableListOf<ProvenanceEntry>()
    val sourcesList = mutableListOf<SourceItem>()

    if (root.has("entries")) {
        val entriesArr = root.getJSONArray("entries")
        for (i in 0 until entriesArr.length()) {
            val obj = entriesArr.getJSONObject(i)
            val sources = mutableListOf<String>()
            val srcArr = obj.getJSONArray("sources")
            for (j in 0 until srcArr.length()) {
                sources.add(srcArr.getString(j))
            }
            entriesList.add(
                ProvenanceEntry(
                    key = obj.getString("key"),
                    value = obj.getString("value"),
                    status = obj.getString("status"),
                    sources = sources,
                    note = obj.getString("note")
                )
            )
        }
    }

    if (root.has("sources")) {
        val srcObj = root.getJSONObject("sources")
        for (k in srcObj.keys()) {
            val item = srcObj.getJSONObject(k)
            sourcesList.add(
                SourceItem(
                    key = item.getString("key"),
                    citation = item.getString("citation")
                )
            )
        }
    }

    val refObj = if (root.has("reference_averages")) root.getJSONObject("reference_averages") else null
    val refText = refObj?.optString("text") ?: ""
    val refLabel = refObj?.optString("label") ?: ""

    return ProvenanceData(
        entries = entriesList,
        sources = sourcesList,
        refText = refText,
        refLabel = refLabel
    )
}
