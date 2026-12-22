package com.vegavpn.core.smartconnect

import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.CustomSmartProfileFilter
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProbeResult
import com.vegavpn.core.model.RankedCandidate
import com.vegavpn.core.model.ScoringWeights
import com.vegavpn.core.model.ServerVerificationState
import com.vegavpn.core.model.SmartConnectProfileType
import kotlin.math.exp

/**
 * Pure scoring, eligibility filtering, three-state verification ordering,
 * hysteresis, and exponential-backoff logic for the 7-stage Smart Connect engine.
 */
object SmartConnectScorer {
    const val MIN_DWELL_MS: Long = 60_000L
    const val HYSTERESIS_GAIN_RATIO: Float = 0.20f
    const val HYSTERESIS_REQUIRED_WINDOWS: Int = 2
    val BACKOFF_DELAYS_SEC: List<Int> = listOf(2, 4, 8, 16, 30)

    fun isEligible(
        profile: NormalizedServerProfile,
        profileType: SmartConnectProfileType,
        customFilter: CustomSmartProfileFilter? = null,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!profile.isEnabled) return false
        if (profile.isMissingCredentials) return false
        val circuitUntil = profile.circuitBrokenUntilEpochMs
        if (circuitUntil != null && circuitUntil > nowEpochMs) return false

        // MTProto strictly excluded from all device-wide VPN profiles except Telegram
        if (profile.engineId == EngineId.MTPROTO && !profileType.includesMtProto) return false
        // Gaming requires full UDP and explicitly excludes Arman VPN (RESTRICTED_PORTS)
        if (profileType.excludesArman && profile.engineId == EngineId.ARMAN_VPN) return false
        if (profileType.requiresFullUdp && CapabilityFlag.FULL_UDP !in profile.capabilityFlags) return false
        if (profileType.requiresEncryptedSecurity && CapabilityFlag.PLAIN_TEXT_PROXY in profile.capabilityFlags) return false
        if (profileType.requiresEncryptedSecurity && profile.securityQuality < 0.7f) return false

        if (profileType == SmartConnectProfileType.CUSTOM && customFilter != null) {
            if (profile.engineId !in customFilter.allowedEngines) return false
            if (customFilter.requiredTags.isNotEmpty() && !customFilter.requiredTags.any { it in profile.tags }) {
                return false
            }
        }
        return true
    }

    /**
     * Formula:
     * S = wL*norm(L) + wJ*norm(J) + wP*(1 - P_loss) + wT*norm(T) + wD*norm(D) + wR*R_hist + wSec*Q_sec
     * Applies a subtle trust bonus strictly for higher verified state (never fakes unmeasured metrics).
     */
    fun scoreCandidate(
        profile: NormalizedServerProfile,
        probe: ProbeResult,
        weights: ScoringWeights,
    ): Float {
        if (!probe.reachable) return 0f
        val w = weights.normalized()
        val normL = normalizeLatencyMs(probe.latencyMs ?: profile.lastLatencyMs)
        val normJ = normalizeJitterMs(probe.jitterMs ?: profile.lastJitterMs)
        val lossFrac = ((probe.lossPercent).coerceIn(0f, 100f)) / 100f
        val normP = (1f - lossFrac).coerceIn(0f, 1f)
        val normT = normalizeThroughputKbps(probe.throughputKbps ?: profile.lastThroughputKbps)
        val normD = normalizeDnsMs(probe.dnsMs ?: profile.lastDnsMs)
        val rHist = profile.reliabilityScore.coerceIn(0f, 1f)
        val qSec = profile.securityQuality.coerceIn(0f, 1f)

        val base = (w.wLatency * normL +
            w.wJitter * normJ +
            w.wPacketLoss * normP +
            w.wThroughput * normT +
            w.wDns * normD +
            w.wReliability * rHist +
            w.wSecurity * qSec).coerceIn(0f, 1f)

        val stateMultiplier = when (maxOf(probe.verificationState, profile.verificationState)) {
            ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED -> 1.0f
            ServerVerificationState.PROTOCOL_VALIDATED -> 0.96f
            ServerVerificationState.NETWORK_REACHABLE -> 0.90f
            ServerVerificationState.UNVERIFIED -> 0.75f
        }
        return (base * stateMultiplier).coerceIn(0f, 1f)
    }

    fun rank(
        candidates: List<Pair<NormalizedServerProfile, ProbeResult>>,
        profileType: SmartConnectProfileType,
        customFilter: CustomSmartProfileFilter? = null,
    ): List<RankedCandidate> {
        val weights = if (profileType == SmartConnectProfileType.CUSTOM && customFilter != null) {
            customFilter.weights
        } else {
            profileType.toWeights()
        }
        return candidates
            .filter { (p, probe) -> probe.reachable && isEligible(p, profileType, customFilter) }
            .map { (p, probe) ->
                val s = scoreCandidate(p, probe, weights)
                val latText = probe.latencyMs?.let { "${it}ms" } ?: "N/A"
                val jitText = probe.jitterMs?.let { "${it}ms" } ?: "N/A"
                val effectiveState = maxOf(probe.verificationState, p.verificationState)
                val reason = "$latText · jitter $jitText · ${effectiveState.label} · ${p.engineId.shortLabel}"
                RankedCandidate(p.copy(verificationState = effectiveState), probe, s, reason)
            }
            .sortedByDescending { it.score }
    }

    fun backoffDelaySeconds(attemptOneBased: Int): Int {
        val idx = (attemptOneBased - 1).coerceIn(0, BACKOFF_DELAYS_SEC.lastIndex)
        return BACKOFF_DELAYS_SEC[idx]
    }

    class HysteresisTracker(
        private val minDwellMs: Long = MIN_DWELL_MS,
        private val requiredGainRatio: Float = HYSTERESIS_GAIN_RATIO,
        private val requiredWindows: Int = HYSTERESIS_REQUIRED_WINDOWS,
    ) {
        private var consecutiveBetterWindows = 0

        fun reset() {
            consecutiveBetterWindows = 0
        }

        fun shouldSwitch(
            activeScore: Float,
            challengerScore: Float,
            connectedDurationMs: Long,
            activeIsHealthy: Boolean,
        ): Boolean {
            if (!activeIsHealthy) {
                consecutiveBetterWindows = 0
                return challengerScore > 0f
            }
            if (connectedDurationMs < minDwellMs) {
                consecutiveBetterWindows = 0
                return false
            }
            val threshold = activeScore * (1f + requiredGainRatio)
            return if (challengerScore >= threshold && activeScore > 0f) {
                consecutiveBetterWindows++
                if (consecutiveBetterWindows >= requiredWindows) {
                    consecutiveBetterWindows = 0
                    true
                } else {
                    false
                }
            } else {
                consecutiveBetterWindows = 0
                false
            }
        }
    }

    private fun normalizeLatencyMs(ms: Int?): Float =
        if (ms == null || ms <= 0) 0.5f else exp(-ms / 250.0).toFloat().coerceIn(0f, 1f)

    private fun normalizeJitterMs(ms: Int?): Float =
        if (ms == null || ms < 0) 0.6f else exp(-ms / 50.0).toFloat().coerceIn(0f, 1f)

    private fun normalizeDnsMs(ms: Int?): Float =
        if (ms == null || ms <= 0) 0.55f else exp(-ms / 150.0).toFloat().coerceIn(0f, 1f)

    private fun normalizeThroughputKbps(kbps: Int?): Float =
        if (kbps == null || kbps <= 0) 0.45f else (kbps / 50_000f).coerceIn(0f, 1f)
}
