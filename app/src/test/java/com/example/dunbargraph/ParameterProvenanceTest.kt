package com.example.dunbargraph

import com.example.dunbargraph.domain.engine.DunbarEngine
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ParameterProvenanceTest {

    private val allowedStatuses = setOf("SOURCED_AVERAGE", "ADAPTED", "ASSUMED", "MIXED")

    private val allowedSources = setOf(
        "DS1995",
        "HD2003",
        "RD2015",
        "D2018",
        "D1998",
        "BL1979",
        "H2019",
        "GB2014",
        "H2022"
    )

    @Suppress("UNCHECKED_CAST")
    private fun loadProvenanceJson(): Map<String, Any?> {
        val file = File("src/main/assets/parameter_provenance.json")
        assertTrue("parameter_provenance.json must exist in assets", file.exists())
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter<Map<String, Any?>>(Map::class.java)
        return adapter.fromJson(file.readText()) ?: error("Failed to parse json")
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun testEveryStatusIsAllowed() {
        val root = loadProvenanceJson()
        val entries = root["entries"] as List<Map<String, Any?>>
        for (entry in entries) {
            val key = entry["key"] as String
            val status = entry["status"] as String
            assertTrue("Entry $key has valid status: $status", status in allowedStatuses)
        }
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun testEverySourceKeyExists() {
        val root = loadProvenanceJson()
        val sourcesObj = root["sources"] as Map<String, Any?>
        for (sourceKey in sourcesObj.keys) {
            assertTrue("Source key $sourceKey is in allowed source catalog", sourceKey in allowedSources)
        }

        val entries = root["entries"] as List<Map<String, Any?>>
        for (entry in entries) {
            val key = entry["key"] as String
            val sourceArr = entry["sources"] as List<String>
            for (src in sourceArr) {
                assertTrue("Entry $key references valid source $src", src in allowedSources)
                assertTrue("Source $src defined in sources section", sourcesObj.containsKey(src))
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun testSourcedAndAdaptedEntriesListAtLeastOneSource() {
        val root = loadProvenanceJson()
        val entries = root["entries"] as List<Map<String, Any?>>
        for (entry in entries) {
            val key = entry["key"] as String
            val status = entry["status"] as String
            val sourceArr = entry["sources"] as List<String>
            if (status == "SOURCED_AVERAGE" || status == "ADAPTED") {
                assertTrue(
                    "Entry $key with status $status must list at least one source",
                    sourceArr.isNotEmpty()
                )
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun testRegistryValuesMatchReadableDunbarEngineConstants() {
        // Assert registry values match DunbarEngine constants readable without modifying DunbarEngine.kt
        val root = loadProvenanceJson()
        val entries = root["entries"] as List<Map<String, Any?>>
        val entryMap = mutableMapOf<String, String>()
        for (obj in entries) {
            entryMap[obj["key"] as String] = obj["value"] as String
        }

        // 1. ring_sizes: DunbarEngine.RINGS is [5, 15, 50, 150]
        assertEquals("5/15/50/150", DunbarEngine.RINGS.joinToString("/"))
        assertTrue(entryMap["ring_sizes"]!!.contains("5/15/50/150"))

        // 2. capacity_caps: DunbarEngine.CAPACITY is {5: 5, 15: 10, 50: 35, 150: 100}
        val capacityStr = listOf(
            DunbarEngine.CAPACITY[5],
            DunbarEngine.CAPACITY[15],
            DunbarEngine.CAPACITY[50],
            DunbarEngine.CAPACITY[150]
        ).joinToString("/")
        assertEquals("5/10/35/100", capacityStr)
        assertTrue(entryMap["capacity_caps"]!!.contains("5/10/35/100"))

        // 3. silence days: DunbarEngine.BASE_DAYS
        assertEquals(14L, DunbarEngine.BASE_DAYS[5])
        assertEquals(30L, DunbarEngine.BASE_DAYS[15])
        assertEquals(90L, DunbarEngine.BASE_DAYS[50])
        assertEquals(180L, DunbarEngine.BASE_DAYS[150])
        assertEquals("14 d", entryMap["silence_ring5"])
        assertEquals("30 d", entryMap["silence_ring15"])
        assertEquals("90 d", entryMap["silence_ring50"])
        assertEquals("180 d", entryMap["silence_ring150"])

        // 4. multipliers: DunbarEngine.MULT
        assertEquals(3.0, DunbarEngine.MULT["KINSHIP_FAMILY"]!!, 0.001)
        assertEquals(0.5, DunbarEngine.MULT["PROFESSIONAL_FUNCTIONAL"]!!, 0.001)
        assertEquals(1.0, DunbarEngine.MULT["ROMANTIC_PARTNER"]!!, 0.001)
        assertEquals("3.0", entryMap["kin_multiplier"])
        assertEquals("0.5", entryMap["professional_multiplier"])
        assertEquals("1.0", entryMap["romantic_multiplier"])

        // 5. decay ratio & pulse streak
        assertEquals(2.0, DunbarEngine.DECAY_RATIO, 0.001)
        assertEquals(2, DunbarEngine.STREAK_REQUIRED)
        assertEquals("2.0", entryMap["decay_at_2x"])
        assertEquals("2", entryMap["pulse_streak"])

        // 6. closeness_to_ring (MIN_CLOSE): {5: 9, 15: 7, 50: 5, 150: 3}
        assertEquals(9, DunbarEngine.MIN_CLOSE[5])
        assertEquals(7, DunbarEngine.MIN_CLOSE[15])
        assertEquals(5, DunbarEngine.MIN_CLOSE[50])
        assertEquals(3, DunbarEngine.MIN_CLOSE[150])
        val expectedCloseStr = "5: ${DunbarEngine.MIN_CLOSE[5]}, 15: ${DunbarEngine.MIN_CLOSE[15]}, 50: ${DunbarEngine.MIN_CLOSE[50]}, 150: ${DunbarEngine.MIN_CLOSE[150]}"
        assertEquals(expectedCloseStr, entryMap["closeness_to_ring"])

        // 7. pulse_interval_to_ring (PULSE_DAYS): {5: 7, 15: 30, 50: 90, 150: 365}
        assertEquals(7L, DunbarEngine.PULSE_DAYS[5])
        assertEquals(30L, DunbarEngine.PULSE_DAYS[15])
        assertEquals(90L, DunbarEngine.PULSE_DAYS[50])
        assertEquals(365L, DunbarEngine.PULSE_DAYS[150])
        val expectedPulseIntervalStr = "5: ${DunbarEngine.PULSE_DAYS[5]} d, 15: ${DunbarEngine.PULSE_DAYS[15]} d, 50: ${DunbarEngine.PULSE_DAYS[50]} d, 150: ${DunbarEngine.PULSE_DAYS[150]} d"
        assertEquals(expectedPulseIntervalStr, entryMap["pulse_interval_to_ring"])
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun testRegistryCountIs27() {
        val root = loadProvenanceJson()
        val entries = root["entries"] as List<Map<String, Any?>>
        assertEquals(27, entries.size)

        val entryMap = entries.associate { (it["key"] as String) to it }
        assertTrue("silence_as_drift_signal must be present", entryMap.containsKey("silence_as_drift_signal"))
        val silenceEntry = entryMap["silence_as_drift_signal"]!!
        assertEquals("days since last contact", silenceEntry["value"])
        assertEquals("ADAPTED", silenceEntry["status"])
        assertEquals(listOf("RD2015", "HD2003"), silenceEntry["sources"])

        assertTrue("pulse_reminder_interval must be present", entryMap.containsKey("pulse_reminder_interval"))
        val reminderEntry = entryMap["pulse_reminder_interval"]!!
        assertEquals("5: 90 d, 15: 90 d, 50: 180 d; max one notification per 7 d; quiet hours 21:00-08:00", reminderEntry["value"])
        assertEquals("ASSUMED", reminderEntry["status"])
        assertEquals(listOf("RD2015", "DS1995", "GB2014"), reminderEntry["sources"])

        assertTrue("partner_review_prompt must be present", entryMap.containsKey("partner_review_prompt"))
        val partnerEntry = entryMap["partner_review_prompt"]!!
        assertEquals("partner in ring 50, 150 or outside the rings", partnerEntry["value"])
        assertEquals("ASSUMED", partnerEntry["status"])
        assertEquals(listOf("D2018"), partnerEntry["sources"])

        assertTrue("time_bucket_minutes must be present", entryMap.containsKey("time_bucket_minutes"))
        val bucketEntry = entryMap["time_bucket_minutes"]!!
        assertEquals("LT5M 3, 5_30M 18, 30_120M 75, 2_8H 300, GT8H 600, none 5", bucketEntry["value"])
        assertEquals("ASSUMED", bucketEntry["status"])
        assertEquals(emptyList<String>(), bucketEntry["sources"])

        assertTrue("time_budget_reference must be present", entryMap.containsKey("time_budget_reference"))
        val budgetEntry = entryMap["time_budget_reference"]!!
        assertEquals("inner 5 about 40% of social time; inner 15 about 60% (cumulative)", budgetEntry["value"])
        assertEquals("SOURCED_AVERAGE", budgetEntry["status"])
        assertEquals(listOf("D2018"), budgetEntry["sources"])

        assertTrue("hall_reference_hours must be present", entryMap.containsKey("hall_reference_hours"))
        val hallEntry = entryMap["hall_reference_hours"]!!
        assertEquals("casual friend 43-94 h; friend 57-164 h; good/best friend 119-219 h", hallEntry["value"])
        assertEquals("ADAPTED", hallEntry["status"])
        assertEquals(listOf("H2019"), hallEntry["sources"])
        assertEquals(
            "H2019: hours at which the modelled chance of being labelled the higher level rather than the adjacent lower level first exceeds 50%. Lower figures: Study 2 (students, about 3 weeks after meeting). Upper figures: Study 1 (adults, about 3 months, retrospective; the author considers them likely inflated). New friendships only; not ring cut-offs.",
            hallEntry["note"]
        )

        assertTrue("score_channel_weights must be present", entryMap.containsKey("score_channel_weights"))
        val channelWeightsEntry = entryMap["score_channel_weights"]!!
        assertEquals(listOf("D2018", "H2022"), channelWeightsEntry["sources"])
        assertEquals(
            "Only the ordering is sourced, and the sources differ on video. D2018: face-to-face and video above phone and text in a diary study. H2022 (cross-sectional, self-reported; analysed N=1,747 US adults in 2021, plus an experiment and a diary study): the authors report face-to-face and voice calls as most connecting, texting and video calls less so, social media and email not; direction of cause unknown. The sizes are assumed.",
            channelWeightsEntry["note"]
        )
    }
}
