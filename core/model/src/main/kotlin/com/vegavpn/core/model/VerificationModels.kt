package com.vegavpn.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Strict three-state truthfulness model for server probing & verification.
 * Never conflate transport reachability with verified tunnel traffic.
 */
@Serializable
enum class ServerVerificationState(val label: String) {
    UNVERIFIED("Unverified"),
    NETWORK_REACHABLE("Network Reachable"),
    PROTOCOL_VALIDATED("Protocol Validated"),
    TUNNEL_TRAFFIC_VERIFIED("Tunnel Traffic Verified"),
}

@Immutable
@Serializable
data class OfflineCrashRecord(
    val id: String,
    val timestampEpochMs: Long,
    val threadName: String,
    val exceptionType: String,
    val redactedMessage: String,
    val redactedStackTrace: String,
)
