package com.vegavpn.core.database

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "servers",
    indices = [
        Index(value = ["canonicalHash"], unique = true),
        Index(value = ["engineId"]),
        Index(value = ["subscriptionId"]),
        Index(value = ["isFavorite"]),
        Index(value = ["lastLatencyMs"]),
    ],
)
data class ServerEntity(
    @PrimaryKey val id: String,
    val canonicalHash: String,
    val name: String,
    val engineId: String,
    val protocol: String,
    val transport: String,
    val security: String,
    val host: String,
    val port: Int,
    val countryCode: String?,
    val sni: String?,
    val tagsCsv: String,
    val subscriptionId: String?,
    val credentialProfileId: String?,
    val authRequirement: String,
    val capabilityFlagsCsv: String,
    val isFavorite: Boolean,
    val isUserRenamed: Boolean,
    val isEnabled: Boolean,
    val customDns: String?,
    val mtu: Int?,
    val warningsJson: String,
    val mtProtoSecretType: String?,
    val mtProtoDisplaySecret: String?,
    val lastLatencyMs: Int?,
    val lastJitterMs: Int?,
    val lastLossPercent: Float?,
    val lastThroughputKbps: Int?,
    val lastDnsMs: Int?,
    val reliabilityScore: Float,
    val lastTestedAtEpochMs: Long?,
    val lastConnectedAtEpochMs: Long?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val consecutiveFailures: Int,
    val circuitBrokenUntilEpochMs: Long?,
    val hasInlineSecrets: Boolean,
    val encryptedRawPayload: ByteArray?,
    val verificationState: String = "UNVERIFIED",
    val preferredEngineOverride: String = "AUTO",
    val favoriteOrder: Int = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ServerEntity) return false
        return id == other.id &&
            updatedAtEpochMs == other.updatedAtEpochMs &&
            lastLatencyMs == other.lastLatencyMs &&
            verificationState == other.verificationState &&
            preferredEngineOverride == other.preferredEngineOverride &&
            favoriteOrder == other.favoriteOrder
    }

    override fun hashCode(): Int = 31 * id.hashCode() + updatedAtEpochMs.hashCode()
}

/**
 * Room FTS4 virtual index enabling sub-millisecond full-text search across 1,500+ imported servers.
 */
@Fts4(contentEntity = ServerEntity::class)
@Entity(tableName = "servers_fts")
data class ServerFtsEntity(
    val name: String,
    val host: String,
    val engineId: String,
    val protocol: String,
    val tagsCsv: String,
)

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val maskedUrl: String,
    val encryptedUrl: ByteArray,
    val refreshIntervalHours: Int,
    val wifiOnly: Boolean,
    val autoEnabled: Boolean,
    val lastUpdatedEpochMs: Long?,
    val lastHttpStatus: Int?,
    val lastLatencyMs: Int?,
    val lastError: String?,
    val serverCount: Int,
    val uploadBytes: Long?,
    val downloadBytes: Long?,
    val totalQuotaBytes: Long?,
    val expiresAtEpochSec: Long?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SubscriptionEntity) return false
        return id == other.id && lastUpdatedEpochMs == other.lastUpdatedEpochMs && serverCount == other.serverCount
    }

    override fun hashCode(): Int = id.hashCode()
}

@Entity(tableName = "credentials")
data class CredentialEntity(
    @PrimaryKey val id: String,
    val label: String,
    val kind: String,
    val engineHint: String?,
    val usernameHint: String?,
    val encryptedSecret: ByteArray,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val expiresAtEpochMs: Long?,
    val isOrphaned: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CredentialEntity) return false
        return id == other.id && updatedAtEpochMs == other.updatedAtEpochMs
    }

    override fun hashCode(): Int = id.hashCode()
}

@Entity(
    tableName = "connection_history",
    indices = [Index(value = ["startedAtEpochMs"])],
)
data class ConnectionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val serverId: String,
    val serverName: String,
    val engineId: String,
    val protocol: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long?,
    val rxBytes: Long,
    val txBytes: Long,
    val disconnectReason: String,
    val averageLatencyMs: Int?,
)
