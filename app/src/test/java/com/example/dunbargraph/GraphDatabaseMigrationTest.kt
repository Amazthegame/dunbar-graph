package com.example.dunbargraph

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dunbargraph.data.graph.GraphDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GraphDatabaseMigrationTest {

    @Test
    fun testMigration2To3AddsColumnsAndPreservesExistingData() {
        runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbFile = context.getDatabasePath("test_graph_migration.db")
        if (dbFile.exists()) dbFile.delete()

        // 1. Create v2 schema manually using raw SQLite with exact v2 columns
        val dbHelper = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        dbHelper.version = 2
        dbHelper.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `graph_nodes` (
                `nodeId` TEXT NOT NULL,
                `relationshipType` TEXT NOT NULL,
                `isBiologicalKin` INTEGER NOT NULL,
                `baselineRing` INTEGER,
                `currentRing` INTEGER,
                `classifiedAtEpochMs` INTEGER NOT NULL,
                `lastTouchpointAtEpochMs` INTEGER,
                `promoteStreak` INTEGER NOT NULL,
                `demoteStreak` INTEGER NOT NULL,
                `latestPulseAnsweredAtEpochMs` INTEGER,
                `latestPulseCloseness` INTEGER,
                `latestPulseIntervalDays` INTEGER,
                `latestPulseProcessed` INTEGER NOT NULL,
                PRIMARY KEY(`nodeId`)
            )
            """.trimIndent()
        )
        dbHelper.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `touchpoints` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `nodeId` TEXT NOT NULL,
                `timestampEpochMs` INTEGER NOT NULL,
                `source` TEXT NOT NULL
            )
            """.trimIndent()
        )
        dbHelper.execSQL("CREATE INDEX IF NOT EXISTS `index_touchpoints_nodeId` ON `touchpoints` (`nodeId`)")

        dbHelper.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pulse_checks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `nodeId` TEXT NOT NULL,
                `timestampEpochMs` INTEGER NOT NULL,
                `closeness` INTEGER NOT NULL,
                `intervalDays` INTEGER NOT NULL,
                `resultingVerdict` TEXT NOT NULL,
                `resultingRing` INTEGER
            )
            """.trimIndent()
        )
        dbHelper.execSQL("CREATE INDEX IF NOT EXISTS `index_pulse_checks_nodeId` ON `pulse_checks` (`nodeId`)")

        dbHelper.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `layer_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `nodeId` TEXT NOT NULL,
                `timestampEpochMs` INTEGER NOT NULL,
                `fromRing` INTEGER,
                `toRing` INTEGER,
                `triggerReason` TEXT NOT NULL
            )
            """.trimIndent()
        )
        dbHelper.execSQL("CREATE INDEX IF NOT EXISTS `index_layer_history_nodeId` ON `layer_history` (`nodeId`)")

        // Insert pre-existing v2 records
        val nodeValues = ContentValues().apply {
            put("nodeId", "node_1234567890abcdef")
            put("relationshipType", "CHOSEN_FRIEND")
            put("isBiologicalKin", 0)
            put("baselineRing", 15)
            put("currentRing", 15)
            put("classifiedAtEpochMs", 1700000000000L)
            put("lastTouchpointAtEpochMs", 1700000000000L)
            put("promoteStreak", 1)
            put("demoteStreak", 0)
            put("latestPulseAnsweredAtEpochMs", 1700000000000L)
            put("latestPulseCloseness", 7)
            put("latestPulseIntervalDays", 14)
            put("latestPulseProcessed", 1)
        }
        dbHelper.insert("graph_nodes", null, nodeValues)

        val touchpointValues = ContentValues().apply {
            put("nodeId", "node_1234567890abcdef")
            put("timestampEpochMs", 1700000000000L)
            put("source", "MANUAL_TALKED_TODAY")
        }
        dbHelper.insert("touchpoints", null, touchpointValues)
        dbHelper.close()

        // 2. Open with Room specifying MIGRATION_1_2 and MIGRATION_2_3
        val roomDb = Room.databaseBuilder(context, GraphDatabase::class.java, dbFile.name)
            .addMigrations(GraphDatabase.MIGRATION_1_2, GraphDatabase.MIGRATION_2_3)
            .build()

        // Trigger database opening and migration
        val nodes = roomDb.graphNodeDao().getAllNodesSync()
        assertEquals(1, nodes.size)
        val migratedNode = nodes.first()
        assertEquals("node_1234567890abcdef", migratedNode.nodeId)
        assertEquals(15, migratedNode.currentRing)
        // Check newly added distanceBucket default
        assertEquals("UNKNOWN", migratedNode.distanceBucket)

        // Check migrated touchpoint record
        val touchpoints = roomDb.touchpointDao().getTouchpointsForNode("node_1234567890abcdef").first()
        assertEquals(1, touchpoints.size)
        val tp = touchpoints.first()
        assertEquals("node_1234567890abcdef", tp.nodeId)
        assertEquals("UNSPECIFIED", tp.channel)
        assertNull(tp.durationBucket)
        assertNull(tp.activity)
        assertNull(tp.episodeTags)

        roomDb.close()
        dbFile.delete()
        }
    }
}
