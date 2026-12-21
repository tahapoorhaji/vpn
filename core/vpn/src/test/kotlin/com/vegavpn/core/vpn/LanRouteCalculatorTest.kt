package com.vegavpn.core.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanRouteCalculatorTest {
    @Test
    fun excludesPrivateLanAddresses() {
        val cidrs = LanRouteCalculator.publicInternetCidrsExcludingLan()
        assertTrue(cidrs.isNotEmpty())
        assertFalse(cidrs.any { it.first.startsWith("192.168.") })
        assertFalse(cidrs.any { it.first == "10.0.0.0" && it.second == 8 })
        assertFalse(cidrs.any { it.first == "127.0.0.0" && it.second == 8 })
        assertEquals("0.0.0.0", cidrs.first().first)
        assertTrue(ConnectionOrchestrator.formatRate(2_097_152L).contains("MB/s"))
    }
}
