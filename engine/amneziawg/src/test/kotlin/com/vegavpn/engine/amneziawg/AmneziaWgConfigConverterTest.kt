package com.vegavpn.engine.amneziawg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class AmneziaWgConfigConverterTest {
    private val keyA = Base64.getEncoder().encodeToString(ByteArray(32) { 1 })
    private val keyB = Base64.getEncoder().encodeToString(ByteArray(32) { 2 })

    @Test
    fun convertsAwgParamsToUapi() {
        val conf = """
            [Interface]
            PrivateKey = $keyA
            Address = 10.8.0.2/32
            MTU = 1280
            Jc = 4
            Jmin = 40
            Jmax = 700
            S1 = 15
            S2 = 22
            H1 = 111
            H2 = 222
            H3 = 333
            H4 = 444
            DisableCookies = true
            [Peer]
            PublicKey = $keyB
            Endpoint = 5.6.7.8:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()
        assertTrue(AmneziaWgConfigConverter.hasAwgParameters(conf))
        val parsed = AmneziaWgConfigConverter.parse(conf)
        assertTrue(parsed.uapiSettings.contains("jc=4"))
        assertTrue(parsed.uapiSettings.contains("jmax=700"))
        assertTrue(parsed.uapiSettings.contains("disable_cookies=1"))
        assertEquals(1280, parsed.mtu)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsJmaxGreaterOrEqualMtu() {
        val conf = """
            [Interface]
            PrivateKey = $keyA
            MTU = 1280
            Jmax = 1280
            [Peer]
            PublicKey = $keyB
            Endpoint = 5.6.7.8:51820
        """.trimIndent()
        AmneziaWgConfigConverter.parse(conf)
    }

    @Test
    fun distinguishesFromStockWireGuard() {
        val stock = "[Interface]\nPrivateKey=$keyA\n[Peer]\nPublicKey=$keyB\nEndpoint=1.1.1.1:51820"
        assertFalse(AmneziaWgConfigConverter.hasAwgParameters(stock))
    }
}
