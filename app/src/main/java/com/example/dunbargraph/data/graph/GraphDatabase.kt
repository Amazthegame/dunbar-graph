package com.example.dunbargraph.data.graph

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        GraphNodeEntity::class,
        TouchpointEntity::class,
        PulseCheckEntity::class,
        LayerHistoryEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class GraphDatabase : RoomDatabase() {

    abstract fun graphNodeDao(): GraphNodeDao
    abstract fun touchpointDao(): TouchpointDao
    abstract fun pulseCheckDao(): PulseCheckDao
    abstract fun layerHistoryDao(): LayerHistoryDao

    companion object {
        private const val DB_NAME = "graph.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `touchpoints` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `nodeId` TEXT NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        `source` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_touchpoints_nodeId` ON `touchpoints` (`nodeId`)")

                db.execSQL(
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
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pulse_checks_nodeId` ON `pulse_checks` (`nodeId`)")

                db.execSQL(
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
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_layer_history_nodeId` ON `layer_history` (`nodeId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add touchpoint interaction columns with defaults
                db.execSQL("ALTER TABLE `touchpoints` ADD COLUMN `channel` TEXT NOT NULL DEFAULT 'UNSPECIFIED'")
                db.execSQL("ALTER TABLE `touchpoints` ADD COLUMN `durationBucket` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `touchpoints` ADD COLUMN `activity` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `touchpoints` ADD COLUMN `episodeTags` TEXT DEFAULT NULL")

                // Add graph_nodes distance_bucket covariate column
                db.execSQL("ALTER TABLE `graph_nodes` ADD COLUMN `distanceBucket` TEXT NOT NULL DEFAULT 'UNKNOWN'")
            }
        }

        @Volatile
        private var INSTANCE: GraphDatabase? = null

        fun getInstance(context: Context): GraphDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): GraphDatabase {
            return Room.databaseBuilder(
                context,
                GraphDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}
