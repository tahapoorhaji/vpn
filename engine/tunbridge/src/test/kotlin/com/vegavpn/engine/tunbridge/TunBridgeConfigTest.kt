package com.vegavpn.engine.tunbridge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunBridgeConfigTest {
    @Test
    fun buildYamlConfig_lowRamCapsBuffersAndSessions() {
        val yaml = TunBridgeController.buildYamlConfig(
            TunBridgeController.BridgeConfig(
                mtu = 1400,
                socksPort = 10808,
                isLowRamDevice = true,
            ),
        )
        assertTrue(yaml.contains("port: 10808"))
        assertTrue(yaml.contains("max-session-count: 256"))
        assertTrue(yaml.contains("tcp-buffer-size: 32768"))
        assertTrue(yaml.contains("udp: 'udp'"))
    }

    @Test
    fun buildYamlConfig_clampsMtuAndEscapesSecrets() {
        val yaml = TunBridgeController.buildYamlConfig(
            TunBridgeController.BridgeConfig(
                mtu = 900,
                socksPort = 10809,
                socksUsername = "u'1",
                socksPassword = "p'2",
                ipv6Address = null,
            ),
        )
        assertTrue(yaml.contains("mtu: 1280"))
        assertTrue(yaml.contains("username: 'u''1'"))
        assertTrue(yaml.contains("password: 'p''2'"))
        assertFalse(yaml.contains("ipv6:"))
    }
}
