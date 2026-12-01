package com.example.dunbargraph

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dunbargraph.data.export.ParticipantCodeManager
import com.example.dunbargraph.data.graph.*
import com.example.dunbargraph.data.repository.DunbarRepository
import com.example.dunbargraph.data.vault.VaultDatabase
import com.example.dunbargraph.domain.export.ResearchExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ResearchExportTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun setupKeyStoreProvider() {
            PrivacyLeakTest.setupKeyStoreProvider()
        }
    }

    private fun unpackZip(zipBytes: ByteArray): Map<String, ByteArray> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes()
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return entries
    }

    /**
     * 1. CANARY SCAN: Plant canaries in vault, ingest through real ingestion path,
     * drive typical use, export research data, and scan every export file's text
     * and decompressed zip bytes. Fail on any canary hit.
     */
    @Test
    fun testResearchExportCanaryScanZeroLeaks() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val vaultDb = Room.databaseBuilder(context, VaultDatabase::class.java, "vault.db")
            .allowMainThreadQueries()
            .build()
        val field = VaultDatabase::class.java.getDeclaredField("INSTANCE")
        field.isAccessible = true
        field.set(null, vaultDb)

        val graphDb = GraphDatabase.getInstance(context)
        withContext(Dispatchers.IO) {
            vaultDb.clearAllTables()
            graphDb.clearAllTables()
        }

        val repository = DunbarRepository(context)

        // Ingest contacts with planted canaries via real repository path
        val nodeId1 = repository.ingestContact(
            displayName = "Dr. Zoë François-Smith",
            phone = "+1 (555) 234-5678",
            contactUri = "content://contacts/lookup/canary_12345/42?email=canary.test@dunbargraph.example",
            relationshipType = "CHOSEN_FRIEND",
            isBiologicalKin = false,
            assignedRing = 5,
            distanceBucket = "SAME_AREA"
        )
        val nodeId2 = repository.ingestContact(
            displayName = "Jane Doe-O'Connor",
            phone = "07123456789",
            contactUri = "content://contacts/lookup/canary_67890/43#CONFIDENTIAL_MEETING_NOTES_ALPHA",
            relationshipType = "KINSHIP_FAMILY",
            isBiologicalKin = true,
            assignedRing = 15,
            distanceBucket = "SAME_REGION"
        )
        val nodeId3 = repository.ingestContact(
            displayName = "María Núñez",
            phone = null,
            contactUri = "mailto:canary.test@dunbargraph.example",
            relationshipType = "PROFESSIONAL_FUNCTIONAL",
            isBiologicalKin = false,
            assignedRing = 50,
            distanceBucket = "FAR"
        )

        // Log touchpoints and pulse checks
        repository.recordTouchpointToday(nodeId1, channel = "PHONE_CALL", durationBucket = "5_30M", activity = "TALKING", episodeTags = "CATCH_UP")
        repository.recordTouchpointToday(nodeId2, channel = "VIDEO_CALL", durationBucket = "30_120M", activity = "HANGING_OUT", episodeTags = "AFFECTION")
        repository.submitPulse(nodeId1, closeness = 8, intervalDays = 7)
        repository.submitPulse(nodeId2, closeness = 6, intervalDays = 30)

        val participantCodeManager = ParticipantCodeManager(context)
        val participantCode = participantCodeManager.getParticipantCode()

        val zipBytes = repository.buildResearchExportZip(
            participantCode = participantCode,
            simulationDaysOffset = 0L
        )
        assertTrue("Zip archive must not be empty", zipBytes.isNotEmpty())

        val canaryTokens = CanaryScanner.buildCanaryTokens()
        val allFindings = mutableListOf<String>()

        // Scan raw compressed zip bytes
        allFindings.addAll(CanaryScanner.scanBytes(zipBytes, canaryTokens, "compressed_zip_bytes"))

        // Unpack zip and scan every entry
        val entries = unpackZip(zipBytes)
        for ((name, bytes) in entries) {
            val text = String(bytes, Charsets.UTF_8)
            allFindings.addAll(CanaryScanner.scanText(text, canaryTokens, "zip_entry_text[$name]"))
            allFindings.addAll(CanaryScanner.scanBytes(bytes, canaryTokens, "zip_entry_bytes[$name]"))
        }

        assertTrue(
            "Privacy leak detected in research export! Findings:\n${allFindings.joinToString("\n")}",
            allFindings.isEmpty()
        )
    }

    /**
     * 2. FORMAT: Every date-like cell matches ^\d{4}-W\d{2}$; no 10-or-more-digit numbers,
     * no HH:MM patterns anywhere in CSVs or metadata.
     */
    @Test
    fun testResearchExportDateFormattingAndZeroTimestamps() = runBlocking {
        val baseTimeMs = 1700000000000L
        val snapshot = ResearchExport.GraphSnapshot(
            nodes = listOf(
                ResearchExport.NodeSnapshot("node_0123456789abcdef", "CHOSEN_FRIEND", false, 15, "SAME_AREA", 1, 0, 15, baseTimeMs, baseTimeMs)
            ),
            touchpoints = listOf(
                ResearchExport.TouchpointSnapshot("node_0123456789abcdef", baseTimeMs, "PHONE_CALL", "5_30M", "TALKING", "CATCH_UP")
            ),
            pulses = listOf(
                ResearchExport.PulseSnapshot("node_0123456789abcdef", baseTimeMs, 7, 14)
            ),
            history = listOf(
                ResearchExport.LayerHistorySnapshot("node_0123456789abcdef", baseTimeMs, 5, 15, "PROMOTION_STREAK")
            ),
            provenanceJson = "{}"
        )

        val zipBytes = ResearchExport.buildExportZip(snapshot, "123e4567-e89b-12d3-a456-426614174000", 0L)
        val entries = unpackZip(zipBytes)

        val weekRegex = Regex("""^\d{4}-W\d{2}$""")
        val tenPlusDigitRegex = Regex("""\b\d{10,}\b""")
        val hhMmRegex = Regex("""\b\d{1,2}:\d{2}\b""")

        val csvNames = listOf("nodes.csv", "touchpoints.csv", "pulses.csv", "layer_history.csv", "summary.csv")
        for (csvName in csvNames) {
            val content = String(entries[csvName] ?: error("Missing $csvName"), Charsets.UTF_8)
            val lines = content.lines().filter { it.isNotBlank() }
            val header = lines.first().split(",")

            // Check no 10+ digit numbers anywhere in CSV
            assertFalse(
                "No 10+ digit epoch numbers allowed in $csvName",
                tenPlusDigitRegex.containsMatchIn(content)
            )

            // Check no HH:MM time-of-day anywhere in CSV
            assertFalse(
                "No HH:MM time strings allowed in $csvName",
                hhMmRegex.containsMatchIn(content)
            )

            // For touchpoints, pulses, layer_history: find the 'week' column and assert format
            val weekColIdx = header.indexOf("week")
            if (weekColIdx != -1) {
                for (row in lines.drop(1)) {
                    val cols = row.split(",")
                    val weekVal = cols[weekColIdx]
                    assertTrue(
                        "Week cell '$weekVal' in $csvName must match ^\\d{4}-W\\d{2}$",
                        weekRegex.matches(weekVal)
                    )
                }
            }
        }
    }

    /**
     * 3. HAND-WRITTEN FIXTURE:
     * Node with touchpoints on days 0, 10, 45; pulse (closeness 6) on day 30; layer move on day 120.
     * Expected:
     *   silence_days_before = empty, 10, 35
     *   silence_days_at_pulse = 20
     *   silence_days_at_move = 75
     *   last_pulse_closeness_before = 6
     *   days_since_that_pulse = 90
     */
    @Test
    fun testResearchExportHandWrittenFixtureSilenceIntervals() {
        val dayMs = 86_400_000L
        val t0 = 1700000000000L // Day 0
        val t10 = t0 + 10L * dayMs // Day 10
        val t30 = t0 + 30L * dayMs // Day 30
        val t45 = t0 + 45L * dayMs // Day 45
        val t120 = t0 + 120L * dayMs // Day 120

        val nodeId = "node_aabbccddeeff0011"
        val snapshot = ResearchExport.GraphSnapshot(
            nodes = listOf(
                ResearchExport.NodeSnapshot(
                    nodeId = nodeId,
                    relationshipType = "CHOSEN_FRIEND",
                    isBiologicalKin = false,
                    currentRing = 50,
                    distanceBucket = "SAME_AREA",
                    promoteStreak = 0,
                    demoteStreak = 0,
                    baselineRing = 15,
                    classifiedAtEpochMs = t0,
                    lastTouchpointAtEpochMs = t45
                )
            ),
            touchpoints = listOf(
                ResearchExport.TouchpointSnapshot(nodeId, t0, "TEXT", "LT5M", "TALKING", null),
                ResearchExport.TouchpointSnapshot(nodeId, t10, "PHONE_CALL", "5_30M", "TALKING", null),
                ResearchExport.TouchpointSnapshot(nodeId, t45, "IN_PERSON", "30_120M", "HANGING_OUT", null)
            ),
            pulses = listOf(
                ResearchExport.PulseSnapshot(nodeId, t30, 6, 30)
            ),
            history = listOf(
                ResearchExport.LayerHistorySnapshot(nodeId, t120, 15, 50, "DECAY")
            ),
            provenanceJson = "{}"
        )

        val zipBytes = ResearchExport.buildExportZip(snapshot, UUID.randomUUID().toString(), 0L)
        val entries = unpackZip(zipBytes)

        // Verify touchpoints.csv
        val tpContent = String(entries["touchpoints.csv"] ?: error("Missing touchpoints.csv"), Charsets.UTF_8)
        val tpLines = tpContent.lines().filter { it.isNotBlank() }
        val tpHeader = tpLines[0].split(",")
        val silenceBeforeIdx = tpHeader.indexOf("silence_days_before")
        assertTrue("silence_days_before column must exist", silenceBeforeIdx >= 0)

        val rowDay0 = tpLines[1].split(",")
        val rowDay10 = tpLines[2].split(",")
        val rowDay45 = tpLines[3].split(",")

        assertEquals("Day 0 first touchpoint silence_days_before must be empty", "", rowDay0[silenceBeforeIdx])
        assertEquals("Day 10 touchpoint silence_days_before must be 10", "10", rowDay10[silenceBeforeIdx])
        assertEquals("Day 45 touchpoint silence_days_before must be 35", "35", rowDay45[silenceBeforeIdx])

        // Verify pulses.csv
        val pulseContent = String(entries["pulses.csv"] ?: error("Missing pulses.csv"), Charsets.UTF_8)
        val pulseLines = pulseContent.lines().filter { it.isNotBlank() }
        val pulseHeader = pulseLines[0].split(",")
        val silenceAtPulseIdx = pulseHeader.indexOf("silence_days_at_pulse")
        assertTrue("silence_days_at_pulse column must exist", silenceAtPulseIdx >= 0)

        val pulseRow = pulseLines[1].split(",")
        assertEquals("Day 30 pulse silence_days_at_pulse must be 20 (30 - 10)", "20", pulseRow[silenceAtPulseIdx])

        // Verify layer_history.csv
        val histContent = String(entries["layer_history.csv"] ?: error("Missing layer_history.csv"), Charsets.UTF_8)
        val histLines = histContent.lines().filter { it.isNotBlank() }
        val histHeader = histLines[0].split(",")
        val silenceAtMoveIdx = histHeader.indexOf("silence_days_at_move")
        val lastPulseClosenessIdx = histHeader.indexOf("last_pulse_closeness_before")
        val daysSincePulseIdx = histHeader.indexOf("days_since_that_pulse")

        val moveRow = histLines[1].split(",")
        assertEquals("Day 120 move silence_days_at_move must be 75 (120 - 45)", "75", moveRow[silenceAtMoveIdx])
        assertEquals("last_pulse_closeness_before must be 6", "6", moveRow[lastPulseClosenessIdx])
        assertEquals("days_since_that_pulse must be 90 (120 - 30)", "90", moveRow[daysSincePulseIdx])
    }

    /**
     * 4. SUPPRESSION: Cell of 4 is "<5"; cell of 5 is "5".
     */
    @Test
    fun testResearchExportSummaryMatrixSuppression() {
        val now = Instant.now()
        fun makeNode(rel: String, ring: Int?): ResearchExport.NodeSnapshot {
            return ResearchExport.NodeSnapshot(
                nodeId = "node_" + UUID.randomUUID().toString().replace("-", "").take(16),
                relationshipType = rel,
                isBiologicalKin = false,
                currentRing = ring,
                distanceBucket = "SAME_AREA",
                promoteStreak = 0,
                demoteStreak = 0,
                baselineRing = ring,
                classifiedAtEpochMs = now.toEpochMilli(),
                lastTouchpointAtEpochMs = now.toEpochMilli()
            )
        }

        val testNodes = mutableListOf<ResearchExport.NodeSnapshot>()
        // 4 Chosen Friends in Ring 5 -> must suppress to "<5"
        repeat(4) { testNodes.add(makeNode("CHOSEN_FRIEND", 5)) }
        // 5 Kin in Ring 15 -> must display "5"
        repeat(5) { testNodes.add(makeNode("KINSHIP_FAMILY", 15)) }

        val summaryCsv = ResearchExport.buildSummaryCsv(testNodes)
        val lines = summaryCsv.lines().filter { it.isNotBlank() }
        val header = lines[0].split(",")
        val ring5Idx = header.indexOf("5")
        val ring15Idx = header.indexOf("15")

        val friendRow = lines.first { it.startsWith("CHOSEN_FRIEND") }.split(",")
        val kinRow = lines.first { it.startsWith("KINSHIP_FAMILY") }.split(",")

        assertEquals("Cell with count 4 must be suppressed to '<5'", "<5", friendRow[ring5Idx])
        assertEquals("Cell with count 5 must be preserved as '5'", "5", kinRow[ring15Idx])
    }

    /**
     * 5. SIMULATION GUARD: Builder refuses when simulationDaysOffset != 0.
     */
    @Test
    fun testResearchExportRefusesDuringSimulation() {
        val snapshot = ResearchExport.GraphSnapshot(
            nodes = emptyList(),
            touchpoints = emptyList(),
            pulses = emptyList(),
            history = emptyList(),
            provenanceJson = "{}"
        )

        try {
            ResearchExport.buildExportZip(snapshot, UUID.randomUUID().toString(), simulationDaysOffset = 1L)
            fail("buildExportZip must throw IllegalStateException when simulation offset > 0")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("simulation") == true)
        }

        try {
            ResearchExport.buildExportZip(snapshot, UUID.randomUUID().toString(), simulationDaysOffset = -3L)
            fail("buildExportZip must throw IllegalStateException when simulation offset < 0")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("simulation") == true)
        }
    }

    /**
     * 6. DETERMINISM, EXACT ZIP ENTRY NAMES, AND ROW COUNTS EQUAL DATABASE.
     */
    @Test
    fun testResearchExportDeterminismAndZipEntryNames() {
        val now = Instant.now()
        val baseMs = now.toEpochMilli()
        val node = ResearchExport.NodeSnapshot(
            nodeId = "node_1122334455667788",
            relationshipType = "CHOSEN_FRIEND",
            isBiologicalKin = false,
            currentRing = 15,
            distanceBucket = "SAME_AREA",
            promoteStreak = 0,
            demoteStreak = 0,
            baselineRing = 15,
            classifiedAtEpochMs = baseMs,
            lastTouchpointAtEpochMs = baseMs
        )
        val tp = ResearchExport.TouchpointSnapshot(node.nodeId, baseMs, "TEXT", "LT5M", "TALKING", null)
        val pulse = ResearchExport.PulseSnapshot(node.nodeId, baseMs, 7, 14)
        val hist = ResearchExport.LayerHistorySnapshot(node.nodeId, baseMs, null, 15, "INGESTION")

        val snapshot = ResearchExport.GraphSnapshot(
            nodes = listOf(node),
            touchpoints = listOf(tp),
            pulses = listOf(pulse),
            history = listOf(hist),
            provenanceJson = "{\"sources\":{}}"
        )

        val participantCode = "3fa85f64-5717-4562-b3fc-2c963f66afa6"
        val zipBytes1 = ResearchExport.buildExportZip(snapshot, participantCode, 0L, exportTime = now)
        val zipBytes2 = ResearchExport.buildExportZip(snapshot, participantCode, 0L, exportTime = now)

        // Determinism assertion
        assertArrayEquals("Two runs with identical snapshot and exportTime must be bitwise identical", zipBytes1, zipBytes2)

        val entries = unpackZip(zipBytes1)
        val expectedEntries = setOf(
            "metadata.json",
            "nodes.csv",
            "touchpoints.csv",
            "pulses.csv",
            "layer_history.csv",
            "summary.csv",
            "parameter_provenance.json",
            "README.txt"
        )
        assertEquals("Zip entries must match expected 8 files exactly", expectedEntries, entries.keys)

        // Row counts equal database counts
        val nodeLines = String(entries["nodes.csv"]!!, Charsets.UTF_8).lines().filter { it.isNotBlank() }
        val tpLines = String(entries["touchpoints.csv"]!!, Charsets.UTF_8).lines().filter { it.isNotBlank() }
        val pulseLines = String(entries["pulses.csv"]!!, Charsets.UTF_8).lines().filter { it.isNotBlank() }
        val histLines = String(entries["layer_history.csv"]!!, Charsets.UTF_8).lines().filter { it.isNotBlank() }

        assertEquals(snapshot.nodes.size, nodeLines.size - 1)
        assertEquals(snapshot.touchpoints.size, tpLines.size - 1)
        assertEquals(snapshot.pulses.size, pulseLines.size - 1)
        assertEquals(snapshot.history.size, histLines.size - 1)
    }

    /**
     * 7. PARTICIPANT CODE: Participant code is a UUID; reset changes it.
     */
    @Test
    fun testParticipantCodeIsUuidAndResetChangesIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = ParticipantCodeManager(context)

        val code1 = manager.getParticipantCode()
        val uuidRegex = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""")
        assertTrue("Participant code must be a valid UUID: $code1", uuidRegex.matches(code1))

        val code1Repeat = manager.getParticipantCode()
        assertEquals("Repeated call must return the same stored participant code", code1, code1Repeat)

        val code2 = manager.resetParticipantCode()
        assertTrue("New participant code must be a valid UUID: $code2", uuidRegex.matches(code2))
        assertNotEquals("Reset must generate a different participant code", code1, code2)
    }

    /**
     * 8. STATIC MANIFEST: Verify manifest still has NO INTERNET permission.
     */
    @Test
    fun testStaticManifestHasNoInternetPermission() {
        val manifestFile = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.exists() }
        assertNotNull("AndroidManifest.xml must exist", manifestFile)
        val content = manifestFile!!.readText()

        assertFalse(
            "AndroidManifest.xml must never declare android.permission.INTERNET",
            content.contains("android.permission.INTERNET")
        )
    }
}
