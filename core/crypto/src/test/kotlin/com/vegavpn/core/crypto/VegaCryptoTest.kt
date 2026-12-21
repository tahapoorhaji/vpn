package com.vegavpn.core.crypto

import com.vegavpn.core.model.ResolvedCredentials
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class VegaCryptoTest {
    private class FakeAeadCipher : VegaCipher {
        private val key = SecretKeySpec(ByteArray(32) { (it + 7).toByte() }, "AES")
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
            val iv = ByteArray(12) { 0x11 }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            c.updateAAD(associatedData)
            return iv + c.doFinal(plaintext)
        }

        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray {
            val iv = ciphertext.copyOfRange(0, 12)
            val body = ciphertext.copyOfRange(12, ciphertext.size)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            c.updateAAD(associatedData)
            return c.doFinal(body)
        }
    }

    @Test
    fun backupCrypto_roundTripAndWrongPasswordFails() {
        val data = "{\"servers\":[{\"id\":\"s1\"}]}".toByteArray()
        val pass = "CorrectHorseBattery1!".toCharArray()
        val enc = VegaBackupCrypto.encryptBackup(data, pass)
        assertArrayEquals(data, VegaBackupCrypto.decryptBackup(enc, pass))

        val failed = runCatching {
            VegaBackupCrypto.decryptBackup(enc, "WrongPassphrase2!".toCharArray())
        }.isFailure
        assertTrue(failed)
    }

    @Test
    fun vaultCodec_bindsAadAndRedactsToString() = runTest {
        val codec = VaultPayloadCodec(FakeAeadCipher())
        val creds = ResolvedCredentials(
            profileId = "cred-1",
            username = "alice",
            password = "super-secret-password",
            oauthToken = "moz-tok-123",
            extraFields = mapOf("note" to "private"),
        )
        assertFalse(creds.toString().contains("super-secret-password"))
        assertFalse(creds.toString().contains("moz-tok-123"))

        val sealed = codec.sealCredential("cred-1", creds)
        val opened = codec.openCredential("cred-1", sealed)
        assertEquals("alice", opened.username)
        assertEquals("super-secret-password", opened.password)
        assertEquals("moz-tok-123", opened.oauthToken)
        assertEquals("private", opened.extraFields["note"])

        val aadMismatch = runCatching { codec.openCredential("cred-2", sealed) }.isFailure
        assertTrue(aadMismatch)
    }
}
