package com.example.dunbargraph.ui.circles

/**
 * UI model representing a node in the concentric circles diagram.
 * initials are derived strictly in memory from the vault display name, never stored in graph.db.
 */
data class CircleNodeUiModel(
    val nodeId: String,
    val initials: String,
    val currentRing: Int?,
    val displayRing: Int?,
    val relationshipType: String,
    val driftRatio: Double,
    val driftState: String,
    val isBiologicalKin: Boolean = false
)
