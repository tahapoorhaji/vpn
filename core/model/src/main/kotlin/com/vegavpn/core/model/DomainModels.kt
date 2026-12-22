package com.vegavpn.core.model

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.Serializable

/**
 * Normalized metadata for a server or proxy configuration.
 * Raw config secrets are stored encrypted in SQLCipher + Tink Vault and NOT kept
 * in UI-facing list items.
 */
@Immutable
@Serializable
data class NormalizedServerProfile(
    val id: String,
    val canonicalHash: String,
    val name: String,
    val engineId: EngineId,
    val protocol: ProtocolType,
    val transport: TransportType = TransportType.NONE,
    val security: SecurityType = SecurityType.NONE,
    val host: String,
    val port: Int,
    val countryCode: String? = null,
    val sni: String? = null,
    val tags: List<String> = emptyList(),
    val subscriptionId: String? = null,
    val credentialProfileId: String? = null,
    val authRequirement: AuthRequirement = AuthRequirement.NONE,
    val capabilityFlags: Set<CapabilityFlag> = emptySet(),
    val isFavorite: Boolean = false,
    val isUserRenamed: Boolean = false,
    val isEnabled: Boolean = true,
    val customDns: String? = null,
    val mtu: Int? = null,
    val warnings: List<String> = emptyList(),
    val mtProtoSecretType: MtProtoSecretType? = null,
    val mtProtoDisplaySecret: String? = null,
    val lastLatencyMs: Int? = null,
    val lastJitterMs: Int? = null,
    val lastLossPercent: Float? = null,
    val lastThroughputKbps: Int? = null,
    val lastDnsMs: Int? = null,
    val reliabilityScore: Float = 0.7f,
    val lastTestedAtEpochMs: Long? = null,
    val lastConnectedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
    val consecutiveFailures: Int = 0,
    val circuitBrokenUntilEpochMs: Long? = null,
    val hasInlineSecrets: Boolean = false,
    val encryptedRawPayloadId: String? = null,
    val verificationState: ServerVerificationState = ServerVerificationState.UNVERIFIED,
    val preferredEngineOverride: EngineOverrideMode = EngineOverrideMode.AUTO,
    val favoriteOrder: Int = 0,
) {
    val isDeviceWideVpn: Boolean get() = engineId.isDeviceWideVpn
    val isMissingCredentials: Boolean
        get() = when (authRequirement) {
            AuthRequirement.NONE, AuthRequirement.OPTIONAL -> false
            AuthRequirement.REQUIRED_USER_PASS,
            AuthRequirement.REQUIRED_MOZILLA_ACCOUNT -> credentialProfileId.isNullOrBlank()
            AuthRequirement.REQUIRED_CERT_OR_KEY -> credentialProfileId.isNullOrBlank() && !hasInlineSecrets
        }

    val securityQuality: Float
        get() = when (security) {
            SecurityType.REALITY, SecurityType.ECH, SecurityType.XTLS_VISION -> 1.0f
            SecurityType.OPENVPN_TLS_CRYPT_V2 -> 0.98f
            SecurityType.OPENVPN_TLS_CRYPT, SecurityType.NOISE_AEAD -> 0.92f
            SecurityType.TLS, SecurityType.OPENVPN_TLS_AUTH, SecurityType.OPENVPN_CERT -> 0.85f
            SecurityType.NONE -> if (CapabilityFlag.PLAIN_TEXT_PROXY in capabilityFlags) 0.1f else 0.4f
        }
}

/**
 * Lightweight row model strictly for LazyColumn rendering (tested with 1,500+ servers).
 */
@Immutable
data class ServerListItem(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val engineId: EngineId,
    val protocolLabel: String,
    val transportLabel: String,
    val securityLabel: String,
    val countryCode: String?,
    val isFavorite: Boolean,
    val isActive: Boolean,
    val isMissingCredentials: Boolean,
    val isRestrictedPorts: Boolean,
    val lastLatencyMs: Int?,
    val reliabilityScore: Float,
    val warningCount: Int,
    val tags: ImmutableList<String> = persistentListOf(),
    val verificationState: ServerVerificationState = ServerVerificationState.UNVERIFIED,
)

/**
 * Strictly isolated telemetry stream emitted separately from root DashboardUiState.
 * Sampled at 1,000ms on Dashboard (500ms on Statistics) so root recompositions remain 0.
 */
@Immutable
data class TrafficSnapshot(
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val sessionDurationSec: Long = 0L,
    val activeEngineId: EngineId? = null,
    val timestampEpochMs: Long = 0L,
) {
    companion object {
        val EMPTY = TrafficSnapshot()
    }
}

@Immutable
data class EngineRuntimeStatus(
    val engineId: EngineId,
    val state: Phase = Phase.STOPPED,
    val detail: String = "",
    val error: VegaError? = null,
    val localSocksPort: Int? = null,
) {
    enum class Phase {
        STOPPED,
        INITIALIZING,
        STARTING,
        CONNECTED,
        STOPPING,
        ERROR,
    }
}

@Immutable
sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object PreparingPermission : ConnectionState
    data class Probing(val profileName: String, val stage: String, val checked: Int, val total: Int) : ConnectionState
    data class Connecting(val serverId: String, val serverName: String, val engineId: EngineId) : ConnectionState
    data class VerifyingTraffic(val serverId: String, val serverName: String, val engineId: EngineId) : ConnectionState
    data class Connected(val session: ActiveSessionInfo) : ConnectionState
    data class Reconnecting(val attempt: Int, val maxAttempts: Int, val reason: String, val nextRetrySec: Int) : ConnectionState
    data class WaitingForNetwork(val serverName: String) : ConnectionState
    data class Disconnecting(val serverName: String) : ConnectionState
    data class Error(val error: VegaError) : ConnectionState
}

@Immutable
data class ActiveSessionInfo(
    val sessionId: String,
    val serverId: String,
    val serverName: String,
    val host: String,
    val port: Int,
    val engineId: EngineId,
    val protocol: ProtocolType,
    val security: SecurityType,
    val connectedAtEpochMs: Long,
    val smartConnectProfile: SmartConnectProfileType? = null,
    val verifiedLatencyMs: Int? = null,
    val killSwitchActive: Boolean = false,
    val ipv6Blocked: Boolean = true,
)

@Immutable
@Serializable
data class VegaError(
    val code: ErrorCode,
    val message: String,
    val technicalDetail: String? = null,
    val engineId: EngineId? = null,
    val recoverable: Boolean = true,
)

@Serializable
enum class ErrorCode {
    VPN_PERMISSION_DENIED,
    NETWORK_UNAVAILABLE,
    AUTH_FAILED,
    MISSING_CREDENTIALS,
    CONFIG_INVALID,
    ENGINE_INIT_FAILED,
    ENGINE_UNAVAILABLE,
    TUN_CREATE_FAILED,
    TUN_VERIFICATION_FAILED,
    TIMEOUT,
    QUOTA_EXCEEDED,
    UNSUPPORTED_OPTION,
    PORT_RESTRICTED,
    MTU_VIOLATION,
    UNKNOWN,
}

@Immutable
@Serializable
data class SubscriptionModel(
    val id: String,
    val name: String,
    val maskedUrl: String,
    val refreshIntervalHours: Int = 6,
    val wifiOnly: Boolean = true,
    val autoEnabled: Boolean = true,
    val lastUpdatedEpochMs: Long? = null,
    val lastHttpStatus: Int? = null,
    val lastLatencyMs: Int? = null,
    val lastError: String? = null,
    val serverCount: Int = 0,
    val uploadBytes: Long? = null,
    val downloadBytes: Long? = null,
    val totalQuotaBytes: Long? = null,
    val expiresAtEpochSec: Long? = null,
)

@Immutable
@Serializable
data class CredentialProfileMeta(
    val id: String,
    val label: String,
    val kind: CredentialKind,
    val engineHint: EngineId? = null,
    val usernameHint: String? = null,
    val assignedServerCount: Int = 0,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
    val expiresAtEpochMs: Long? = null,
    val isOrphaned: Boolean = false,
)

@Immutable
data class RawConfigPayload(
    val content: String,
    val sourceLabel: String = "manual",
    val formatHint: String? = null,
)

@Immutable
data class ResolvedCredentials(
    val profileId: String? = null,
    val username: String? = null,
    val password: String? = null,
    val clientCertPem: String? = null,
    val clientKeyPem: String? = null,
    val keyPassphrase: String? = null,
    val oauthToken: String? = null,
    val extraFields: Map<String, String> = emptyMap(),
) {
    override fun toString(): String = "ResolvedCredentials(profileId=$profileId, redacted=true)"
}

@Immutable
data class ValidationResult(
    val isValid: Boolean,
    val engineId: EngineId? = null,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val requiresCredentials: Boolean = false,
)

@Immutable
data class ProbeResult(
    val serverId: String,
    val reachable: Boolean,
    val latencyMs: Int? = null,
    val jitterMs: Int? = null,
    val lossPercent: Float = if (reachable) 0f else 100f,
    val dnsMs: Int? = null,
    val throughputKbps: Int? = null,
    val probeMethod: String = "tcp",
    val error: String? = null,
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val verificationState: ServerVerificationState =
        if (reachable) ServerVerificationState.NETWORK_REACHABLE else ServerVerificationState.UNVERIFIED,
)

@Immutable
@Serializable
data class ConnectionHistoryEntry(
    val id: Long = 0L,
    val serverId: String,
    val serverName: String,
    val engineId: EngineId,
    val protocol: ProtocolType,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long? = null,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val disconnectReason: String = "user",
    val averageLatencyMs: Int? = null,
)

@Immutable
@Serializable
data class ImportItemResult(
    val sourceLabel: String,
    val status: Status,
    val serverName: String? = null,
    val engineId: EngineId? = null,
    val protocol: ProtocolType? = null,
    val message: String,
    val warnings: List<String> = emptyList(),
) {
    enum class Status { IMPORTED, UPDATED, DUPLICATE, SKIPPED, FAILED }
}

@Immutable
@Serializable
data class ImportReport(
    val totalFound: Int,
    val importedCount: Int,
    val updatedCount: Int,
    val duplicateCount: Int,
    val failedCount: Int,
    val warningCount: Int,
    val items: List<ImportItemResult>,
    val durationMs: Long,
)
