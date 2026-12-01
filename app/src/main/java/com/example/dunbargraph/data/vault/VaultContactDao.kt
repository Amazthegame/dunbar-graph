package com.example.dunbargraph.data.vault

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultContactDao {

    @Query("SELECT * FROM vault_contacts")
    fun getAllContacts(): Flow<List<VaultContactEntity>>

    @Query("SELECT * FROM vault_contacts WHERE nodeId = :nodeId LIMIT 1")
    suspend fun getContactByNodeId(nodeId: String): VaultContactEntity?

    @Query("SELECT * FROM vault_contacts WHERE contactUuid = :uuid LIMIT 1")
    suspend fun getContactByUuid(uuid: String): VaultContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: VaultContactEntity)

    @Query("DELETE FROM vault_contacts WHERE nodeId = :nodeId")
    suspend fun deleteContactByNodeId(nodeId: String)

    @Query("DELETE FROM vault_contacts")
    suspend fun deleteAll()
}
