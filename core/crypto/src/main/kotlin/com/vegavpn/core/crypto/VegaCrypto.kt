package com.vegavpn.core.crypto

import android.content.Context
import android.util.Base64
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.vegavpn.core.model.ResolvedCredentials
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hardware-backed Android Keystore master key wrapping Google Tink AES256_GCM keyset.
 * Replaces deprecated EncryptedSharedPreferences completely.
 */
interface VegaCipher {
    fun encrypt(plaintext: ByteArray, associatedData: ByteArray = ByteArray(0)): ByteArray
    fun decrypt(ciphertext: ByteArray, associatedData: ByteArray = ByteArray(0)): ByteArray

    fun encryptString(plaintext: String, associatedData: String = ""): String {
        val bytes = encrypt(
            plaintext.toByteArray(StandardCharsets.UTF_8),
            associatedData.toByteArray(StandardCharsets.UTF_8),
        )
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun decryptString(encodedCiphertext: String, associatedData: String = ""): String {
        val bytes = decrypt(
            Base64.decode(encodedCiphertext, Base64.NO_WRAP),
            associatedData.toByteArray(StandardCharsets.UTF_8),
        )
        return String(bytes, StandardCharsets.UTF_8)
    }
}

@Singleton
class TinkKeystoreCipher @Inject constructor(
    @ApplicationContext private val context: Context,
) : VegaCipher {
    private val lock = Any()
    @Volatile
    private var cachedAead: Aead? = null

    private fun aead(): Aead {
        cachedAead?.let { return it }
        return synchronized(lock) {
            cachedAead?.let { return@synchronized it }
            AeadConfig.register()
            val handle = runCatching {
                buildKeysetHandle(useKeystore = true)
            }.recoverCatching { firstErr ->
                // OEM Android Keystore recovery (MIUI/HyperOS/Samsung/backup restore):
                // clear corrupted keyset prefs and regenerate cleanly rather than crashing on startup.
                android.util.Log.w("VegaCrypto", "Keystore keyset failed (${firstErr::class.java.simpleName}); resetting keyset prefs")
                context.getSharedPreferences(PREF_FILE_NAME, Context.MODE_PRIVATE).edit().clear().commit()
                runCatching {
                    val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                    if (ks.containsAlias(KEYSET_ALIAS)) ks.deleteEntry(KEYSET_ALIAS)
                }
                buildKeysetHandle(useKeystore = true)
            }.recoverCatching { secondErr ->
                // Final device-bound fallback strictly if hardware Keystore daemon is broken on this ROM.
                android.util.Log.e("VegaCrypto", "AndroidKeyStore unavailable (${secondErr::class.java.simpleName}); falling back to app-private Tink keyset")
                context.getSharedPreferences(FALLBACK_PREF_FILE_NAME, Context.MODE_PRIVATE).edit().apply()
                buildKeysetHandle(useKeystore = false)
            }.getOrThrow()
            val created = handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
            cachedAead = created
            created
        }
    }

    private fun buildKeysetHandle(useKeystore: Boolean) = AndroidKeysetManager.Builder()
        .apply {
            if (useKeystore) {
                withSharedPref(context, KEYSET_NAME, PREF_FILE_NAME)
                withMasterKeyUri(MASTER_KEY_URI)
            } else {
                withSharedPref(context, FALLBACK_KEYSET_NAME, FALLBACK_PREF_FILE_NAME)
            }
        }
        .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
        .build()
        .keysetHandle

    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
        return aead().encrypt(plaintext, associatedData)
    }

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray {
        return aead().decrypt(ciphertext, associatedData)
    }

    /**
     * Generates and persists a Tink-wrapped 32-byte passphrase for SQLCipher 4.x.
     * Raw passphrase bytes are never stored in plaintext anywhere on disk.
     */
    fun getOrCreateDatabasePassphrase(): ByteArray {
        val file = File(context.noBackupFilesDir, DB_KEY_FILE)
        return synchronized(lock) {
            if (file.exists()) {
                runCatching {
                    val enc = file.readBytes()
                    decrypt(enc, DB_KEY_AAD)
                }.getOrElse {
                    // Keystore key rotated/reset on OEM ROM — rotate passphrase file cleanly
                    val raw = ByteArray(32)
                    SecureRandom().nextBytes(raw)
                    val enc = encrypt(raw, DB_KEY_AAD)
                    file.parentFile?.mkdirs()
                    file.writeBytes(enc)
                    raw
                }
            } else {
                val raw = ByteArray(32)
                SecureRandom().nextBytes(raw)
                val enc = encrypt(raw, DB_KEY_AAD)
                file.parentFile?.mkdirs()
                file.writeBytes(enc)
                raw
            }
        }
    }

    companion object {
        private const val KEYSET_NAME = "vega_master_aead_keyset"
        private const val PREF_FILE_NAME = "vega_tink_keyset_store"
        private const val FALLBACK_KEYSET_NAME = "vega_local_aead_keyset_fb"
        private const val FALLBACK_PREF_FILE_NAME = "vega_tink_keyset_store_fb"
        private const val KEYSET_ALIAS = "vega_vpn_master_key_v1"
        private const val MASTER_KEY_URI = "android-keystore://$KEYSET_ALIAS"
        private const val DB_KEY_FILE = "vega_db_passphrase.tink"
        private val DB_KEY_AAD = "vega-sqlcipher-db-v1".toByteArray(StandardCharsets.UTF_8)
    }
}

/**
 * Pure JVM AEAD helper used for .vegabak passphrase-encrypted backup archives
 * and deterministic JVM unit testing without Android Keystore.
 */
object VegaBackupCrypto {
    private val MAGIC = byteArrayOf('V'.code.toByte(), 'E'.code.toByte(), 'G'.code.toByte(), 'A'.code.toByte(), 0x01)
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun encryptBackup(plaintext: ByteArray, passphrase: CharArray): ByteArray {
        require(passphrase.size >= 8) { "Backup passphrase must be at least 8 characters" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also(rng::nextBytes)
        val iv = ByteArray(IV_LEN).also(rng::nextBytes)
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        val body = cipher.doFinal(plaintext)
        return ByteArray(MAGIC.size + SALT_LEN + IV_LEN + body.size).apply {
            System.arraycopy(MAGIC, 0, this, 0, MAGIC.size)
            System.arraycopy(salt, 0, this, MAGIC.size, SALT_LEN)
            System.arraycopy(iv, 0, this, MAGIC.size + SALT_LEN, IV_LEN)
            System.arraycopy(body, 0, this, MAGIC.size + SALT_LEN + IV_LEN, body.size)
        }
    }

    fun decryptBackup(envelope: ByteArray, passphrase: CharArray): ByteArray {
        val headerLen = MAGIC.size + SALT_LEN + IV_LEN
        require(envelope.size > headerLen + 16) { "Backup archive is truncated or corrupt" }
        for (i in MAGIC.indices) {
            require(envelope[i] == MAGIC[i]) { "Not a valid VEGA encrypted backup (.vegabak)" }
        }
        val salt = envelope.copyOfRange(MAGIC.size, MAGIC.size + SALT_LEN)
        val iv = envelope.copyOfRange(MAGIC.size + SALT_LEN, headerLen)
        val body = envelope.copyOfRange(headerLen, envelope.size)
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        return cipher.doFinal(body)
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }
}

/**
 * Encrypts/decrypts Credential Vault payloads and raw config blobs with Tink AAD binding.
 */
@Singleton
class VaultPayloadCodec @Inject constructor(
    private val cipher: VegaCipher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    suspend fun sealConfig(payloadId: String, rawConfig: String): ByteArray = withContext(Dispatchers.Default) {
        cipher.encrypt(
            rawConfig.toByteArray(StandardCharsets.UTF_8),
            "cfg:$payloadId".toByteArray(StandardCharsets.UTF_8),
        )
    }

    suspend fun openConfig(payloadId: String, sealed: ByteArray): String = withContext(Dispatchers.Default) {
        val plain = cipher.decrypt(sealed, "cfg:$payloadId".toByteArray(StandardCharsets.UTF_8))
        String(plain, StandardCharsets.UTF_8)
    }

    suspend fun sealUrl(id: String, url: String): ByteArray = withContext(Dispatchers.Default) {
        cipher.encrypt(
            url.toByteArray(StandardCharsets.UTF_8),
            "sub:$id".toByteArray(StandardCharsets.UTF_8),
        )
    }

    suspend fun openUrl(id: String, sealed: ByteArray): String = withContext(Dispatchers.Default) {
        val plain = cipher.decrypt(sealed, "sub:$id".toByteArray(StandardCharsets.UTF_8))
        String(plain, StandardCharsets.UTF_8)
    }

    suspend fun sealCredential(profileId: String, creds: ResolvedCredentials): ByteArray = withContext(Dispatchers.Default) {
        val map = buildMap {
            creds.username?.let { put("u", it) }
            creds.password?.let { put("p", it) }
            creds.clientCertPem?.let { put("c", it) }
            creds.clientKeyPem?.let { put("k", it) }
            creds.keyPassphrase?.let { put("kp", it) }
            creds.oauthToken?.let { put("o", it) }
            creds.extraFields.forEach { (k, v) -> put("x:$k", v) }
        }
        val encoded = json.encodeToString(map)
        cipher.encrypt(
            encoded.toByteArray(StandardCharsets.UTF_8),
            "cred:$profileId".toByteArray(StandardCharsets.UTF_8),
        )
    }

    suspend fun openCredential(profileId: String, sealed: ByteArray): ResolvedCredentials = withContext(Dispatchers.Default) {
        val plain = cipher.decrypt(sealed, "cred:$profileId".toByteArray(StandardCharsets.UTF_8))
        val map = json.decodeFromString<Map<String, String>>(String(plain, StandardCharsets.UTF_8))
        val extras = map.entries
            .filter { it.key.startsWith("x:") }
            .associate { it.key.removePrefix("x:") to it.value }
        ResolvedCredentials(
            profileId = profileId,
            username = map["u"],
            password = map["p"],
            clientCertPem = map["c"],
            clientKeyPem = map["k"],
            keyPassphrase = map["kp"],
            oauthToken = map["o"],
            extraFields = extras,
        )
    }
}
