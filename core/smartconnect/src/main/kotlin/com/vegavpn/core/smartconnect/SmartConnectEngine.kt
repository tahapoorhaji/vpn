package com.vegavpn.core.smartconnect

import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.diagnostics.VegaLogBuffer
import com.vegavpn.core.model.CustomSmartProfileFilter
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProbeResult
import com.vegavpn.core.model.RankedCandidate
import com.vegavpn.core.model.SmartConnectProfileType
import com.vegavpn.core.network.VegaNetworkMonitor
import com.vegavpn.engine.api.VpnEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * 7-Stage Smart Connect Prober:
 * 1. Local pre-filter (<5ms)
 * 2. Protocol-aware reachability (Semaphore max 6)
 * 3. Top-K shortlist (K=5)
 * 4. Deep candidate evaluation (Semaphore max 2, 3-5 RTT samples + DNS RTT)
 * 5-7 handled in coordination with ConnectionOrchestrator.
 */
@Singleton
class SmartConnectEngine @Inject constructor(
    private val repos: VegaRepositories,
    private val networkMonitor: VegaNetworkMonitor,
    private val logBuffer: VegaLogBuffer,
    private val engines: Map<EngineId, @JvmSuppressWildcards VpnEngine>,
) {
    suspend fun rankCandidates(
        profileType: SmartConnectProfileType,
        customFilter: CustomSmartProfileFilter? = null,
        onProgress: (stage: String, checked: Int, total: Int) -> Unit = { _, _, _ -> },
    ): List<RankedCandidate> = withContext(Dispatchers.IO) {
        val net = networkMonitor.readCurrent()
        if (!net.isAvailable) {
            logBuffer.w("SmartConnect", "Skipped probe: no active network")
            return@withContext emptyList()
        }

        // Stage 1: Local pre-filter
        onProgress("Filtering", 0, 0)
        val allCandidates = if (profileType.includesMtProto) {
            repos.getEligibleVpnServers()
        } else {
            repos.getEligibleVpnServers().filter { it.engineId.isDeviceWideVpn }
        }
        val eligible = allCandidates.filter {
            SmartConnectScorer.isEligible(it, profileType, customFilter)
        }
        if (eligible.isEmpty()) return@withContext emptyList()

        // Stage 2: Reachability (Semaphore max 6)
        val reachSem = Semaphore(6)
        var checked = 0
        val lock = Any()
        val quickResults = coroutineScope {
            eligible.map { server ->
                async {
                    reachSem.withPermit {
                        val engine = engines[server.engineId]
                        val creds = server.credentialProfileId?.let { repos.resolveCredential(it) }
                        val res = engine?.probeHealth(server, creds, 3000L)
                            ?: ProbeResult(server.id, false, error = "Engine missing")
                        synchronized(lock) {
                            checked++
                            onProgress("Scanning", checked, eligible.size)
                        }
                        server to res
                    }
                }
            }.awaitAll()
        }

        // Persist quick reachability
        val reachablePairs = quickResults.filter { it.second.reachable }
        quickResults.filterNot { it.second.reachable }.forEach { (server, _) ->
            val fails = server.consecutiveFailures + 1
            val circuitUntil = if (fails >= 3) System.currentTimeMillis() + 5 * 60_000L else null
            repos.recordProbeResult(
                serverId = server.id,
                latencyMs = null,
                jitterMs = null,
                lossPercent = 100f,
                dnsMs = null,
                throughputKbps = null,
                reliability = (server.reliabilityScore * 0.85f).coerceIn(0.05f, 1f),
                consecutiveFailures = fails,
                circuitBrokenUntilEpochMs = circuitUntil,
            )
        }
        if (reachablePairs.isEmpty()) return@withContext emptyList()

        // Stage 3: Top-K shortlist (K = 5)
        val shortlist = SmartConnectScorer.rank(reachablePairs, profileType, customFilter).take(5)

        // Stage 4: Deep candidate evaluation (Semaphore max 2, 3 RTT samples + DNS RTT)
        val deepSem = Semaphore(2)
        var deepDone = 0
        val deepPairs = coroutineScope {
            shortlist.map { candidate ->
                async {
                    deepSem.withPermit {
                        val server = candidate.profile
                        val engine = engines[server.engineId]
                        val creds = server.credentialProfileId?.let { repos.resolveCredential(it) }
                        val samples = mutableListOf<Int>()
                        var failures = 0
                        repeat(3) {
                            val r = engine?.probeHealth(server, creds, 3000L)
                            if (r != null && r.reachable && r.latencyMs != null) {
                                samples.add(r.latencyMs!!)
                            } else {
                                failures++
                            }
                        }
                        val dnsMs = measureDnsRtt(server.host)
                        val sorted = samples.sorted()
                        val medianL = if (sorted.isNotEmpty()) sorted[sorted.size / 2] else null
                        val jitter = if (samples.size >= 2) {
                            samples.zipWithNext { a, b -> abs(b - a) }.average().toInt()
                        } else {
                            0
                        }
                        val lossPct = (failures / 3f) * 100f
                        val probe = ProbeResult(
                            serverId = server.id,
                            reachable = samples.isNotEmpty(),
                            latencyMs = medianL,
                            jitterMs = jitter,
                            lossPercent = lossPct,
                            dnsMs = dnsMs,
                            throughputKbps = server.lastThroughputKbps,
                            probeMethod = candidate.probe.probeMethod,
                        )
                        repos.recordProbeResult(
                            serverId = server.id,
                            latencyMs = medianL,
                            jitterMs = jitter,
                            lossPercent = lossPct,
                            dnsMs = dnsMs,
                            throughputKbps = server.lastThroughputKbps,
                            reliability = ((server.reliabilityScore * 0.7f) + (if (probe.reachable) 0.3f else 0f)).coerceIn(0f, 1f),
                            consecutiveFailures = if (probe.reachable) 0 else server.consecutiveFailures + 1,
                            circuitBrokenUntilEpochMs = null,
                        )
                        synchronized(lock) {
                            deepDone++
                            onProgress("Benchmarking", deepDone, shortlist.size)
                        }
                        server to probe
                    }
                }
            }.awaitAll()
        }

        val ranked = SmartConnectScorer.rank(deepPairs, profileType, customFilter)
        logBuffer.i("SmartConnect", "Profile=${profileType.label}: ${ranked.size} ranked (top=${ranked.firstOrNull()?.profile?.name ?: "none"})")
        ranked
    }

    private fun measureDnsRtt(host: String): Int? = runCatching {
        val t0 = System.nanoTime()
        InetAddress.getAllByName(host)
        ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
    }.getOrNull()
}
