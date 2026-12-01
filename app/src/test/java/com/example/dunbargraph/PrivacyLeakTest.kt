package com.example.dunbargraph

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.security.keystore.KeyGenParameterSpec
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dunbargraph.data.crypto.AndroidKeyStoreCryptoProvider
import com.example.dunbargraph.data.crypto.VaultUnreadableException
import com.example.dunbargraph.data.graph.GraphDatabase
import com.example.dunbargraph.data.repository.DunbarRepository
import com.example.dunbargraph.data.vault.VaultDatabase
import com.example.dunbargraph.domain.engine.DunbarEngine
import com.example.dunbargraph.ui.circles.CircleNodeUiModel
import com.example.dunbargraph.ui.circles.CirclesGeometry
import com.example.dunbargraph.data.graph.LayerHistoryEntity
import com.example.dunbargraph.ui.screens.PrivacyAuditFormatter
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
import java.util.*
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Automated Privacy Leak Test Suite
 *
 * Proves with deliberately planted canaries that no personally identifiable information (PII)
 * ever leaves the encrypted vault. Verifies that graph.db, raw file bytes, SharedPreferences,
 * cache files, and UI models are strictly isolated and zero-PII compliant.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrivacyLeakTest {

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

        class MockAndroidKeyStoreProvider : Provider("AndroidKeyStore", 1.0, "Mock Android KeyStore for Robolectric") {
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

    // 1. CANARIES: Shared scanner helper
    private val canaries = CanaryScanner.canaries
    private fun buildCanaryTokens() = CanaryScanner.buildCanaryTokens()
    private fun scanText(text: String, tokens: Set<String>, location: String) = CanaryScanner.scanText(text, tokens, location)
    private fun scanFileBytes(file: File, tokens: Set<String>) = CanaryScanner.scanFileBytes(file, tokens)
    private fun scanDatabaseTables(dbFile: File, tokens: Set<String>) = CanaryScanner.scanDatabaseTables(dbFile, tokens)

    @Test
    fun testCanaryEndToEndPrivacyIsolation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Reset databases to pristine state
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

        val graphDbFile = context.getDatabasePath("graph.db")
        val repository = DunbarRepository(context)

        // 3. Ingest fake contacts with canaries through REAL repository ingestion path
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
            contactUri = "mailto:canary.test@dunbargraph.example?note=CONFIDENTIAL_MEETING_NOTES_ALPHA",
            relationshipType = "PROFESSIONAL_FUNCTIONAL",
            isBiologicalKin = false,
            assignedRing = 50,
            distanceBucket = "FAR"
        )

        val nodeIds = listOf(nodeId1, nodeId2, nodeId3)

        // 1. POSITIVE CONTROL: Assert canaries ARE present in the test's vault database
        val vaultContacts = vaultDb.vaultContactDao().getAllContacts().first()
        val vaultNames = vaultContacts.map { it.displayName }.toSet()
        val vaultPhones = vaultContacts.mapNotNull { it.phone }.toSet()
        val vaultUris = vaultContacts.mapNotNull { it.contactUri }.toSet()

        assertTrue("Positive control: vault must contain 'Dr. Zoë François-Smith'", vaultNames.contains("Dr. Zoë François-Smith"))
        assertTrue("Positive control: vault must contain 'Jane Doe-O'Connor'", vaultNames.contains("Jane Doe-O'Connor"))
        assertTrue("Positive control: vault must contain 'María Núñez'", vaultNames.contains("María Núñez"))
        assertTrue("Positive control: vault must contain phone '+1 (555) 234-5678'", vaultPhones.contains("+1 (555) 234-5678"))
        assertTrue("Positive control: vault must contain phone '07123456789'", vaultPhones.contains("07123456789"))
        assertTrue("Positive control: vault must contain URI with canary email", vaultUris.any { it.contains("canary_12345/42") && it.contains("canary.test@dunbargraph.example") })
        assertTrue("Positive control: vault must contain URI with confidential note", vaultUris.any { it.contains("canary_67890/43") && it.contains("CONFIDENTIAL_MEETING_NOTES_ALPHA") })

        // Assert all node_ids strictly match ^node_[0-9a-f]{16}$ and contain no canary substrings
        for (nodeId in nodeIds) {
            assertTrue("nodeId $nodeId must match ^node_[0-9a-f]{16}$", nodeId.matches(Regex("^node_[0-9a-f]{16}$")))
            for (canary in canaries) {
                assertFalse("nodeId $nodeId must never contain canary $canary", nodeId.contains(canary))
            }
        }

        // 2. Drive typical use across every channel, duration, activity, and tag
        val channels = listOf("IN_PERSON", "VIDEO_CALL", "PHONE_CALL", "VOICE_NOTE", "TEXT", "SOCIAL_REACTION", "UNSPECIFIED")
        val durations = listOf("LT5M", "5_30M", "30_120M", "2_8H", "GT8H")
        val activities = listOf("TALKING", "HANGING_OUT", "SHARED_ACTIVITY", "GROUP_ACTIVITY", "WORK_OR_SCHOOL", "MEDIA")
        val episodeTags = listOf("CATCH_UP", "JOKING", "MEANINGFUL_TALK", "AFFECTION", "SMALL_TALK")

        for (i in channels.indices) {
            val channel = channels[i]
            val duration = durations[i % durations.size]
            val activity = activities[i % activities.size]
            val tag = episodeTags[i % episodeTags.size]
            val targetNode = nodeIds[i % nodeIds.size]

            repository.recordTouchpointToday(
                nodeId = targetNode,
                channel = channel,
                durationBucket = duration,
                activity = activity,
                episodeTags = tag
            )
        }

        // 3. Submit pulse checks
        val pulse1 = repository.submitPulse(nodeId1, closeness = 9, intervalDays = 7)
        val pulse2 = repository.submitPulse(nodeId2, closeness = 7, intervalDays = 30)
        val pulse3 = repository.submitPulse(nodeId3, closeness = 5, intervalDays = 90)

        // 4. WORKER PATH: Exercise the exact code path DunbarDriftWorker uses to persist DECAY
        // DunbarDriftWorker calls:
        //  a) graphDao.getAllNodesSync()
        //  b) with(repository) { entity.toDomainNode() }
        //  c) DunbarEngine.evaluateNode(domainNode, now, ringOccupancy)
        //  d) graphDao.updateNode(entity.copy(currentRing = evaluation.toRing, promoteStreak = 0, demoteStreak = 0))
        //  e) layerHistoryDao.insertLayerHistory(...)
        val graphDao = graphDb.graphNodeDao()
        val nodeToDecay = graphDao.getNodeById(nodeId1)!!
        val pastTouchpointMs = System.currentTimeMillis() - 400L * 86_400_000L // 400 days silence (greatly exceeds 14d base * 1.0)
        graphDao.updateNode(nodeToDecay.copy(lastTouchpointAtEpochMs = pastTouchpointMs))

        // Worker path: calls repository.applyDriftPass(now) directly
        val driftPassResult = repository.applyDriftPass(java.time.Instant.now())
        assertTrue("Worker decay path must execute at least one real DECAY write", driftPassResult.decayCount > 0)

        // 5. Drive drift simulation with day offset and observe persons
        val simulationDaysOffset = 45L
        val persons = repository.observeAllPersons(simulationDaysOffset = simulationDaysOffset).first()
        val canaryPersons = persons.filter { it.nodeId in nodeIds }
        assertEquals(3, canaryPersons.size)

        // Positive control: verify observeAllPersons returns the canary display names
        val observedNames = persons.map { it.displayName }.toSet()
        assertTrue("Positive control: observeAllPersons must carry 'Dr. Zoë François-Smith'", observedNames.contains("Dr. Zoë François-Smith"))
        assertTrue("Positive control: observeAllPersons must carry 'Jane Doe-O'Connor'", observedNames.contains("Jane Doe-O'Connor"))
        assertTrue("Positive control: observeAllPersons must carry 'María Núñez'", observedNames.contains("María Núñez"))

        // 6. Render Circles UI models and Privacy Audit dialog data models
        val circleNodes = persons.map { person ->
            val thresh = person.evaluation.drift.effectiveThresholdDays
            val driftRatio = if (thresh != null && thresh > 0.0) person.evaluation.drift.elapsedDays / thresh else 0.0
            CircleNodeUiModel(
                nodeId = person.nodeId,
                initials = CirclesGeometry.deriveInitials(person.displayName),
                currentRing = person.currentRing,
                displayRing = person.currentRing,
                relationshipType = person.relationshipType,
                driftRatio = driftRatio,
                driftState = person.evaluation.drift.driftState,
                isBiologicalKin = person.isBiologicalKin
            )
        }
        val relaxedAngles = CirclesGeometry.computeRelaxedAngles(circleNodes, 400f, 32f)
        val circlePoints = circleNodes.map { node ->
            val rNorm = CirclesGeometry.radialPosition(node.displayRing, node.driftRatio)
            val angle = relaxedAngles[node.nodeId] ?: 0.0
            CirclesGeometry.polarToPoint(200f, 200f, rNorm, angle, 400f)
        }
        assertEquals(persons.size, circlePoints.size)

        // Build audit panel data model representations using production PrivacyAuditFormatter
        val auditRecords = persons.map { p -> PrivacyAuditFormatter.formatAuditRecord(p) }

        // 7. DEEP SCAN across all potential leak surfaces
        val canaryTokens = buildCanaryTokens()
        val allFindings = mutableListOf<String>()

        // A. Scan every row and column of every graph.db table (post-ingestion, post-touchpoints, post-pulse, post-decay)
        allFindings.addAll(scanDatabaseTables(graphDbFile, canaryTokens))

        // B. Scan raw graph.db, graph.db-wal, graph.db-shm file bytes
        allFindings.addAll(scanFileBytes(graphDbFile, canaryTokens))
        allFindings.addAll(scanFileBytes(context.getDatabasePath("graph.db-wal"), canaryTokens))
        allFindings.addAll(scanFileBytes(context.getDatabasePath("graph.db-shm"), canaryTokens))

        // C. Scan SharedPreferences
        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        if (prefsDir.exists() && prefsDir.isDirectory) {
            prefsDir.listFiles()?.forEach { prefFile ->
                allFindings.addAll(scanFileBytes(prefFile, canaryTokens))
            }
        }

        // D. Scan app files and cache directories (excluding vault.db*)
        fun scanDir(dir: File) {
            if (!dir.exists()) return
            dir.walkTopDown().forEach { file ->
                if (file.isFile && !file.name.startsWith("vault.db")) {
                    allFindings.addAll(scanFileBytes(file, canaryTokens))
                }
            }
        }
        scanDir(context.filesDir)
        scanDir(context.cacheDir)

        // E. Scan WorkManager database if created
        val workDbFile = context.getDatabasePath("androidx.work.workdatabase")
        if (workDbFile.exists()) {
            allFindings.addAll(scanDatabaseTables(workDbFile, canaryTokens))
            allFindings.addAll(scanFileBytes(workDbFile, canaryTokens))
        }

        // F. Scan Circles UI models, audit records, and evaluation outputs
        for (circleNode in circleNodes) {
            allFindings.addAll(scanText(circleNode.toString(), canaryTokens, "CircleNodeUiModel.toString()"))
        }
        for (record in auditRecords) {
            allFindings.addAll(scanText(record, canaryTokens, "PrivacyAuditFormatter.formatAuditRecord()"))
        }
        allFindings.addAll(scanText(pulse1.toString(), canaryTokens, "EvaluationResult.toString()"))
        allFindings.addAll(scanText(pulse2.toString(), canaryTokens, "EvaluationResult.toString()"))
        allFindings.addAll(scanText(pulse3.toString(), canaryTokens, "EvaluationResult.toString()"))

        // Assert ZERO leaks found across all scanned surfaces
        assertTrue(
            "Privacy leak detected! Leaks found:\n${allFindings.joinToString("\n")}",
            allFindings.isEmpty()
        )
    }

    @Test
    fun testScannerNegativeControlSelfTest() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val canaryTokens = buildCanaryTokens()

        // 1. Deliberately write a canary to a temporary file
        val tempFile = File(context.cacheDir, "negative_control_leak.txt")
        tempFile.writeText("SECRET_LOG_ENTRY: user email is canary.test@dunbargraph.example from testing")
        val fileFindings = scanFileBytes(tempFile, canaryTokens)
        tempFile.delete()

        assertTrue(
            "Scanner negative control failed: file scanner must detect canary in temp file",
            fileFindings.isNotEmpty()
        )
        assertTrue(
            "File finding should identify the canary email",
            fileFindings.any { it.contains("canary.test@dunbargraph.example") }
        )

        // 2. Deliberately insert a canary into a temporary SQLite database table
        val tempDbFile = context.getDatabasePath("negative_control_leak.db")
        if (tempDbFile.exists()) tempDbFile.delete()
        val tempDb = SQLiteDatabase.openOrCreateDatabase(tempDbFile, null)
        tempDb.execSQL("CREATE TABLE leak_table (id INTEGER PRIMARY KEY, note TEXT)")
        val cv = ContentValues().apply {
            put("id", 1)
            put("note", "Emergency contact phone: +1 (555) 234-5678")
        }
        tempDb.insert("leak_table", null, cv)
        tempDb.close()

        val dbFindings = scanDatabaseTables(tempDbFile, canaryTokens)
        tempDbFile.delete()

        assertTrue(
            "Scanner negative control failed: database scanner must detect canary in SQLite table",
            dbFindings.isNotEmpty()
        )
        assertTrue(
            "DB finding should identify the canary phone",
            dbFindings.any { it.contains("+1 (555) 234-5678") }
        )
    }

    @Test
    fun testVaultEncryptionBehaviorAndFailClosed() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Architectural Verification & Documentation:
        // 1. On physical Android devices:
        //    - Master vault key is generated as 256-bit AES-GCM and HMAC-SHA256 in hardware Android KeyStore.
        //    - Passphrase is encrypted via AES/GCM/NoPadding before storage in private SharedPreferences.
        //    - Room initializes SQLCipher via SupportOpenHelperFactory with 256-bit AES encryption across all pages.
        // 2. In Robolectric test runner (JVM environment):
        //    - Standard desktop JVM lacks native SQLCipher libsqlcipher.so binaries for Android ABIs.
        //    - Room falls back to JVM SQLite execution in tests where SQLCipher native symbols cannot be loaded.
        // 3. Fail-Closed Security Policy:
        //    - If vault.db exists on disk but KeyStore master passphrase decryption fails (e.g., corrupted IV, missing key),
        //      AndroidKeyStoreCryptoProvider MUST throw VaultUnreadableException and refuse to recreate or overwrite.
        val mockDbFile = File(context.cacheDir, "fail_closed_test_vault.db")
        mockDbFile.writeText("MOCK_VAULT_BYTES")

        val isolatedContext = object : android.content.ContextWrapper(context) {
            override fun getDatabasePath(name: String): File = mockDbFile
            override fun getSharedPreferences(name: String, mode: Int) =
                baseContext.getSharedPreferences("test_vault_crypto_isolated", mode)
        }
        val provider = AndroidKeyStoreCryptoProvider(isolatedContext)
        val testPrefs = isolatedContext.getSharedPreferences("test_vault_crypto_isolated", Context.MODE_PRIVATE)

        try {
            // Case A: Missing credentials while vault.db exists
            testPrefs.edit().clear().commit()
            try {
                provider.getOrCreateVaultPassphrase()
                fail("Expected VaultUnreadableException when vault.db exists without KeyStore credentials")
            } catch (e: VaultUnreadableException) {
                assertTrue("Exception message mentions vault database", e.message?.contains("vault.db") == true)
            }

            // Case B: Corrupted/malformed key blob (invalid IV / ciphertext) while vault.db exists
            testPrefs.edit()
                .putString("enc_passphrase", "CORRUPT_BASE64_CIPHERTEXT_BYTES!@#$%")
                .putString("enc_iv", "CORRUPT_IV_BASE64_BYTES!@#$%")
                .commit()
            try {
                provider.getOrCreateVaultPassphrase()
                fail("Expected VaultUnreadableException when stored key blob is corrupt while vault.db exists")
            } catch (e: VaultUnreadableException) {
                assertTrue("Exception message mentions vault database", e.message?.contains("vault.db") == true)
            }
        } finally {
            testPrefs.edit().clear().commit()
            mockDbFile.delete()
        }
    }

    @Test
    fun testStaticArchitectureAndManifestPrivacyRules() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Source AndroidManifest.xml verification
        val manifestFile = File("src/main/AndroidManifest.xml")
        assertTrue("src/main/AndroidManifest.xml must exist", manifestFile.exists())
        val manifestContent = manifestFile.readText()

        assertFalse(
            "AndroidManifest.xml must NOT declare android.permission.INTERNET",
            manifestContent.contains("android.permission.INTERNET")
        )
        assertTrue(
            "AndroidManifest.xml must declare android:allowBackup=\"false\"",
            manifestContent.contains("android:allowBackup=\"false\"")
        )
        assertFalse(
            "AndroidManifest.xml must NOT enable cleartext traffic",
            manifestContent.contains("android:usesCleartextTraffic=\"true\"")
        )

        // 1b. Merged AndroidManifest.xml verification (build output)
        val mergedManifestFile = File("build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml")
        if (mergedManifestFile.exists()) {
            val mergedContent = mergedManifestFile.readText()
            assertFalse(
                "Merged AndroidManifest.xml must NOT declare android.permission.INTERNET",
                mergedContent.contains("android.permission.INTERNET")
            )
            assertTrue(
                "Merged AndroidManifest.xml must declare android:allowBackup=\"false\"",
                mergedContent.contains("android:allowBackup=\"false\"")
            )
        }

        // 2. Package manager manifest verification
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val declaredPermissions = packageInfo.requestedPermissions ?: emptyArray()
        assertFalse(
            "Runtime package permissions must not include INTERNET",
            declaredPermissions.contains("android.permission.INTERNET")
        )

        // 3. Static scan of production source code (app/src/main/java)
        val mainJavaDir = File("src/main/java")
        assertTrue("src/main/java directory must exist", mainJavaDir.exists())

        val forbiddenSourcePatterns = listOf(
            Regex("""\bLog\.[vdiewa]\b""") to "Android Log framework",
            Regex("""\bprintln\b""") to "stdout println",
            Regex("""\bprintStackTrace\b""") to "printStackTrace",
            Regex("""\bTimber\b""") to "Timber logger",
            Regex("""\bjava\.net\b""") to "java.net networking",
            Regex("""\bokhttp\b""", RegexOption.IGNORE_CASE) to "OkHttp client",
            Regex("""\bretrofit\b""", RegexOption.IGNORE_CASE) to "Retrofit client",
            Regex("""\bktor\b""", RegexOption.IGNORE_CASE) to "Ktor client",
            Regex("""\bfirebase\b""", RegexOption.IGNORE_CASE) to "Firebase cloud SDK"
        )

        val sourceViolations = mutableListOf<String>()
        mainJavaDir.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.forEach { file ->
            val text = file.readText()
            for ((regex, description) in forbiddenSourcePatterns) {
                if (regex.containsMatchIn(text)) {
                    sourceViolations.add("Forbidden pattern [$description] matched in ${file.relativeTo(mainJavaDir)}")
                }
            }
        }
        assertTrue(
            "Production source code must contain zero logging, networking, or cloud dependencies:\n${sourceViolations.joinToString("\n")}",
            sourceViolations.isEmpty()
        )

        // 4. Verification of app/build.gradle.kts
        val buildGradleFile = File("build.gradle.kts")
        assertTrue("build.gradle.kts must exist", buildGradleFile.exists())
        val buildGradleContent = buildGradleFile.readText()

        val forbiddenDependencies = listOf("okhttp", "retrofit", "ktor", "firebase")
        for (dep in forbiddenDependencies) {
            // Check active implementation lines
            val lines = buildGradleContent.lines()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("implementation") && trimmed.contains(dep, ignoreCase = true)) {
                    fail("build.gradle.kts must not contain implementation dependency for $dep: $trimmed")
                }
            }
        }
    }

    /**
     * Unit test ensuring that PrivacyAuditDialog text never mentions any XML file
     * (such as backup_rules.xml, data_extraction_rules.xml, or any .xml) that does
     * not actually exist under app/src/main/res.
     */
    @Test
    fun testAuditTextDoesNotMentionNonExistentResourceXmlFiles() {
        val auditDialogFile = listOf(
            File("src/main/java/com/example/dunbargraph/ui/screens/PrivacyAuditDialog.kt"),
            File("app/src/main/java/com/example/dunbargraph/ui/screens/PrivacyAuditDialog.kt")
        ).firstOrNull { it.exists() }
        assertNotNull("PrivacyAuditDialog.kt must exist", auditDialogFile)
        val auditContent = auditDialogFile!!.readText()

        val resDir = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        ).firstOrNull { it.exists() }
        assertNotNull("app/src/main/res directory must exist", resDir)

        // Find all XML file names mentioned in PrivacyAuditDialog text (e.g. foo.xml)
        val xmlRegex = Regex("""\b([a-zA-Z0-9_-]+\.xml)\b""")
        val matches = xmlRegex.findAll(auditContent).map { it.groupValues[1] }.toSet()

        val nonExistentXmls = mutableListOf<String>()
        for (xmlFileName in matches) {
            // AndroidManifest.xml lives in src/main/AndroidManifest.xml, not res/
            if (xmlFileName.equals("AndroidManifest.xml", ignoreCase = true)) {
                val manifestExists = listOf(
                    File("src/main/AndroidManifest.xml"),
                    File("app/src/main/AndroidManifest.xml")
                ).any { it.exists() }
                if (!manifestExists) {
                    nonExistentXmls.add("$xmlFileName (manifest not found)")
                }
            } else {
                // Any other .xml mentioned (e.g. backup_rules.xml, data_extraction_rules.xml) must exist under res
                val fileInRes = resDir!!.walkTopDown().any { it.isFile && it.name.equals(xmlFileName, ignoreCase = true) }
                if (!fileInRes) {
                    nonExistentXmls.add(xmlFileName)
                }
            }
        }

        assertTrue(
            "Audit text must not mention non-existent XML files under app/src/main/res (found: $nonExistentXmls)",
            nonExistentXmls.isEmpty()
        )

        // Explicit negative assertions for phantom backup rule files
        assertFalse(
            "Audit text must not mention backup_rules.xml because no backup rules exist in res",
            auditContent.contains("backup_rules.xml")
        )
        assertFalse(
            "Audit text must not mention data_extraction_rules.xml because no data extraction rules exist in res",
            auditContent.contains("data_extraction_rules.xml")
        )
    }
}
