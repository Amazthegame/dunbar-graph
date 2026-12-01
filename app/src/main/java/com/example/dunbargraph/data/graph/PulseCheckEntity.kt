package com.example.dunbargraph.data.graph

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Anonymized log of relationship pulse evaluations stored in graph.db.
 * Contains only node_id, closeness, interval, and verdict. NO PII.
 */
@Entity(
    tableName = "pulse_checks",
    indices = [Index(value = ["nodeId"])]
)
data class PulseCheckEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val nodeId: String,
    val timestampEpochMs: Long,
    val closeness: Int,
    val intervalDays: Int,
    val resultingVerdict: String,
    val resultingRing: Int?
)
