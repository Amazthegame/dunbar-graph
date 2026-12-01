package com.example.dunbargraph.data.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Thrown when the encrypted vault cannot be decrypted with the hardware KeyStore.
 * Fails closed without overwriting or regenerating the master passphrase.
 */
class VaultUnreadableException(message: String, cause: Throwable? = null) : SecurityException(message, cause)

interface CryptoProvider {
    fun deriveNodeId(contactUuid: String): String
    fun getOrCreateVaultPassphrase(): ByteArray
}

/**
 * Production hardware-backed CryptoProvider.
 * Strictly uses Android KeyStore. No plaintext passphrases and no software-HMAC fallbacks.
 * Fails closed with VaultUnreadableException if decryption fails while vault.db exists.
 */
class AndroidKeyStoreCryptoProvider(private val context: Context) : CryptoProvider {

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    override fun deriveNodeId(contactUuid: String): String {
        try {
            val key: SecretKey = if (keyStore.containsAlias(HMAC_KEY_ALIAS)) {
                keyStore.getKey(HMAC_KEY_ALIAS, null) as SecretKey
            } else {
                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEYSTORE)
                keyGen.init(
                    KeyGenParameterSpec.Builder(HMAC_KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                        .build()
                )
                keyGen.generateKey()
            }
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(key)
            val hmacBytes = mac.doFinal(contactUuid.toByteArray(Charsets.UTF_8))
            val hexString = hmacBytes.joinToString("") { "%02x".format(it) }
            val first16 = if (hexString.length >= 16) hexString.substring(0, 16) else hexString
            return "node_$first16"
        } catch (e: Exception) {
            throw SecurityException("Hardware-backed KeyStore HMAC operation failed. Cannot safely derive node_id.", e)
        }
    }

    override fun getOrCreateVaultPassphrase(): ByteArray {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encPassphraseBase64 = prefs.getString(PREF_ENCRYPTED_PASSPHRASE, null)
        val ivBase64 = prefs.getString(PREF_IV, null)
        val vaultFileExists = context.getDatabasePath(VAULT_DB_NAME).exists()

        if (encPassphraseBase64 != null && ivBase64 != null) {
            try {
                val encBytes = Base64.decode(encPassphraseBase64, Base64.NO_WRAP)
                val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
                val decrypted = decryptWithKeyStore(encBytes, iv)
                if (decrypted != null) {
                    return decrypted
                }
            } catch (e: Exception) {
                if (vaultFileExists) {
                    throw VaultUnreadableException(
                        "Stored vault master key could not be decrypted with Android KeyStore and $VAULT_DB_NAME exists.",
                        e
                    )
                }
            }

            if (vaultFileExists) {
                throw VaultUnreadableException(
                    "Decryption returned null for vault credentials while $VAULT_DB_NAME exists."
                )
            }
        } else if (vaultFileExists) {
            throw VaultUnreadableException(
                "Vault database $VAULT_DB_NAME exists on disk but KeyStore encrypted passphrase metadata is missing."
            )
        }

        // Only generate new key if vault.db does not exist yet
        val rawPassphrase = ByteArray(32)
        SecureRandom().nextBytes(rawPassphrase)

        try {
            val (encrypted, iv) = encryptWithKeyStore(rawPassphrase)
            prefs.edit()
                .putString(PREF_ENCRYPTED_PASSPHRASE, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(PREF_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .apply()
            return rawPassphrase
        } catch (e: Exception) {
            throw SecurityException("Failed to generate and securely store hardware-encrypted vault key.", e)
        }
    }

    private fun getOrCreateAesKey(): SecretKey {
        return if (keyStore.containsAlias(AES_KEY_ALIAS)) {
            keyStore.getKey(AES_KEY_ALIAS, null) as SecretKey
        } else {
            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            keyGen.init(
                KeyGenParameterSpec.Builder(
                    AES_KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            keyGen.generateKey()
        }
    }

    private fun encryptWithKeyStore(plainText: ByteArray): Pair<ByteArray, ByteArray> {
        val secretKey = getOrCreateAesKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText)
        return Pair(encrypted, iv)
    }

    private fun decryptWithKeyStore(cipherText: ByteArray, iv: ByteArray): ByteArray? {
        if (!keyStore.containsAlias(AES_KEY_ALIAS)) return null
        val secretKey = keyStore.getKey(AES_KEY_ALIAS, null) as SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(128, iv)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        return cipher.doFinal(cipherText)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val HMAC_KEY_ALIAS = "DunbarHmacDeviceKey"
        private const val AES_KEY_ALIAS = "DunbarVaultMasterKey"
        private const val PREFS_NAME = "vault_crypto"
        private const val PREF_ENCRYPTED_PASSPHRASE = "enc_passphrase"
        private const val PREF_IV = "enc_iv"
        private const val VAULT_DB_NAME = "vault.db"
    }
}

object KeyStoreHelper {

    private fun getProvider(context: Context): CryptoProvider {
        return AndroidKeyStoreCryptoProvider(context)
    }

    fun deriveNodeId(context: Context, contactUuid: String): String {
        return getProvider(context).deriveNodeId(contactUuid)
    }

    fun getOrCreateVaultPassphrase(context: Context): ByteArray {
        return getProvider(context).getOrCreateVaultPassphrase()
    }
}
