package com.example.dunbargraph.data.graph

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TouchpointDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTouchpoint(touchpoint: TouchpointEntity)

    @Query("SELECT * FROM touchpoints WHERE nodeId = :nodeId ORDER BY timestampEpochMs DESC")
    fun getTouchpointsForNode(nodeId: String): Flow<List<TouchpointEntity>>

    @Query("SELECT COUNT(*) FROM touchpoints")
    suspend fun getCount(): Int

    @Query("SELECT * FROM touchpoints ORDER BY timestampEpochMs DESC")
    fun getAllTouchpointsFlow(): Flow<List<TouchpointEntity>>

    @Query("SELECT * FROM touchpoints ORDER BY timestampEpochMs ASC")
    suspend fun getAllTouchpointsSync(): List<TouchpointEntity>

    @Query("DELETE FROM touchpoints WHERE nodeId = :nodeId")
    suspend fun deleteForNode(nodeId: String)
}
