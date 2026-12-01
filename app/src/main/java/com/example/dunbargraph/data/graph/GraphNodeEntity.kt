package com.example.dunbargraph.data.graph

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Anonymized graph node entity stored in graph.db.
 * Contains ZERO PII (no names, phone numbers, addresses, or raw contact identifiers).
 * nodeId is derived cryptographically via HMAC-SHA256.
 */
@Entity(tableName = "graph_nodes")
data class GraphNodeEntity(
    @PrimaryKey
    val nodeId: String,
    val relationshipType: String,
    val isBiologicalKin: Boolean = false,
    val baselineRing: Int?,
    val currentRing: Int?,
    val classifiedAtEpochMs: Long,
    val lastTouchpointAtEpochMs: Long? = null,
    val promoteStreak: Int = 0,
    val demoteStreak: Int = 0,
    val latestPulseAnsweredAtEpochMs: Long? = null,
    val latestPulseCloseness: Int? = null,
    val latestPulseIntervalDays: Int? = null,
    val latestPulseProcessed: Boolean = false,
    val distanceBucket: String = "UNKNOWN"
)
