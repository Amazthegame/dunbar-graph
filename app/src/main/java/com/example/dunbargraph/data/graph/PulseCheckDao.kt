package com.example.dunbargraph.data.graph

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PulseCheckDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPulseCheck(pulseCheck: PulseCheckEntity)

    @Query("SELECT * FROM pulse_checks WHERE nodeId = :nodeId ORDER BY timestampEpochMs DESC")
    fun getPulseChecksForNode(nodeId: String): Flow<List<PulseCheckEntity>>

    @Query("SELECT COUNT(*) FROM pulse_checks")
    suspend fun getCount(): Int

    @Query("SELECT * FROM pulse_checks ORDER BY timestampEpochMs DESC")
    fun getAllPulseChecksFlow(): Flow<List<PulseCheckEntity>>

    @Query("SELECT * FROM pulse_checks ORDER BY timestampEpochMs ASC")
    suspend fun getAllPulseChecksSync(): List<PulseCheckEntity>

    @Query("DELETE FROM pulse_checks WHERE nodeId = :nodeId")
    suspend fun deleteForNode(nodeId: String)
}
