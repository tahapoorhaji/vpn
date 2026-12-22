package com.vegavpn.engine.tunbridge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TunBridgeConfigTest {
    @Test
    fun buildYamlConfig_lowRamCapsBuffersAndSessions() {
        val yaml = TunBridgeController.buildYamlConfig(
            TunBridgeController.BridgeConfig(
                socksPort = 10808,
                isLowRamDevice = true,
            ),
        )
        assertTrue(yaml.contains("mtu: 8500"))
        assertTrue(yaml.contains("port: 10808"))
        assertTrue(yaml.contains("task-stack-size: 28672"))
        assertTrue(yaml.contains("max-session-count: 1200"))
        assertTrue(yaml.contains("tcp-buffer-size: 8192"))
        assertTrue(yaml.contains("udp-read-write-timeout: 30000"))
        assertTrue(yaml.contains("udp: 'udp'"))

        val armanYaml = TunBridgeController.buildYamlConfig(
            TunBridgeController.BridgeConfig(
                socksPort = 10810,
                isLowRamDevice = false,
                enableUdpInTcp = true,
            ),
        )
        assertTrue(armanYaml.contains("task-stack-size: 86016"))
        assertTrue(armanYaml.contains("tcp-buffer-size: 65536"))
        assertTrue(armanYaml.contains("max-session-count: 4096"))
        assertTrue(armanYaml.contains("udp: 'tcp'"))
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
