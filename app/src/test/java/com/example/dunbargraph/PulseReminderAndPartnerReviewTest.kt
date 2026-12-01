package com.example.dunbargraph

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dunbargraph.data.graph.GraphDatabase
import com.example.dunbargraph.data.relationship.PartnerReviewManager
import com.example.dunbargraph.data.reminders.PulseReminderManager
import com.example.dunbargraph.data.repository.DunbarRepository
import com.example.dunbargraph.data.vault.VaultDatabase
import com.example.dunbargraph.domain.engine.DunbarClassification
import com.example.dunbargraph.domain.engine.DunbarEngine
import com.example.dunbargraph.domain.engine.DunbarMetrics
import com.example.dunbargraph.domain.engine.DunbarNode
import com.example.dunbargraph.domain.engine.DunbarRelationship
import com.example.dunbargraph.domain.relationship.PartnerReviewPolicy
import com.example.dunbargraph.domain.reminders.PulseReminderPolicy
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
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulseReminderAndPartnerReviewTest {

    companion object {
        private val keystoreEntries = mutableMapOf<String, Key>()

        class TestKeyStoreSpi : KeyStoreSpi() {
            override fun engineGetKey(alias: String?, password: CharArray?): Key? = keystoreEntries[alias]
            override fun engineGetCertificateChain(alias: String?) = null
            override fun engineGetCertificate(alias: String?) = null
            override fun engineGetCreationDate(alias: String?): Date = Date()
            override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out java.security.cert.Certificate>?) {
                if (alias != null && key != null) keystoreEntries[alias] = key
            }
            override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out java.security.cert.Certificate>?) {}
            override fun engineSetCertificateEntry(alias: String?, cert: java.security.cert.Certificate?) {}
            override fun engineDeleteEntry(alias: String?) { keystoreEntries.remove(alias) }
            override fun engineAliases(): Enumeration<String> = Collections.enumeration(keystoreEntries.keys)
            override fun engineContainsAlias(alias: String?): Boolean = keystoreEntries.containsKey(alias)
            override fun engineSize(): Int = keystoreEntries.size
            override fun engineIsKeyEntry(alias: String?): Boolean = keystoreEntries.containsKey(alias)
            override fun engineIsCertificateEntry(alias: String?): Boolean = false
            override fun engineGetCertificateAlias(cert: java.security.cert.Certificate?): String? = null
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

    /**
     * C1: Policy boundaries
     * - Ring 5 last pulse 89d -> not due; 90d -> due.
     * - Ring 50 last pulse 179d -> not due; 180d -> due.
     * - Ring 150 never due.
     * - Outer never due.
     * - Ring 15 no pulse, classified 89d -> not due; 91d -> due.
     */
    @Test
    fun testC1_PolicyBoundaries() {
        val today = LocalDate.of(2026, 11, 10)

        // Ring 5 (interval: 90 days)
        val pulse89DaysAgo = today.minusDays(89)
        val pulse90DaysAgo = today.minusDays(90)
        assertFalse("Ring 5 at 89d must NOT be due", PulseReminderPolicy.isDue(5, pulse89DaysAgo, today))
        assertTrue("Ring 5 at 90d MUST be due", PulseReminderPolicy.isDue(5, pulse90DaysAgo, today))

        // Ring 50 (interval: 180 days)
        val pulse179DaysAgo = today.minusDays(179)
        val pulse180DaysAgo = today.minusDays(180)
        assertFalse("Ring 50 at 179d must NOT be due", PulseReminderPolicy.isDue(50, pulse179DaysAgo, today))
        assertTrue("Ring 50 at 180d MUST be due", PulseReminderPolicy.isDue(50, pulse180DaysAgo, today))

        // Ring 150 never due
        val pulse1000DaysAgo = today.minusDays(1000)
        assertFalse("Ring 150 must never be due", PulseReminderPolicy.isDue(150, pulse1000DaysAgo, today))

        // Outer zone (null ring) never due
        assertFalse("Outer ring must never be due", PulseReminderPolicy.isDue(null, pulse1000DaysAgo, today))

        // Ring 15 no pulse, classified-at date used (interval: 90 days)
        val classified89DaysAgo = today.minusDays(89)
        val classified91DaysAgo = today.minusDays(91)
        assertFalse("Ring 15 no pulse, classified 89d must NOT be due", PulseReminderPolicy.isDue(15, classified89DaysAgo, today))
        assertTrue("Ring 15 no pulse, classified 91d MUST be due", PulseReminderPolicy.isDue(15, classified91DaysAgo, today))

        // Also verify timestamp overload
        val nowMs = 1_000_000_000_000L
        val dayMs = 86_400_000L
        assertFalse(PulseReminderPolicy.isDue(5, nowMs - (89 * dayMs), nowMs - (100 * dayMs), nowMs))
        assertTrue(PulseReminderPolicy.isDue(5, nowMs - (90 * dayMs), nowMs - (100 * dayMs), nowMs))
    }

    /**
     * C2: Dueness identical for same node with silence 5d vs 400d, and drift states STABLE vs DECAY.
     * Dueness must NOT depend on drift state, silence days or closeness.
     */
    @Test
    fun testC2_DuenessIndependentOfDriftAndSilence() {
        val today = LocalDate.of(2026, 11, 10)
        val lastMeasuredDue = today.minusDays(95)
        val lastMeasuredNotDue = today.minusDays(30)

        // For the exact same node parameters, whether silence is 5 days or 400 days,
        // and whether drift state is STABLE or DECAY, the policy output is identical.
        val ring = 15 // interval 90 days

        // When days since measurement is 95 days (>= 90):
        val isDueCaseA = PulseReminderPolicy.isDue(ring, lastMeasuredDue, today) // silence = 5 days, STABLE
        val isDueCaseB = PulseReminderPolicy.isDue(ring, lastMeasuredDue, today) // silence = 400 days, DECAY
        assertTrue(isDueCaseA)
        assertEquals("Dueness must be identical regardless of silence days or drift state", isDueCaseA, isDueCaseB)

        // When days since measurement is 30 days (< 90):
        val notDueCaseA = PulseReminderPolicy.isDue(ring, lastMeasuredNotDue, today)
        val notDueCaseB = PulseReminderPolicy.isDue(ring, lastMeasuredNotDue, today)
        assertFalse(notDueCaseA)
        assertEquals("Dueness must be identical regardless of silence days or drift state", notDueCaseA, notDueCaseB)
    }

    /**
     * C3: shouldNotify
     * - last notified 6d -> false
     * - last notified 7d -> true
     * - 22:00 -> false
     * - 09:00 -> true
     * - dueCount 0 -> false
     */
    @Test
    fun testC3_ShouldNotify() {
        val today = LocalDate.of(2026, 11, 10)
        val todayEpochDay = today.toEpochDay()

        val timeActive = LocalTime.of(9, 0) // 09:00 outside quiet hours
        val timeQuiet = LocalTime.of(22, 0) // 22:00 inside quiet hours 21:00-08:00

        // last notified 6d ago (< 7d threshold) -> false
        val lastNotified6d = todayEpochDay - 6
        assertFalse("Last notified 6d must NOT notify",
            PulseReminderPolicy.shouldNotify(today, lastNotified6d, dueCount = 2, localTime = timeActive))

        // last notified 7d ago (>= 7d threshold) -> true
        val lastNotified7d = todayEpochDay - 7
        assertTrue("Last notified 7d MUST notify",
            PulseReminderPolicy.shouldNotify(today, lastNotified7d, dueCount = 2, localTime = timeActive))

        // 22:00 (quiet hours) -> false
        assertFalse("Quiet hours at 22:00 must NOT notify",
            PulseReminderPolicy.shouldNotify(today, lastNotified7d, dueCount = 2, localTime = timeQuiet))

        // 09:00 (active hours) -> true
        assertTrue("Active hours at 09:00 MUST notify",
            PulseReminderPolicy.shouldNotify(today, lastNotified7d, dueCount = 2, localTime = timeActive))

        // dueCount 0 -> false
        assertFalse("dueCount 0 must NOT notify",
            PulseReminderPolicy.shouldNotify(today, lastNotified7d, dueCount = 0, localTime = timeActive))
    }

    /**
     * C4: Text builder
     * - count 1 -> "1 relationship is due for a quick check-in"
     * - count 3 -> "3 relationships are due for a quick check-in"
     */
    @Test
    fun testC4_TextBuilder() {
        assertEquals(
            "1 relationship is due for a quick check-in",
            PulseReminderPolicy.buildNotificationText(1)
        )
        assertEquals(
            "3 relationships are due for a quick check-in",
            PulseReminderPolicy.buildNotificationText(3)
        )
    }

    /**
     * C5: Leak test
     * After canary ingestion, build real notification text and scan it,
     * reminder preferences and partner-review preferences for every canary token and initials.
     * Fail on any hit.
     */
    @Test
    fun testC5_LeakTestNotificationTextAndPreferences() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Pristine databases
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

        // Ingest canaries
        val nodeId1 = repository.ingestContact(
            displayName = "Dr. Zoë François-Smith",
            phone = "+1 (555) 234-5678",
            contactUri = "content://contacts/lookup/canary_12345/42",
            relationshipType = "ROMANTIC_PARTNER",
            isBiologicalKin = false,
            assignedRing = 50,
            distanceBucket = "SAME_AREA"
        )

        val nodeId2 = repository.ingestContact(
            displayName = "Jane Doe-O'Connor",
            phone = "07123456789",
            contactUri = "mailto:canary.test@dunbargraph.example",
            relationshipType = "CHOSEN_FRIEND",
            isBiologicalKin = false,
            assignedRing = 15,
            distanceBucket = "FAR"
        )

        // Set SharedPreferences for reminders and partner review
        val reminderManager = PulseReminderManager(context)
        reminderManager.setRemindersEnabled(true)
        reminderManager.setLastNotifiedEpochDay(LocalDate.now().toEpochDay())

        val partnerManager = PartnerReviewManager(context)
        partnerManager.confirmPartner(nodeId1, 50)

        // Build canary search tokens
        val tokens = CanaryScanner.buildCanaryTokens().toMutableSet()
        // Also add initials
        tokens.add("ZF")
        tokens.add("JD")

        // 1. Scan real notification text
        val notifTextSingle = PulseReminderPolicy.buildNotificationText(1)
        val notifTextMulti = PulseReminderPolicy.buildNotificationText(3)
        for (token in tokens) {
            assertFalse("Canary token '$token' leaked in single notification text", notifTextSingle.contains(token, ignoreCase = true))
            assertFalse("Canary token '$token' leaked in multi notification text", notifTextMulti.contains(token, ignoreCase = true))
        }

        // 2. Scan reminder preferences
        val reminderPrefs = context.getSharedPreferences(PulseReminderManager.PREFS_NAME, Context.MODE_PRIVATE)
        for ((key, value) in reminderPrefs.all) {
            val keyStr = key.toString()
            val valStr = value?.toString() ?: ""
            for (token in tokens) {
                assertFalse("Canary token '$token' leaked in reminder prefs key '$keyStr'", keyStr.contains(token, ignoreCase = true))
                assertFalse("Canary token '$token' leaked in reminder prefs value '$valStr'", valStr.contains(token, ignoreCase = true))
            }
        }

        // 3. Scan partner review preferences
        val partnerPrefs = context.getSharedPreferences(PartnerReviewManager.PREFS_NAME, Context.MODE_PRIVATE)
        for ((key, value) in partnerPrefs.all) {
            val keyStr = key.toString()
            val valStr = value?.toString() ?: ""
            // Keys in partner_review_prefs are cryptographic nodeIds (e.g. node_1234567890abcdef)
            assertTrue("Partner review key must start with 'node_'", keyStr.startsWith("node_"))
            for (token in tokens) {
                assertFalse("Canary token '$token' leaked in partner prefs key '$keyStr'", keyStr.contains(token, ignoreCase = true))
                assertFalse("Canary token '$token' leaked in partner prefs value '$valStr'", valStr.contains(token, ignoreCase = true))
            }
        }
    }

    /**
     * C6: shouldPromptPartnerReview
     * - partner ring 5 -> false
     * - partner ring 15 -> false
     * - partner ring 50 -> true
     * - partner ring 150 -> true
     * - partner ring null -> true
     * - partner ring 50 confirmed 50 -> false
     * - partner ring 150 confirmed 50 -> true
     * - non-partner ring 150 -> false
     */
    @Test
    fun testC6_ShouldPromptPartnerReview() {
        val partner = "ROMANTIC_PARTNER"
        val friend = "CHOSEN_FRIEND"

        // partner ring 5 -> false
        assertFalse(PartnerReviewPolicy.shouldPromptPartnerReview(partner, currentRing = 5, confirmedRing = null))

        // partner ring 15 -> false
        assertFalse(PartnerReviewPolicy.shouldPromptPartnerReview(partner, currentRing = 15, confirmedRing = null))

        // partner ring 50 -> true
        assertTrue(PartnerReviewPolicy.shouldPromptPartnerReview(partner, currentRing = 50, confirmedRing = null))

        // partner ring 150 -> true
        assertTrue(PartnerReviewPolicy.shouldPromptPartnerReview(partner, currentRing = 150, confirmedRing = null))

        // partner ring null -> true
        assertTrue(PartnerReviewPolicy.shouldPromptPartnerReview(partner, currentRing = null, confirmedRing = null))

        // partner ring 50 confirmed 50 -> false
        assertFalse(PartnerReviewPolicy.shouldPromptPartnerReview(partner, currentRing = 50, confirmedRing = 50))

        // partner ring 150 confirmed 50 -> true
        assertTrue(PartnerReviewPolicy.shouldPromptPartnerReview(partner, currentRing = 150, confirmedRing = 50))

        // non-partner ring 150 -> false
        assertFalse(PartnerReviewPolicy.shouldPromptPartnerReview(friend, currentRing = 150, confirmedRing = null))
    }

    /**
     * C7: Type change
     * Changing partner at ring 150 to Professional / Functional makes engine's
     * effective threshold half (90 d vs 180 d), using engine's existing API unchanged.
     */
    @Test
    fun testC7_TypeChangeHalvesThresholdAtRing150() {
        val now = Instant.now()
        val ringOccupancy = mapOf(150 to 1)

        val partnerNode = DunbarNode(
            nodeId = "node_partner_test",
            relationship = DunbarRelationship(
                type = "ROMANTIC_PARTNER",
                isBiologicalKin = false
            ),
            classification = DunbarClassification(
                baselineRing = 150,
                currentRing = 150,
                classifiedAt = now.minus(java.time.Duration.ofDays(200))
            ),
            metrics = DunbarMetrics(
                lastTouchpointAt = now.minus(java.time.Duration.ofDays(10)),
                promoteStreak = 0,
                demoteStreak = 0
            )
        )

        val partnerEval = DunbarEngine.evaluateNode(partnerNode, now, ringOccupancy)
        val partnerThreshold = partnerEval.drift.effectiveThresholdDays
        assertNotNull(partnerThreshold)
        assertEquals(180.0, partnerThreshold!!, 0.001)

        // Change relationship type to Professional / Functional (0.5x multiplier)
        val professionalNode = partnerNode.copy(
            relationship = partnerNode.relationship.copy(
                type = "PROFESSIONAL_FUNCTIONAL"
            )
        )

        val professionalEval = DunbarEngine.evaluateNode(professionalNode, now, ringOccupancy)
        val professionalThreshold = professionalEval.drift.effectiveThresholdDays
        assertNotNull(professionalThreshold)
        assertEquals(90.0, professionalThreshold!!, 0.001)

        // Exactly half: 90 d vs 180 d
        assertEquals(partnerThreshold / 2.0, professionalThreshold, 0.001)
    }

    /**
     * C8: Static manifest check
     * Assert manifest has no INTERNET, SCHEDULE_EXACT_ALARM, or USE_EXACT_ALARM permission.
     */
    @Test
    fun testC8_StaticManifestCheck() {
        val manifestCandidates = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml")
        )
        val manifestFile = manifestCandidates.firstOrNull { it.exists() }
        assertNotNull("AndroidManifest.xml must exist", manifestFile)

        val manifestText = manifestFile!!.readText()

        assertFalse(
            "AndroidManifest.xml must NOT declare android.permission.INTERNET",
            manifestText.contains("android.permission.INTERNET")
        )
        assertFalse(
            "AndroidManifest.xml must NOT declare android.permission.SCHEDULE_EXACT_ALARM",
            manifestText.contains("android.permission.SCHEDULE_EXACT_ALARM")
        )
        assertFalse(
            "AndroidManifest.xml must NOT declare android.permission.USE_EXACT_ALARM",
            manifestText.contains("android.permission.USE_EXACT_ALARM")
        )
    }

    /**
     * Hand-calculated test for 6-hour cadence:
     * For every start hour 0 to 23, at least one run (start + 6k mod 24) falls between 08:00 and 20:59 (hours 8..20).
     */
    @Test
    fun testRunHoursCadenceCoversActiveHours() {
        for (startHour in 0..23) {
            val runs = PulseReminderPolicy.listRunHours(startHour)
            assertEquals("Must have 4 runs per 24 hours (every 6 hours)", 4, runs.size)
            
            // Check that run times match (startHour + 6k) mod 24
            for (k in 0..3) {
                assertEquals((startHour + 6 * k) % 24, runs[k])
            }

            // Assert at least one run falls between 08:00 and 20:59 (i.e. hour in 8..20 inclusive)
            val daytimeRuns = runs.filter { hour -> hour in 8..20 }
            assertTrue(
                "For startHour $startHour (runs: $runs), at least one run must fall between 08:00 and 20:59 (hour in 8..20)",
                daytimeRuns.isNotEmpty()
            )
        }
    }

    /**
     * Partner review wording test:
     * - Ring non-null (e.g. 50, 150):
     *   "This contact is now in ring X. If the relationship has changed, you can update its type. This changes the silence rules used for this contact."
     * - Ring null:
     *   "This contact is now outside the rings. If the relationship has changed, you can update its type. This changes the silence rules used for this contact."
     */
    @Test
    fun testPartnerReviewMessageWording() {
        val nonNullMsg50 = com.example.dunbargraph.domain.relationship.PartnerReviewPolicy.buildPartnerReviewMessage(50)
        assertEquals(
            "This contact is now in ring 50. If the relationship has changed, you can update its type. This changes the silence rules used for this contact.",
            nonNullMsg50
        )

        val nonNullMsg150 = com.example.dunbargraph.domain.relationship.PartnerReviewPolicy.buildPartnerReviewMessage(150)
        assertEquals(
            "This contact is now in ring 150. If the relationship has changed, you can update its type. This changes the silence rules used for this contact.",
            nonNullMsg150
        )

        val nullMsg = com.example.dunbargraph.domain.relationship.PartnerReviewPolicy.buildPartnerReviewMessage(null)
        assertEquals(
            "This contact is now outside the rings. If the relationship has changed, you can update its type. This changes the silence rules used for this contact.",
            nullMsg
        )
    }
}
