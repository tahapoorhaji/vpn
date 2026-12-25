package com.vegavpn.core.vpn

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.diagnostics.VegaLogBuffer
import com.vegavpn.core.model.ActiveSessionInfo
import com.vegavpn.core.model.ConnectionState
import com.vegavpn.core.model.CustomSmartProfileFilter
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ErrorCode
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.SmartConnectProfileType
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.core.model.VegaError
import com.vegavpn.core.network.ConnectivityVerifier
import com.vegavpn.core.network.VegaNetworkMonitor
import com.vegavpn.core.smartconnect.SmartConnectEngine
import com.vegavpn.core.smartconnect.SmartConnectScorer
import com.vegavpn.engine.api.ConnectionRequest
import com.vegavpn.engine.api.EngineInitContext
import com.vegavpn.engine.api.SocketProtector
import com.vegavpn.engine.api.TunInterfaceProvider
import com.vegavpn.engine.api.VpnEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Mutual-exclusion Connection Orchestrator owning the single VegaVpnService lifecycle.
 * Guarantees Engine A is fully torn down and tunFd closed before Engine B starts.
 *
 * Exposes `connectionState` and `trafficFlow` SEPARATELY so ticking bandwidth counters
 * never trigger root Dashboard recompositions.
 */
@Singleton
class ConnectionOrchestrator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repos: VegaRepositories,
    private val settingsRepository: SettingsRepository,
    private val smartConnectEngine: SmartConnectEngine,
    private val networkMonitor: VegaNetworkMonitor,
    private val connectivityVerifier: ConnectivityVerifier,
    private val logBuffer: VegaLogBuffer,
    private val engines: Map<EngineId, @JvmSuppressWildcards VpnEngine>,
) {
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        logBuffer.e(TAG, "Uncaught orchestrator coroutine error", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)
    private val mutex = Mutex()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    // Strictly isolated telemetry stream (Dashboard leaf composable samples at 1,000ms)
    private val _trafficFlow = MutableStateFlow(TrafficSnapshot.EMPTY)
    val trafficFlow: StateFlow<TrafficSnapshot> = _trafficFlow.asStateFlow()

    @Volatile private var serviceRef: VegaVpnService? = null
    @Volatile private var tunProvider: TunInterfaceProvider? = null
    @Volatile private var socketProtector: SocketProtector? = null
    @Volatile private var serviceReadyDeferred: CompletableDeferred<Unit>? = null

    private var activeEngine: VpnEngine? = null
    private var activeHistoryRowId: Long? = null
    private var activeSessionStartMs: Long = 0L
    private var statsCollectorJob: Job? = null
    private var networkWatcherJob: Job? = null
    private val isLowRamDevice: Boolean by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice ?: false
    }

    init {
        observeNetworkTransitions()
    }

    fun attachService(service: VegaVpnService, tun: TunInterfaceProvider, protector: SocketProtector) {
        serviceRef = service
        tunProvider = tun
        socketProtector = protector
        serviceReadyDeferred?.complete(Unit)
    }

    fun detachService(service: VegaVpnService) {
        if (serviceRef === service) {
            serviceRef = null
            tunProvider = null
            socketProtector = null
        }
    }

    private fun observeNetworkTransitions() {
        networkWatcherJob?.cancel()
        networkWatcherJob = scope.launch {
            var previousAvailable = true
            networkMonitor.snapshot.collect { snap ->
                val curState = _connectionState.value
                if (!snap.isAvailable && previousAvailable && curState is ConnectionState.Connected) {
                    logBuffer.w(TAG, "Physical network lost; entering WaitingForNetwork instead of burning failover candidates")
                    _connectionState.value = ConnectionState.WaitingForNetwork(curState.session.serverName)
                } else if (snap.isAvailable && !previousAvailable && curState is ConnectionState.WaitingForNetwork) {
                    logBuffer.i(TAG, "Physical network restored (${snap.transportLabel}); refreshing underlying network")
                    tunProvider?.setUnderlyingNetworkReady()
                    val lastId = settingsRepository.current().lastSelectedServerId
                    if (!lastId.isNullOrBlank()) {
                        scope.launch { connectServer(lastId) }
                    }
                } else if (snap.isAvailable && curState is ConnectionState.Connected) {
                    tunProvider?.setUnderlyingNetworkReady()
                }
                previousAvailable = snap.isAvailable
            }
        }
    }

    suspend fun smartConnect(profileType: SmartConnectProfileType): Result<ActiveSessionInfo> = mutex.withLock {
        val settings = settingsRepository.current()
        if (VpnService.prepare(context) != null) {
            val err = VegaError(ErrorCode.VPN_PERMISSION_DENIED, "VPN permission is required before connecting.")
            _connectionState.value = ConnectionState.Error(err)
            return@withLock Result.failure(IllegalStateException(err.message))
        }

        val customFilter = if (profileType == SmartConnectProfileType.CUSTOM) {
            CustomSmartProfileFilter(
                allowedEngines = settings.customAllowedEngines,
                weights = settings.customWeights,
            )
        } else {
            null
        }

        _connectionState.value = ConnectionState.Probing(profileType.label, "Filtering", 0, 0)
        val ranked = smartConnectEngine.rankCandidates(profileType, customFilter) { stage, done, total ->
            _connectionState.value = ConnectionState.Probing(profileType.label, stage, done, total)
        }
        if (ranked.isEmpty()) {
            val err = VegaError(
                ErrorCode.NETWORK_UNAVAILABLE,
                "No reachable VPN server matched '${profileType.label}'. Import a valid server or check connectivity.",
            )
            _connectionState.value = ConnectionState.Error(err)
            return@withLock Result.failure(IllegalStateException(err.message))
        }

        // Try top candidates sequentially with real post-connect TUN verification
        var lastError: VegaError? = null
        for (cand in ranked.take(3)) {
            val res = connectInternal(cand.profile, profileType, enableKillSwitchDuringSwitch = false)
            if (res.isSuccess) return@withLock res
            lastError = (_connectionState.value as? ConnectionState.Error)?.error
            logBuffer.w(TAG, "Smart Connect candidate '${cand.profile.name}' failed verification; trying next candidate")
        }
        val err = lastError ?: VegaError(ErrorCode.TUN_VERIFICATION_FAILED, "All shortlisted servers failed tunnel verification.")
        _connectionState.value = ConnectionState.Error(err)
        Result.failure(IllegalStateException(err.message))
    }

    suspend fun connectServer(serverId: String): Result<ActiveSessionInfo> = mutex.withLock {
        val profile = repos.getServer(serverId)
            ?: return@withLock Result.failure(IllegalArgumentException("Server not found"))
        if (VpnService.prepare(context) != null) {
            val err = VegaError(ErrorCode.VPN_PERMISSION_DENIED, "VPN permission is required before connecting.")
            _connectionState.value = ConnectionState.Error(err)
            return@withLock Result.failure(IllegalStateException(err.message))
        }
        connectInternal(profile, smartProfile = null, enableKillSwitchDuringSwitch = true)
    }

    suspend fun switchToNextBest(): Result<ActiveSessionInfo> {
        val settings = settingsRepository.current()
        return smartConnect(settings.defaultSmartProfile)
    }

    suspend fun disconnect(reason: String = "user"): Result<Unit> = mutex.withLock {
        disconnectInternal(reason = reason, keepBlackhole = false)
        Result.success(Unit)
    }

    private suspend fun connectInternal(
        profile: NormalizedServerProfile,
        smartProfile: SmartConnectProfileType?,
        enableKillSwitchDuringSwitch: Boolean,
        forcedEngineId: EngineId? = null,
        allowFallback: Boolean = true,
    ): Result<ActiveSessionInfo> {
        val settings = settingsRepository.current()
        if (profile.isMissingCredentials) {
            val err = VegaError(
                ErrorCode.MISSING_CREDENTIALS,
                "Server '${profile.name}' requires credentials from the Credential Vault.",
                engineId = profile.engineId,
            )
            _connectionState.value = ConnectionState.Error(err)
            return Result.failure(IllegalStateException(err.message))
        }
        val effectiveEngineId = forcedEngineId ?: resolveEffectiveEngine(profile)
        val engine = engines[effectiveEngineId]
        if (engine == null) {
            val err = VegaError(
                ErrorCode.ENGINE_UNAVAILABLE,
                "Engine '${effectiveEngineId.displayName}' is not registered.",
                engineId = effectiveEngineId,
            )
            _connectionState.value = ConnectionState.Error(err)
            return Result.failure(IllegalStateException(err.message))
        }
        val fallbackEngineId = if (allowFallback) resolveFallbackEngine(effectiveEngineId, profile) else null

        // Remember user's selected server immediately so Dashboard displays it even before first verified connect.
        runCatching { settingsRepository.update { it.copy(lastSelectedServerId = profile.id) } }

        // Strict mutual exclusion: tear down previous engine completely BEFORE starting the next
        if (activeEngine != null) {
            disconnectInternal(reason = "switch", keepBlackhole = enableKillSwitchDuringSwitch && settings.killSwitchEnabled)
        }

        // Start foreground VegaVpnService & await binder/interface readiness
        ensureServiceRunning().getOrElse { e ->
            val root = unwrapRootError(e)
            val err = VegaError(ErrorCode.TUN_CREATE_FAILED, "Failed to start VPN foreground service: ${describeError(root)}", root::class.java.simpleName, effectiveEngineId)
            logBuffer.e(TAG, err.message, root)
            _connectionState.value = ConnectionState.Error(err)
            return Result.failure(root)
        }
        val tun = tunProvider ?: run {
            val err = VegaError(ErrorCode.TUN_CREATE_FAILED, "VpnService TUN provider unavailable", engineId = effectiveEngineId)
            _connectionState.value = ConnectionState.Error(err)
            return Result.failure(IllegalStateException(err.message))
        }
        val protector = socketProtector ?: run {
            val err = VegaError(ErrorCode.TUN_CREATE_FAILED, "Socket protector unavailable", engineId = effectiveEngineId)
            _connectionState.value = ConnectionState.Error(err)
            return Result.failure(IllegalStateException(err.message))
        }

        val rawConfig = repos.getServerRawConfig(profile.id).orEmpty()
        val credentials = profile.credentialProfileId?.let { repos.resolveCredential(it) }

        _connectionState.value = ConnectionState.Connecting(profile.id, profile.name, effectiveEngineId)
        serviceRef?.updateForegroundNotification("VEGA VPN", "Connecting to ${profile.name} (${effectiveEngineId.shortLabel})…")

        // Lazy native engine initialization (zero heavy init in Application.onCreate)
        val initCtx = EngineInitContext(
            appContext = context,
            workingDir = File(context.noBackupFilesDir, "engines/${effectiveEngineId.name.lowercase()}").apply { mkdirs() },
            cacheDir = File(context.cacheDir, "engines/${effectiveEngineId.name.lowercase()}").apply { mkdirs() },
            isLowRamDevice = isLowRamDevice,
            logger = { lvl, tag, msg ->
                when (lvl.uppercase()) {
                    "E" -> logBuffer.e(tag, msg)
                    "W" -> logBuffer.w(tag, msg)
                    "I" -> logBuffer.i(tag, msg)
                    else -> logBuffer.d(tag, msg)
                }
            },
        )
        engine.initialize(initCtx).getOrElse { e ->
            val root = unwrapRootError(e)
            val reason = describeError(root)
            logBuffer.e(TAG, "${effectiveEngineId.shortLabel} init failed: $reason", root)
            if (fallbackEngineId != null && engines.containsKey(fallbackEngineId)) {
                logBuffer.w(TAG, "Falling back from ${effectiveEngineId.shortLabel} to ${fallbackEngineId.shortLabel} after init error")
                return connectInternal(profile, smartProfile, enableKillSwitchDuringSwitch, forcedEngineId = fallbackEngineId, allowFallback = false)
            }
            val err = VegaError(
                ErrorCode.ENGINE_INIT_FAILED,
                "${effectiveEngineId.shortLabel}: $reason",
                root::class.java.simpleName,
                effectiveEngineId,
            )
            _connectionState.value = ConnectionState.Error(err)
            return Result.failure(root)
        }

        val sessionId = UUID.randomUUID().toString()
        val req = ConnectionRequest(
            sessionId = sessionId,
            profile = profile,
            rawConfig = rawConfig,
            credentials = credentials,
            settings = settings,
            isLowRamDevice = isLowRamDevice,
        )

        val handle = engine.startConnection(req, tun, protector).getOrElse { e ->
            val root = unwrapRootError(e)
            val reason = describeError(root)
            logBuffer.e(TAG, "Start failed on ${effectiveEngineId.shortLabel}: $reason")
            if (fallbackEngineId != null && engines.containsKey(fallbackEngineId)) {
                logBuffer.w(TAG, "Falling back from ${effectiveEngineId.shortLabel} to ${fallbackEngineId.shortLabel} after start error")
                return connectInternal(profile, smartProfile, enableKillSwitchDuringSwitch, forcedEngineId = fallbackEngineId, allowFallback = false)
            }
            val code = when {
                reason.contains("auth", ignoreCase = true) || reason.contains("sign in", ignoreCase = true) -> ErrorCode.AUTH_FAILED
                reason.contains("quota", ignoreCase = true) -> ErrorCode.QUOTA_EXCEEDED
                else -> ErrorCode.TUN_CREATE_FAILED
            }
            val err = VegaError(code, "${effectiveEngineId.shortLabel}: $reason", root::class.java.simpleName, effectiveEngineId)
            if (!settings.killSwitchEnabled) serviceRef?.releaseAndStopForeground()
            _connectionState.value = ConnectionState.Error(err)
            return Result.failure(root)
        }

        activeEngine = engine
        activeSessionStartMs = System.currentTimeMillis()
        activeHistoryRowId = repos.startHistorySession(profile.id, profile.name, effectiveEngineId, profile.protocol)

        // Real post-connect TUN verification (HTTPS 204 + DNS through active tunnel)
        _connectionState.value = ConnectionState.VerifyingTraffic(profile.id, profile.name, effectiveEngineId)
        val (verified, verifyRttMs) = connectivityVerifier.verifyActiveTunnel(timeoutMs = 7000L)
        if (!verified) {
            repos.setVerificationState(profile.id, com.vegavpn.core.model.ServerVerificationState.PROTOCOL_VALIDATED)
            logBuffer.w(TAG, "Post-connect TUN verification failed for '${profile.name}' via ${effectiveEngineId.shortLabel}")
            disconnectInternal(reason = "verification_failed", keepBlackhole = false)
            if (fallbackEngineId != null && settings.autoFailoverEnabled && engines.containsKey(fallbackEngineId)) {
                logBuffer.w(TAG, "Retrying '${profile.name}' via fallback engine ${fallbackEngineId.shortLabel}")
                return connectInternal(profile, smartProfile, enableKillSwitchDuringSwitch, forcedEngineId = fallbackEngineId, allowFallback = false)
            }
            val err = VegaError(
                ErrorCode.TUN_VERIFICATION_FAILED,
                "Tunnel opened via ${effectiveEngineId.shortLabel} but HTTPS 204 traffic verification failed.",
                engineId = effectiveEngineId,
            )
            _connectionState.value = ConnectionState.Error(err)
            return Result.failure(IllegalStateException(err.message))
        }
        repos.setVerificationState(profile.id, com.vegavpn.core.model.ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED)

        val session = ActiveSessionInfo(
            sessionId = sessionId,
            serverId = profile.id,
            serverName = profile.name,
            host = profile.host,
            port = profile.port,
            engineId = effectiveEngineId,
            protocol = profile.protocol,
            security = profile.security,
            connectedAtEpochMs = activeSessionStartMs,
            smartConnectProfile = smartProfile,
            verifiedLatencyMs = verifyRttMs,
            killSwitchActive = settings.killSwitchEnabled,
            ipv6Blocked = !handle.hasIpv6 && settings.blockIpv6OnIpv4Only,
        )
        repos.markConnected(profile.id)
        settingsRepository.update {
            it.copy(
                lastSelectedServerId = profile.id,
                lastConnectedServerId = profile.id,
            )
        }
        _connectionState.value = ConnectionState.Connected(session)
        startTrafficCollector(engine, profile.name)
        serviceRef?.updateForegroundNotification(
            "Connected · ${profile.name}",
            "${effectiveEngineId.shortLabel} · ${verifyRttMs ?: "?"} ms",
        )
        logBuffer.i(TAG, "Connected & verified '${profile.name}' via ${effectiveEngineId.shortLabel} (${verifyRttMs}ms)")
        return Result.success(session)
    }

    /**
     * Precision auto-core routing honoring per-server `preferredEngineOverride`
     * when dual-compatible (sing-box vs Xray-core).
     */
    private fun resolveEffectiveEngine(profile: NormalizedServerProfile): EngineId {
        if (profile.engineId == EngineId.SING_BOX || profile.engineId == EngineId.XRAY) {
            return when (profile.preferredEngineOverride) {
                com.vegavpn.core.model.EngineOverrideMode.SING_BOX -> EngineId.SING_BOX
                com.vegavpn.core.model.EngineOverrideMode.XRAY ->
                    if (isXrayCompatible(profile.protocol)) EngineId.XRAY else profile.engineId
                com.vegavpn.core.model.EngineOverrideMode.AUTO -> profile.engineId
            }
        }
        return profile.engineId
    }

    private fun resolveFallbackEngine(current: EngineId, profile: NormalizedServerProfile): EngineId? {
        if (!isXrayCompatible(profile.protocol)) return null
        return when (current) {
            EngineId.SING_BOX -> EngineId.XRAY
            EngineId.XRAY -> EngineId.SING_BOX
            else -> null
        }
    }

    private fun isXrayCompatible(protocol: com.vegavpn.core.model.ProtocolType): Boolean = when (protocol) {
        com.vegavpn.core.model.ProtocolType.VLESS,
        com.vegavpn.core.model.ProtocolType.VMESS,
        com.vegavpn.core.model.ProtocolType.TROJAN,
        com.vegavpn.core.model.ProtocolType.SHADOWSOCKS,
        com.vegavpn.core.model.ProtocolType.SHADOWSOCKS_2022,
        -> true
        else -> false
    }

    private fun unwrapRootError(error: Throwable): Throwable {
        var cur: Throwable = error
        repeat(6) {
            val next = when (cur) {
                is java.lang.reflect.InvocationTargetException -> cur.targetException ?: cur.cause
                is java.lang.reflect.UndeclaredThrowableException -> cur.undeclaredThrowable ?: cur.cause
                else -> if (cur.message.isNullOrBlank()) cur.cause else null
            } ?: return cur
            cur = next
        }
        return cur
    }

    private fun describeError(error: Throwable): String {
        val msg = error.message?.trim().orEmpty()
        return if (msg.isNotEmpty()) msg else error::class.java.simpleName
    }

    /**
     * Sequential "Auto-Pick Fastest Core" benchmark comparing sing-box vs Xray-core
     * on a dual-compatible server and persisting the faster core to Room.
     */
    suspend fun benchmarkBestCore(serverId: String): Result<com.vegavpn.core.model.EngineOverrideMode> = mutex.withLock {
        val profile = repos.getServer(serverId)
            ?: return@withLock Result.failure(IllegalArgumentException("Server not found"))
        if (profile.protocol != com.vegavpn.core.model.ProtocolType.VLESS) {
            return@withLock Result.failure(IllegalArgumentException("Core comparison is supported for dual-compatible VLESS profiles"))
        }
        val sbEngine = engines[EngineId.SING_BOX]
        val xrayEngine = engines[EngineId.XRAY]
        val sbProbe = sbEngine?.probeHealth(profile, null, 3500L)
        val xrayProbe = xrayEngine?.probeHealth(profile, null, 3500L)
        val sbRtt = sbProbe?.takeIf { it.reachable }?.latencyMs
        val xrayRtt = xrayProbe?.takeIf { it.reachable }?.latencyMs
        val winner = when {
            sbRtt != null && xrayRtt != null ->
                if (xrayRtt < sbRtt) com.vegavpn.core.model.EngineOverrideMode.XRAY
                else com.vegavpn.core.model.EngineOverrideMode.SING_BOX
            xrayRtt != null -> com.vegavpn.core.model.EngineOverrideMode.XRAY
            sbRtt != null -> com.vegavpn.core.model.EngineOverrideMode.SING_BOX
            else -> return@withLock Result.failure(IllegalStateException("Both cores failed reachability probe"))
        }
        repos.updatePreferredEngineOverride(serverId, winner)
        logBuffer.i(TAG, "Auto-Pick Fastest Core for '${profile.name}': winner=${winner.name} (sing-box=${sbRtt ?: "N/A"}ms, xray=${xrayRtt ?: "N/A"}ms)")
        Result.success(winner)
    }

    private suspend fun disconnectInternal(reason: String, keepBlackhole: Boolean) {
        val currentName = (_connectionState.value as? ConnectionState.Connected)?.session?.serverName ?: "VPN"
        _connectionState.value = ConnectionState.Disconnecting(currentName)
        statsCollectorJob?.cancel()
        statsCollectorJob = null

        val lastStats = _trafficFlow.value
        val engine = activeEngine
        activeEngine = null
        if (engine != null) {
            runCatching { engine.stopConnection() }.onFailure {
                logBuffer.e(TAG, "Engine stop error (${engine.id})", it)
            }
        }
        activeHistoryRowId?.let { rowId ->
            runCatching {
                repos.finishHistorySession(
                    rowId = rowId,
                    rxBytes = lastStats.totalRxBytes,
                    txBytes = lastStats.totalTxBytes,
                    reason = reason,
                    avgLatencyMs = null,
                )
            }
        }
        activeHistoryRowId = null
        _trafficFlow.value = TrafficSnapshot.EMPTY

        if (keepBlackhole) {
            tunProvider?.updateBlackholeMode(true)
        } else {
            tunProvider?.updateBlackholeMode(false)
            serviceRef?.releaseAndStopForeground()
            _connectionState.value = ConnectionState.Idle
        }
        logBuffer.i(TAG, "Disconnected (reason=$reason, keepBlackhole=$keepBlackhole)")
    }

    private fun startTrafficCollector(engine: VpnEngine, serverName: String) {
        statsCollectorJob?.cancel()
        statsCollectorJob = scope.launch {
            engine.statsFlow.collect { snap ->
                val dur = ((System.currentTimeMillis() - activeSessionStartMs) / 1000L).coerceAtLeast(0L)
                _trafficFlow.value = snap.copy(
                    activeEngineId = engine.id,
                    sessionDurationSec = dur,
                    timestampEpochMs = System.currentTimeMillis(),
                )
                serviceRef?.updateForegroundNotification(
                    "Connected · $serverName",
                    "${engine.id.shortLabel} · ↓ ${formatRate(snap.rxBytesPerSec)}  ↑ ${formatRate(snap.txBytesPerSec)}",
                )
            }
        }
    }

    private suspend fun ensureServiceRunning(): Result<Unit> = runCatching {
        if (serviceRef != null && tunProvider != null) return@runCatching
        val deferred = CompletableDeferred<Unit>()
        serviceReadyDeferred = deferred
        val intent = Intent(context, VegaVpnService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
        val ready = withTimeoutOrNull(6000L) { deferred.await() }
        if (ready == null) {
            throw IllegalStateException("Timed out waiting for VegaVpnService to bind")
        }
    }

    /**
     * Triggers auto-reconnect with exponential backoff (2s, 4s, 8s, 16s, 30s, max 5 attempts).
     */
    suspend fun retryWithBackoff(serverId: String, reason: String) {
        for (attempt in 1..5) {
            val delaySec = SmartConnectScorer.backoffDelaySeconds(attempt)
            _connectionState.value = ConnectionState.Reconnecting(attempt, 5, reason, delaySec)
            delay(delaySec * 1000L)
            if (!networkMonitor.readCurrent().isAvailable) {
                _connectionState.value = ConnectionState.WaitingForNetwork("Pending")
                return
            }
            if (connectServer(serverId).isSuccess) return
        }
        _connectionState.value = ConnectionState.Error(
            VegaError(ErrorCode.TIMEOUT, "Failed to reconnect after 5 attempts ($reason)."),
        )
    }

    companion object {
        private const val TAG = "Orchestrator"

        fun formatRate(bps: Long): String = when {
            bps >= 1_048_576L -> "%.1f MB/s".format(bps / 1_048_576.0)
            bps >= 1024L -> "%.0f KB/s".format(bps / 1024.0)
            else -> "$bps B/s"
        }
    }
}
