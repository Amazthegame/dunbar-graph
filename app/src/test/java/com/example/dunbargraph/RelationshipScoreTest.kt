package com.example.dunbargraph

import com.example.dunbargraph.domain.scoring.ClosenessEstimate
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Duration
import java.time.Instant

class RelationshipScoreTest {

    @Suppress("UNCHECKED_CAST")
    @Test
    fun testClosenessVectorsAgainstHandCalculatedExpectations() {
        val stream = javaClass.classLoader?.getResourceAsStream("closeness_vectors.json")
            ?: error("closeness_vectors.json not found in resources")
        val jsonText = stream.bufferedReader().use { it.readText() }
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter<Map<String, Any?>>(Map::class.java)
        val root = adapter.fromJson(jsonText) ?: error("Failed to parse json")
        val vectors = root["vectors"] as List<Map<String, Any?>>

        val now = Instant.parse("2026-05-01T12:00:00Z")

        for (vec in vectors) {
            val id = (vec["id"] as Number).toInt()
            val desc = vec["description"] as String

            val anchor = (vec["anchor"] as? Number)?.toDouble()
            val anchorDaysAgo = (vec["anchorDaysAgo"] as? Number)?.toDouble()
            val anchorTime = anchorDaysAgo?.let { now.minus(Duration.ofMillis((it * 86400 * 1000).toLong())) }

            val silenceDays = (vec["silenceDays"] as Number).toDouble()
            val thresholdDays = (vec["thresholdDays"] as? Number)?.toDouble()
            val relationshipType = vec["relationshipType"] as String

            val touchpointsList = mutableListOf<ClosenessEstimate.TouchpointData>()
            if (vec.containsKey("touchpoints")) {
                val tps = vec["touchpoints"] as List<Map<String, Any?>>
                for (tpObj in tps) {
                    val daysAgo = (tpObj["daysAgo"] as Number).toDouble()
                    val tpTime = now.minus(Duration.ofMillis((daysAgo * 86400 * 1000).toLong()))
                    val channel = tpObj["channel"] as String
                    val durBucket = tpObj["durationBucket"] as? String
                    val tags = (tpObj["episodeTags"] as? List<String>) ?: emptyList()
                    touchpointsList.add(
                        ClosenessEstimate.TouchpointData(
                            timestamp = tpTime,
                            channel = channel,
                            durationBucket = durBucket,
                            activity = null,
                            episodeTags = tags
                        )
                    )
                }
            }

            if (vec.containsKey("touchpointsRepeat")) {
                val repObj = vec["touchpointsRepeat"] as Map<String, Any?>
                val count = (repObj["count"] as Number).toInt()
                val daysAgo = (repObj["daysAgo"] as Number).toDouble()
                val channel = repObj["channel"] as String
                val durBucket = repObj["durationBucket"] as? String
                for (r in 0 until count) {
                    val tpTime = now.minus(Duration.ofMillis((daysAgo * 86400 * 1000).toLong()))
                    touchpointsList.add(
                        ClosenessEstimate.TouchpointData(
                            timestamp = tpTime,
                            channel = channel,
                            durationBucket = durBucket,
                            activity = null,
                            episodeTags = emptyList()
                        )
                    )
                }
            }

            val result = ClosenessEstimate.computeEstimate(
                now = now,
                anchorCloseness = anchor,
                anchorTime = anchorTime,
                thresholdDays = thresholdDays,
                silenceDays = silenceDays,
                relationshipType = relationshipType,
                touchpoints = touchpointsList
            )

            if (vec.containsKey("expectedEstimate")) {
                val exp = vec["expectedEstimate"]
                if (exp == null) {
                    assertNull("Vector $id ($desc) should be null", result)
                } else {
                    val expected = (exp as Number).toDouble()
                    assertNotNull("Vector $id ($desc) should not be null", result)
                    assertEquals("Vector $id ($desc)", expected, result!!.estimatedCloseness, 0.001)
                }
            }

            if (vec.containsKey("expectedHours90d")) {
                val expectedHours = (vec["expectedHours90d"] as Number).toDouble()
                val hours90d = ClosenessEstimate.computeTrailing90dHours(now, touchpointsList)
                assertEquals("Vector $id hours_90d ($desc)", expectedHours, hours90d, 0.001)
            }
        }
    }

    @Test
    fun testScoringFileDoesNotImportEngineEvaluationOrRingAssignment() {
        val scoringFile = File("src/main/java/com/example/dunbargraph/domain/scoring/ClosenessEstimate.kt")
        assertTrue("ClosenessEstimate.kt must exist", scoringFile.exists())
        val lines = scoringFile.readLines()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("import ")) {
                assertTrue(
                    "Scoring file must not import DunbarEngine.kt or engine evaluation code: $trimmed",
                    !trimmed.contains("DunbarEngine") &&
                            !trimmed.contains("EvaluationResult") &&
                            !trimmed.contains("domain.engine")
                )
            }
        }
    }
}
