package com.example.dunbargraph.data.graph

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LayerHistoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLayerHistory(history: LayerHistoryEntity)

    @Query("SELECT * FROM layer_history WHERE nodeId = :nodeId ORDER BY timestampEpochMs DESC")
    fun getHistoryForNode(nodeId: String): Flow<List<LayerHistoryEntity>>

    @Query("SELECT * FROM layer_history ORDER BY timestampEpochMs DESC")
    fun getAllHistory(): Flow<List<LayerHistoryEntity>>

    @Query("SELECT COUNT(*) FROM layer_history")
    suspend fun getCount(): Int

    @Query("SELECT * FROM layer_history ORDER BY timestampEpochMs ASC")
    suspend fun getAllHistorySync(): List<LayerHistoryEntity>

    @Query("DELETE FROM layer_history WHERE nodeId = :nodeId")
    suspend fun deleteForNode(nodeId: String)
}
