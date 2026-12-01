package com.example.dunbargraph

import com.example.dunbargraph.data.crypto.CryptoProvider
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Test implementation of CryptoProvider located strictly in src/test.
 * Zero presence in production release binaries.
 */
class TestCryptoProvider(private val mockSecret: ByteArray = ByteArray(32) { 0x42 }) : CryptoProvider {
    override fun deriveNodeId(contactUuid: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(mockSecret, "HmacSHA256"))
        val bytes = mac.doFinal(contactUuid.toByteArray(Charsets.UTF_8))
        val hexString = bytes.joinToString("") { "%02x".format(it) }
        val first16 = if (hexString.length >= 16) hexString.substring(0, 16) else hexString
        return "node_$first16"
    }

    override fun getOrCreateVaultPassphrase(): ByteArray {
        return mockSecret
    }
}
