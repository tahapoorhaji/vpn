package com.vegavpn.engine.amneziawg

import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.EngineCapabilities
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.EngineRuntimeStatus
import com.vegavpn.core.model.ErrorCode
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProbeResult
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.RawConfigPayload
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.SecurityType
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.core.model.TransportType
import com.vegavpn.core.model.TunOptions
import com.vegavpn.core.model.ValidationResult
import com.vegavpn.core.model.VegaError
import com.vegavpn.engine.api.ActiveSessionHandle
import com.vegavpn.engine.api.ConnectionRequest
import com.vegavpn.engine.api.EngineInitContext
import com.vegavpn.engine.api.SocketProtector
import com.vegavpn.engine.api.TunInterfaceProvider
import com.vegavpn.engine.api.VpnEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.UUID

class AmneziaWgEngine : VpnEngine {
    override val id: EngineId = EngineId.AMNEZIAWG
    override val displayName: String = EngineId.AMNEZIAWG.displayName
    override val engineVersion: String
        get() = runCatching {
            AwgNativeBridge.load().getOrThrow()
            AwgNativeBridge.awgVersion().orEmpty().ifBlank { "3.1.20260814" }
        }.getOrDefault("3.1.20260814 (libawg-go.so lazy)")

    override val capabilities: EngineCapabilities = EngineCapabilities(
        flags = setOf(
            CapabilityFlag.FULL_TCP,
            CapabilityFlag.FULL_UDP,
            CapabilityFlag.IPV6_NATIVE,
            CapabilityFlag.AEAD_CIPHER,
            CapabilityFlag.OBFUSCATED,
            CapabilityFlag.ENCRYPTED_DNS,
        ),
        supportsPerAppSplitTunnel = true,
        supportsCustomDns = true,
        usesTunBridge = false,
        maxRecommendedMtu = 1280,
        supportedProtocols = setOf("AmneziaWG"),
    )

    private val _statusFlow = MutableStateFlow(EngineRuntimeStatus(id))
    override val statusFlow: StateFlow<EngineRuntimeStatus> = _statusFlow.asStateFlow()
    private val _statsFlow = MutableStateFlow(TrafficSnapshot.EMPTY)
    override val statsFlow: StateFlow<TrafficSnapshot> = _statsFlow.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var statsJob: Job? = null
    @Volatile private var handle: Int = -1

    override suspend fun initialize(context: EngineInitContext): Result<Unit> = withContext(Dispatchers.IO) {
        AwgNativeBridge.load()
    }

    override suspend fun validateConfiguration(raw: RawConfigPayload): ValidationResult {
        return runCatching {
            val parsed = AmneziaWgConfigConverter.parse(raw.content)
            ValidationResult(
                isValid = true,
                engineId = id,
                warnings = parsed.warnings,
            )
        }.getOrElse {
            ValidationResult(isValid = false, engineId = id, errors = listOf(it.message ?: "Invalid AmneziaWG config"))
        }
    }

    override suspend fun parseMetadata(raw: RawConfigPayload): Result<NormalizedServerProfile> = runCatching {
        val parsed = AmneziaWgConfigConverter.parse(raw.content)
        val ep = Regex("""(?im)^endpoint\s*=\s*(\S+)""").find(raw.content)?.groupValues?.get(1) ?: "unknown:51820"
        val host = if (ep.startsWith("[")) ep.substringBefore("]:").removePrefix("[") else ep.substringBeforeLast(':')
        val port = ep.substringAfterLast(':').toIntOrNull() ?: 51820
        val hash = MessageDigest.getInstance("SHA-256").digest(raw.content.toByteArray()).joinToString("") { "%02x".format(it) }
        NormalizedServerProfile(
            id = UUID.randomUUID().toString(),
            canonicalHash = hash,
            name = raw.sourceLabel.ifBlank { "AmneziaWG $host:$port" },
            engineId = id,
            protocol = ProtocolType.AMNEZIAWG,
            transport = TransportType.UDP,
            security = SecurityType.NOISE_AEAD,
            host = host,
            port = port,
            mtu = parsed.mtu,
            capabilityFlags = capabilities.flags,
            warnings = parsed.warnings,
            hasInlineSecrets = true,
            createdAtEpochMs = System.currentTimeMillis(),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
    }

    override suspend fun exportConfiguration(profile: NormalizedServerProfile, includeSecrets: Boolean): Result<String> =
        Result.failure(UnsupportedOperationException("Use repository raw config lookup for lossless AmneziaWG export"))

    override suspend fun probeHealth(
        profile: NormalizedServerProfile,
        credentials: ResolvedCredentials?,
        timeoutMs: Long,
    ): ProbeResult = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        runCatching {
            DatagramSocket().use { ds ->
                ds.soTimeout = timeoutMs.toInt().coerceIn(500, 5000)
                ds.connect(InetSocketAddress(profile.host, profile.port))
            }
            val rtt = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
            ProbeResult(profile.id, true, profile.lastLatencyMs ?: rtt, probeMethod = "awg-udp-resolve")
        }.getOrElse {
            ProbeResult(profile.id, false, lossPercent = 100f, probeMethod = "awg-udp-resolve", error = it.message)
        }
    }

    override suspend fun startConnection(
        request: ConnectionRequest,
        tunProvider: TunInterfaceProvider,
        protector: SocketProtector,
    ): Result<ActiveSessionHandle> = withContext(Dispatchers.IO) {
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STARTING, "Loading isolated libawg-go.so")
        AwgNativeBridge.load().getOrElse {
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.ENGINE_INIT_FAILED, it.message ?: "libawg-go.so unavailable", engineId = id))
            return@withContext Result.failure(it)
        }
        val parsed = runCatching {
            AmneziaWgConfigConverter.parse(
                request.rawConfig,
                listOfNotNull(request.profile.customDns, request.settings.primaryDns, request.settings.secondaryDns).distinct(),
            )
        }.getOrElse {
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.MTU_VIOLATION, it.message ?: "Invalid AWG params", engineId = id))
            return@withContext Result.failure(it)
        }
        val effectiveMtu = request.profile.mtu ?: parsed.mtu
        val tunPfd = tunProvider.openTun(
            TunOptions(
                sessionName = "VEGA · ${request.profile.name}",
                mtu = effectiveMtu,
                ipv4Address = parsed.ipv4Address,
                ipv4Prefix = parsed.ipv4Prefix,
                ipv6Address = parsed.ipv6Address,
                ipv6Prefix = parsed.ipv6Prefix,
                dnsServers = parsed.dnsServers,
                bypassLan = request.settings.bypassLan,
                blockIpv6OnIpv4Only = request.settings.blockIpv6OnIpv4Only,
                splitTunnelMode = request.settings.splitTunnelMode,
                splitTunnelPackages = request.settings.splitTunnelPackages,
            ),
        ).getOrElse {
            return@withContext Result.failure(it)
        }
        val h = AwgNativeBridge.awgTurnOn("vega-awg0", tunPfd.detachFd(), parsed.uapiSettings)
        if (h < 0) {
            val err = IllegalStateException("awgTurnOn returned error $h")
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.TUN_CREATE_FAILED, err.message!!, engineId = id))
            return@withContext Result.failure(err)
        }
        handle = h
        runCatching {
            val fd4 = AwgNativeBridge.awgGetSocketV4(h)
            if (fd4 >= 0) protector.protectSocket(fd4)
            val fd6 = AwgNativeBridge.awgGetSocketV6(h)
            if (fd6 >= 0) protector.protectSocket(fd6)
        }
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.CONNECTED, "AmneziaWG active")
        startStats(h)
        Result.success(ActiveSessionHandle(request.sessionId, id, effectiveMtu = effectiveMtu, hasIpv6 = !parsed.ipv6Address.isNullOrBlank()))
    }

    private fun startStats(h: Int) {
        statsJob?.cancel()
        statsJob = scope.launch {
            var prevRx = 0L
            var prevTx = 0L
            var prevTs = System.currentTimeMillis()
            while (isActive && handle == h) {
                delay(500L)
                val cfg = runCatching { AwgNativeBridge.awgGetConfig(h) }.getOrNull().orEmpty()
                var rx = 0L
                var tx = 0L
                cfg.lineSequence().forEach { line ->
                    if (line.startsWith("rx_bytes=")) rx += line.substringAfter('=').toLongOrNull() ?: 0L
                    if (line.startsWith("tx_bytes=")) tx += line.substringAfter('=').toLongOrNull() ?: 0L
                }
                val now = System.currentTimeMillis()
                val dt = ((now - prevTs).coerceAtLeast(1L)) / 1000.0
                _statsFlow.value = TrafficSnapshot(
                    rxBytesPerSec = ((rx - prevRx).coerceAtLeast(0L) / dt).toLong(),
                    txBytesPerSec = ((tx - prevTx).coerceAtLeast(0L) / dt).toLong(),
                    totalRxBytes = rx,
                    totalTxBytes = tx,
                    activeEngineId = id,
                    timestampEpochMs = now,
                )
                prevRx = rx
                prevTx = tx
                prevTs = now
            }
        }
    }

    override suspend fun stopConnection(): Result<Unit> = withContext(Dispatchers.IO) {
        statsJob?.cancel()
        statsJob = null
        val h = handle
        handle = -1
        if (h >= 0) runCatching { AwgNativeBridge.awgTurnOff(h) }
        _statsFlow.value = TrafficSnapshot.EMPTY
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STOPPED)
        Result.success(Unit)
    }

    override suspend fun dispose() {
        stopConnection()
    }
}
