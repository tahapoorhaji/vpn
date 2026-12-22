package com.vegavpn.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY isFavorite DESC, favoriteOrder ASC, CASE WHEN lastLatencyMs IS NULL THEN 1 ELSE 0 END, lastLatencyMs ASC, name ASC")
    fun observeAll(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE engineId != 'MTPROTO' ORDER BY isFavorite DESC, favoriteOrder ASC, CASE WHEN lastLatencyMs IS NULL THEN 1 ELSE 0 END, lastLatencyMs ASC")
    fun observeDeviceWideVpnServers(): Flow<List<ServerEntity>>

    @Query(
        """
        SELECT servers.* FROM servers
        JOIN servers_fts ON servers.rowid = servers_fts.rowid
        WHERE servers.engineId != 'MTPROTO' AND servers_fts MATCH :ftsQuery
        ORDER BY servers.isFavorite DESC, CASE WHEN servers.lastLatencyMs IS NULL THEN 1 ELSE 0 END, servers.lastLatencyMs ASC
        """,
    )
    fun searchVpnServersFts(ftsQuery: String): Flow<List<ServerEntity>>

    @Query("UPDATE servers SET verificationState = :state, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun updateVerificationState(id: String, state: String, now: Long)

    @Query("SELECT * FROM servers WHERE engineId = 'MTPROTO' ORDER BY isFavorite DESC, CASE WHEN lastLatencyMs IS NULL THEN 1 ELSE 0 END, lastLatencyMs ASC")
    fun observeMtProtoProxies(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ServerEntity?

    @Query("SELECT * FROM servers WHERE canonicalHash = :hash LIMIT 1")
    suspend fun getByCanonicalHash(hash: String): ServerEntity?

    @Query("SELECT * FROM servers WHERE subscriptionId = :subscriptionId")
    suspend fun getBySubscription(subscriptionId: String): List<ServerEntity>

    @Query("SELECT * FROM servers WHERE lastConnectedAtEpochMs IS NOT NULL AND engineId != 'MTPROTO' ORDER BY lastConnectedAtEpochMs DESC LIMIT :limit")
    fun observeRecentVerified(limit: Int = 3): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE engineId != 'MTPROTO' AND isEnabled = 1")
    suspend fun getEligibleVpnServers(): List<ServerEntity>

    @Query("SELECT COUNT(*) FROM servers WHERE credentialProfileId = :credentialId")
    suspend fun countByCredential(credentialId: String): Int

    @Query("SELECT COUNT(*) FROM servers")
    fun observeTotalCount(): Flow<Int>

    @Upsert
    suspend fun upsert(server: ServerEntity)

    @Upsert
    suspend fun upsertAll(servers: List<ServerEntity>)

    @Query("UPDATE servers SET isFavorite = :favorite, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean, now: Long)

    @Query("UPDATE servers SET name = :name, isUserRenamed = 1, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun rename(id: String, name: String, now: Long)

    @Query("UPDATE servers SET credentialProfileId = :credentialId, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun assignCredential(id: String, credentialId: String?, now: Long)

    @Query("UPDATE servers SET credentialProfileId = NULL, updatedAtEpochMs = :now WHERE credentialProfileId = :credentialId")
    suspend fun clearCredentialAssignments(credentialId: String, now: Long)

    @Query("UPDATE servers SET lastLatencyMs = :latencyMs, lastJitterMs = :jitterMs, lastLossPercent = :lossPercent, lastDnsMs = :dnsMs, lastThroughputKbps = :throughputKbps, reliabilityScore = :reliability, lastTestedAtEpochMs = :testedAt, consecutiveFailures = :failures, circuitBrokenUntilEpochMs = :circuitUntil WHERE id = :id")
    suspend fun updateProbeMetrics(
        id: String,
        latencyMs: Int?,
        jitterMs: Int?,
        lossPercent: Float?,
        dnsMs: Int?,
        throughputKbps: Int?,
        reliability: Float,
        testedAt: Long,
        failures: Int,
        circuitUntil: Long?,
    )

    @Query("UPDATE servers SET lastConnectedAtEpochMs = :connectedAt, consecutiveFailures = 0, circuitBrokenUntilEpochMs = NULL WHERE id = :id")
    suspend fun markConnected(id: String, connectedAt: Long)

    @Query("UPDATE servers SET customDns = :dns, mtu = :mtu, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun updateServerOverrides(id: String, dns: String?, mtu: Int?, now: Long)

    @Query("UPDATE servers SET preferredEngineOverride = :overrideMode, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun updatePreferredEngineOverride(id: String, overrideMode: String, now: Long)

    @Query("UPDATE servers SET favoriteOrder = :order, updatedAtEpochMs = :now WHERE id = :id")
    suspend fun updateFavoriteOrder(id: String, order: Int, now: Long)

    @Query("DELETE FROM servers WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM servers WHERE subscriptionId = :subscriptionId")
    suspend fun deleteBySubscription(subscriptionId: String)

    @Query("SELECT * FROM servers")
    suspend fun getAllSnapshot(): List<ServerEntity>
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY name ASC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SubscriptionEntity?

    @Query("SELECT * FROM subscriptions")
    suspend fun getAllSnapshot(): List<SubscriptionEntity>

    @Upsert
    suspend fun upsert(sub: SubscriptionEntity)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CredentialDao {
    @Query("SELECT * FROM credentials ORDER BY label ASC")
    fun observeAll(): Flow<List<CredentialEntity>>

    @Query("SELECT * FROM credentials WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CredentialEntity?

    @Query("SELECT * FROM credentials")
    suspend fun getAllSnapshot(): List<CredentialEntity>

    @Upsert
    suspend fun upsert(entity: CredentialEntity)

    @Query("DELETE FROM credentials WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ConnectionHistoryDao {
    @Query("SELECT * FROM connection_history ORDER BY startedAtEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<ConnectionHistoryEntity>>

    @Query("SELECT COALESCE(SUM(rxBytes), 0) FROM connection_history WHERE startedAtEpochMs >= :sinceEpochMs")
    fun observeTotalRxSince(sinceEpochMs: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(txBytes), 0) FROM connection_history WHERE startedAtEpochMs >= :sinceEpochMs")
    fun observeTotalTxSince(sinceEpochMs: Long): Flow<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ConnectionHistoryEntity): Long

    @Query("UPDATE connection_history SET endedAtEpochMs = :endedAt, rxBytes = :rxBytes, txBytes = :txBytes, disconnectReason = :reason, averageLatencyMs = :avgLatency WHERE id = :id")
    suspend fun finishSession(
        id: Long,
        endedAt: Long,
        rxBytes: Long,
        txBytes: Long,
        reason: String,
        avgLatency: Int?,
    )

    @Query("DELETE FROM connection_history")
    suspend fun clearAll()
}
