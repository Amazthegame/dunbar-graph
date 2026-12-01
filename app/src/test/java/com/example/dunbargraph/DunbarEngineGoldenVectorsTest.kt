package com.example.dunbargraph

import com.example.dunbargraph.domain.engine.*
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.*
import org.junit.Test
import java.io.InputStreamReader
import java.time.Instant

class DunbarEngineGoldenVectorsTest {

    @Suppress("UNCHECKED_CAST")
    @Test
    fun testAllGoldenVectors() {
        val inputStream = javaClass.classLoader?.getResourceAsStream("golden_vectors.json")
            ?: error("golden_vectors.json resource not found!")

        val jsonString = InputStreamReader(inputStream).readText()
        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        val listType = Types.newParameterizedType(List::class.java, Map::class.java)
        val adapter = moshi.adapter<List<Map<String, Any?>>>(listType)
        val vectors = adapter.fromJson(jsonString) ?: error("Failed to parse golden_vectors.json")

        assertEquals("Expected 37 golden vectors", 37, vectors.size)

        val failures = mutableListOf<String>()

        for ((index, vector) in vectors.withIndex()) {
            val description = vector["description"] as String
            val nowStr = vector["now"] as String
            val now = Instant.parse(nowStr)

            val nodeMap = vector["node"] as Map<String, Any?>
            val nodeId = nodeMap["node_id"] as String

            val relMap = nodeMap["relationship"] as Map<String, Any?>
            val relType = relMap["type"] as String
            val isBioKin = (relMap["is_biological_kin"] as? Boolean) ?: false
            val tags = (relMap["tags"] as? List<String>) ?: emptyList()
            val relationship = DunbarRelationship(
                type = relType,
                isBiologicalKin = isBioKin,
                tags = tags
            )

            val classMap = nodeMap["classification"] as Map<String, Any?>
            val baselineRing = (classMap["baseline_ring"] as? Number)?.toInt()
            val currentRing = (classMap["current_ring"] as? Number)?.toInt()
            val classifiedAt = Instant.parse(classMap["classified_at"] as String)
            val classification = DunbarClassification(
                baselineRing = baselineRing,
                currentRing = currentRing,
                classifiedAt = classifiedAt
            )

            val metricsMap = nodeMap["metrics"] as Map<String, Any?>
            val lastTouchpointStr = metricsMap["last_touchpoint_at"] as? String
            val lastTouchpointAt = lastTouchpointStr?.let { Instant.parse(it) }
            val promoteStreak = (metricsMap["promote_streak"] as? Number)?.toInt() ?: 0
            val demoteStreak = (metricsMap["demote_streak"] as? Number)?.toInt() ?: 0

            val pulseMap = metricsMap["latest_pulse"] as? Map<String, Any?>
            val pulse = pulseMap?.let {
                DunbarPulse(
                    answeredAt = Instant.parse(it["answered_at"] as String),
                    closeness = (it["closeness"] as Number).toInt(),
                    intervalDays = (it["interval_days"] as Number).toInt(),
                    processed = (it["processed"] as? Boolean) ?: false
                )
            }

            val metrics = DunbarMetrics(
                lastTouchpointAt = lastTouchpointAt,
                promoteStreak = promoteStreak,
                demoteStreak = demoteStreak,
                latestPulse = pulse
            )

            val node = DunbarNode(
                nodeId = nodeId,
                relationship = relationship,
                classification = classification,
                metrics = metrics
            )

            val ringOccupancyMap = (vector["ring_occupancy"] as? Map<String, Number>)?.mapNotNull { (k, v) ->
                k.toIntOrNull()?.let { it to v.toInt() }
            }?.toMap()

            val expected = vector["expected"] as Map<String, Any?>
            val expVerdict = expected["verdict"] as String
            val expReason = expected["reason"] as String
            val expToRing = (expected["to_ring"] as? Number)?.toInt()
            val expDriftState = expected["drift_state"] as String
            val expDriftAlert = expected["drift_alert"] as Boolean
            val expPromoteStreak = (expected["promote_streak"] as Number).toInt()
            val expDemoteStreak = (expected["demote_streak"] as Number).toInt()

            val actual = DunbarEngine.evaluateNode(node, now, ringOccupancyMap)

            try {
                assertEquals("[$index: $description] verdict", expVerdict, actual.verdict)
                assertEquals("[$index: $description] reason", expReason, actual.reason)
                assertEquals("[$index: $description] to_ring", expToRing, actual.toRing)
                assertEquals("[$index: $description] drift_state", expDriftState, actual.drift.driftState)
                assertEquals("[$index: $description] drift_alert", expDriftAlert, actual.driftAlert)
                assertEquals("[$index: $description] promote_streak", expPromoteStreak, actual.updatedStreaks.promoteStreak)
                assertEquals("[$index: $description] demote_streak", expDemoteStreak, actual.updatedStreaks.demoteStreak)
            } catch (e: AssertionError) {
                failures.add("FAIL vector #$index ($nodeId - $description): ${e.message}")
            }
        }

        if (failures.isNotEmpty()) {
            fail("Golden vector failures (${failures.size} of 37):\n" + failures.joinToString("\n"))
        }
    }
}
