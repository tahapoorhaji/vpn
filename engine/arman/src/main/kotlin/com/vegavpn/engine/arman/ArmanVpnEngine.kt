package com.vegavpn.engine.arman

import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.EngineCapabilities
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.EngineRuntimeStatus
import com.vegavpn.core.model.ErrorCode
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProbeResult
import com.vegavpn.core.model.RawConfigPayload
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.ServerVerificationState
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
import com.vegavpn.engine.tunbridge.TunBridgeController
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
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Arman VPN Go Core adapter (https://github.com/armanlife/arman-vpn-client, v1.0.24+).
 * Runs as an ON-DEMAND ISOLATED CHILD PROCESS (`libarman_bin.so` in `nativeLibraryDir`,
 * Flutter UI strictly stripped), exposing a loopback SOCKS5 proxy piped via
 * `:engine:tunbridge` (`hev-socks5-tunnel`) with explicit `mapdns` & TCP-DNS fallback
 * so UDP-restricted endpoints never leak or timeout DNS.
 *
 * Distinct from paid Mozilla VPN (Mullvad WireGuard) and Firefox built-in browser proxy.
 * ZERO fake logins, tokens, or quotas.
 */
class ArmanVpnEngine : VpnEngine {
    override val id: EngineId = EngineId.ARMAN_VPN
    override val displayName: String = EngineId.ARMAN_VPN.displayName
    override val engineVersion: String = "v1.0.24 (isolated child process)"

    override val capabilities: EngineCapabilities = EngineCapabilities(
        flags = setOf(
            CapabilityFlag.FULL_TCP,
            CapabilityFlag.TLS_ENCRYPTED,
            CapabilityFlag.ENCRYPTED_DNS,
            CapabilityFlag.ACCOUNT_BASED,
            CapabilityFlag.RESTRICTED_PORTS,
            CapabilityFlag.REQUIRES_CREDENTIALS,
        ),
        supportsPerAppSplitTunnel = true,
        supportsCustomDns = true,
        usesTunBridge = true,
        maxRecommendedMtu = 1400,
        supportedProtocols = setOf("HTTP/1.1", "HTTP/2", "HTTP/3 (QUIC)"),
        allowedTcpPorts = setOf(80, 443, 8080, 8443),
        allowedUdpPortRanges = listOf("80", "443", "3478", "8080", "8443", "49152-65534"),
    )

    private val _statusFlow = MutableStateFlow(EngineRuntimeStatus(id))
    override val statusFlow: StateFlow<EngineRuntimeStatus> = _statusFlow.asStateFlow()
    private val _statsFlow = MutableStateFlow(TrafficSnapshot.EMPTY)
    override val statsFlow: StateFlow<TrafficSnapshot> = _statsFlow.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var statsJob: Job? = null
    @Volatile private var workDir: File? = null
    @Volatile private var binaryFile: File? = null
    @Volatile private var process: Process? = null
    @Volatile private var logFn: ((String, String, String) -> Unit)? = null
    private val recentOutput = ArrayDeque<String>(40)

    fun isBinaryPackaged(): Boolean = binaryFile?.let { it.exists() && it.canExecute() } == true

    override suspend fun initialize(context: EngineInitContext): Result<Unit> = withContext(Dispatchers.IO) {
        workDir = context.workingDir
        logFn = context.logger
        val bin = File(context.appContext.applicationInfo.nativeLibraryDir, BINARY_NAME)
        binaryFile = bin
        if (!bin.exists()) {
            return@withContext Result.failure(
                IllegalStateException("Arman VPN Go core executable ($BINARY_NAME) is not packaged in nativeLibraryDir for this ABI."),
            )
        }
        Result.success(Unit)
    }

    override suspend fun validateConfiguration(raw: RawConfigPayload): ValidationResult {
        return ValidationResult(
            isValid = true,
            engineId = id,
            warnings = listOf(
                "Arman VPN restricts ports to TCP 80/443/8080/8443 & UDP 80/443/3478/8080/8443/49152-65534 (no SSH 22 or SMTP/IMAP). Excluded from Gaming profile.",
            ),
            requiresCredentials = true,
        )
    }

    override suspend fun parseMetadata(raw: RawConfigPayload): Result<NormalizedServerProfile> =
        Result.failure(UnsupportedOperationException("Use Arman VPN Login & Account screen"))

    override suspend fun exportConfiguration(profile: NormalizedServerProfile, includeSecrets: Boolean): Result<String> =
        Result.failure(UnsupportedOperationException("Mozilla Account tokens remain strictly inside the Credential Vault"))

    override suspend fun probeHealth(
        profile: NormalizedServerProfile,
        credentials: ResolvedCredentials?,
        timeoutMs: Long,
    ): ProbeResult = withContext(Dispatchers.IO) {
        if (credentials?.oauthToken.isNullOrBlank()) {
            return@withContext ProbeResult(
                serverId = profile.id,
                reachable = false,
                lossPercent = 100f,
                probeMethod = "arman-auth",
                error = "Mozilla Account sign-in required",
                verificationState = ServerVerificationState.UNVERIFIED,
            )
        }
        val t0 = System.nanoTime()
        runCatching {
            Socket().use { it.connect(InetSocketAddress(profile.host, profile.port), timeoutMs.toInt().coerceIn(500, 5000)) }
            val rtt = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
            ProbeResult(
                serverId = profile.id,
                reachable = true,
                latencyMs = rtt,
                probeMethod = "arman-h2-tcp",
                verificationState = ServerVerificationState.NETWORK_REACHABLE,
            )
        }.getOrElse {
            ProbeResult(profile.id, false, lossPercent = 100f, probeMethod = "arman-h2-tcp", error = it.message)
        }
    }

    override suspend fun startConnection(
        request: ConnectionRequest,
        tunProvider: TunInterfaceProvider,
        protector: SocketProtector,
    ): Result<ActiveSessionHandle> = withContext(Dispatchers.IO) {
        val bin = binaryFile
        if (bin == null || !bin.exists()) {
            val err = IllegalStateException("$BINARY_NAME not packaged in nativeLibraryDir.")
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.ENGINE_UNAVAILABLE, err.message!!, engineId = id))
            return@withContext Result.failure(err)
        }
        val token = request.credentials?.oauthToken
        if (token.isNullOrBlank()) {
            val err = IllegalStateException("Please sign in with your Firefox Account first.")
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.AUTH_FAILED, err.message!!, engineId = id))
            return@withContext Result.failure(err)
        }
        val refreshToken = request.credentials?.extraFields?.get("refresh_token").orEmpty()
        val email = request.credentials?.username.orEmpty()
        val dir = workDir ?: return@withContext Result.failure(IllegalStateException("Engine not initialized"))
        val localPort = ServerSocket(0).use { it.localPort }

        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STARTING, "Starting Firefox VPN relay on 127.0.0.1:$localPort")
        val proc = runCatching {
            ProcessBuilder(bin.absolutePath, "--data-dir", dir.absolutePath, "--socks", "127.0.0.1:$localPort")
                .directory(dir)
                .redirectErrorStream(true)
                .apply {
                    environment()["ARMAN_TOKEN"] = token
                    if (refreshToken.isNotBlank()) environment()["ARMAN_REFRESH_TOKEN"] = refreshToken
                    if (email.isNotBlank()) environment()["FXA_EMAIL"] = email
                    environment()["GOMEMLIMIT"] = if (request.isLowRamDevice) "64MiB" else "128MiB"
                }
                .start()
        }.getOrElse { err ->
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.ENGINE_INIT_FAILED, err.message ?: "Arman spawn failed", engineId = id))
            return@withContext Result.failure(err)
        }
        process = proc
        synchronized(recentOutput) { recentOutput.clear() }
        Thread {
            runCatching {
                proc.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        val clean = line.trim()
                        if (clean.isNotEmpty()) {
                            synchronized(recentOutput) {
                                if (recentOutput.size >= 40) recentOutput.removeFirst()
                                recentOutput.addLast(clean)
                            }
                            logFn?.invoke("D", "arman", clean)
                        }
                    }
                }
            }
        }.apply { isDaemon = true; name = "vega-arman-log" }.start()

        if (!waitForLoopbackPort(localPort, timeoutMs = 12_000L)) {
            val tailErr = synchronized(recentOutput) { recentOutput.takeLast(3).joinToString(" | ") }
            stopConnection()
            val detail = if (tailErr.isNotBlank()) {
                "Firefox relay failed: $tailErr"
            } else {
                "Firefox relay did not start on 127.0.0.1:$localPort (check sign-in or internet connection)."
            }
            val err = IllegalStateException(detail)
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.AUTH_FAILED, detail, engineId = id))
            return@withContext Result.failure(err)
        }

        val tunPfd = tunProvider.openTun(
            TunOptions(
                sessionName = "VEGA · Arman VPN",
                mtu = 1400,
                dnsServers = listOf(request.settings.primaryDns),
                bypassLan = request.settings.bypassLan,
                blockIpv6OnIpv4Only = true,
                splitTunnelMode = request.settings.splitTunnelMode,
                splitTunnelPackages = request.settings.splitTunnelPackages,
            ),
        ).getOrElse {
            stopConnection()
            return@withContext Result.failure(it)
        }

        // Explicitly enable mapdns + TCP-DNS fallback for UDP-restricted Arman VPN infrastructure
        TunBridgeController.start(
            configDir = File(dir, "tunbridge"),
            tunFd = tunPfd.detachFd(),
            config = TunBridgeController.BridgeConfig(
                mtu = 8500,
                socksPort = localPort,
                ipv6Address = null,
                mapDnsAddress = request.settings.primaryDns,
                isLowRamDevice = request.isLowRamDevice,
                enableUdpInTcp = true,
            ),
        ).getOrElse {
            stopConnection()
            return@withContext Result.failure(it)
        }

        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.CONNECTED, "Arman VPN via Mozilla Fastly CDN", localSocksPort = localPort)
        startStats()
        Result.success(ActiveSessionHandle(request.sessionId, id, localSocksPort = localPort, usesTunBridge = true, effectiveMtu = 1400, hasIpv6 = false))
    }

    private suspend fun waitForLoopbackPort(port: Int, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (process?.isAlive != true) return false
            val ok = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 200) }
                true
            }.getOrDefault(false)
            if (ok) return true
            delay(200L)
        }
        return false
    }

    private fun startStats() {
        statsJob?.cancel()
        statsJob = scope.launch {
            var prevRx = 0L
            var prevTx = 0L
            var prevTs = System.currentTimeMillis()
            while (isActive && process?.isAlive == true) {
                delay(500L)
                val st = TunBridgeController.getStats()
                val now = System.currentTimeMillis()
                val dt = ((now - prevTs).coerceAtLeast(1L)) / 1000.0
                _statsFlow.value = TrafficSnapshot(
                    rxBytesPerSec = ((st.rxBytes - prevRx).coerceAtLeast(0L) / dt).toLong(),
                    txBytesPerSec = ((st.txBytes - prevTx).coerceAtLeast(0L) / dt).toLong(),
                    totalRxBytes = st.rxBytes,
                    totalTxBytes = st.txBytes,
                    activeEngineId = id,
                    timestampEpochMs = now,
                )
                prevRx = st.rxBytes
                prevTx = st.txBytes
                prevTs = now
            }
        }
    }

    override suspend fun stopConnection(): Result<Unit> = withContext(Dispatchers.IO) {
        statsJob?.cancel()
        statsJob = null
        TunBridgeController.stop()
        val p = process
        process = null
        if (p != null) {
            runCatching { p.destroy() }
            delay(200L)
            if (p.isAlive) {
                runCatching { p.destroyForcibly() }
            }
        }
        _statsFlow.value = TrafficSnapshot.EMPTY
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STOPPED)
        Result.success(Unit)
    }

    override suspend fun dispose() {
        stopConnection()
    }

    data class FirefoxTokenResult(
        val email: String,
        val accessToken: String,
        val refreshToken: String,
        val scope: String,
        val expiresIn: Int,
    )

    companion object {
        const val BINARY_NAME = "libarman_bin.so"
        const val FXA_LOGIN_URL = "https://accounts.firefox.com/?context=fx_desktop_v3&service=sync&action=email"
        const val FXA_MOBILE_USER_AGENT = "Mozilla/5.0 (Android 14; Mobile; rv:145.0) Gecko/145.0 Firefox/145.0"

        /**
         * Exchanges a real Firefox Accounts sessionToken captured from accounts.firefox.com
         * WebChannel for offline OAuth tokens using the upstream `arman-vpn-client/core/internal/fxa`
         * Go helper inside `libarman_bin.so --fxa-exchange` (zero manual token pasting, zero secrets in argv).
         */
        suspend fun exchangeFirefoxSession(
            appContext: android.content.Context,
            email: String,
            sessionToken: String,
        ): Result<FirefoxTokenResult> = withContext(Dispatchers.IO) {
            val bin = File(appContext.applicationInfo.nativeLibraryDir, BINARY_NAME)
            if (!bin.exists()) {
                return@withContext Result.failure(IllegalStateException("Firefox VPN helper is not available on this device."))
            }
            val dataDir = File(appContext.noBackupFilesDir, "arman_core").apply { mkdirs() }
            val proc = runCatching {
                ProcessBuilder(bin.absolutePath, "--data-dir", dataDir.absolutePath, "--fxa-exchange")
                    .directory(dataDir)
                    .redirectErrorStream(false)
                    .apply {
                        environment()["FXA_SESSION_TOKEN"] = sessionToken
                        environment()["FXA_EMAIL"] = email
                        environment()["GOMEMLIMIT"] = "64MiB"
                    }
                    .start()
            }.getOrElse { return@withContext Result.failure(it) }

            try {
                val stdout = proc.inputStream.bufferedReader().readText().trim()
                val stderr = proc.errorStream.bufferedReader().readText().trim()
                val code = proc.waitFor()
                if (code != 0) {
                    val msg = stderr.lineSequence().lastOrNull { it.isNotBlank() }?.removePrefix("error:")?.trim()
                        ?: "Firefox sign-in could not be completed."
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val line = stdout.lineSequence().lastOrNull { it.trim().startsWith("{") }
                    ?: return@withContext Result.failure(IllegalStateException("Empty sign-in response."))
                val obj = org.json.JSONObject(line)
                val access = obj.optString("access_token")
                if (access.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Missing access token in sign-in response."))
                }
                Result.success(
                    FirefoxTokenResult(
                        email = obj.optString("email", email),
                        accessToken = access,
                        refreshToken = obj.optString("refresh_token"),
                        scope = obj.optString("scope", "profile vpn"),
                        expiresIn = obj.optInt("expires_in", 0),
                    ),
                )
            } catch (e: Exception) {
                runCatching { proc.destroyForcibly() }
                Result.failure(e)
            }
        }
    }
}
