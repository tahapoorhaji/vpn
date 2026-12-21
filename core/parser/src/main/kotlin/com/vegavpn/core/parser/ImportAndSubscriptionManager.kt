package com.vegavpn.core.parser

import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.diagnostics.SecretRedactor
import com.vegavpn.core.diagnostics.VegaLogBuffer
import com.vegavpn.core.model.ImportItemResult
import com.vegavpn.core.model.ImportReport
import com.vegavpn.core.model.SubscriptionModel
import com.vegavpn.core.network.VegaHttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates Universal Import deduplication, partial-success batch commits,
 * safe ZIP imports, and non-destructive Subscription diff merges.
 */
@Singleton
class ImportAndSubscriptionManager @Inject constructor(
    private val repos: VegaRepositories,
    private val httpClients: VegaHttpClients,
    private val logBuffer: VegaLogBuffer,
) {
    suspend fun importText(
        rawText: String,
        sourceLabel: String = "clipboard",
        subscriptionId: String? = null,
    ): ImportReport = withContext(Dispatchers.Default) {
        val t0 = System.currentTimeMillis()
        val (candidates, parseReport) = UniversalConfigParser.parseBatch(rawText, sourceLabel, subscriptionId)
        val mergedItems = parseReport.items.filter { it.status == ImportItemResult.Status.FAILED }.toMutableList()
        var imported = 0
        var updated = 0
        var duplicate = 0

        for (cand in candidates) {
            val existing = repos.getByCanonicalHash(cand.profile.canonicalHash)
            if (existing != null) {
                duplicate++
                mergedItems.add(
                    ImportItemResult(
                        sourceLabel = cand.sourceLabel,
                        status = ImportItemResult.Status.DUPLICATE,
                        serverName = existing.name,
                        engineId = existing.engineId,
                        protocol = existing.protocol,
                        message = "Already saved (SHA-256 match)",
                    ),
                )
            } else {
                repos.saveServer(cand.profile, cand.rawConfig)
                imported++
                mergedItems.add(
                    ImportItemResult(
                        sourceLabel = cand.sourceLabel,
                        status = ImportItemResult.Status.IMPORTED,
                        serverName = cand.profile.name,
                        engineId = cand.profile.engineId,
                        protocol = cand.profile.protocol,
                        message = "Saved for ${cand.profile.engineId.shortLabel}",
                        warnings = cand.profile.warnings,
                    ),
                )
            }
        }
        logBuffer.i("Importer", "Batch '$sourceLabel': imported=$imported dup=$duplicate failed=${parseReport.failedCount}")
        ImportReport(
            totalFound = parseReport.totalFound,
            importedCount = imported,
            updatedCount = updated,
            duplicateCount = duplicate,
            failedCount = parseReport.failedCount,
            warningCount = mergedItems.sumOf { it.warnings.size },
            items = mergedItems,
            durationMs = System.currentTimeMillis() - t0,
        )
    }

    suspend fun importZip(zipStream: InputStream, archiveName: String): ImportReport = withContext(Dispatchers.Default) {
        val t0 = System.currentTimeMillis()
        val extracted = SafeZipExtractor.extractConfigEntries(zipStream).getOrElse { err ->
            logBuffer.w("Importer", "ZIP rejected '$archiveName': ${err.message}")
            return@withContext ImportReport(
                totalFound = 1,
                importedCount = 0,
                updatedCount = 0,
                duplicateCount = 0,
                failedCount = 1,
                warningCount = 0,
                items = listOf(ImportItemResult(archiveName, ImportItemResult.Status.FAILED, message = err.message ?: "Unsafe ZIP")),
                durationMs = System.currentTimeMillis() - t0,
            )
        }
        val allItems = mutableListOf<ImportItemResult>()
        var imported = 0
        var dup = 0
        var failed = 0
        for (entry in extracted.entries) {
            val sub = importText(entry.content, sourceLabel = entry.safeRelativePath)
            imported += sub.importedCount
            dup += sub.duplicateCount
            failed += sub.failedCount
            allItems.addAll(sub.items)
        }
        extracted.skippedEntries.forEach { msg ->
            allItems.add(ImportItemResult(msg, ImportItemResult.Status.SKIPPED, message = "Skipped"))
        }
        ImportReport(
            totalFound = allItems.size,
            importedCount = imported,
            updatedCount = 0,
            duplicateCount = dup,
            failedCount = failed,
            warningCount = allItems.sumOf { it.warnings.size },
            items = allItems,
            durationMs = System.currentTimeMillis() - t0,
        )
    }

    suspend fun addAndRefreshSubscription(
        name: String,
        rawUrl: String,
        refreshIntervalHours: Int = 6,
        wifiOnly: Boolean = true,
    ): Pair<SubscriptionModel, ImportReport> = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val model = SubscriptionModel(
            id = id,
            name = name.trim().ifBlank { "Subscription" },
            maskedUrl = SecretRedactor.maskSubscriptionUrl(rawUrl),
            refreshIntervalHours = refreshIntervalHours,
            wifiOnly = wifiOnly,
            autoEnabled = refreshIntervalHours > 0,
        )
        repos.saveSubscription(model, rawUrl.trim())
        val report = refreshSubscription(id)
        val updated = repos.getSubscription(id) ?: model
        updated to report
    }

    /**
     * Non-destructive subscription diff merge: preserves user-renamed names, favorites,
     * tags, custom DNS/MTU overrides, and Credential Vault assignments.
     */
    suspend fun refreshSubscription(subscriptionId: String): ImportReport = withContext(Dispatchers.IO) {
        val sub = repos.getSubscription(subscriptionId)
            ?: return@withContext ImportReport(0, 0, 0, 0, 1, 0, emptyList(), 0L)
        val rawUrl = repos.getSubscriptionUrl(subscriptionId)
            ?: return@withContext ImportReport(0, 0, 0, 0, 1, 0, emptyList(), 0L)

        val t0 = System.nanoTime()
        val req = Request.Builder()
            .url(rawUrl)
            .header("User-Agent", "VEGA-VPN/1.0")
            .get()
            .build()

        var statusCode: Int? = null
        var bodyText = ""
        var userInfoHeader: String? = null
        var errorMessage: String? = null

        runCatching {
            httpClients.defaultClient.newCall(req).execute().use { resp ->
                statusCode = resp.code
                userInfoHeader = resp.header("subscription-userinfo")
                if (!resp.isSuccessful) {
                    errorMessage = "HTTP ${resp.code}"
                } else {
                    bodyText = resp.body.string()
                }
            }
        }.onFailure { err ->
            errorMessage = SecretRedactor.redact(err.message ?: "Network error")
        }

        val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
        val quota = parseSubscriptionUserInfo(userInfoHeader)

        if (errorMessage != null) {
            repos.saveSubscription(
                sub.copy(
                    lastUpdatedEpochMs = System.currentTimeMillis(),
                    lastHttpStatus = statusCode,
                    lastLatencyMs = latencyMs,
                    lastError = errorMessage,
                ),
                rawUrl,
            )
            return@withContext ImportReport(
                totalFound = 0,
                importedCount = 0,
                updatedCount = 0,
                duplicateCount = 0,
                failedCount = 1,
                warningCount = 0,
                items = listOf(ImportItemResult(sub.maskedUrl, ImportItemResult.Status.FAILED, message = errorMessage!!)),
                durationMs = latencyMs.toLong(),
            )
        }

        val (candidates, parseReport) = UniversalConfigParser.parseBatch(bodyText, sub.name, subscriptionId)
        val existingByHash = repos.getServersBySubscription(subscriptionId).associateBy { it.canonicalHash }
        val seenHashes = mutableSetOf<String>()
        var added = 0
        var updated = 0

        for (cand in candidates) {
            seenHashes.add(cand.profile.canonicalHash)
            val existing = existingByHash[cand.profile.canonicalHash]
            if (existing != null) {
                // Non-destructive merge: preserve user customizations
                val merged = cand.profile.copy(
                    id = existing.id,
                    name = if (existing.isUserRenamed) existing.name else cand.profile.name,
                    isFavorite = existing.isFavorite,
                    isUserRenamed = existing.isUserRenamed,
                    tags = (existing.tags + cand.profile.tags).distinct(),
                    customDns = existing.customDns,
                    mtu = existing.mtu,
                    credentialProfileId = existing.credentialProfileId,
                    lastLatencyMs = existing.lastLatencyMs,
                    lastJitterMs = existing.lastJitterMs,
                    lastLossPercent = existing.lastLossPercent,
                    lastThroughputKbps = existing.lastThroughputKbps,
                    reliabilityScore = existing.reliabilityScore,
                    lastConnectedAtEpochMs = existing.lastConnectedAtEpochMs,
                    createdAtEpochMs = existing.createdAtEpochMs,
                )
                repos.saveServer(merged, cand.rawConfig)
                updated++
            } else {
                repos.saveServer(cand.profile, cand.rawConfig)
                added++
            }
        }

        val updatedSub = sub.copy(
            lastUpdatedEpochMs = System.currentTimeMillis(),
            lastHttpStatus = statusCode,
            lastLatencyMs = latencyMs,
            lastError = null,
            serverCount = seenHashes.size,
            uploadBytes = quota.uploadBytes,
            downloadBytes = quota.downloadBytes,
            totalQuotaBytes = quota.totalBytes,
            expiresAtEpochSec = quota.expireEpochSec,
        )
        repos.saveSubscription(updatedSub, rawUrl)
        logBuffer.i("Subscription", "Refreshed '${sub.name}': added=$added updated=$updated status=$statusCode")

        ImportReport(
            totalFound = parseReport.totalFound,
            importedCount = added,
            updatedCount = updated,
            duplicateCount = 0,
            failedCount = parseReport.failedCount,
            warningCount = parseReport.warningCount,
            items = parseReport.items,
            durationMs = latencyMs.toLong(),
        )
    }

    data class SubQuota(
        val uploadBytes: Long? = null,
        val downloadBytes: Long? = null,
        val totalBytes: Long? = null,
        val expireEpochSec: Long? = null,
    )

    companion object {
        fun parseSubscriptionUserInfo(header: String?): SubQuota {
            if (header.isNullOrBlank()) return SubQuota()
            val map = header.split(';').mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                part.substring(0, idx).trim().lowercase() to part.substring(idx + 1).trim().toLongOrNull()
            }.toMap()
            return SubQuota(
                uploadBytes = map["upload"],
                downloadBytes = map["download"],
                totalBytes = map["total"],
                expireEpochSec = map["expire"],
            )
        }
    }
}
