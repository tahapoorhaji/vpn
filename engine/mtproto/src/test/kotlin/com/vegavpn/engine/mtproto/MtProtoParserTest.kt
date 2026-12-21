package com.vegavpn.engine.mtproto

import com.vegavpn.core.model.MtProtoSecretType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class MtProtoParserTest {
    @Test
    fun parsesStandardSecret() {
        val secret = "0123456789abcdef0123456789abcdef"
        val res = MtProtoParser.parseUri("tg://proxy?server=proxy.example.com&port=443&secret=$secret")
        assertTrue(res.isSuccess)
        val p = res.getOrThrow()
        assertEquals(MtProtoSecretType.STANDARD, p.mtProtoSecretType)
        assertFalse(p.isDeviceWideVpn)
        assertEquals(443, p.port)
    }

    @Test
    fun parsesDdPaddedSecret() {
        val secret = "dd0123456789abcdef0123456789abcdef"
        val res = MtProtoParser.parseUri("https://t.me/proxy?server=1.2.3.4&port=8443&secret=$secret")
        assertTrue(res.isSuccess)
        assertEquals(MtProtoSecretType.PADDED_DD, res.getOrThrow().mtProtoSecretType)
    }

    @Test
    fun parsesEeFakeTlsSecretAndExtractsSni() {
        val domain = "cloudflare.com"
        val domainHex = domain.toByteArray().joinToString("") { "%02x".format(it) }
        val secret = "ee0123456789abcdef0123456789abcdef$domainHex"
        val res = MtProtoParser.parseUri("tg://proxy?server=5.6.7.8&port=443&secret=$secret")
        assertTrue(res.isSuccess)
        val p = res.getOrThrow()
        assertEquals(MtProtoSecretType.FAKE_TLS_EE, p.mtProtoSecretType)
        assertEquals("cloudflare.com", p.sni)
    }

    @Test
    fun rejectsMalformedSecretsAndPorts() {
        assertTrue(MtProtoParser.parseSecret("zzzz").isFailure)
        assertTrue(MtProtoParser.parseSecret("1234").isFailure)
        assertTrue(MtProtoParser.parseUri("tg://proxy?server=a.com&port=99999&secret=0123456789abcdef0123456789abcdef").isFailure)
    }

    @Test
    fun probesLocalLoopbackServer() = runTest {
        ServerSocket(0).use { ss ->
            val engine = MtProtoEngine()
            val secret = "0123456789abcdef0123456789abcdef"
            val profile = MtProtoParser.parseUri("tg://proxy?server=127.0.0.1&port=${ss.localPort}&secret=$secret").getOrThrow()
            val probe = engine.probeHealth(profile, null, 2000L)
            assertTrue(probe.reachable)
            assertTrue((probe.latencyMs ?: 9999) < 1000)
        }
    }
}
