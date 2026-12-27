package com.vegavpn.core.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VegaVpnServiceSanitizerTest {
    @Test
    fun sanitizeNumericIp_acceptsValidAndRejectsUrlsHostnames() {
        assertEquals("1.1.1.1", VegaVpnAddressSanitizer.sanitizeNumericIp("1.1.1.1"))
        assertEquals("1.1.1.1", VegaVpnAddressSanitizer.sanitizeNumericIp(" 1.1.1.1:53 "))
        assertEquals("2606:4700:4700::1111", VegaVpnAddressSanitizer.sanitizeNumericIp("[2606:4700:4700::1111]:53"))
        assertEquals("2606:4700:4700::1111", VegaVpnAddressSanitizer.sanitizeNumericIp("2606:4700:4700::1111"))

        assertNull(VegaVpnAddressSanitizer.sanitizeNumericIp("https://1.1.1.1/dns-query"))
        assertNull(VegaVpnAddressSanitizer.sanitizeNumericIp("tls://dns.google"))
        assertNull(VegaVpnAddressSanitizer.sanitizeNumericIp("dns.google"))
        assertNull(VegaVpnAddressSanitizer.sanitizeNumericIp("172.19.0.1/30"))
        assertNull(VegaVpnAddressSanitizer.sanitizeNumericIp(""))
        assertNull(VegaVpnAddressSanitizer.sanitizeNumericIp("999.1.1.1"))
    }

    @Test
    fun parseCidr_stripsSuffixAndMasksHostBitsForRoutes() {
        assertEquals("172.19.0.1" to 30, VegaVpnAddressSanitizer.parseCidr("172.19.0.1/30"))
        assertEquals("10.5.0.0" to 24, VegaVpnAddressSanitizer.parseCidr("10.5.0.1/24", maskHostBits = true))
        assertEquals("10.10.10.2" to 30, VegaVpnAddressSanitizer.parseCidr("10.10.10.2", defaultPrefix = 30))
        assertNull(VegaVpnAddressSanitizer.parseCidr("10.0.0.1/33"))
        assertNull(VegaVpnAddressSanitizer.parseCidr("example.com/24"))
    }

    @Test
    fun routeAndAddressGuards_blockLoopbackAndMulticast() {
        assertFalse(VegaVpnAddressSanitizer.isAllowedRoutePrefix("127.0.0.0", 8))
        assertFalse(VegaVpnAddressSanitizer.isAllowedRoutePrefix("127.0.0.1", 32))
        assertFalse(VegaVpnAddressSanitizer.isAllowedRoutePrefix("::1", 128))
        assertFalse(VegaVpnAddressSanitizer.isAllowedRoutePrefix("224.0.0.0", 4))
        assertTrue(VegaVpnAddressSanitizer.isAllowedRoutePrefix("0.0.0.0", 0))
        assertTrue(VegaVpnAddressSanitizer.isAllowedRoutePrefix("10.0.0.0", 8))
        assertTrue(VegaVpnAddressSanitizer.isAllowedRoutePrefix("192.168.0.0", 16))
        assertTrue(VegaVpnAddressSanitizer.isAllowedRoutePrefix("172.16.0.0", 12))

        // Every entry in LanRouteCalculator.lanExclusions must pass Android 13+ excludeRoute validation
        assertTrue(LanRouteCalculator.lanExclusions.isNotEmpty())
        LanRouteCalculator.lanExclusions.forEach { (ip, prefix) ->
            assertTrue("Forbidden lanExclusion: $ip/$prefix", VegaVpnAddressSanitizer.isAllowedRoutePrefix(ip, prefix))
        }

        assertFalse(VegaVpnAddressSanitizer.isAllowedInterfaceAddress("127.0.0.1", 32))
        assertFalse(VegaVpnAddressSanitizer.isAllowedInterfaceAddress("0.0.0.0", 0))
        assertTrue(VegaVpnAddressSanitizer.isAllowedInterfaceAddress("172.19.0.1", 30))
        assertTrue(VegaVpnAddressSanitizer.isAllowedInterfaceAddress("10.10.10.2", 30))
    }

    @Test
    fun sanitizeDnsServers_filtersInvalidAndFallsBackSafely() {
        val cleaned = VegaVpnAddressSanitizer.sanitizeDnsServers(
            listOf("https://1.1.1.1/dns-query", "dns.google", "127.0.0.1", "1.1.1.1:53", "9.9.9.9"),
        )
        assertEquals(listOf("1.1.1.1", "9.9.9.9"), cleaned)

        val fallback = VegaVpnAddressSanitizer.sanitizeDnsServers(
            listOf("https://cloudflare-dns.com/dns-query", "", "127.0.0.1"),
        )
        assertEquals(listOf("1.1.1.1", "8.8.8.8"), fallback)
    }
}
