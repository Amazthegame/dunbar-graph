package com.example.dunbargraph.domain.export

import com.example.dunbargraph.domain.engine.DunbarClassification
import com.example.dunbargraph.domain.engine.DunbarEngine
import com.example.dunbargraph.domain.engine.DunbarMetrics
import com.example.dunbargraph.domain.engine.DunbarNode
import com.example.dunbargraph.domain.engine.DunbarRelationship
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.IsoFields
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin research data export builder.
 * Zero Android dependencies.
 *
 * Excludes all personal data (names, phone numbers, contact URIs, locations, free-text notes).
 * Coarsens all timestamps to ISO calendar weeks (YYYY-Www).
 * Formats cross-tabulated counts with cell suppression (k-anonymity min_cell_size = 5).
 */
object ResearchExport {

    const val SCHEMA_VERSION: Int = 3
    const val APP_VERSION: String = "1.0"
    const val SCORING_MODEL_VERSION: String = "1.0"
    const val MIN_CELL_SIZE: Int = 5

    data class NodeSnapshot(
        val nodeId: String,
        val relationshipType: String,
        val isBiologicalKin: Boolean,
        val currentRing: Int?,
        val distanceBucket: String,
        val promoteStreak: Int,
        val demoteStreak: Int,
        val baselineRing: Int? = null,
        val classifiedAtEpochMs: Long = 0L,
        val lastTouchpointAtEpochMs: Long? = null
    )

    data class TouchpointSnapshot(
        val nodeId: String,
        val timestampEpochMs: Long,
        val channel: String,
        val durationBucket: String? = null,
        val activity: String? = null,
        val episodeTags: String? = null
    )

    data class PulseSnapshot(
        val nodeId: String,
        val timestampEpochMs: Long,
        val closeness: Int,
        val intervalDays: Int
    )

    data class LayerHistorySnapshot(
        val nodeId: String,
        val timestampEpochMs: Long,
        val fromRing: Int?,
        val toRing: Int?,
        val triggerReason: String
    )

    data class GraphSnapshot(
        val nodes: List<NodeSnapshot>,
        val touchpoints: List<TouchpointSnapshot>,
        val pulses: List<PulseSnapshot>,
        val history: List<LayerHistorySnapshot>,
        val provenanceJson: String,
        val remindersEnabled: Boolean = false
    )

    /**
     * Formats an epoch millisecond timestamp as an ISO week string (YYYY-Www).
     * Strictly avoids time of day, epoch numbers, or day-of-month.
     */
    fun formatIsoWeek(epochMs: Long): String {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC)
        val year = zdt.get(IsoFields.WEEK_BASED_YEAR)
        val week = zdt.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        return String.format(Locale.US, "%04d-W%02d", year, week)
    }

    fun formatIsoWeek(instant: Instant): String = formatIsoWeek(instant.toEpochMilli())

    fun buildExportZip(
        snapshot: GraphSnapshot,
        participantCode: String,
        simulationDaysOffset: Long = 0L,
        exportTime: Instant = Instant.now()
    ): ByteArray {
        return buildZip(
            nodes = snapshot.nodes,
            touchpoints = snapshot.touchpoints,
            pulses = snapshot.pulses,
            layerHistory = snapshot.history,
            parameterProvenanceJson = snapshot.provenanceJson,
            participantCode = participantCode,
            now = exportTime,
            simulationDaysOffset = simulationDaysOffset,
            remindersEnabled = snapshot.remindersEnabled
        )
    }

    /**
     * Computes the SHA-256 hex digest of a byte array or string.
     */
    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(bytes)
        return hash.joinToString("") { "%02x".format(it) }
    }

    /**
     * Builds all export files into a map of filename to UTF-8 ByteArray.
     * Throws IllegalStateException if simulationDaysOffset != 0L.
     */
    fun buildExportFiles(
        nodes: List<NodeSnapshot>,
        touchpoints: List<TouchpointSnapshot>,
        pulses: List<PulseSnapshot>,
        layerHistory: List<LayerHistorySnapshot>,
        parameterProvenanceJson: String,
        participantCode: String,
        now: Instant = Instant.now(),
        simulationDaysOffset: Long = 0L,
        remindersEnabled: Boolean = false
    ): Map<String, ByteArray> {
        if (simulationDaysOffset != 0L) {
            throw IllegalStateException(
                "Research export is strictly refused while simulation is active (offset must be 0, was $simulationDaysOffset)"
            )
        }

        val exportWeek = formatIsoWeek(now.toEpochMilli())
        val provenanceBytes = parameterProvenanceJson.toByteArray(StandardCharsets.UTF_8)
        val provenanceSha = sha256(provenanceBytes)

        val nodesSorted = nodes.sortedBy { it.nodeId }
        val touchpointsSorted = touchpoints.sortedWith(compareBy({ it.nodeId }, { it.timestampEpochMs }))
        val pulsesSorted = pulses.sortedWith(compareBy({ it.nodeId }, { it.timestampEpochMs }))
        val layerHistorySorted = layerHistory.sortedWith(compareBy({ it.nodeId }, { it.timestampEpochMs }))

        // 1. nodes.csv
        val nodesCsv = buildNodesCsv(nodesSorted, now)

        // 2. touchpoints.csv
        val touchpointsCsv = buildTouchpointsCsv(touchpointsSorted)

        // 3. pulses.csv
        val pulsesCsv = buildPulsesCsv(pulsesSorted, touchpointsSorted)

        // 4. layer_history.csv
        val layerHistoryCsv = buildLayerHistoryCsv(layerHistorySorted, touchpointsSorted, pulsesSorted)

        // 5. summary.csv
        val summaryCsv = buildSummaryCsv(nodesSorted)

        // 6. metadata.json
        val metadataJson = buildMetadataJson(
            exportWeek = exportWeek,
            participantCode = participantCode,
            provenanceSha = provenanceSha,
            nodesCount = nodesSorted.size,
            touchpointsCount = touchpointsSorted.size,
            pulsesCount = pulsesSorted.size,
            layerHistoryCount = layerHistorySorted.size,
            remindersEnabled = remindersEnabled
        )

        // 7. README.txt
        val readmeText = buildReadmeText()

        return mapOf(
            "metadata.json" to metadataJson.toByteArray(StandardCharsets.UTF_8),
            "nodes.csv" to nodesCsv.toByteArray(StandardCharsets.UTF_8),
            "touchpoints.csv" to touchpointsCsv.toByteArray(StandardCharsets.UTF_8),
            "pulses.csv" to pulsesCsv.toByteArray(StandardCharsets.UTF_8),
            "layer_history.csv" to layerHistoryCsv.toByteArray(StandardCharsets.UTF_8),
            "summary.csv" to summaryCsv.toByteArray(StandardCharsets.UTF_8),
            "parameter_provenance.json" to provenanceBytes,
            "README.txt" to readmeText.toByteArray(StandardCharsets.UTF_8)
        )
    }

    /**
     * Builds the final in-memory ZIP byte array.
     */
    fun buildZip(
        nodes: List<NodeSnapshot>,
        touchpoints: List<TouchpointSnapshot>,
        pulses: List<PulseSnapshot>,
        layerHistory: List<LayerHistorySnapshot>,
        parameterProvenanceJson: String,
        participantCode: String,
        now: Instant = Instant.now(),
        simulationDaysOffset: Long = 0L,
        remindersEnabled: Boolean = false
    ): ByteArray {
        val files = buildExportFiles(
            nodes = nodes,
            touchpoints = touchpoints,
            pulses = pulses,
            layerHistory = layerHistory,
            parameterProvenanceJson = parameterProvenanceJson,
            participantCode = participantCode,
            now = now,
            simulationDaysOffset = simulationDaysOffset,
            remindersEnabled = remindersEnabled
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            // Sort entries for deterministic output
            val sortedEntries = files.keys.sorted()
            for (fileName in sortedEntries) {
                val data = files[fileName] ?: continue
                val entry = ZipEntry(fileName)
                // Set fixed time for deterministic zip checksums
                entry.time = 0L
                zos.putNextEntry(entry)
                zos.write(data)
                zos.closeEntry()
            }
            zos.finish()
        }
        return baos.toByteArray()
    }

    private fun buildNodesCsv(nodes: List<NodeSnapshot>, now: Instant): String {
        val sb = StringBuilder()
        sb.append("node_id,relationship_type,is_biological_kin,current_ring,distance_bucket,promote_streak,demote_streak,drift_state,silence_days_now,effective_threshold_days\n")

        for (node in nodes) {
            val domainNode = DunbarNode(
                nodeId = node.nodeId,
                relationship = DunbarRelationship(
                    type = node.relationshipType,
                    isBiologicalKin = node.isBiologicalKin
                ),
                classification = DunbarClassification(
                    baselineRing = node.baselineRing,
                    currentRing = node.currentRing,
                    classifiedAt = Instant.ofEpochMilli(node.classifiedAtEpochMs)
                ),
                metrics = DunbarMetrics(
                    lastTouchpointAt = node.lastTouchpointAtEpochMs?.let { Instant.ofEpochMilli(it) },
                    promoteStreak = node.promoteStreak,
                    demoteStreak = node.demoteStreak,
                    latestPulse = null
                )
            )

            val drift = DunbarEngine.evaluateDrift(domainNode, now)
            val silenceDaysNow = Math.round(drift.elapsedDays)
            val thresholdDays = drift.effectiveThresholdDays?.let { Math.round(it).toString() } ?: ""
            val ringStr = node.currentRing?.toString() ?: ""

            sb.append("${node.nodeId},")
                .append("${node.relationshipType},")
                .append("${node.isBiologicalKin},")
                .append("$ringStr,")
                .append("${node.distanceBucket},")
                .append("${node.promoteStreak},")
                .append("${node.demoteStreak},")
                .append("${drift.driftState},")
                .append("$silenceDaysNow,")
                .append("$thresholdDays\n")
        }
        return sb.toString()
    }

    private fun buildTouchpointsCsv(touchpoints: List<TouchpointSnapshot>): String {
        val sb = StringBuilder()
        sb.append("node_id,week,channel,duration_bucket,activity,episode_tags,silence_days_before\n")

        val grouped = touchpoints.groupBy { it.nodeId }
        for (nodeId in grouped.keys.sorted()) {
            val list = grouped[nodeId]!!.sortedBy { it.timestampEpochMs }
            var prevTimestamp: Long? = null
            for (tp in list) {
                val week = formatIsoWeek(tp.timestampEpochMs)
                val duration = tp.durationBucket ?: ""
                val activity = tp.activity ?: ""
                val rawTags = tp.episodeTags ?: ""
                val tags = rawTags.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(";")
                val silenceDaysBefore = if (prevTimestamp == null) {
                    ""
                } else {
                    ((tp.timestampEpochMs - prevTimestamp) / 86400000L).toString()
                }
                prevTimestamp = tp.timestampEpochMs

                sb.append("$nodeId,")
                    .append("$week,")
                    .append("${tp.channel},")
                    .append("$duration,")
                    .append("$activity,")
                    .append("$tags,")
                    .append("$silenceDaysBefore\n")
            }
        }
        return sb.toString()
    }

    private fun buildPulsesCsv(
        pulses: List<PulseSnapshot>,
        touchpoints: List<TouchpointSnapshot>
    ): String {
        val sb = StringBuilder()
        sb.append("node_id,week,closeness,interval_days,silence_days_at_pulse\n")

        val touchpointsByNode = touchpoints.groupBy { it.nodeId }

        for (pulse in pulses) {
            val week = formatIsoWeek(pulse.timestampEpochMs)
            val nodeTps = touchpointsByNode[pulse.nodeId] ?: emptyList()
            val priorTouchpoint = nodeTps
                .filter { it.timestampEpochMs <= pulse.timestampEpochMs }
                .maxByOrNull { it.timestampEpochMs }

            val silenceAtPulse = if (priorTouchpoint != null) {
                ((pulse.timestampEpochMs - priorTouchpoint.timestampEpochMs) / 86400000L).toString()
            } else {
                ""
            }

            sb.append("${pulse.nodeId},")
                .append("$week,")
                .append("${pulse.closeness},")
                .append("${pulse.intervalDays},")
                .append("$silenceAtPulse\n")
        }
        return sb.toString()
    }

    private fun buildLayerHistoryCsv(
        history: List<LayerHistorySnapshot>,
        touchpoints: List<TouchpointSnapshot>,
        pulses: List<PulseSnapshot>
    ): String {
        val sb = StringBuilder()
        sb.append("node_id,week,from_ring,to_ring,reason,silence_days_at_move,last_pulse_closeness_before,days_since_that_pulse\n")

        val touchpointsByNode = touchpoints.groupBy { it.nodeId }
        val pulsesByNode = pulses.groupBy { it.nodeId }

        for (item in history) {
            val week = formatIsoWeek(item.timestampEpochMs)
            val fromRing = item.fromRing?.toString() ?: ""
            val toRing = item.toRing?.toString() ?: ""

            val priorTouchpoint = (touchpointsByNode[item.nodeId] ?: emptyList())
                .filter { it.timestampEpochMs <= item.timestampEpochMs }
                .maxByOrNull { it.timestampEpochMs }

            val silenceAtMove = if (priorTouchpoint != null) {
                ((item.timestampEpochMs - priorTouchpoint.timestampEpochMs) / 86400000L).toString()
            } else {
                ""
            }

            val priorPulse = (pulsesByNode[item.nodeId] ?: emptyList())
                .filter { it.timestampEpochMs <= item.timestampEpochMs }
                .maxByOrNull { it.timestampEpochMs }

            val lastPulseCloseness = priorPulse?.closeness?.toString() ?: ""
            val daysSincePulse = if (priorPulse != null) {
                ((item.timestampEpochMs - priorPulse.timestampEpochMs) / 86400000L).toString()
            } else {
                ""
            }

            sb.append("${item.nodeId},")
                .append("$week,")
                .append("$fromRing,")
                .append("$toRing,")
                .append("${item.triggerReason},")
                .append("$silenceAtMove,")
                .append("$lastPulseCloseness,")
                .append("$daysSincePulse\n")
        }
        return sb.toString()
    }

    fun buildSummaryCsv(nodes: List<NodeSnapshot>): String {
        val relationshipTypes = listOf(
            "ROMANTIC_PARTNER",
            "KINSHIP_FAMILY",
            "CHOSEN_FRIEND",
            "PROFESSIONAL_FUNCTIONAL"
        ).toMutableList()

        // Include any additional types present in data, sorted
        val extraTypes = nodes.map { it.relationshipType }.distinct()
            .filter { it !in relationshipTypes }.sorted()
        relationshipTypes.addAll(extraTypes)

        val rings = listOf<Int?>(5, 15, 50, 150, null)

        val sb = StringBuilder()
        sb.append("relationship_type,5,15,50,150,Outer\n")

        for (type in relationshipTypes) {
            val typeNodes = nodes.filter { it.relationshipType == type }
            val counts = rings.map { ring ->
                val count = typeNodes.count { it.currentRing == ring }
                if (count < MIN_CELL_SIZE) "<$MIN_CELL_SIZE" else count.toString()
            }
            sb.append(type).append(",").append(counts.joinToString(",")).append("\n")
        }
        return sb.toString()
    }

    private fun buildMetadataJson(
        exportWeek: String,
        participantCode: String,
        provenanceSha: String,
        nodesCount: Int,
        touchpointsCount: Int,
        pulsesCount: Int,
        layerHistoryCount: Int,
        remindersEnabled: Boolean = false
    ): String {
        return """{
  "export_week": "$exportWeek",
  "participant_code": "$participantCode",
  "app_version": "$APP_VERSION",
  "schema_version": $SCHEMA_VERSION,
  "scoring_model_version": "$SCORING_MODEL_VERSION",
  "min_cell_size": $MIN_CELL_SIZE,
  "reminders_enabled": $remindersEnabled,
  "reminder_intervals": {
    "5": 90,
    "15": 90,
    "50": 180
  },
  "parameter_provenance_sha256": "$provenanceSha",
  "row_counts": {
    "nodes": $nodesCount,
    "touchpoints": $touchpointsCount,
    "pulses": $pulsesCount,
    "layer_history": $layerHistoryCount
  }
}"""
    }

    private fun buildReadmeText(): String {
        return """Dunbar Graph - Academic Research Data Export
=================================================

This archive contains local research data exported by the participant under informed consent.
No personal identifiers (names, phone numbers, contact URIs, locations, or message texts)
are stored in this dataset or exported from the device.

Files in this archive:
----------------------
1. metadata.json
   Participant study code, ISO export week, application and schema versions,
   scoring model version, cell suppression threshold, row counts, and SHA-256
   integrity hash of parameter_provenance.json.

2. nodes.csv
   Anonymized relationship nodes.
   - node_id: Cryptographic HMAC identifier (node_ + 16 hex chars).
   - relationship_type: ROMANTIC_PARTNER, KINSHIP_FAMILY, CHOSEN_FRIEND, PROFESSIONAL_FUNCTIONAL.
   - is_biological_kin: Boolean indicator for kinship insulation model.
   - current_ring: Assigned Dunbar ring (5, 15, 50, 150, or empty for Outer).
   - distance_bucket: Research covariate (SAME_AREA, SAME_REGION, FAR, OVERSEAS, UNKNOWN).
   - promote_streak: Consecutive qualifying pulses toward promotion.
   - demote_streak: Consecutive demotion pulses.
   - drift_state: STABLE, DRIFT_ALERT, or DECAY.
   - silence_days_now: Integer days since last touchpoint.
   - effective_threshold_days: Silence limit in integer days before drift alert.

3. touchpoints.csv
   Interaction logs.
   - node_id: Pseudonymous node reference.
   - week: Coarsened calendar week in ISO 8601 format (YYYY-Www).
   - channel: IN_PERSON, VIDEO_CALL, PHONE_CALL, VOICE_NOTE, TEXT, SOCIAL_REACTION, UNSPECIFIED.
   - duration_bucket: LT5M, 5_30M, 30_120M, 2_8H, GT8H, or empty.
   - activity: TALKING, HANGING_OUT, SHARED_ACTIVITY, GROUP_ACTIVITY, WORK_OR_SCHOOL, MEDIA.
   - episode_tags: Semicolon-delimited qualitative tags.
   - silence_days_before: Integer days elapsed since previous touchpoint (empty for first).

4. pulses.csv
   Subjective relationship evaluation responses.
   - node_id: Pseudonymous node reference.
   - week: Coarsened calendar week in ISO 8601 format (YYYY-Www).
   - closeness: Subjective rating from 1 to 10.
   - interval_days: Stated typical contact frequency in days.
   - silence_days_at_pulse: Integer days elapsed since prior touchpoint at pulse time.

5. layer_history.csv
   Transitions between Dunbar rings.
   - node_id: Pseudonymous node reference.
   - week: Coarsened calendar week in ISO 8601 format (YYYY-Www).
   - from_ring: Originating ring (5, 15, 50, 150, or empty for Outer).
   - to_ring: Destination ring.
   - reason: Trigger cause (INITIAL_QUESTIONNAIRE, DRIFT_DECAY, PULSE_DEMOTE, PULSE_PROMOTE).
   - silence_days_at_move: Integer days elapsed since prior touchpoint at transition time.
   - last_pulse_closeness_before: Closeness rating of the most recent prior pulse check.
   - days_since_that_pulse: Integer days elapsed between that prior pulse and this transition.

6. summary.csv
   Cross-tabulation matrix of counts by relationship_type x current_ring.
   K-anonymity / cell suppression applied: any count < 5 is reported as '<5'.

7. parameter_provenance.json
   Complete provenance registry of all scientific parameters, literature sources, and assumptions.

Privacy & Ethical Protections:
------------------------------
- Zero Network: App possesses no INTERNET permission and makes no network transmissions.
- Coarsened Dates: All timestamps are coarsened to calendar weeks (YYYY-Www) with no hour/minute data.
- Cell Suppression: Small cell counts under 5 are masked to prevent re-identification.
- Participant Code: Randomly generated UUID, stored locally, not derived from device identifiers.
"""
    }
}
