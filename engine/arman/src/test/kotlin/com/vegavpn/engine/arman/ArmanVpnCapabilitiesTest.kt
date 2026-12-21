package com.vegavpn.engine.arman

import com.vegavpn.core.model.CapabilityFlag
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArmanVpnCapabilitiesTest {
    @Test
    fun marksRestrictedPortsAndExcludesFullUdp() {
        val caps = ArmanVpnEngine().capabilities
        assertTrue(caps.has(CapabilityFlag.RESTRICTED_PORTS))
        assertTrue(caps.has(CapabilityFlag.ACCOUNT_BASED))
        assertFalse(caps.supportsFullUdp)
        assertFalse(22 in caps.allowedTcpPorts)
        assertTrue(443 in caps.allowedTcpPorts)
    }
}
