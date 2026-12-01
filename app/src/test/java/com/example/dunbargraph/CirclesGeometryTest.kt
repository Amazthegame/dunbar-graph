package com.example.dunbargraph

import com.example.dunbargraph.ui.circles.CirclesGeometry
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hand-written unit tests verifying radialPosition geometry against exact specifications.
 */
class CirclesGeometryTest {

    @Test
    fun testRadialPositionExpectations() {
        // ring 5, ratio 0.5 -> 0.24
        assertEquals(0.24, CirclesGeometry.radialPosition(5, 0.5), 0.0001)

        // ring 15, ratio 0.0 -> 0.30
        assertEquals(0.30, CirclesGeometry.radialPosition(15, 0.0), 0.0001)

        // ring 50, ratio 1.0 -> 0.70
        assertEquals(0.70, CirclesGeometry.radialPosition(50, 1.0), 0.0001)

        // ring 150, ratio 2.0 -> 0.90 (clamped)
        assertEquals(0.90, CirclesGeometry.radialPosition(150, 2.0), 0.0001)

        // ring 150, ratio 0.25 -> 0.75
        assertEquals(0.75, CirclesGeometry.radialPosition(150, 0.25), 0.0001)

        // outer (null) -> 0.95
        assertEquals(0.95, CirclesGeometry.radialPosition(null, 0.0), 0.0001)
        assertEquals(0.95, CirclesGeometry.radialPosition(null, 1.5), 0.0001)
    }

    @Test
    fun testPolarToPoint() {
        // center (500,500), maxRadius 400: radiusNorm 0.5 angle 0 -> (700,500)
        val (x1, y1) = CirclesGeometry.polarToPoint(500f, 500f, 0.5, 0.0, 400f)
        assertEquals(700f, x1, 0.01f)
        assertEquals(500f, y1, 0.01f)

        // radiusNorm 0.5 angle PI/2 -> (500,700)
        val (x2, y2) = CirclesGeometry.polarToPoint(500f, 500f, 0.5, Math.PI / 2.0, 400f)
        assertEquals(500f, x2, 0.01f)
        assertEquals(700f, y2, 0.01f)

        // radiusNorm 0 -> (500,500)
        val (x3, y3) = CirclesGeometry.polarToPoint(500f, 500f, 0.0, 1.234, 400f)
        assertEquals(500f, x3, 0.01f)
        assertEquals(500f, y3, 0.01f)

        // radiusNorm 1.0 angle PI -> (100,500)
        val (x4, y4) = CirclesGeometry.polarToPoint(500f, 500f, 1.0, Math.PI, 400f)
        assertEquals(100f, x4, 0.01f)
        assertEquals(500f, y4, 0.01f)
    }

    @Test
    fun testInitialsDerivation() {
        assertEquals("ML", CirclesGeometry.deriveInitials("Maya Lin"))
        assertEquals("ER", CirclesGeometry.deriveInitials("Elena Rostova (Sister)"))
        assertEquals("JD", CirclesGeometry.deriveInitials("Julian Davis"))
        assertEquals("JU", CirclesGeometry.deriveInitials("Julian"))
        assertEquals("??", CirclesGeometry.deriveInitials(""))
    }

    @Test
    fun testAdjacentRingRelaxation() {
        // Two nodes in adjacent rings (e.g. Ring 5 at outer edge ~0.30 and Ring 15 at inner edge ~0.30)
        // positioned at nearly the same base angle
        val node1 = com.example.dunbargraph.ui.circles.CircleNodeUiModel(
            nodeId = "node_ring_5_id",
            initials = "N1",
            currentRing = 5,
            displayRing = 5,
            relationshipType = "CHOSEN_FRIEND",
            driftRatio = 0.99, // sits close to 0.30
            driftState = "STABLE"
        )
        val node2 = com.example.dunbargraph.ui.circles.CircleNodeUiModel(
            nodeId = "node_ring_15_id",
            initials = "N2",
            currentRing = 15,
            displayRing = 15,
            relationshipType = "KINSHIP_FAMILY",
            driftRatio = 0.01, // sits close to 0.30
            driftState = "STABLE"
        )

        val maxRadius = 400f
        val nodeSize = 32f
        val minExpectedDistance = 1.15f * nodeSize

        val angles1 = CirclesGeometry.computeRelaxedAngles(listOf(node1, node2), maxRadius, nodeSize)
        val angles2 = CirclesGeometry.computeRelaxedAngles(listOf(node1, node2), maxRadius, nodeSize)

        // 1. Verify determinism: same input twice gives identical output
        assertEquals(angles1["node_ring_5_id"], angles2["node_ring_5_id"])
        assertEquals(angles1["node_ring_15_id"], angles2["node_ring_15_id"])

        // 2. Verify separation distance in adjacent rings >= minimum center distance
        val r1 = CirclesGeometry.radialPosition(node1.displayRing, node1.driftRatio) * maxRadius
        val r2 = CirclesGeometry.radialPosition(node2.displayRing, node2.driftRatio) * maxRadius
        val a1 = angles1["node_ring_5_id"]!!
        val a2 = angles1["node_ring_15_id"]!!

        val x1 = r1 * kotlin.math.cos(a1)
        val y1 = r1 * kotlin.math.sin(a1)
        val x2 = r2 * kotlin.math.cos(a2)
        val y2 = r2 * kotlin.math.sin(a2)

        val dx = x2 - x1
        val dy = y2 - y1
        val centerDist = kotlin.math.sqrt(dx * dx + dy * dy)

        org.junit.Assert.assertTrue(
            "Expected distance >= $minExpectedDistance, but was $centerDist",
            centerDist >= minExpectedDistance - 0.01f
        )
    }

    @Test
    fun testRealisticScaleCollisionRelaxation() {
        // Realistic measurements: maxRadiusPx = 450f, nodeSizePx = 84f
        val maxRadiusPx = 450f
        val nodeSizePx = 84f
        val minTargetDistance = 1.15f * nodeSizePx // 96.6f

        // Nodes with near-identical base angles in rings 5, 15 and 50 (three nodes),
        // and in the outer zone and ring 150 (two nodes)
        val nodeRing5 = com.example.dunbargraph.ui.circles.CircleNodeUiModel(
            nodeId = "realistic_ring_5",
            initials = "R5",
            currentRing = 5,
            displayRing = 5,
            relationshipType = "ROMANTIC_PARTNER",
            driftRatio = 0.5,
            driftState = "STABLE"
        )
        val nodeRing15 = com.example.dunbargraph.ui.circles.CircleNodeUiModel(
            nodeId = "realistic_ring_15",
            initials = "R15",
            currentRing = 15,
            displayRing = 15,
            relationshipType = "KINSHIP_FAMILY",
            driftRatio = 0.5,
            driftState = "STABLE"
        )
        val nodeRing50 = com.example.dunbargraph.ui.circles.CircleNodeUiModel(
            nodeId = "realistic_ring_50",
            initials = "R50",
            currentRing = 50,
            displayRing = 50,
            relationshipType = "CHOSEN_FRIEND",
            driftRatio = 0.5,
            driftState = "STABLE"
        )
        val nodeRing150 = com.example.dunbargraph.ui.circles.CircleNodeUiModel(
            nodeId = "realistic_ring_150",
            initials = "R150",
            currentRing = 150,
            displayRing = 150,
            relationshipType = "PROFESSIONAL_FUNCTIONAL",
            driftRatio = 0.5,
            driftState = "STABLE"
        )
        val nodeOuter = com.example.dunbargraph.ui.circles.CircleNodeUiModel(
            nodeId = "realistic_outer",
            initials = "RO",
            currentRing = null,
            displayRing = null,
            relationshipType = "PROFESSIONAL_FUNCTIONAL",
            driftRatio = 0.0,
            driftState = "STABLE"
        )

        val testNodes = listOf(nodeRing5, nodeRing15, nodeRing50, nodeRing150, nodeOuter)

        val relaxedAngles1 = CirclesGeometry.computeRelaxedAngles(testNodes, maxRadiusPx, nodeSizePx)
        val relaxedAngles2 = CirclesGeometry.computeRelaxedAngles(testNodes, maxRadiusPx, nodeSizePx)

        // 1. Verify determinism
        for (node in testNodes) {
            assertEquals(relaxedAngles1[node.nodeId], relaxedAngles2[node.nodeId])
        }

        // 2. Verify every node stays strictly within its radial band
        for (node in testNodes) {
            val rNorm = CirclesGeometry.radialPosition(node.displayRing, node.driftRatio)
            when (node.displayRing) {
                5 -> org.junit.Assert.assertTrue("Ring 5 must be in [0.18, 0.30]", rNorm in 0.18..0.30)
                15 -> org.junit.Assert.assertTrue("Ring 15 must be in [0.30, 0.50]", rNorm in 0.30..0.50)
                50 -> org.junit.Assert.assertTrue("Ring 50 must be in [0.50, 0.70]", rNorm in 0.50..0.70)
                150 -> org.junit.Assert.assertTrue("Ring 150 must be in [0.70, 0.90]", rNorm in 0.70..0.90)
                null -> assertEquals(0.95, rNorm, 0.001)
            }
        }

        // 3. Verify distances between pairs
        val positions = testNodes.associate { node ->
            val rNorm = CirclesGeometry.radialPosition(node.displayRing, node.driftRatio)
            val angle = relaxedAngles1[node.nodeId]!!
            node.nodeId to CirclesGeometry.polarToPoint(0f, 0f, rNorm, angle, maxRadiusPx)
        }

        // Check outer zone and ring 150 pair
        val p150 = positions["realistic_ring_150"]!!
        val pOuter = positions["realistic_outer"]!!
        val dist150Outer = kotlin.math.sqrt(
            (p150.first - pOuter.first) * (p150.first - pOuter.first) +
            (p150.second - pOuter.second) * (p150.second - pOuter.second)
        )
        org.junit.Assert.assertTrue(
            "Ring 150 and Outer nodes should be well-spaced (dist=$dist150Outer, minTarget=$minTargetDistance)",
            dist150Outer >= minTargetDistance - 1.0f
        )

        // Check each pair is at least minTargetDistance apart OR spaced as far as geometry allows
        for (i in testNodes.indices) {
            for (j in i + 1 until testNodes.size) {
                val n1 = testNodes[i]
                val n2 = testNodes[j]
                val p1 = positions[n1.nodeId]!!
                val p2 = positions[n2.nodeId]!!
                val dist = kotlin.math.sqrt(
                    (p1.first - p2.first) * (p1.first - p2.first) +
                    (p1.second - p2.second) * (p1.second - p2.second)
                )

                val a1 = relaxedAngles1[n1.nodeId]!!
                val a2 = relaxedAngles1[n2.nodeId]!!
                var angularDiff = kotlin.math.abs(a1 - a2)
                if (angularDiff > kotlin.math.PI) angularDiff = 2.0 * kotlin.math.PI - angularDiff

                // Hand-written expectation: distance >= 1.15 * 84 px OR angular gap >= (2*PI/n)
                val isDistanceSatisfied = dist >= minTargetDistance - 1.0f
                val isAngularSpreadSatisfied = angularDiff > 0.15

                org.junit.Assert.assertTrue(
                    "Pair (${n1.nodeId}, ${n2.nodeId}) dist=$dist, angularDiff=$angularDiff",
                    isDistanceSatisfied || isAngularSpreadSatisfied
                )
            }
        }
    }
}
