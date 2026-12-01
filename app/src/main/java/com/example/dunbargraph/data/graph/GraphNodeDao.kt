package com.example.dunbargraph.data.graph

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GraphNodeDao {

    @Query("SELECT * FROM graph_nodes")
    fun getAllNodes(): Flow<List<GraphNodeEntity>>

    @Query("SELECT * FROM graph_nodes")
    suspend fun getAllNodesSync(): List<GraphNodeEntity>

    @Query("SELECT * FROM graph_nodes WHERE nodeId = :nodeId LIMIT 1")
    suspend fun getNodeById(nodeId: String): GraphNodeEntity?

    @Query("SELECT * FROM graph_nodes WHERE nodeId = :nodeId LIMIT 1")
    fun observeNodeById(nodeId: String): Flow<GraphNodeEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNode(node: GraphNodeEntity)

    @Update
    suspend fun updateNode(node: GraphNodeEntity)

    @Query("DELETE FROM graph_nodes WHERE nodeId = :nodeId")
    suspend fun deleteNodeById(nodeId: String)

    @Query("DELETE FROM graph_nodes")
    suspend fun deleteAll()
}
