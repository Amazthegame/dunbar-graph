package com.example.dunbargraph.data.repository

import android.content.Context
import com.example.dunbargraph.data.crypto.KeyStoreHelper
import com.example.dunbargraph.data.crypto.VaultUnreadableException
import com.example.dunbargraph.data.graph.*
import com.example.dunbargraph.data.vault.VaultContactEntity
import com.example.dunbargraph.data.vault.VaultDatabase
import com.example.dunbargraph.domain.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID

data class DunbarPerson(
    val nodeId: String,
    val contactUuid: String,
    val displayName: String,
    val phone: String?,
    val contactUri: String?,
    val relationshipType: String,
    val isBiologicalKin: Boolean,
    val baselineRing: Int?,
    val currentRing: Int?,
    val classifiedAt: Instant,
    val lastTouchpointAt: Instant?,
    val promoteStreak: Int,
    val demoteStreak: Int,
    val latestPulse: DunbarPulse?,
    val evaluation: EvaluationResult,
    val distanceBucket: String = "UNKNOWN",
    val closenessEstimate: com.example.dunbargraph.domain.scoring.ClosenessEstimate.EstimateResult? = null,
    val isPulseDue: Boolean = false,
    val shouldPromptPartnerReview: Boolean = false
)

data class DriftPassResult(
    val driftAlertCount: Int,
    val decayCount: Int
)

class DunbarRepository(private val context: Context) {

    private val graphDb = GraphDatabase.getInstance(context)
    private val graphDao = graphDb.graphNodeDao()
    private val touchpointDao = graphDb.touchpointDao()
    private val pulseCheckDao = graphDb.pulseCheckDao()
    private val layerHistoryDao = graphDb.layerHistoryDao()

    fun observeAllTouchpoints(): Flow<List<TouchpointEntity>> {
        return graphDao.getAllNodes().combine(flow { emit(Unit) }) { _, _ ->
            // Simple query helper for audit panel
        }.let {
            // Alternatively observe touchpointDao directly or via query
            touchpointDao.getAllTouchpointsFlow()
        }
    }

    private fun getVaultDb(): VaultDatabase {
        return VaultDatabase.getInstance(context)
    }

    fun observeAllPersons(simulationDaysOffset: Long = 0L): Flow<List<DunbarPerson>> {
        val vaultDb = getVaultDb()
        val vaultDao = vaultDb.vaultContactDao()

        return combine(
            graphDao.getAllNodes(),
            vaultDao.getAllContacts(),
            touchpointDao.getAllTouchpointsFlow(),
            pulseCheckDao.getAllPulseChecksFlow()
        ) { nodes, vaultContacts, allTouchpoints, allPulseChecks ->
            val vaultMap = vaultContacts.associateBy { it.nodeId }
            val touchpointMap = allTouchpoints.groupBy { it.nodeId }
            // Most recent pulse check per node (allPulseChecks is ordered by timestampEpochMs DESC)
            val latestPulseCheckMap = allPulseChecks.groupBy { it.nodeId }
                .mapValues { (_, checks) -> checks.maxByOrNull { it.timestampEpochMs } }

            val ringOccupancy = nodes.groupBy { it.currentRing }
                .mapNotNull { (ring, list) -> ring?.let { it to list.size } }
                .toMap()

            val now = if (simulationDaysOffset == 0L) Instant.now() else Instant.now().plus(java.time.Duration.ofDays(simulationDaysOffset))

            nodes.map { entity ->
                val vaultContact = vaultMap[entity.nodeId]
                val domainNode = entity.toDomainNode()
                val evaluation = DunbarEngine.evaluateNode(domainNode, now, ringOccupancy)

                val nodeTouchpoints = touchpointMap[entity.nodeId]?.map { tp ->
                    val tagsList = tp.episodeTags?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
                    com.example.dunbargraph.domain.scoring.ClosenessEstimate.TouchpointData(
                        timestamp = Instant.ofEpochMilli(tp.timestampEpochMs),
                        channel = tp.channel,
                        durationBucket = tp.durationBucket,
                        activity = tp.activity,
                        episodeTags = tagsList
                    )
                } ?: emptyList()

                // Anchor comes from the most recent row of pulse_checks for the node
                val mostRecentPulse = latestPulseCheckMap[entity.nodeId]
                val anchorCloseness = mostRecentPulse?.closeness?.toDouble()
                val anchorTime = mostRecentPulse?.let { Instant.ofEpochMilli(it.timestampEpochMs) }

                val closenessEstimate = com.example.dunbargraph.domain.scoring.ClosenessEstimate.computeEstimate(
                    now = now,
                    anchorCloseness = anchorCloseness,
                    anchorTime = anchorTime,
                    thresholdDays = evaluation.drift.effectiveThresholdDays,
                    silenceDays = evaluation.drift.elapsedDays,
                    relationshipType = entity.relationshipType,
                    touchpoints = nodeTouchpoints
                )

                val isDue = com.example.dunbargraph.domain.reminders.PulseReminderPolicy.isDue(
                    currentRing = entity.currentRing,
                    lastPulseEpochMs = mostRecentPulse?.timestampEpochMs,
                    classifiedAtEpochMs = entity.classifiedAtEpochMs,
                    nowEpochMs = now.toEpochMilli()
                )

                val partnerReviewManager = com.example.dunbargraph.data.relationship.PartnerReviewManager(context)
                val confirmedRing = partnerReviewManager.getConfirmedRing(entity.nodeId)
                val shouldPromptReview = com.example.dunbargraph.domain.relationship.PartnerReviewPolicy.shouldPromptPartnerReview(
                    type = entity.relationshipType,
                    currentRing = entity.currentRing,
                    confirmedRing = confirmedRing
                )

                DunbarPerson(
                    nodeId = entity.nodeId,
                    contactUuid = vaultContact?.contactUuid ?: entity.nodeId,
                    displayName = vaultContact?.displayName ?: "Anonymized Node (${entity.nodeId.take(10)})",
                    phone = vaultContact?.phone,
                    contactUri = vaultContact?.contactUri,
                    relationshipType = entity.relationshipType,
                    isBiologicalKin = entity.isBiologicalKin,
                    baselineRing = entity.baselineRing,
                    currentRing = entity.currentRing,
                    classifiedAt = Instant.ofEpochMilli(entity.classifiedAtEpochMs),
                    lastTouchpointAt = entity.lastTouchpointAtEpochMs?.let { Instant.ofEpochMilli(it) },
                    promoteStreak = entity.promoteStreak,
                    demoteStreak = entity.demoteStreak,
                    latestPulse = domainNode.metrics.latestPulse,
                    evaluation = evaluation,
                    distanceBucket = entity.distanceBucket,
                    closenessEstimate = closenessEstimate,
                    isPulseDue = isDue,
                    shouldPromptPartnerReview = shouldPromptReview
                )
            }.sortedWith(
                compareBy(
                    { DunbarEngine.idx(it.currentRing) },
                    { !it.evaluation.driftAlert },
                    { it.displayName }
                )
            )
        }
    }

    suspend fun recordTouchpointToday(
        nodeId: String,
        channel: String = "UNSPECIFIED",
        durationBucket: String? = null,
        activity: String? = null,
        episodeTags: String? = null
    ) = withContext(Dispatchers.IO) {
        val node = graphDao.getNodeById(nodeId) ?: return@withContext
        val nowMs = System.currentTimeMillis()

        // 1. Update node touchpoint timestamp (resets silence timer exactly as before)
        graphDao.updateNode(
            node.copy(lastTouchpointAtEpochMs = nowMs)
        )

        // 2. Log in touchpoints table (node_id, timestamp, channel, duration, activity, tags. NO PII)
        touchpointDao.insertTouchpoint(
            TouchpointEntity(
                nodeId = nodeId,
                timestampEpochMs = nowMs,
                source = "MANUAL_TALKED_TODAY",
                channel = channel,
                durationBucket = durationBucket,
                activity = activity,
                episodeTags = episodeTags?.ifBlank { null }
            )
        )
    }

    suspend fun updateDistanceBucket(nodeId: String, distanceBucket: String) = withContext(Dispatchers.IO) {
        val node = graphDao.getNodeById(nodeId) ?: return@withContext
        graphDao.updateNode(node.copy(distanceBucket = distanceBucket))
    }

    suspend fun updateRelationshipType(nodeId: String, newType: String) = withContext(Dispatchers.IO) {
        val node = graphDao.getNodeById(nodeId) ?: return@withContext
        graphDao.updateNode(node.copy(relationshipType = newType))
    }

    suspend fun submitPulse(nodeId: String, closeness: Int, intervalDays: Int): EvaluationResult = withContext(Dispatchers.IO) {
        val entity = graphDao.getNodeById(nodeId) ?: error("Node not found: $nodeId")
        val allNodes = graphDao.getAllNodesSync()
        val ringOccupancy = allNodes.groupBy { it.currentRing }
            .mapNotNull { (ring, list) -> ring?.let { it to list.size } }
            .toMap()

        val now = Instant.now()
        val nowMs = now.toEpochMilli()
        val pulse = DunbarPulse(
            answeredAt = now,
            closeness = closeness,
            intervalDays = intervalDays,
            processed = false
        )

        val domainNode = entity.toDomainNode().copy(
            metrics = entity.toDomainNode().metrics.copy(latestPulse = pulse)
        )

        val result = DunbarEngine.evaluateNode(domainNode, now, ringOccupancy)

        // 1. Apply evaluation updates to graph_nodes
        val updatedCurrentRing = result.toRing
        val updatedPromoteStreak = result.updatedStreaks.promoteStreak
        val updatedDemoteStreak = result.updatedStreaks.demoteStreak

        graphDao.updateNode(
            entity.copy(
                currentRing = updatedCurrentRing,
                promoteStreak = updatedPromoteStreak,
                demoteStreak = updatedDemoteStreak,
                latestPulseAnsweredAtEpochMs = nowMs,
                latestPulseCloseness = closeness,
                latestPulseIntervalDays = intervalDays,
                latestPulseProcessed = true
            )
        )

        // 2. Log in pulse_checks table (node_id, dates, metrics only, zero PII)
        pulseCheckDao.insertPulseCheck(
            PulseCheckEntity(
                nodeId = nodeId,
                timestampEpochMs = nowMs,
                closeness = closeness,
                intervalDays = intervalDays,
                resultingVerdict = result.verdict,
                resultingRing = result.toRing
            )
        )

        // 3. Log layer transition if ring changed
        if (result.verdict != "STABLE" && result.fromRing != result.toRing) {
            layerHistoryDao.insertLayerHistory(
                LayerHistoryEntity(
                    nodeId = nodeId,
                    timestampEpochMs = nowMs,
                    fromRing = result.fromRing,
                    toRing = result.toRing,
                    triggerReason = result.reason
                )
            )
        }

        result
    }

    suspend fun ingestContact(
        displayName: String,
        phone: String?,
        contactUri: String?,
        relationshipType: String,
        isBiologicalKin: Boolean,
        assignedRing: Int?,
        distanceBucket: String = "UNKNOWN"
    ): String = withContext(Dispatchers.IO) {
        val contactUuid = UUID.randomUUID().toString()
        val nodeId = KeyStoreHelper.deriveNodeId(context, contactUuid)
        val nowMs = System.currentTimeMillis()

        // 1. Save PII exclusively into encrypted vault.db
        val vaultContact = VaultContactEntity(
            contactUuid = contactUuid,
            nodeId = nodeId,
            displayName = displayName.trim(),
            phone = phone?.trim()?.ifEmpty { null },
            contactUri = contactUri,
            createdAtEpochMs = nowMs
        )
        getVaultDb().vaultContactDao().insertContact(vaultContact)

        // 2. Save anonymized metrics into graph.db (NO PII)
        val graphNode = GraphNodeEntity(
            nodeId = nodeId,
            relationshipType = relationshipType,
            isBiologicalKin = isBiologicalKin,
            baselineRing = assignedRing,
            currentRing = assignedRing,
            classifiedAtEpochMs = nowMs,
            lastTouchpointAtEpochMs = nowMs,
            promoteStreak = 0,
            demoteStreak = 0,
            latestPulseAnsweredAtEpochMs = null,
            latestPulseCloseness = null,
            latestPulseIntervalDays = null,
            latestPulseProcessed = false,
            distanceBucket = distanceBucket
        )
        graphDao.insertNode(graphNode)

        // 3. Log initial ingestion layer history
        layerHistoryDao.insertLayerHistory(
            LayerHistoryEntity(
                nodeId = nodeId,
                timestampEpochMs = nowMs,
                fromRing = null,
                toRing = assignedRing,
                triggerReason = "INGESTION"
            )
        )

        nodeId
    }

    suspend fun deletePerson(nodeId: String) = withContext(Dispatchers.IO) {
        getVaultDb().vaultContactDao().deleteContactByNodeId(nodeId)
        graphDao.deleteNodeById(nodeId)
        touchpointDao.deleteForNode(nodeId)
        pulseCheckDao.deleteForNode(nodeId)
        layerHistoryDao.deleteForNode(nodeId)
    }

    suspend fun applyDriftPass(now: Instant = Instant.now()): DriftPassResult = withContext(Dispatchers.IO) {
        val allNodes = graphDao.getAllNodesSync()
        val ringOccupancy = allNodes.groupBy { it.currentRing }
            .mapNotNull { (ring, list) -> ring?.let { it to list.size } }
            .toMap()

        val nowMs = now.toEpochMilli()
        var driftAlertCount = 0
        var decayCount = 0

        for (entity in allNodes) {
            val domainNode = entity.toDomainNode()
            val evaluation = DunbarEngine.evaluateNode(domainNode, now, ringOccupancy)

            // Apply DECAY verdicts: persist the new ring and write a layer_history row
            if (evaluation.verdict == "DECAY" && evaluation.toRing != entity.currentRing) {
                decayCount++
                graphDao.updateNode(
                    entity.copy(
                        currentRing = evaluation.toRing,
                        promoteStreak = 0,
                        demoteStreak = 0
                    )
                )
                layerHistoryDao.insertLayerHistory(
                    LayerHistoryEntity(
                        nodeId = entity.nodeId,
                        timestampEpochMs = nowMs,
                        fromRing = evaluation.fromRing,
                        toRing = evaluation.toRing,
                        triggerReason = evaluation.reason
                    )
                )
            }

            if (evaluation.driftAlert) {
                driftAlertCount++
            }
        }

        DriftPassResult(driftAlertCount, decayCount)
    }

    suspend fun buildResearchExportZip(
        participantCode: String,
        simulationDaysOffset: Long = 0L
    ): ByteArray = withContext(Dispatchers.IO) {
        val nodes = graphDao.getAllNodesSync()
        val touchpoints = touchpointDao.getAllTouchpointsSync()
        val pulses = pulseCheckDao.getAllPulseChecksSync()
        val history = layerHistoryDao.getAllHistorySync()

        val provenanceJson = try {
            context.assets.open("parameter_provenance.json").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            "{}"
        }

        val nodeSnapshots = nodes.map {
            com.example.dunbargraph.domain.export.ResearchExport.NodeSnapshot(
                nodeId = it.nodeId,
                relationshipType = it.relationshipType,
                isBiologicalKin = it.isBiologicalKin,
                currentRing = it.currentRing,
                distanceBucket = it.distanceBucket,
                promoteStreak = it.promoteStreak,
                demoteStreak = it.demoteStreak,
                baselineRing = it.baselineRing,
                classifiedAtEpochMs = it.classifiedAtEpochMs,
                lastTouchpointAtEpochMs = it.lastTouchpointAtEpochMs
            )
        }
        val tpSnapshots = touchpoints.map {
            com.example.dunbargraph.domain.export.ResearchExport.TouchpointSnapshot(
                nodeId = it.nodeId,
                timestampEpochMs = it.timestampEpochMs,
                channel = it.channel,
                durationBucket = it.durationBucket,
                activity = it.activity,
                episodeTags = it.episodeTags
            )
        }
        val pulseSnapshots = pulses.map {
            com.example.dunbargraph.domain.export.ResearchExport.PulseSnapshot(
                nodeId = it.nodeId,
                timestampEpochMs = it.timestampEpochMs,
                closeness = it.closeness,
                intervalDays = it.intervalDays
            )
        }
        val historySnapshots = history.map {
            com.example.dunbargraph.domain.export.ResearchExport.LayerHistorySnapshot(
                nodeId = it.nodeId,
                timestampEpochMs = it.timestampEpochMs,
                fromRing = it.fromRing,
                toRing = it.toRing,
                triggerReason = it.triggerReason
            )
        }

        val remindersEnabled = com.example.dunbargraph.data.reminders.PulseReminderManager(context).isRemindersEnabled()
        val snapshot = com.example.dunbargraph.domain.export.ResearchExport.GraphSnapshot(
            nodes = nodeSnapshots,
            touchpoints = tpSnapshots,
            pulses = pulseSnapshots,
            history = historySnapshots,
            provenanceJson = provenanceJson,
            remindersEnabled = remindersEnabled
        )

        com.example.dunbargraph.domain.export.ResearchExport.buildExportZip(
            snapshot = snapshot,
            participantCode = participantCode,
            simulationDaysOffset = simulationDaysOffset
        )
    }

    suspend fun getDriftAlertCount(): Int = withContext(Dispatchers.IO) {
        val nodes = graphDao.getAllNodesSync()
        val now = Instant.now()
        val ringOccupancy = nodes.groupBy { it.currentRing }
            .mapNotNull { (ring, list) -> ring?.let { it to list.size } }
            .toMap()

        nodes.count { entity ->
            val result = DunbarEngine.evaluateNode(entity.toDomainNode(), now, ringOccupancy)
            result.driftAlert
        }
    }

    suspend fun seedSampleDataIfEmpty() = withContext(Dispatchers.IO) {
        val count = graphDao.getAllNodesSync().size
        if (count > 0) return@withContext

        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L

        val sampleContacts = listOf(
            SamplePerson("Maya Lin", "+1 (555) 234-5678", "ROMANTIC_PARTNER", false, 5, 2 * dayMs, 0, 0),
            SamplePerson("Elena Rostova (Sister)", "+1 (555) 345-6789", "KINSHIP_FAMILY", true, 5, 43 * dayMs, 0, 0), // Active drift alert (43d > 42d)
            SamplePerson("Marcus Vance", "+1 (555) 456-7890", "CHOSEN_FRIEND", false, 15, 8 * dayMs, 1, 0),
            SamplePerson("Dr. Aris Thorne", "+1 (555) 567-8901", "PROFESSIONAL_FUNCTIONAL", false, 15, 18 * dayMs, 0, 0), // Active drift alert (18d > 15d)
            SamplePerson("Sarah Jenkins", "+1 (555) 678-9012", "CHOSEN_FRIEND", false, 50, 25 * dayMs, 0, 0),
            SamplePerson("Uncle Robert", "+1 (555) 789-0123", "KINSHIP_FAMILY", true, 50, 45 * dayMs, 0, 0),
            SamplePerson("Liam O'Connor", "+1 (555) 890-1234", "CHOSEN_FRIEND", false, 150, 60 * dayMs, 0, 0),
            SamplePerson("Chloe Kim (Designer)", "+1 (555) 901-2345", "PROFESSIONAL_FUNCTIONAL", false, 150, 110 * dayMs, 0, 0),
            SamplePerson("Julian Davis", "+1 (555) 012-3456", "CHOSEN_FRIEND", false, null, 200 * dayMs, 0, 0)
        )

        for (sample in sampleContacts) {
            val contactUuid = UUID.randomUUID().toString()
            val nodeId = KeyStoreHelper.deriveNodeId(context, contactUuid)
            val classifiedAt = now - 180 * dayMs
            val lastTouchpoint = now - sample.daysAgoTouched

            getVaultDb().vaultContactDao().insertContact(
                VaultContactEntity(
                    contactUuid = contactUuid,
                    nodeId = nodeId,
                    displayName = sample.name,
                    phone = sample.phone,
                    contactUri = null,
                    createdAtEpochMs = classifiedAt
                )
            )

            graphDao.insertNode(
                GraphNodeEntity(
                    nodeId = nodeId,
                    relationshipType = sample.relType,
                    isBiologicalKin = sample.isBioKin,
                    baselineRing = sample.ring,
                    currentRing = sample.ring,
                    classifiedAtEpochMs = classifiedAt,
                    lastTouchpointAtEpochMs = lastTouchpoint,
                    promoteStreak = sample.promoteStreak,
                    demoteStreak = sample.demoteStreak,
                    latestPulseAnsweredAtEpochMs = null,
                    latestPulseCloseness = null,
                    latestPulseIntervalDays = null,
                    latestPulseProcessed = false
                )
            )

            layerHistoryDao.insertLayerHistory(
                LayerHistoryEntity(
                    nodeId = nodeId,
                    timestampEpochMs = classifiedAt,
                    fromRing = null,
                    toRing = sample.ring,
                    triggerReason = "INGESTION"
                )
            )
        }
    }

    private data class SamplePerson(
        val name: String,
        val phone: String,
        val relType: String,
        val isBioKin: Boolean,
        val ring: Int?,
        val daysAgoTouched: Long,
        val promoteStreak: Int,
        val demoteStreak: Int
    )

    fun GraphNodeEntity.toDomainNode(): DunbarNode {
        val rel = DunbarRelationship(
            type = relationshipType,
            isBiologicalKin = isBiologicalKin,
            tags = emptyList()
        )
        val classification = DunbarClassification(
            baselineRing = baselineRing,
            currentRing = currentRing,
            classifiedAt = Instant.ofEpochMilli(classifiedAtEpochMs)
        )
        val pulse = if (latestPulseAnsweredAtEpochMs != null && latestPulseCloseness != null && latestPulseIntervalDays != null) {
            DunbarPulse(
                answeredAt = Instant.ofEpochMilli(latestPulseAnsweredAtEpochMs),
                closeness = latestPulseCloseness,
                intervalDays = latestPulseIntervalDays,
                processed = latestPulseProcessed
            )
        } else null

        val metrics = DunbarMetrics(
            lastTouchpointAt = lastTouchpointAtEpochMs?.let { Instant.ofEpochMilli(it) },
            promoteStreak = promoteStreak,
            demoteStreak = demoteStreak,
            latestPulse = pulse
        )

        return DunbarNode(
            nodeId = nodeId,
            relationship = rel,
            classification = classification,
            metrics = metrics
        )
    }
}
