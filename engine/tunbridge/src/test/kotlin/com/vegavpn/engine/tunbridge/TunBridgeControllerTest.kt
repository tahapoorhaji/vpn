package com.vegavpn.engine.tunbridge

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TunBridgeControllerTest {
    @Test
    fun xrayUsesNativeUdpAndStandardBuffers() {
        val yaml = TunBridgeController.buildYamlConfig(
            TunBridgeController.BridgeConfig(
                mtu = 8500,
                socksPort = 10808,
                socksUsername = "u1",
                socksPassword = "p1",
                isLowRamDevice = false,
                enableUdpInTcp = false,
            ),
        )
        assertTrue(yaml.contains("udp: 'udp'"))
        assertTrue(yaml.contains("mtu: 8500"))
        assertTrue(yaml.contains("tcp-buffer-size: 65536"))
        assertTrue(yaml.contains("task-stack-size: 86016"))
        assertTrue(yaml.contains("max-session-count: 4096"))
        assertTrue(yaml.contains("connect-timeout: 10000"))
        assertTrue(yaml.contains("tcp-read-write-timeout: 300000"))
        assertTrue(yaml.contains("udp-read-write-timeout: 30000"))
        assertTrue(yaml.contains("udp-new-timeout: 10000"))
        assertTrue(yaml.contains("udp-copy-buffer-nums: 10"))
        assertTrue(yaml.contains("username: 'u1'"))
        assertTrue(yaml.contains("password: 'p1'"))
    }

    @Test
    fun armanUsesUdpInTcpAndLowRamBuffers() {
        val yaml = TunBridgeController.buildYamlConfig(
            TunBridgeController.BridgeConfig(
                mtu = 8500,
                socksPort = 10809,
                isLowRamDevice = true,
                enableUdpInTcp = true,
            ),
        )
        assertTrue(yaml.contains("udp: 'tcp'"))
        assertTrue(yaml.contains("tcp-buffer-size: 8192"))
        assertTrue(yaml.contains("task-stack-size: 28672"))
        assertTrue(yaml.contains("max-session-count: 1200"))
    }

    @Test
    fun sessionCredentialsAreUnique() {
        val a = TunBridgeController.generateSessionCredentials()
        val b = TunBridgeController.generateSessionCredentials()
        assertNotEquals(a.username, b.username)
        assertNotEquals(a.password, b.password)
    }
}
