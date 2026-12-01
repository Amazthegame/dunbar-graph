package com.example.dunbargraph.data.vault

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.dunbargraph.data.crypto.KeyStoreHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(entities = [VaultContactEntity::class], version = 1, exportSchema = false)
abstract class VaultDatabase : RoomDatabase() {

    abstract fun vaultContactDao(): VaultContactDao

    companion object {
        private const val DB_NAME = "vault.db"

        @Volatile
        private var INSTANCE: VaultDatabase? = null

        fun getInstance(context: Context): VaultDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): VaultDatabase {
            val passphraseBytes = KeyStoreHelper.getOrCreateVaultPassphrase(context)
            val factory = SupportOpenHelperFactory(passphraseBytes)

            return Room.databaseBuilder(
                context,
                VaultDatabase::class.java,
                DB_NAME
            )
                .openHelperFactory(factory)
                .build()
        }
    }
}
