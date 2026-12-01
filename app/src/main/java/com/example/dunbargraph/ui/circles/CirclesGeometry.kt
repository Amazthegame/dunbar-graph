package com.example.dunbargraph.ui.circles

import kotlin.math.PI
import kotlin.math.min

/**
 * Pure functions for concentric circles geometry and deterministic angle layout.
 */
object CirclesGeometry {

    /**
     * Pure function calculating normalized radius 0..1 from center.
     * Ring bands:
     * - 5: [0.18, 0.30]
     * - 15: [0.30, 0.50]
     * - 50: [0.50, 0.70]
     * - 150: [0.70, 0.90]
     * - outer (null): [0.90, 1.00], sits at 0.95
     *
     * A node in a ring sits at:
     * radius = bandInner + (bandOuter - bandInner) * clamp(driftRatio, 0.0, 1.0)
     */
    fun radialPosition(ring: Int?, driftRatio: Double): Double {
        val clampedRatio = driftRatio.coerceIn(0.0, 1.0)
        return when (ring) {
            5 -> 0.18 + (0.30 - 0.18) * clampedRatio
            15 -> 0.30 + (0.50 - 0.30) * clampedRatio
            50 -> 0.50 + (0.70 - 0.50) * clampedRatio
            150 -> 0.70 + (0.90 - 0.70) * clampedRatio
            null -> 0.95
            else -> 0.95
        }
    }

    /**
     * Pure function converting polar coordinates to screen (x, y) coordinates.
     * x = centerX + radiusNorm * maxRadiusPx * cos(angleRad)
     * y = centerY + radiusNorm * maxRadiusPx * sin(angleRad)
     */
    fun polarToPoint(
        centerX: Float,
        centerY: Float,
        radiusNorm: Double,
        angleRad: Double,
        maxRadiusPx: Float
    ): Pair<Float, Float> {
        val rPx = (radiusNorm * maxRadiusPx).toFloat()
        val x = centerX + rPx * kotlin.math.cos(angleRad).toFloat()
        val y = centerY + rPx * kotlin.math.sin(angleRad).toFloat()
        return Pair(x, y)
    }

    /**
     * Derives a deterministic base angle [0, 2*PI) from a nodeId hash.
     * Guarantees stability across launches.
     */
    fun baseAngleForNode(nodeId: String): Double {
        var h = 1125899906842597L // FNV prime seed
        for (ch in nodeId) {
            h = (h xor ch.code.toLong()) * 31L
        }
        val positive = (h and 0x7FFFFFFFFFFFL)
        val fraction = (positive % 1_000_000L).toDouble() / 1_000_000.0
        return fraction * (2.0 * PI)
    }

    /**
     * Relaxes angles within each ring band deterministically and across adjacent rings
     * so nodes spread sideways and do not overlap, without leaving their radial band.
     */
    fun computeRelaxedAngles(
        nodes: List<CircleNodeUiModel>,
        maxRadiusPx: Float = 400f,
        nodeSizePx: Float = 32f
    ): Map<String, Double> {
        if (nodes.isEmpty()) return emptyMap()

        // Deterministic sort by nodeId first
        val sortedNodes = nodes.sortedBy { it.nodeId }
        val result = mutableMapOf<String, Double>()

        // 1. Intra-ring relaxation
        val groupedByRing = sortedNodes.groupBy { it.displayRing }
        for ((_, ringNodes) in groupedByRing) {
            if (ringNodes.isEmpty()) continue
            if (ringNodes.size == 1) {
                val node = ringNodes.first()
                result[node.nodeId] = baseAngleForNode(node.nodeId)
                continue
            }

            val sortedWithAngles = ringNodes.map { node ->
                node to baseAngleForNode(node.nodeId)
            }.sortedBy { it.second }

            val n = sortedWithAngles.size
            // Average radius for this ring
            val avgR = ringNodes.map { radialPosition(it.displayRing, it.driftRatio) * maxRadiusPx }.average()
            val minAngularSpacing = if (avgR > 0) {
                ((1.15 * nodeSizePx) / avgR).coerceAtMost(2.0 * PI / n)
            } else {
                (2.0 * PI) / n
            }

            val angles = sortedWithAngles.map { it.second }.toDoubleArray()
            repeat(24) {
                for (i in 0 until n) {
                    val nextIdx = (i + 1) % n
                    var diff = angles[nextIdx] - angles[i]
                    if (diff < 0) diff += 2.0 * PI

                    if (diff < minAngularSpacing) {
                        val push = (minAngularSpacing - diff) * 0.5
                        angles[i] = (angles[i] - push + 2.0 * PI) % (2.0 * PI)
                        angles[nextIdx] = (angles[nextIdx] + push) % (2.0 * PI)
                    }
                }
            }

            for (i in 0 until n) {
                result[sortedWithAngles[i].first.nodeId] = angles[i]
            }
        }

        // 2. Inter-ring / adjacent ring relaxation based on pixel distance
        // Minimum center distance = 1.15 * nodeSizePx
        val minCenterDistance = 1.15f * nodeSizePx
        val nodeCount = sortedNodes.size
        if (nodeCount > 1) {
            val rNorms = DoubleArray(nodeCount) { i ->
                radialPosition(sortedNodes[i].displayRing, sortedNodes[i].driftRatio)
            }
            val currentAngles = DoubleArray(nodeCount) { i ->
                result[sortedNodes[i].nodeId] ?: baseAngleForNode(sortedNodes[i].nodeId)
            }

            repeat(20) {
                for (i in 0 until nodeCount) {
                    val r1 = rNorms[i] * maxRadiusPx
                    for (j in i + 1 until nodeCount) {
                        val r2 = rNorms[j] * maxRadiusPx
                        val dAngle = kotlin.math.abs(currentAngles[i] - currentAngles[j]).let {
                            if (it > PI) 2.0 * PI - it else it
                        }
                        // Law of cosines: dist^2 = r1^2 + r2^2 - 2*r1*r2*cos(dAngle)
                        val distSq = r1 * r1 + r2 * r2 - 2.0 * r1 * r2 * kotlin.math.cos(dAngle)
                        if (distSq < minCenterDistance * minCenterDistance && distSq > 0.0001) {
                            val dist = kotlin.math.sqrt(distSq)
                            val overlap = minCenterDistance - dist
                            // Push angles apart sideways
                            val pushAngle = (overlap / (r1 + r2 + 1e-4)).coerceIn(0.01, 0.40)
                            var diff = currentAngles[j] - currentAngles[i]
                            while (diff < -PI) diff += 2.0 * PI
                            while (diff > PI) diff -= 2.0 * PI

                            if (diff >= 0) {
                                currentAngles[i] = (currentAngles[i] - pushAngle * 0.5 + 2.0 * PI) % (2.0 * PI)
                                currentAngles[j] = (currentAngles[j] + pushAngle * 0.5) % (2.0 * PI)
                            } else {
                                currentAngles[i] = (currentAngles[i] + pushAngle * 0.5) % (2.0 * PI)
                                currentAngles[j] = (currentAngles[j] - pushAngle * 0.5 + 2.0 * PI) % (2.0 * PI)
                            }
                        }
                    }
                }
            }

            for (i in 0 until nodeCount) {
                result[sortedNodes[i].nodeId] = currentAngles[i]
            }
        }

        return result
    }

    /**
     * Derives 2 initials from display name in memory (never stored in graph.db).
     */
    fun deriveInitials(displayName: String): String {
        val cleaned = displayName.replace(Regex("[^a-zA-Z0-9\\s]"), " ").trim()
        val parts = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.size == 1 -> {
                val single = parts[0]
                if (single.length >= 2) single.take(2).uppercase()
                else "${single.first().uppercaseChar()}?"
            }
            else -> "??"
        }
    }
}
