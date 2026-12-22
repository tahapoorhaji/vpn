package com.vegavpn.engine.amneziawg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class AmneziaWgConfigConverterTest {
    private fun key32(seed: Byte): String =
        Base64.getEncoder().encodeToString(ByteArray(32) { (seed + it).toByte() })

    @Test
    fun preservesAllAwgV3Parameters() {
        val conf = """
            [Interface]
            PrivateKey = ${key32(1)}
            Address = 10.8.0.2/32
            MTU = 1360
            Jc = 4
            Jmin = 40
            Jmax = 120
            S1 = 15
            S2 = 25
            S3 = 35
            S4 = 45
            H1 = 100-200
            H2 = 300-400
            H3 = 500-600
            H4 = 700-800
            I1 = <b 0xc0ffee>
            I5 = <r 8>
            DisableCookies = true
            RandomTrailers = true
            HeaderProtectionKey = ${key32(7)}

            [Peer]
            PublicKey = ${key32(2)}
            Endpoint = 1.2.3.4:51820
            AllowedIPs = 0.0.0.0/0
            PersistentKeepalive = 25
        """.trimIndent()
        val parsed = AmneziaWgConfigConverter.parse(conf)
        assertEquals(1360, parsed.mtu)
        assertTrue(parsed.uapiSettings.contains("s3=35"))
        assertTrue(parsed.uapiSettings.contains("s4=45"))
        assertTrue(parsed.uapiSettings.contains("i1=<b 0xc0ffee>"))
        assertTrue(parsed.uapiSettings.contains("i5=<r 8>"))
        assertTrue(parsed.uapiSettings.contains("disable_cookies=1"))
        assertTrue(parsed.uapiSettings.contains("random_trailers=1"))
        assertTrue(parsed.uapiSettings.contains("headerprotectionkey="))
        assertTrue(parsed.uapiSettings.contains("persistent_keepalive_interval=25"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsJmaxNotLessThanMtu() {
        val conf = """
            [Interface]
            PrivateKey = ${key32(1)}
            MTU = 1280
            Jmin = 40
            Jmax = 1280
            [Peer]
            PublicKey = ${key32(2)}
            Endpoint = 1.2.3.4:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()
        AmneziaWgConfigConverter.parse(conf)
    }

    @Test
    fun plainWireGuardDefaultsToMtu1420() {
        val conf = """
            [Interface]
            PrivateKey = ${key32(1)}
            [Peer]
            PublicKey = ${key32(2)}
            Endpoint = 1.2.3.4:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()
        val parsed = AmneziaWgConfigConverter.parse(conf)
        assertEquals(1420, parsed.mtu)
    }
}
