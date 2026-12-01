package com.example.dunbargraph.data.vault

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Vault Contact Entity stored EXCLUSIVELY in encrypted vault.db.
 * Never exported, excluded from Android Auto Backup.
 * Holds personally identifiable information (display name, phone, contact URI).
 */
@Entity(
    tableName = "vault_contacts",
    indices = [Index(value = ["nodeId"], unique = true)]
)
data class VaultContactEntity(
    @PrimaryKey
    val contactUuid: String,
    val nodeId: String,
    val displayName: String,
    val phone: String? = null,
    val contactUri: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)
