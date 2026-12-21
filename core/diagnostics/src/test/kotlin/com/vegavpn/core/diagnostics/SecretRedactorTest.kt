package com.vegavpn.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactorTest {
    @Test
    fun redactsAllSensitivePatterns() {
        val raw = """
            vless://550e8400-e29b-41d4-a716-446655440000@example.com:443?pbk=SUPERSECRET&sid=abcd#Node1
            vmess://eyJhZGQiOiIxLjIuMy40IiwiaWQiOiJzZWNyZXQifQ==
            tg://proxy?server=1.2.3.4&port=443&secret=ee0123456789abcdef0123456789abcdef636c6f7564666c6172652e636f6d
            Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig
            PrivateKey = abcdefghijklmnopqrstuvwxyz1234567890+/=
            password=myRealPassword123
            -----BEGIN PRIVATE KEY-----
            MIIEvgIBADANBgkqhkiG9w0BAQEFAASCBKgwggSk
            -----END PRIVATE KEY-----
            https://sub.example.org/api/v1/my-secret-token-xyz?flag=1
        """.trimIndent()

        val scrubbed = SecretRedactor.redact(raw)
        assertFalse(scrubbed.contains("550e8400-e29b-41d4-a716-446655440000"))
        assertFalse(scrubbed.contains("SUPERSECRET"))
        assertFalse(scrubbed.contains("eyJhZGQiOiIxLjIuMy40"))
        assertFalse(scrubbed.contains("ee0123456789abcdef"))
        assertFalse(scrubbed.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(scrubbed.contains("abcdefghijklmnopqrstuvwxyz1234567890"))
        assertFalse(scrubbed.contains("myRealPassword123"))
        assertFalse(scrubbed.contains("MIIEvgIBADANBgkqhkiG9w0BAQEFAASCBKgwggSk"))
        assertFalse(scrubbed.contains("my-secret-token-xyz"))
        assertTrue(scrubbed.contains("[REDACTED_PRIVATE_KEY]"))
        assertTrue(scrubbed.contains("vless://[REDACTED]@example.com:443?[REDACTED]"))
    }

    @Test
    fun logBufferBoundsAndRedacts() {
        val buffer = VegaLogBuffer(maxEntries = 3)
        buffer.i("Auth", "password=alpha")
        buffer.i("Auth", "password=beta")
        buffer.i("Auth", "password=gamma")
        buffer.i("Auth", "password=delta")
        assertEquals(3, buffer.size())
        val text = buffer.exportRedactedText(mapOf("token" to "topsecret"))
        assertFalse(text.contains("alpha"))
        assertFalse(text.contains("delta"))
        assertFalse(text.contains("topsecret"))
        assertTrue(text.contains("[REDACTED]"))
    }
}
