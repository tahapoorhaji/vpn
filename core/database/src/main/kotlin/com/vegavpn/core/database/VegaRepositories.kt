package com.vegavpn.core.database

import com.vegavpn.core.crypto.VaultPayloadCodec
import com.vegavpn.core.model.AuthRequirement
import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.ConnectionHistoryEntry
import com.vegavpn.core.model.CredentialKind
import com.vegavpn.core.model.CredentialProfileMeta
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.MtProtoSecretType
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.SecurityType
import com.vegavpn.core.model.SubscriptionModel
import com.vegavpn.core.model.TransportType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val dbJson = Json { ignoreUnknownKeys = true }

fun ServerEntity.toDomain(): NormalizedServerProfile = NormalizedServerProfile(
    id = id,
    canonicalHash = canonicalHash,
    name = name,
    engineId = runCatching { EngineId.valueOf(engineId) }.getOrDefault(EngineId.SING_BOX),
    protocol = runCatching { ProtocolType.valueOf(protocol) }.getOrDefault(ProtocolType.UNKNOWN),
    transport = runCatching { TransportType.valueOf(transport) }.getOrDefault(TransportType.NONE),
    security = runCatching { SecurityType.valueOf(security) }.getOrDefault(SecurityType.NONE),
    host = host,
    port = port,
    countryCode = countryCode,
    sni = sni,
    tags = tagsCsv.split(',').filter { it.isNotBlank() },
    subscriptionId = subscriptionId,
    credentialProfileId = credentialProfileId,
    authRequirement = runCatching { AuthRequirement.valueOf(authRequirement) }.getOrDefault(AuthRequirement.NONE),
    capabilityFlags = capabilityFlagsCsv.split(',').mapNotNull {
        runCatching { CapabilityFlag.valueOf(it) }.getOrNull()
    }.toSet(),
    isFavorite = isFavorite,
    isUserRenamed = isUserRenamed,
    isEnabled = isEnabled,
    customDns = customDns,
    mtu = mtu,
    warnings = runCatching { dbJson.decodeFromString<List<String>>(warningsJson) }.getOrDefault(emptyList()),
    mtProtoSecretType = mtProtoSecretType?.let { runCatching { MtProtoSecretType.valueOf(it) }.getOrNull() },
    mtProtoDisplaySecret = mtProtoDisplaySecret,
    lastLatencyMs = lastLatencyMs,
    lastJitterMs = lastJitterMs,
    lastLossPercent = lastLossPercent,
    lastThroughputKbps = lastThroughputKbps,
    lastDnsMs = lastDnsMs,
    reliabilityScore = reliabilityScore,
    lastTestedAtEpochMs = lastTestedAtEpochMs,
    lastConnectedAtEpochMs = lastConnectedAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    consecutiveFailures = consecutiveFailures,
    circuitBrokenUntilEpochMs = circuitBrokenUntilEpochMs,
    hasInlineSecrets = hasInlineSecrets,
    encryptedRawPayloadId = id,
    verificationState = runCatching {
        com.vegavpn.core.model.ServerVerificationState.valueOf(verificationState)
    }.getOrDefault(com.vegavpn.core.model.ServerVerificationState.UNVERIFIED),
    preferredEngineOverride = runCatching {
        com.vegavpn.core.model.EngineOverrideMode.valueOf(preferredEngineOverride)
    }.getOrDefault(com.vegavpn.core.model.EngineOverrideMode.AUTO),
    favoriteOrder = favoriteOrder,
)

fun NormalizedServerProfile.toEntity(encryptedRawPayload: ByteArray?): ServerEntity = ServerEntity(
    id = id,
    canonicalHash = canonicalHash,
    name = name,
    engineId = engineId.name,
    protocol = protocol.name,
    transport = transport.name,
    security = security.name,
    host = host,
    port = port,
    countryCode = countryCode,
    sni = sni,
    tagsCsv = tags.joinToString(","),
    subscriptionId = subscriptionId,
    credentialProfileId = credentialProfileId,
    authRequirement = authRequirement.name,
    capabilityFlagsCsv = capabilityFlags.joinToString(",") { it.name },
    isFavorite = isFavorite,
    isUserRenamed = isUserRenamed,
    isEnabled = isEnabled,
    customDns = customDns,
    mtu = mtu,
    warningsJson = dbJson.encodeToString(warnings),
    mtProtoSecretType = mtProtoSecretType?.name,
    mtProtoDisplaySecret = mtProtoDisplaySecret,
    lastLatencyMs = lastLatencyMs,
    lastJitterMs = lastJitterMs,
    lastLossPercent = lastLossPercent,
    lastThroughputKbps = lastThroughputKbps,
    lastDnsMs = lastDnsMs,
    reliabilityScore = reliabilityScore,
    lastTestedAtEpochMs = lastTestedAtEpochMs,
    lastConnectedAtEpochMs = lastConnectedAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    consecutiveFailures = consecutiveFailures,
    circuitBrokenUntilEpochMs = circuitBrokenUntilEpochMs,
    hasInlineSecrets = hasInlineSecrets,
    encryptedRawPayload = encryptedRawPayload,
    verificationState = verificationState.name,
    preferredEngineOverride = preferredEngineOverride.name,
    favoriteOrder = favoriteOrder,
)

fun SubscriptionEntity.toDomain(): SubscriptionModel = SubscriptionModel(
    id = id,
    name = name,
    maskedUrl = maskedUrl,
    refreshIntervalHours = refreshIntervalHours,
    wifiOnly = wifiOnly,
    autoEnabled = autoEnabled,
    lastUpdatedEpochMs = lastUpdatedEpochMs,
    lastHttpStatus = lastHttpStatus,
    lastLatencyMs = lastLatencyMs,
    lastError = lastError,
    serverCount = serverCount,
    uploadBytes = uploadBytes,
    downloadBytes = downloadBytes,
    totalQuotaBytes = totalQuotaBytes,
    expiresAtEpochSec = expiresAtEpochSec,
)

fun ConnectionHistoryEntity.toDomain(): ConnectionHistoryEntry = ConnectionHistoryEntry(
    id = id,
    serverId = serverId,
    serverName = serverName,
    engineId = runCatching { EngineId.valueOf(engineId) }.getOrDefault(EngineId.SING_BOX),
    protocol = runCatching { ProtocolType.valueOf(protocol) }.getOrDefault(ProtocolType.UNKNOWN),
    startedAtEpochMs = startedAtEpochMs,
    endedAtEpochMs = endedAtEpochMs,
    rxBytes = rxBytes,
    txBytes = txBytes,
    disconnectReason = disconnectReason,
    averageLatencyMs = averageLatencyMs,
)

@Singleton
class VegaRepositories @Inject constructor(
    private val serverDao: ServerDao,
    private val subscriptionDao: SubscriptionDao,
    private val credentialDao: CredentialDao,
    private val historyDao: ConnectionHistoryDao,
    private val codec: VaultPayloadCodec,
) {
    fun observeAllServers(): Flow<List<NormalizedServerProfile>> =
        serverDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeVpnServers(): Flow<List<NormalizedServerProfile>> =
        serverDao.observeDeviceWideVpnServers().map { list -> list.map { it.toDomain() } }

    fun searchVpnServersFts(rawQuery: String): Flow<List<NormalizedServerProfile>> {
        val tokens = rawQuery.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            .map { tok -> tok.replace(Regex("[^\\p{L}\\p{N}._-]"), "") }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return observeVpnServers()
        val ftsQuery = tokens.joinToString(" ") { "$it*" }
        return serverDao.searchVpnServersFts(ftsQuery).map { list -> list.map { it.toDomain() } }
    }

    suspend fun setVerificationState(serverId: String, state: com.vegavpn.core.model.ServerVerificationState) =
        serverDao.updateVerificationState(serverId, state.name, System.currentTimeMillis())

    fun observeMtProtoProxies(): Flow<List<NormalizedServerProfile>> =
        serverDao.observeMtProtoProxies().map { list -> list.map { it.toDomain() } }

    fun observeRecentVerified(limit: Int = 3): Flow<List<NormalizedServerProfile>> =
        serverDao.observeRecentVerified(limit).map { list -> list.map { it.toDomain() } }

    fun observeServerCount(): Flow<Int> = serverDao.observeTotalCount()

    suspend fun getServer(id: String): NormalizedServerProfile? = serverDao.getById(id)?.toDomain()

    suspend fun getServerRawConfig(id: String): String? {
        val entity = serverDao.getById(id) ?: return null
        val sealed = entity.encryptedRawPayload ?: return null
        return codec.openConfig(id, sealed)
    }

    suspend fun saveServer(profile: NormalizedServerProfile, rawConfig: String) {
        val sealed = codec.sealConfig(profile.id, rawConfig)
        serverDao.upsert(profile.toEntity(sealed))
    }

    suspend fun getByCanonicalHash(hash: String): NormalizedServerProfile? =
        serverDao.getByCanonicalHash(hash)?.toDomain()

    suspend fun getEligibleVpnServers(): List<NormalizedServerProfile> =
        serverDao.getEligibleVpnServers().map { it.toDomain() }

    suspend fun setFavorite(id: String, favorite: Boolean) =
        serverDao.setFavorite(id, favorite, System.currentTimeMillis())

    suspend fun renameServer(id: String, newName: String) =
        serverDao.rename(id, newName.trim(), System.currentTimeMillis())

    suspend fun assignCredential(serverId: String, credentialId: String?) =
        serverDao.assignCredential(serverId, credentialId, System.currentTimeMillis())

    suspend fun updateServerOverrides(serverId: String, dns: String?, mtu: Int?) =
        serverDao.updateServerOverrides(serverId, dns?.ifBlank { null }, mtu, System.currentTimeMillis())

    suspend fun updatePreferredEngineOverride(serverId: String, mode: com.vegavpn.core.model.EngineOverrideMode) =
        serverDao.updatePreferredEngineOverride(serverId, mode.name, System.currentTimeMillis())

    suspend fun reorderFavorites(orderedIds: List<String>) {
        val now = System.currentTimeMillis()
        orderedIds.forEachIndexed { index, id ->
            serverDao.updateFavoriteOrder(id, index, now)
        }
    }

    suspend fun deleteServer(id: String) = serverDao.deleteById(id)

    suspend fun recordProbeResult(
        serverId: String,
        latencyMs: Int?,
        jitterMs: Int?,
        lossPercent: Float?,
        dnsMs: Int?,
        throughputKbps: Int?,
        reliability: Float,
        consecutiveFailures: Int,
        circuitBrokenUntilEpochMs: Long?,
    ) = serverDao.updateProbeMetrics(
        id = serverId,
        latencyMs = latencyMs,
        jitterMs = jitterMs,
        lossPercent = lossPercent,
        dnsMs = dnsMs,
        throughputKbps = throughputKbps,
        reliability = reliability,
        testedAt = System.currentTimeMillis(),
        failures = consecutiveFailures,
        circuitUntil = circuitBrokenUntilEpochMs,
    )

    suspend fun markConnected(serverId: String) =
        serverDao.markConnected(serverId, System.currentTimeMillis())

    // Subscriptions
    fun observeSubscriptions(): Flow<List<SubscriptionModel>> =
        subscriptionDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getSubscription(id: String): SubscriptionModel? =
        subscriptionDao.getById(id)?.toDomain()

    suspend fun getSubscriptionUrl(id: String): String? {
        val ent = subscriptionDao.getById(id) ?: return null
        return codec.openUrl(id, ent.encryptedUrl)
    }

    suspend fun saveSubscription(model: SubscriptionModel, rawUrl: String) {
        val sealed = codec.sealUrl(model.id, rawUrl)
        subscriptionDao.upsert(
            SubscriptionEntity(
                id = model.id,
                name = model.name,
                maskedUrl = model.maskedUrl,
                encryptedUrl = sealed,
                refreshIntervalHours = model.refreshIntervalHours,
                wifiOnly = model.wifiOnly,
                autoEnabled = model.autoEnabled,
                lastUpdatedEpochMs = model.lastUpdatedEpochMs,
                lastHttpStatus = model.lastHttpStatus,
                lastLatencyMs = model.lastLatencyMs,
                lastError = model.lastError,
                serverCount = model.serverCount,
                uploadBytes = model.uploadBytes,
                downloadBytes = model.downloadBytes,
                totalQuotaBytes = model.totalQuotaBytes,
                expiresAtEpochSec = model.expiresAtEpochSec,
            ),
        )
    }

    suspend fun deleteSubscription(id: String, deleteServers: Boolean) {
        if (deleteServers) {
            serverDao.deleteBySubscription(id)
        }
        subscriptionDao.deleteById(id)
    }

    suspend fun getServersBySubscription(subscriptionId: String): List<NormalizedServerProfile> =
        serverDao.getBySubscription(subscriptionId).map { it.toDomain() }

    // Credential Vault
    fun observeCredentials(): Flow<List<CredentialProfileMeta>> =
        credentialDao.observeAll().map { list ->
            list.map {
                CredentialProfileMeta(
                    id = it.id,
                    label = it.label,
                    kind = runCatching { CredentialKind.valueOf(it.kind) }.getOrDefault(CredentialKind.USERNAME_PASSWORD),
                    engineHint = it.engineHint?.let { e -> runCatching { EngineId.valueOf(e) }.getOrNull() },
                    usernameHint = it.usernameHint,
                    assignedServerCount = serverDao.countByCredential(it.id),
                    createdAtEpochMs = it.createdAtEpochMs,
                    updatedAtEpochMs = it.updatedAtEpochMs,
                    expiresAtEpochMs = it.expiresAtEpochMs,
                    isOrphaned = it.isOrphaned,
                )
            }
        }

    suspend fun saveCredential(
        id: String,
        label: String,
        kind: CredentialKind,
        engineHint: EngineId?,
        credentials: ResolvedCredentials,
        expiresAtEpochMs: Long? = null,
    ) {
        val now = System.currentTimeMillis()
        val existing = credentialDao.getById(id)
        val sealed = codec.sealCredential(id, credentials)
        credentialDao.upsert(
            CredentialEntity(
                id = id,
                label = label.trim(),
                kind = kind.name,
                engineHint = engineHint?.name,
                usernameHint = credentials.username?.take(4)?.let { "$it***" },
                encryptedSecret = sealed,
                createdAtEpochMs = existing?.createdAtEpochMs ?: now,
                updatedAtEpochMs = now,
                expiresAtEpochMs = expiresAtEpochMs,
                isOrphaned = false,
            ),
        )
    }

    suspend fun resolveCredential(id: String): ResolvedCredentials? {
        val ent = credentialDao.getById(id) ?: return null
        return codec.openCredential(id, ent.encryptedSecret)
    }

    suspend fun deleteCredential(id: String) {
        serverDao.clearCredentialAssignments(id, System.currentTimeMillis())
        credentialDao.deleteById(id)
    }

    // History
    fun observeHistory(limit: Int = 100): Flow<List<ConnectionHistoryEntry>> =
        historyDao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    fun observeTotalRxSince(sinceEpochMs: Long): Flow<Long> = historyDao.observeTotalRxSince(sinceEpochMs)
    fun observeTotalTxSince(sinceEpochMs: Long): Flow<Long> = historyDao.observeTotalTxSince(sinceEpochMs)

    suspend fun startHistorySession(
        serverId: String,
        serverName: String,
        engineId: EngineId,
        protocol: ProtocolType,
    ): Long = historyDao.insert(
        ConnectionHistoryEntity(
            serverId = serverId,
            serverName = serverName,
            engineId = engineId.name,
            protocol = protocol.name,
            startedAtEpochMs = System.currentTimeMillis(),
            endedAtEpochMs = null,
            rxBytes = 0L,
            txBytes = 0L,
            disconnectReason = "active",
            averageLatencyMs = null,
        ),
    )

    suspend fun finishHistorySession(
        rowId: Long,
        rxBytes: Long,
        txBytes: Long,
        reason: String,
        avgLatencyMs: Int?,
    ) = historyDao.finishSession(rowId, System.currentTimeMillis(), rxBytes, txBytes, reason, avgLatencyMs)

    suspend fun clearHistory() = historyDao.clearAll()

    // Full snapshot export/restore for .vegabak
    suspend fun exportPlainSnapshotJson(): String {
        val servers = serverDao.getAllSnapshot().mapNotNull { ent ->
            val raw = ent.encryptedRawPayload?.let { codec.openConfig(ent.id, it) } ?: return@mapNotNull null
            ent.toDomain() to raw
        }
        val subs = subscriptionDao.getAllSnapshot().map { ent ->
            ent.toDomain() to codec.openUrl(ent.id, ent.encryptedUrl)
        }
        val creds = credentialDao.getAllSnapshot().map { ent ->
            CredentialBackupRecord(
                id = ent.id,
                label = ent.label,
                kind = ent.kind,
                engineHint = ent.engineHint,
                creds = codec.openCredential(ent.id, ent.encryptedSecret),
            )
        }
        return dbJson.encodeToString(
            VegaBackupPayload(
                version = 1,
                exportedAtEpochMs = System.currentTimeMillis(),
                servers = servers.map { ServerBackupRecord(it.first, it.second) },
                subscriptions = subs.map { SubscriptionBackupRecord(it.first, it.second) },
                credentials = creds,
            ),
        )
    }

    suspend fun restorePlainSnapshotJson(payloadJson: String): Int {
        val payload = dbJson.decodeFromString<VegaBackupPayload>(payloadJson)
        var restored = 0
        payload.credentials.forEach { rec ->
            saveCredential(
                id = rec.id,
                label = rec.label,
                kind = runCatching { CredentialKind.valueOf(rec.kind) }.getOrDefault(CredentialKind.USERNAME_PASSWORD),
                engineHint = rec.engineHint?.let { runCatching { EngineId.valueOf(it) }.getOrNull() },
                credentials = rec.creds,
            )
        }
        payload.subscriptions.forEach { rec ->
            saveSubscription(rec.model, rec.rawUrl)
        }
        payload.servers.forEach { rec ->
            saveServer(rec.profile, rec.rawConfig)
            restored++
        }
        return restored
    }
}

@kotlinx.serialization.Serializable
private data class ServerBackupRecord(val profile: NormalizedServerProfile, val rawConfig: String)

@kotlinx.serialization.Serializable
private data class SubscriptionBackupRecord(val model: SubscriptionModel, val rawUrl: String)

@kotlinx.serialization.Serializable
private data class CredentialBackupRecord(
    val id: String,
    val label: String,
    val kind: String,
    val engineHint: String?,
    val creds: ResolvedCredentials,
)

@kotlinx.serialization.Serializable
private data class VegaBackupPayload(
    val version: Int,
    val exportedAtEpochMs: Long,
    val servers: List<ServerBackupRecord>,
    val subscriptions: List<SubscriptionBackupRecord>,
    val credentials: List<CredentialBackupRecord>,
)
