package com.example.dunbargraph.data.graph

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Anonymized log of ring layer transitions (ingestion, promotions, demotions, decay) stored in graph.db.
 * Contains only node_id, from/to ring, and trigger reason. NO PII.
 */
@Entity(
    tableName = "layer_history",
    indices = [Index(value = ["nodeId"])]
)
data class LayerHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val nodeId: String,
    val timestampEpochMs: Long,
    val fromRing: Int?,
    val toRing: Int?,
    val triggerReason: String
)
