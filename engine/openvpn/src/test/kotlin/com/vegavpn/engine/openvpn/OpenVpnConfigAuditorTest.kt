package com.vegavpn.engine.openvpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenVpnConfigAuditorTest {
    @Test
    fun flagsDeprecatedDirectivesAndAuthRequirement() {
        val ovpn = "client\nremote s.example.org 1194\ncomp-lzo\ncipher BF-CBC\nauth-user-pass\n"
        val res = OpenVpnConfigAuditor.audit(ovpn)
        assertTrue(res.isValid)
        assertTrue(res.requiresCredentials)
        assertEquals(2, res.warnings.size)
    }

    @Test
    fun rejectsMissingRemote() {
        assertFalse(OpenVpnConfigAuditor.audit("client\ndev tun\n").isValid)
    }
}
