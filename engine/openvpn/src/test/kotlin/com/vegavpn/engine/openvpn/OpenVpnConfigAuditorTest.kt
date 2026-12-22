package com.vegavpn.engine.openvpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenVpnConfigAuditorTest {
    @Test
    fun defaultsToNoCompressionAndAeadCiphers() {
        val base = "client\ndev tun\nremote vpn.example.com 1194\n"
        val out = OpenVpnConfigAuditor.applyRuntimeOptions(base, mobileMssfix = false, legacyCompression = false)
        assertTrue(out.contains("allow-compression no"))
        assertTrue(out.contains("data-ciphers AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305"))
        assertFalse(out.contains("mssfix"))
    }

    @Test
    fun enablesOptionalMssfixAndAsymCompression() {
        val base = "client\ndev tun\nremote vpn.example.com 1194\n"
        val out = OpenVpnConfigAuditor.applyRuntimeOptions(base, mobileMssfix = true, legacyCompression = true)
        assertTrue(out.contains("allow-compression asym"))
        assertTrue(out.contains("mssfix 1360"))
    }
}
