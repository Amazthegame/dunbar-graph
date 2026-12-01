package com.example.dunbargraph.data.graph

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Anonymized log of touchpoints stored in graph.db.
 * Contains only node_id, timestamp, channel, durationBucket, activity, episodeTags, and source.
 * ZERO PII (never stores message content, subjects, thread IDs, locations, or names).
 */
@Entity(
    tableName = "touchpoints",
    indices = [Index(value = ["nodeId"])]
)
data class TouchpointEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val nodeId: String,
    val timestampEpochMs: Long,
    val source: String = "MANUAL_TALKED_TODAY",
    val channel: String = "UNSPECIFIED",
    val durationBucket: String? = null,
    val activity: String? = null,
    val episodeTags: String? = null
)
