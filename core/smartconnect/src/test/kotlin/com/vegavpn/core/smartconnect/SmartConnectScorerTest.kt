package com.vegavpn.core.smartconnect

import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProbeResult
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.SecurityType
import com.vegavpn.core.model.SmartConnectProfileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartConnectScorerTest {
    private fun sampleServer(
        id: String,
        engine: EngineId,
        flags: Set<CapabilityFlag> = setOf(CapabilityFlag.FULL_TCP, CapabilityFlag.FULL_UDP, CapabilityFlag.TLS_ENCRYPTED),
        security: SecurityType = SecurityType.REALITY,
    ) = NormalizedServerProfile(
        id = id,
        canonicalHash = id,
        name = id,
        engineId = engine,
        protocol = ProtocolType.VLESS,
        security = security,
        host = "example.com",
        port = 443,
        capabilityFlags = flags,
        hasInlineSecrets = true,
    )

    @Test
    fun gamingExcludesArmanAndMtProto() {
        val arman = sampleServer("arman", EngineId.ARMAN_VPN, setOf(CapabilityFlag.FULL_TCP, CapabilityFlag.RESTRICTED_PORTS))
        val mtp = sampleServer("mtp", EngineId.MTPROTO, setOf(CapabilityFlag.APP_SPECIFIC_ONLY))
        val wg = sampleServer("wg", EngineId.WIREGUARD)
        assertFalse(SmartConnectScorer.isEligible(arman, SmartConnectProfileType.GAMING))
        assertFalse(SmartConnectScorer.isEligible(mtp, SmartConnectProfileType.GAMING))
        assertFalse(SmartConnectScorer.isEligible(mtp, SmartConnectProfileType.AUTO))
        assertTrue(SmartConnectScorer.isEligible(wg, SmartConnectProfileType.GAMING))
        assertTrue(SmartConnectScorer.isEligible(mtp, SmartConnectProfileType.TELEGRAM))
    }

    @Test
    fun privacyExcludesPlainTextProxy() {
        val plain = sampleServer(
            "plain",
            EngineId.SING_BOX,
            flags = setOf(CapabilityFlag.FULL_TCP, CapabilityFlag.PLAIN_TEXT_PROXY),
            security = SecurityType.NONE,
        )
        assertFalse(SmartConnectScorer.isEligible(plain, SmartConnectProfileType.PRIVACY))
    }

    @Test
    fun hysteresisRequiresDwellAndTwoConsecutiveWindows() {
        val tracker = SmartConnectScorer.HysteresisTracker()
        // Before 60s dwell -> never switch healthy
        assertFalse(tracker.shouldSwitch(0.6f, 0.95f, connectedDurationMs = 30_000L, activeIsHealthy = true))
        // After 60s dwell, window 1 with >20% gain -> still wait
        assertFalse(tracker.shouldSwitch(0.6f, 0.80f, connectedDurationMs = 65_000L, activeIsHealthy = true))
        // Window 2 with >20% gain -> switch!
        assertTrue(tracker.shouldSwitch(0.6f, 0.80f, connectedDurationMs = 70_000L, activeIsHealthy = true))
        // Unhealthy switches immediately
        assertTrue(tracker.shouldSwitch(0.2f, 0.5f, connectedDurationMs = 5_000L, activeIsHealthy = false))
    }

    @Test
    fun backoffMatchesSpec() {
        assertEquals(listOf(2, 4, 8, 16, 30), (1..5).map { SmartConnectScorer.backoffDelaySeconds(it) })
        assertEquals(30, SmartConnectScorer.backoffDelaySeconds(10))
    }

    @Test
    fun ranksLowerLatencyHigherForGaming() {
        val fast = sampleServer("fast", EngineId.WIREGUARD)
        val slow = sampleServer("slow", EngineId.OPENVPN3)
        val ranked = SmartConnectScorer.rank(
            listOf(
                slow to ProbeResult("slow", true, latencyMs = 240, jitterMs = 45, lossPercent = 5f),
                fast to ProbeResult("fast", true, latencyMs = 28, jitterMs = 3, lossPercent = 0f),
            ),
            SmartConnectProfileType.GAMING,
        )
        assertEquals("fast", ranked.first().profile.id)
    }

    @Test
    fun threeStateModelPrefersTunnelVerifiedOverNetworkReachable() {
        val reachable = sampleServer("r", EngineId.SING_BOX).copy(verificationState = com.vegavpn.core.model.ServerVerificationState.NETWORK_REACHABLE)
        val verified = sampleServer("v", EngineId.SING_BOX).copy(verificationState = com.vegavpn.core.model.ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED)
        val weights = SmartConnectProfileType.AUTO.toWeights()
        val sReach = SmartConnectScorer.scoreCandidate(
            reachable,
            ProbeResult("r", true, latencyMs = 45, jitterMs = 5, verificationState = com.vegavpn.core.model.ServerVerificationState.NETWORK_REACHABLE),
            weights,
        )
        val sVer = SmartConnectScorer.scoreCandidate(
            verified,
            ProbeResult("v", true, latencyMs = 45, jitterMs = 5, verificationState = com.vegavpn.core.model.ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED),
            weights,
        )
        assertTrue("TUNNEL_TRAFFIC_VERIFIED ($sVer) must outrank NETWORK_REACHABLE ($sReach)", sVer > sReach)
    }
}
