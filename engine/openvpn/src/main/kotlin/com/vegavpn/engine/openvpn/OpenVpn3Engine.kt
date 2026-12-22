package com.vegavpn.engine.openvpn

import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.EngineCapabilities
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.EngineRuntimeStatus
import com.vegavpn.core.model.ErrorCode
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProbeResult
import com.vegavpn.core.model.RawConfigPayload
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.TrafficSnapshot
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
import java.net.Socket

interface OpenVpnNativeCallback {
    fun onProtectSocket(fd: Int): Boolean
    fun onEvent(name: String, info: String, isError: Boolean)
    fun onEstablishTun(ipv4: String, prefix: Int, mtu: Int, dns: String): Int
}

object OpenVpn3NativeBridge {
    @Volatile
    private var loaded = false

    fun load(): Result<Unit> = runCatching {
        if (!loaded) {
            System.loadLibrary("vega_openvpn3")
            loaded = true
        }
    }

    external fun nativeVersion(): String
    external fun nativeEvalConfig(configContent: String): String
    external fun nativeStart(
        configContent: String,
        username: String?,
        password: String?,
        callback: OpenVpnNativeCallback,
    ): Int
    external fun nativeStop()
    external fun nativeStats(): LongArray
}

/**
 * Pure Kotlin .ovpn validator & directive auditor (lossless round-trip preserved).
 */
object OpenVpnConfigAuditor {
    fun audit(rawOvpn: String): ValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val lines = rawOvpn.lineSequence().map { it.trim() }.toList()
        if (lines.none { it.startsWith("remote ", true) }) {
            errors.add("Missing 'remote' directive")
        }
        if (lines.any { it.startsWith("comp-lzo", true) }) {
            warnings.add("Deprecated directive 'comp-lzo' (OpenVPN 3 recommends compression off)")
        }
        if (lines.any { it.contains("BF-CBC", true) || it.contains("DES-", true) }) {
            warnings.add("Weak legacy cipher (BF-CBC/DES); prefer AES-256-GCM or CHACHA20-POLY1305")
        }
        val needsCreds = lines.any { it.equals("auth-user-pass", true) || it.startsWith("auth-user-pass ", true) }
        return ValidationResult(
            isValid = errors.isEmpty(),
            engineId = EngineId.OPENVPN3,
            errors = errors,
            warnings = warnings,
            requiresCredentials = needsCreds,
        )
    }

    /**
     * Applies non-destructive runtime optimizations without altering the stored lossless .ovpn:
     * - Defaults to `allow-compression no` (optional `asym` when legacy toggle enabled).
     * - Prefers AEAD ciphers when `data-ciphers` is absent.
     * - Optional `mssfix 1360` for mobile carrier networks (OFF by default).
     */
    fun applyRuntimeOptions(
        rawOvpn: String,
        mobileMssfix: Boolean = false,
        legacyCompression: Boolean = false,
    ): String {
        val lines = rawOvpn.lineSequence().map { it.trim() }.toList()
        val extras = mutableListOf<String>()
        if (lines.none { it.startsWith("allow-compression", true) }) {
            extras.add(if (legacyCompression) "allow-compression asym" else "allow-compression no")
        }
        if (lines.none { it.startsWith("data-ciphers ", true) }) {
            extras.add("data-ciphers AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305")
        }
        if (mobileMssfix && lines.none { it.startsWith("mssfix", true) }) {
            extras.add("mssfix 1360")
        }
        if (extras.isEmpty()) return rawOvpn
        return buildString {
            append(rawOvpn.trimEnd())
            append('\n')
            extras.forEach { appendLine(it) }
        }
    }
}

class OpenVpn3Engine : VpnEngine {
    override val id: EngineId = EngineId.OPENVPN3
    override val displayName: String = EngineId.OPENVPN3.displayName
    override val engineVersion: String
        get() = runCatching {
            OpenVpn3NativeBridge.load().getOrThrow()
            OpenVpn3NativeBridge.nativeVersion()
        }.getOrDefault("3.11.8 (libvega_openvpn3.so pending NDK build)")

    override val capabilities: EngineCapabilities = EngineCapabilities(
        flags = setOf(
            CapabilityFlag.FULL_TCP,
            CapabilityFlag.FULL_UDP,
            CapabilityFlag.TLS_ENCRYPTED,
            CapabilityFlag.AEAD_CIPHER,
            CapabilityFlag.ENCRYPTED_DNS,
            CapabilityFlag.REQUIRES_CREDENTIALS,
        ),
        supportsPerAppSplitTunnel = true,
        supportsCustomDns = true,
        usesTunBridge = false,
        maxRecommendedMtu = 1400,
        supportedProtocols = setOf("OpenVPN UDP", "OpenVPN TCP", "tls-crypt", "tls-crypt-v2", "tls-auth"),
    )

    private val _statusFlow = MutableStateFlow(EngineRuntimeStatus(id))
    override val statusFlow: StateFlow<EngineRuntimeStatus> = _statusFlow.asStateFlow()
    private val _statsFlow = MutableStateFlow(TrafficSnapshot.EMPTY)
    override val statsFlow: StateFlow<TrafficSnapshot> = _statsFlow.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var statsJob: Job? = null
    @Volatile private var active = false

    override suspend fun initialize(context: EngineInitContext): Result<Unit> = withContext(Dispatchers.IO) {
        OpenVpn3NativeBridge.load()
    }

    override suspend fun validateConfiguration(raw: RawConfigPayload): ValidationResult {
        val local = OpenVpnConfigAuditor.audit(raw.content)
        if (!local.isValid) return local
        if (OpenVpn3NativeBridge.load().isSuccess) {
            val res = runCatching { OpenVpn3NativeBridge.nativeEvalConfig(raw.content) }.getOrNull()
            if (res != null && res.startsWith("ERROR:")) {
                return local.copy(isValid = false, errors = local.errors + res.removePrefix("ERROR:"))
            }
        }
        return local
    }

    override suspend fun parseMetadata(raw: RawConfigPayload): Result<NormalizedServerProfile> =
        Result.failure(UnsupportedOperationException("Use UniversalConfigParser"))

    override suspend fun exportConfiguration(profile: NormalizedServerProfile, includeSecrets: Boolean): Result<String> =
        Result.failure(UnsupportedOperationException("Use repository raw config lookup for lossless .ovpn export"))

    override suspend fun probeHealth(
        profile: NormalizedServerProfile,
        credentials: ResolvedCredentials?,
        timeoutMs: Long,
    ): ProbeResult = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        runCatching {
            if (profile.transport.name == "TCP") {
                Socket().use { it.connect(InetSocketAddress(profile.host, profile.port), timeoutMs.toInt().coerceIn(500, 6000)) }
            } else {
                DatagramSocket().use { it.soTimeout = timeoutMs.toInt().coerceIn(500, 5000); it.connect(InetSocketAddress(profile.host, profile.port)) }
            }
            val rtt = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
            ProbeResult(profile.id, true, rtt, probeMethod = "ovpn-${profile.transport.name.lowercase()}")
        }.getOrElse {
            ProbeResult(profile.id, false, lossPercent = 100f, probeMethod = "ovpn", error = it.message)
        }
    }

    override suspend fun startConnection(
        request: ConnectionRequest,
        tunProvider: TunInterfaceProvider,
        protector: SocketProtector,
    ): Result<ActiveSessionHandle> = withContext(Dispatchers.IO) {
        OpenVpn3NativeBridge.load().getOrElse {
            val err = IllegalStateException("OpenVPN 3 native library (libvega_openvpn3.so) is not packaged in this build.")
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.ENGINE_UNAVAILABLE, err.message!!, engineId = id))
            return@withContext Result.failure(err)
        }

        val callback = object : OpenVpnNativeCallback {
            override fun onProtectSocket(fd: Int): Boolean = protector.protectSocket(fd)

            override fun onEvent(name: String, info: String, isError: Boolean) {
                when {
                    name.equals("CONNECTED", true) -> {
                        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.CONNECTED, info)
                    }
                    name.equals("AUTH_FAILED", true) -> {
                        _statusFlow.value = EngineRuntimeStatus(
                            id,
                            EngineRuntimeStatus.Phase.ERROR,
                            error = VegaError(ErrorCode.AUTH_FAILED, "OpenVPN authentication failed: $info", engineId = id),
                        )
                    }
                    isError -> {
                        _statusFlow.value = EngineRuntimeStatus(
                            id,
                            EngineRuntimeStatus.Phase.ERROR,
                            error = VegaError(ErrorCode.TUN_CREATE_FAILED, "$name: $info", engineId = id),
                        )
                    }
                }
            }

            override fun onEstablishTun(ipv4: String, prefix: Int, mtu: Int, dns: String): Int {
                val pfd = tunProvider.openTun(
                    TunOptions(
                        sessionName = "VEGA · ${request.profile.name}",
                        mtu = request.profile.mtu ?: mtu,
                        ipv4Address = ipv4.ifBlank { "10.8.0.2" },
                        ipv4Prefix = prefix.coerceIn(1, 32),
                        dnsServers = listOfNotNull(
                            dns.takeIf { it.isNotBlank() },
                            request.profile.customDns,
                            request.settings.primaryDns,
                        ).distinct(),
                        bypassLan = request.settings.bypassLan,
                        blockIpv6OnIpv4Only = request.settings.blockIpv6OnIpv4Only,
                        splitTunnelMode = request.settings.splitTunnelMode,
                        splitTunnelPackages = request.settings.splitTunnelPackages,
                    ),
                ).getOrNull() ?: return -1
                return pfd.detachFd()
            }
        }

        val runtimeConfig = OpenVpnConfigAuditor.applyRuntimeOptions(
            rawOvpn = request.rawConfig,
            mobileMssfix = request.settings.ovpnMobileMssfix,
            legacyCompression = request.settings.ovpnLegacyCompression,
        )
        val rc = OpenVpn3NativeBridge.nativeStart(
            configContent = runtimeConfig,
            username = request.credentials?.username,
            password = request.credentials?.password,
            callback = callback,
        )
        if (rc != 0) {
            val err = IllegalStateException("OpenVPN 3 failed to start (code $rc)")
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.CONFIG_INVALID, err.message!!, engineId = id))
            return@withContext Result.failure(err)
        }
        active = true
        startStatsPolling()
        Result.success(ActiveSessionHandle(request.sessionId, id, effectiveMtu = request.profile.mtu ?: 1400))
    }

    private fun startStatsPolling() {
        statsJob?.cancel()
        statsJob = scope.launch {
            var prevRx = 0L
            var prevTx = 0L
            var prevTs = System.currentTimeMillis()
            while (isActive && active) {
                delay(500L)
                val arr = runCatching { OpenVpn3NativeBridge.nativeStats() }.getOrNull() ?: continue
                val rx = arr.getOrElse(0) { 0L }
                val tx = arr.getOrElse(1) { 0L }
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
        active = false
        statsJob?.cancel()
        statsJob = null
        runCatching { OpenVpn3NativeBridge.nativeStop() }
        _statsFlow.value = TrafficSnapshot.EMPTY
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STOPPED)
        Result.success(Unit)
    }

    override suspend fun dispose() {
        stopConnection()
    }
}
