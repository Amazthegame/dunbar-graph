package com.example.dunbargraph

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dunbargraph.data.graph.GraphDatabase
import com.example.dunbargraph.data.repository.DunbarRepository
import com.example.dunbargraph.data.vault.VaultDatabase
import com.example.dunbargraph.domain.scoring.ClosenessEstimate
import com.example.dunbargraph.domain.timeview.TimeAggregation
import com.example.dunbargraph.domain.timeview.TimeAggregation.NodeInput
import com.example.dunbargraph.domain.timeview.TimeAggregation.TimeWindow
import com.example.dunbargraph.domain.timeview.TimeAggregation.TouchpointInput
import com.example.dunbargraph.ui.circles.CirclesGeometry
import com.example.dunbargraph.ui.timeview.TimeUiModelBuilder
import com.example.dunbargraph.ui.timeview.TimeViewCopy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.*
import java.security.cert.Certificate
import java.time.Duration
import java.time.Instant
import java.util.*
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimeViewTest {

    companion object {
        private val keystoreEntries = mutableMapOf<String, Key>()

        class TestKeyStoreSpi : KeyStoreSpi() {
            override fun engineGetKey(alias: String?, password: CharArray?): Key? = keystoreEntries[alias]
            override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null
            override fun engineGetCertificate(alias: String?): Certificate? = null
            override fun engineGetCreationDate(alias: String?): Date = Date()
            override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out Certificate>?) {
                if (alias != null && key != null) keystoreEntries[alias] = key
            }
            override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) {}
            override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) {}
            override fun engineDeleteEntry(alias: String?) { keystoreEntries.remove(alias) }
            override fun engineAliases(): Enumeration<String> = Collections.enumeration(keystoreEntries.keys)
            override fun engineContainsAlias(alias: String?): Boolean = keystoreEntries.containsKey(alias)
            override fun engineSize(): Int = keystoreEntries.size
            override fun engineIsKeyEntry(alias: String?): Boolean = keystoreEntries.containsKey(alias)
            override fun engineIsCertificateEntry(alias: String?): Boolean = false
            override fun engineGetCertificateAlias(cert: Certificate?): String? = null
            override fun engineStore(stream: OutputStream?, password: CharArray?) {}
            override fun engineLoad(stream: InputStream?, password: CharArray?) {}
        }

        class TestHmacKeyGenSpi : KeyGeneratorSpi() {
            private var alias: String = "DunbarHmacDeviceKey"
            override fun engineInit(random: SecureRandom?) {}
            override fun engineInit(params: java.security.spec.AlgorithmParameterSpec?, random: SecureRandom?) {
                if (params is KeyGenParameterSpec) {
                    alias = params.keystoreAlias
                }
            }
            override fun engineInit(keysize: Int, random: SecureRandom?) {}
            override fun engineGenerateKey(): SecretKey {
                val bytes = ByteArray(32) { 0x42.toByte() }
                val key = SecretKeySpec(bytes, "HmacSHA256")
                keystoreEntries[alias] = key
                return key
            }
        }

        class TestAesKeyGenSpi : KeyGeneratorSpi() {
            private var alias: String = "DunbarVaultMasterKey"
            override fun engineInit(random: SecureRandom?) {}
            override fun engineInit(params: java.security.spec.AlgorithmParameterSpec?, random: SecureRandom?) {
                if (params is KeyGenParameterSpec) {
                    alias = params.keystoreAlias
                }
            }
            override fun engineInit(keysize: Int, random: SecureRandom?) {}
            override fun engineGenerateKey(): SecretKey {
                val bytes = ByteArray(32)
                SecureRandom().nextBytes(bytes)
                val key = SecretKeySpec(bytes, "AES")
                keystoreEntries[alias] = key
                return key
            }
        }

        class MockAndroidKeyStoreProvider : Provider("AndroidKeyStore", 1.0, "Mock KeyStore for Robolectric") {
            init {
                put("KeyStore.AndroidKeyStore", TestKeyStoreSpi::class.java.name)
                put("KeyGenerator.HmacSHA256", TestHmacKeyGenSpi::class.java.name)
                put("KeyGenerator.AES", TestAesKeyGenSpi::class.java.name)
            }
        }

        @JvmStatic
        @BeforeClass
        fun setupKeyStoreProvider() {
            if (Security.getProvider("AndroidKeyStore") == null) {
                Security.addProvider(MockAndroidKeyStoreProvider())
            }
        }
    }

    private val fixedNow: Instant = Instant.parse("2026-11-10T12:00:00Z")

    private fun fixtureNodes(): List<NodeInput> = listOf(
        NodeInput(nodeId = "node_A", initials = "AA", currentRing = 5),
        NodeInput(nodeId = "node_B", initials = "BB", currentRing = 15),
        NodeInput(nodeId = "node_C", initials = "CC", currentRing = 50),
        NodeInput(nodeId = "node_D", initials = "DD", currentRing = null)
    )

    private fun fixtureTouchpoints(): List<TouchpointInput> = listOf(
        // A: IN_PERSON 2_8H 10 days ago; PHONE_CALL 30_120M 20 days ago; TEXT LT5M 40 days ago; IN_PERSON null 100 days ago
        TouchpointInput("node_A", fixedNow.minus(Duration.ofDays(10)), "IN_PERSON", "2_8H"),
        TouchpointInput("node_A", fixedNow.minus(Duration.ofDays(20)), "PHONE_CALL", "30_120M"),
        TouchpointInput("node_A", fixedNow.minus(Duration.ofDays(40)), "TEXT", "LT5M"),
        TouchpointInput("node_A", fixedNow.minus(Duration.ofDays(100)), "IN_PERSON", null),
        // B: VIDEO_CALL 5_30M 5 days ago, twice
        TouchpointInput("node_B", fixedNow.minus(Duration.ofDays(5)), "VIDEO_CALL", "5_30M"),
        TouchpointInput("node_B", fixedNow.minus(Duration.ofDays(5)), "VIDEO_CALL", "5_30M"),
        // C: IN_PERSON GT8H 29 days ago
        TouchpointInput("node_C", fixedNow.minus(Duration.ofDays(29)), "IN_PERSON", "GT8H"),
        // D: PHONE_CALL 30_120M 200 days ago
        TouchpointInput("node_D", fixedNow.minus(Duration.ofDays(200)), "PHONE_CALL", "30_120M")
    )

    @Test
    fun testFixtureWindowsAndRingBudget() {
        val nodes = fixtureNodes()
        val touchpoints = fixtureTouchpoints()
        val hoursTol = 0.001
        val fracTol = 0.0005

        // --- 30 DAYS ---
        val res30 = TimeAggregation.aggregate(nodes, touchpoints, fixedNow, TimeWindow.DAYS_30)
        assertEquals(1011.0, res30.totalMinutes, 0.001)
        assertEquals(1, res30.noLoggedTimeCount) // D excluded
        assertEquals(listOf("node_C", "node_A", "node_B"), res30.entries.map { it.nodeId })

        val map30 = res30.entries.associateBy { it.nodeId }
        assertEquals(600.0, map30["node_C"]!!.totalMinutes, 0.001)
        assertEquals(10.0, map30["node_C"]!!.hours, hoursTol)
        assertEquals(375.0, map30["node_A"]!!.totalMinutes, 0.001)
        assertEquals(6.25, map30["node_A"]!!.hours, hoursTol)
        assertEquals(36.0, map30["node_B"]!!.totalMinutes, 0.001)
        assertEquals(0.6, map30["node_B"]!!.hours, hoursTol)
        assertNull(map30["node_D"])

        val budget30 = res30.ringBudget!!
        assertEquals(0.3709, budget30.fractionsByRing[5]!!, fracTol)
        assertEquals(0.0356, budget30.fractionsByRing[15]!!, fracTol)
        assertEquals(0.5935, budget30.fractionsByRing[50]!!, fracTol)
        assertEquals(0.0, budget30.fractionsByRing[150]!!, fracTol)
        assertEquals(0.0, budget30.fractionsByRing[null]!!, fracTol)

        // --- 90 DAYS ---
        val res90 = TimeAggregation.aggregate(nodes, touchpoints, fixedNow, TimeWindow.DAYS_90)
        assertEquals(1014.0, res90.totalMinutes, 0.001)
        assertEquals(1, res90.noLoggedTimeCount)
        assertEquals(listOf("node_C", "node_A", "node_B"), res90.entries.map { it.nodeId })

        val map90 = res90.entries.associateBy { it.nodeId }
        val entryA90 = map90["node_A"]!!
        assertEquals(378.0, entryA90.totalMinutes, 0.001)
        assertEquals(6.3, entryA90.hours, hoursTol)
        assertEquals(300.0, entryA90.minutesByChannel["IN_PERSON"]!!, 0.001)
        assertEquals(75.0, entryA90.minutesByChannel["PHONE_CALL"]!!, 0.001)
        assertEquals(3.0, entryA90.minutesByChannel["TEXT"]!!, 0.001)

        assertEquals(0.6, map90["node_B"]!!.hours, hoursTol)
        assertEquals(10.0, map90["node_C"]!!.hours, hoursTol)

        val budget90 = res90.ringBudget!!
        assertEquals(0.3728, budget90.fractionsByRing[5]!!, fracTol)
        assertEquals(0.0355, budget90.fractionsByRing[15]!!, fracTol)
        assertEquals(0.5917, budget90.fractionsByRing[50]!!, fracTol)
        assertEquals(0.0, budget90.fractionsByRing[null]!!, fracTol)

        // Verify content description format matches required pattern
        val descA90 = TimeAggregation.buildBarContentDescription(
            entryA90.copy(initials = "SJ", currentRing = 50),
            TimeWindow.DAYS_90
        )
        assertEquals(
            "SJ, ring 50, about 6.3 hours in the last 90 days: in person 5.0, phone 1.25, text 0.05",
            descA90
        )

        // --- ALL TIME ---
        val resAll = TimeAggregation.aggregate(nodes, touchpoints, fixedNow, TimeWindow.ALL_TIME)
        assertEquals(1094.0, resAll.totalMinutes, 0.001)
        assertEquals(0, resAll.noLoggedTimeCount)
        assertEquals(listOf("node_C", "node_A", "node_D", "node_B"), resAll.entries.map { it.nodeId })

        val mapAll = resAll.entries.associateBy { it.nodeId }
        assertEquals(383.0, mapAll["node_A"]!!.totalMinutes, 0.001)
        assertEquals(6.3833, mapAll["node_A"]!!.hours, hoursTol)
        assertEquals(0.6, mapAll["node_B"]!!.hours, hoursTol)
        assertEquals(10.0, mapAll["node_C"]!!.hours, hoursTol)
        assertEquals(75.0, mapAll["node_D"]!!.totalMinutes, 0.001)
        assertEquals(1.25, mapAll["node_D"]!!.hours, hoursTol)
    }

    @Test
    fun testWindowBoundariesExactAndFutureIgnored() {
        val node = listOf(NodeInput("node_1", "N1", 5))
        val exact30d = fixedNow.minus(Duration.ofDays(30))
        val olderBy1Min = exact30d.minus(Duration.ofMinutes(1))
        val futureBy1Min = fixedNow.plus(Duration.ofMinutes(1))

        val tps = listOf(
            TouchpointInput("node_1", exact30d, "IN_PERSON", "30_120M"),    // 75 min (INCLUDED in 30d)
            TouchpointInput("node_1", olderBy1Min, "TEXT", "5_30M"),        // 18 min (EXCLUDED from 30d)
            TouchpointInput("node_1", futureBy1Min, "PHONE_CALL", "GT8H")   // 600 min (IGNORED everywhere)
        )

        val res30 = TimeAggregation.aggregate(node, tps, fixedNow, TimeWindow.DAYS_30)
        assertEquals(75.0, res30.totalMinutes, 0.001)

        val resAll = TimeAggregation.aggregate(node, tps, fixedNow, TimeWindow.ALL_TIME)
        // Only exact30d (75) + olderBy1Min (18) = 93; future touchpoint ignored
        assertEquals(93.0, resAll.totalMinutes, 0.001)
    }

    @Test
    fun testZeroLoggedTimeContactsAndEmptyBudget() {
        val nodes = listOf(
            NodeInput("node_1", "A1", 5),
            NodeInput("node_2", "B2", 15),
            NodeInput("node_3", "C3", null)
        )
        val emptyRes = TimeAggregation.aggregate(nodes, emptyList(), fixedNow, TimeWindow.DAYS_90)
        assertTrue(emptyRes.entries.isEmpty())
        assertEquals(3, emptyRes.noLoggedTimeCount)
        assertEquals(0.0, emptyRes.totalMinutes, 0.001)
        assertNull("Empty total must return null ringBudget", emptyRes.ringBudget)

        val uiModel = TimeUiModelBuilder.build(emptyRes, showHallReference = false)
        assertNull(uiModel.ringBudgetSegments)
        assertEquals("3 contacts with no logged time", uiModel.noLoggedTimeText)
        assertEquals("No logged time in this window", TimeViewCopy.EMPTY_BUDGET_TEXT)

        // Hall reference must remain false unless ALL_TIME
        val hallAttemptIn90d = TimeUiModelBuilder.build(emptyRes, showHallReference = true)
        assertFalse(hallAttemptIn90d.showHallReference)

        val emptyAll = TimeAggregation.aggregate(nodes, emptyList(), fixedNow, TimeWindow.ALL_TIME)
        val hallEnabledInAll = TimeUiModelBuilder.build(emptyAll, showHallReference = true)
        assertTrue(hallEnabledInAll.showHallReference)
    }

    @Test
    fun testMinutesPerBucketEqualClosenessEstimateValues() {
        val expected = mapOf(
            "LT5M" to 3.0,
            "5_30M" to 18.0,
            "30_120M" to 75.0,
            "2_8H" to 300.0,
            "GT8H" to 600.0,
            null to 5.0
        )
        for ((bucket, expectedMins) in expected) {
            assertEquals(
                "TimeAggregation must equal ClosenessEstimate for bucket=$bucket",
                ClosenessEstimate.durationBucketMinutes(bucket),
                TimeAggregation.minutesForBucket(bucket),
                0.0001
            )
            assertEquals(expectedMins, TimeAggregation.minutesForBucket(bucket), 0.0001)
        }
    }

    @Test
    fun testTimeViewCanaryLeakIsolation() = runBlocking {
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

        val n1 = repository.ingestContact(
            displayName = "Dr. Zoë François-Smith",
            phone = "+1 (555) 234-5678",
            contactUri = "content://contacts/lookup/canary_12345/42?email=canary.test@dunbargraph.example",
            relationshipType = "CHOSEN_FRIEND",
            isBiologicalKin = false,
            assignedRing = 5
        )
        val n2 = repository.ingestContact(
            displayName = "Jane Doe-O'Connor",
            phone = "07123456789",
            contactUri = "content://contacts/lookup/canary_67890/43#CONFIDENTIAL_MEETING_NOTES_ALPHA",
            relationshipType = "KINSHIP_FAMILY",
            isBiologicalKin = true,
            assignedRing = 15
        )
        val n3 = repository.ingestContact(
            displayName = "María Núñez",
            phone = null,
            contactUri = "mailto:canary.test@dunbargraph.example",
            relationshipType = "PROFESSIONAL_FUNCTIONAL",
            isBiologicalKin = false,
            assignedRing = 50
        )

        // Log touchpoints across channels
        repository.recordTouchpointToday(n1, channel = "IN_PERSON", durationBucket = "2_8H")
        repository.recordTouchpointToday(n2, channel = "PHONE_CALL", durationBucket = "30_120M")
        repository.recordTouchpointToday(n3, channel = "VIDEO_CALL", durationBucket = "5_30M")

        val persons = repository.observeAllPersons().first()
        val touchpoints = repository.observeAllTouchpoints().first()

        // Positive control: names exist in persons
        assertTrue(persons.any { it.displayName == "Dr. Zoë François-Smith" })
        assertTrue(persons.any { it.displayName == "Jane Doe-O'Connor" })
        assertTrue(persons.any { it.displayName == "María Núñez" })

        val timeNodes = persons.map { p ->
            NodeInput(
                nodeId = p.nodeId,
                initials = CirclesGeometry.deriveInitials(p.displayName),
                currentRing = p.currentRing
            )
        }
        val timeTouchpoints = touchpoints.map { tp ->
            TouchpointInput(
                nodeId = tp.nodeId,
                timestamp = Instant.ofEpochMilli(tp.timestampEpochMs),
                channel = tp.channel,
                durationBucket = tp.durationBucket
            )
        }

        val tokens = CanaryScanner.buildCanaryTokens()
        val findings = mutableListOf<String>()

        for (window in TimeWindow.entries) {
            val result = TimeAggregation.aggregate(timeNodes, timeTouchpoints, Instant.now(), window)
            val uiModel = TimeUiModelBuilder.build(result, showHallReference = (window == TimeWindow.ALL_TIME))

            findings.addAll(CanaryScanner.scanText(uiModel.toString(), tokens, "TimeViewUiModel[$window].toString"))
            for (bar in uiModel.bars) {
                findings.addAll(CanaryScanner.scanText(bar.toString(), tokens, "TimeBarUiModel.toString"))
                findings.addAll(CanaryScanner.scanText(bar.contentDescription, tokens, "TimeBarUiModel.contentDescription"))
            }
            findings.addAll(CanaryScanner.scanText(uiModel.legendItems.toString(), tokens, "TimeViewUiModel.legendItems"))
            findings.addAll(CanaryScanner.scanText(uiModel.footnoteText, tokens, "TimeViewUiModel.footnoteText"))
            findings.addAll(CanaryScanner.scanText(uiModel.budgetReferenceText, tokens, "TimeViewUiModel.budgetReferenceText"))
            findings.addAll(CanaryScanner.scanText(uiModel.hallReferenceText, tokens, "TimeViewUiModel.hallReferenceText"))
        }

        assertTrue("Time view leaked PII canary tokens: ${findings.joinToString("\n")}", findings.isEmpty())
    }

    @Test
    fun testStaticManifestAndTimeAggregationPurity() {
        val manifestFile = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml")
        ).firstOrNull { it.exists() }
        assertNotNull("AndroidManifest.xml must exist", manifestFile)
        val manifestText = manifestFile!!.readText()

        assertFalse(manifestText.contains("android.permission.INTERNET"))
        assertFalse(manifestText.contains("android.permission.SCHEDULE_EXACT_ALARM"))
        assertFalse(manifestText.contains("android.permission.USE_EXACT_ALARM"))

        val timeAggFile = listOf(
            File("app/src/main/java/com/example/dunbargraph/domain/timeview/TimeAggregation.kt"),
            File("src/main/java/com/example/dunbargraph/domain/timeview/TimeAggregation.kt")
        ).firstOrNull { it.exists() }
        assertNotNull("TimeAggregation.kt must exist", timeAggFile)
        val aggSource = timeAggFile!!.readText()

        assertFalse("TimeAggregation must not have android imports", aggSource.contains("import android."))
        assertFalse("TimeAggregation must not use channelWeight", aggSource.contains("channelWeight"))
        assertFalse("TimeAggregation must not use contextWeight", aggSource.contains("contextWeight"))
        assertFalse("TimeAggregation must not use episodeMultiplier", aggSource.contains("episodeMultiplier"))
        assertFalse("TimeAggregation must not use computeEstimate", aggSource.contains("computeEstimate"))
    }

    @Test
    fun testAxisTickLabelFormatter() {
        assertEquals(
            listOf("0.0 h", "0.1 h", "0.2 h"),
            TimeUiModelBuilder.formatAxisTicks(0.2)
        )
        assertEquals(
            listOf("0 h", "110 h", "220 h"),
            TimeUiModelBuilder.formatAxisTicks(220.0)
        )
        // Verify sub-10h keeps 1 decimal while >= 10h uses whole hours
        assertEquals(
            listOf("0.0 h", "4.9 h", "9.8 h"),
            TimeUiModelBuilder.formatAxisTicks(9.8)
        )
        assertEquals(
            listOf("0 h", "5 h", "10 h"),
            TimeUiModelBuilder.formatAxisTicks(10.0)
        )

        // Verify UI model preserves 0.2 h scale when max contact is 12 min (4 * LT5M = 12 min = 0.2 h)
        val nodes = listOf(NodeInput("node_1", "N1", 5))
        val tps = List(4) { TouchpointInput("node_1", fixedNow.minus(Duration.ofDays(1)), "IN_PERSON", "LT5M") }
        val res = TimeAggregation.aggregate(nodes, tps, fixedNow, TimeWindow.DAYS_90)
        val model = TimeUiModelBuilder.build(res, showHallReference = false)
        assertEquals(0.2, model.axisMaxHours, 0.0001)
        assertEquals(listOf("0.0 h", "0.1 h", "0.2 h"), TimeUiModelBuilder.formatAxisTicks(model.axisMaxHours))
    }

    @Test
    fun testHallReferenceTextExact() {
        assertEquals(
            "Hall 2019, two studies of new friendships (students about 3 weeks after meeting; adults about 3 months, retrospective). Hours at which the modelled chance of the higher label first passes 50%: casual friend vs acquaintance 43-94, friend vs casual friend 57-164, good or best friend vs friend 119-219. The author considers the larger figures likely inflated. Your logged hours start when you began logging. Not ring cut-offs.",
            TimeViewCopy.HALL_REFERENCE_TEXT
        )
    }
}
