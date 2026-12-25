package com.vegavpn.engine.xray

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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder

object XrayConfigTranslator {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Strict Mux safety guard: never enable Mux over XTLS Vision, gRPC, H2, XHTTP/SplitHTTP, or QUIC.
     */
    fun isMuxSafe(network: String, flow: String?): Boolean {
        if (!flow.isNullOrBlank() && flow.contains("vision", ignoreCase = true)) return false
        return network.lowercase() !in setOf("xhttp", "splithttp", "grpc", "h2", "http", "quic")
    }

    fun buildLocalSocksConfig(
        rawConfig: String,
        localSocksPort: Int,
        socksUsername: String? = null,
        socksPassword: String? = null,
        tlsFragmentEnabled: Boolean = false,
    ): String {
        val trimmed = rawConfig.trim()
        if (trimmed.startsWith("{")) return trimmed
        val useAuth = !socksUsername.isNullOrBlank() && !socksPassword.isNullOrBlank()
        val (proxyOutbound, useFragment) = when {
            trimmed.startsWith("vless://", true) -> buildVlessOutbound(trimmed, tlsFragmentEnabled)
            trimmed.startsWith("trojan://", true) -> buildTrojanOutbound(trimmed, tlsFragmentEnabled)
            trimmed.startsWith("vmess://", true) -> buildVmessOutbound(trimmed, tlsFragmentEnabled)
            trimmed.startsWith("ss://", true) -> buildShadowsocksOutbound(trimmed) to false
            else -> throw IllegalArgumentException("Unsupported Xray URI scheme (pass raw Xray JSON for custom configs)")
        }

        val root = buildJsonObject {
            putJsonObject("log") { put("loglevel", "warning") }
            putJsonArray("inbounds") {
                add(
                    buildJsonObject {
                        put("tag", "socks-in")
                        put("port", localSocksPort)
                        put("listen", "127.0.0.1")
                        put("protocol", "socks")
                        putJsonObject("settings") {
                            put("udp", true)
                            if (useAuth) {
                                put("auth", "password")
                                putJsonArray("accounts") {
                                    add(
                                        buildJsonObject {
                                            put("user", socksUsername)
                                            put("pass", socksPassword)
                                        },
                                    )
                                }
                            } else {
                                put("auth", "noauth")
                            }
                        }
                    },
                )
            }
            putJsonArray("outbounds") {
                add(proxyOutbound)
                if (useFragment) {
                    add(
                        buildJsonObject {
                            put("tag", "fragment-out")
                            put("protocol", "freedom")
                            putJsonObject("settings") {
                                putJsonObject("fragment") {
                                    put("packets", "tlshello")
                                    put("length", "100-200")
                                    put("interval", "10-20")
                                }
                            }
                            putJsonObject("streamSettings") {
                                putJsonObject("sockopt") {
                                    put("tcpNoDelay", true)
                                }
                            }
                        },
                    )
                }
                add(buildJsonObject { put("tag", "direct"); put("protocol", "freedom") })
                add(buildJsonObject { put("tag", "block"); put("protocol", "blackhole") })
            }
        }
        return root.toString()
    }

    private fun buildVlessOutbound(trimmed: String, tlsFragmentEnabled: Boolean): Pair<JsonObject, Boolean> {
        val uri = URI(trimmed.replace(" ", "%20"))
        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("VLESS URI missing host")
        val q = parseQuery(uri.rawQuery)
        val security = q["security"]?.lowercase() ?: "none"
        val port = if (uri.port > 0) uri.port else if (security == "tls" || security == "reality") 443 else 80
        val rawNetwork = q["type"]?.lowercase() ?: "tcp"
        val network = if (rawNetwork == "splithttp") "xhttp" else rawNetwork
        val useFragment = tlsFragmentEnabled && security == "tls"

        val obj = buildJsonObject {
            put("tag", "proxy")
            put("protocol", "vless")
            putJsonObject("settings") {
                putJsonArray("vnext") {
                    add(
                        buildJsonObject {
                            put("address", host)
                            put("port", port)
                            putJsonArray("users") {
                                add(
                                    buildJsonObject {
                                        put("id", uri.userInfo.orEmpty())
                                        put("encryption", q["encryption"]?.takeIf { it.isNotBlank() } ?: "none")
                                        q["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
                                    },
                                )
                            }
                        },
                    )
                }
            }
            put("streamSettings", buildStreamSettings(host, network, security, q, useFragment))
        }
        return obj to useFragment
    }

    private fun buildTrojanOutbound(trimmed: String, tlsFragmentEnabled: Boolean): Pair<JsonObject, Boolean> {
        val uri = URI(trimmed.replace(" ", "%20"))
        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("Trojan URI missing host")
        val port = if (uri.port > 0) uri.port else 443
        val q = parseQuery(uri.rawQuery)
        val security = q["security"]?.lowercase() ?: "tls"
        val rawNetwork = q["type"]?.lowercase() ?: "tcp"
        val network = if (rawNetwork == "splithttp") "xhttp" else rawNetwork
        val useFragment = tlsFragmentEnabled && security == "tls"
        val obj = buildJsonObject {
            put("tag", "proxy")
            put("protocol", "trojan")
            putJsonObject("settings") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("address", host)
                            put("port", port)
                            put("password", uri.userInfo.orEmpty())
                        },
                    )
                }
            }
            put("streamSettings", buildStreamSettings(host, network, security, q, useFragment))
        }
        return obj to useFragment
    }

    private fun buildVmessOutbound(trimmed: String, tlsFragmentEnabled: Boolean): Pair<JsonObject, Boolean> {
        val rawB64 = trimmed.substringAfter("://").substringBefore('#').trim()
        val padded = rawB64.replace('-', '+').replace('_', '/').let {
            if (it.length % 4 == 0) it else it + "=".repeat(4 - it.length % 4)
        }
        val decoded = String(java.util.Base64.getDecoder().decode(padded), Charsets.UTF_8)
        val obj = json.parseToJsonElement(decoded) as JsonObject
        val host = obj["add"]?.let { (it as JsonPrimitive).content } ?: error("VMess missing add")
        val port = obj["port"]?.let { (it as JsonPrimitive).content.toInt() } ?: error("VMess missing port")
        val id = obj["id"]?.let { (it as JsonPrimitive).content } ?: error("VMess missing id")
        val aid = obj["aid"]?.let { (it as JsonPrimitive).content.toIntOrNull() } ?: 0
        val tls = obj["tls"]?.let { (it as JsonPrimitive).content.equals("tls", true) } ?: false
        val security = if (tls) "tls" else "none"
        val net = obj["net"]?.let { (it as JsonPrimitive).content.lowercase() } ?: "tcp"
        val sni = obj["sni"]?.let { (it as JsonPrimitive).content }.orEmpty().ifBlank { host }
        val q = buildMap {
            put("sni", sni)
            obj["path"]?.let { (it as JsonPrimitive).content }?.let { put("path", it) }
            obj["host"]?.let { (it as JsonPrimitive).content }?.let { put("host", it) }
            obj["fp"]?.let { (it as JsonPrimitive).content }?.let { put("fp", it) }
            obj["alpn"]?.let { (it as JsonPrimitive).content }?.let { put("alpn", it) }
        }
        val useFragment = tlsFragmentEnabled && tls
        val out = buildJsonObject {
            put("tag", "proxy")
            put("protocol", "vmess")
            putJsonObject("settings") {
                putJsonArray("vnext") {
                    add(
                        buildJsonObject {
                            put("address", host)
                            put("port", port)
                            putJsonArray("users") {
                                add(
                                    buildJsonObject {
                                        put("id", id)
                                        put("alterId", aid)
                                        put("security", "auto")
                                    },
                                )
                            }
                        },
                    )
                }
            }
            put("streamSettings", buildStreamSettings(host, net, security, q, useFragment))
        }
        return out to useFragment
    }

    private fun buildShadowsocksOutbound(trimmed: String): JsonObject {
        val withoutFrag = trimmed.substringBefore('#').substringAfter("ss://")
        val (method, password, host, port) = if (withoutFrag.contains('@')) {
            val u = withoutFrag.substringBefore('@')
            val hp = withoutFrag.substringAfter('@').substringBefore('?')
            val dec = if (u.contains(':')) u else decodeB64Loose(u)
            val h = if (hp.startsWith("[")) hp.substringBefore("]:").removePrefix("[") else hp.substringBeforeLast(':')
            listOf(dec.substringBefore(':'), dec.substringAfter(':'), h, hp.substringAfterLast(':'))
        } else {
            val dec = decodeB64Loose(withoutFrag.substringBefore('?'))
            val u = dec.substringBeforeLast('@')
            val hp = dec.substringAfterLast('@')
            val h = if (hp.startsWith("[")) hp.substringBefore("]:").removePrefix("[") else hp.substringBeforeLast(':')
            listOf(u.substringBefore(':'), u.substringAfter(':'), h, hp.substringAfterLast(':'))
        }
        return buildJsonObject {
            put("tag", "proxy")
            put("protocol", "shadowsocks")
            putJsonObject("settings") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("address", host)
                            put("port", port.toInt())
                            put("method", method)
                            put("password", password)
                        },
                    )
                }
            }
        }
    }

    private fun buildStreamSettings(
        host: String,
        network: String,
        security: String,
        q: Map<String, String>,
        useFragment: Boolean,
    ): JsonObject = buildJsonObject {
        put("network", network)
        put("security", security)
        putJsonObject("sockopt") {
            put("tcpNoDelay", true)
            put("tcpKeepAliveInterval", 30)
            put("tcpKeepAliveIdle", 60)
            if (useFragment) {
                put("dialerProxy", "fragment-out")
            }
        }
        if (security == "reality") {
            putJsonObject("realitySettings") {
                put("serverName", q["sni"]?.takeIf { it.isNotBlank() } ?: host)
                put("fingerprint", q["fp"]?.takeIf { it.isNotBlank() } ?: "chrome")
                put("publicKey", q["pbk"].orEmpty())
                put("shortId", q["sid"].orEmpty())
                q["spx"]?.takeIf { it.isNotBlank() }?.let { put("spiderX", it) }
            }
        } else if (security == "tls") {
            putJsonObject("tlsSettings") {
                put("serverName", q["sni"]?.takeIf { it.isNotBlank() } ?: host)
                put("fingerprint", q["fp"]?.takeIf { it.isNotBlank() } ?: "chrome")
                if (q["insecure"] == "1" || q["allowinsecure"] == "1") {
                    put("allowInsecure", true)
                }
                q["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
                    putJsonArray("alpn") {
                        alpn.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                            add(JsonPrimitive(it))
                        }
                    }
                }
            }
        }
        when (network) {
            "xhttp" -> {
                putJsonObject("xhttpSettings") {
                    put("path", q["path"] ?: "/")
                    q["host"]?.takeIf { it.isNotBlank() }?.let { put("host", it) }
                    q["mode"]?.takeIf { it.isNotBlank() }?.let { put("mode", it) }
                    q["extra"]?.takeIf { it.isNotBlank() }?.let { rawExtra ->
                        val extraObj = runCatching { json.parseToJsonElement(rawExtra) as? JsonObject }.getOrNull()
                        if (extraObj != null) put("extra", extraObj)
                    }
                }
            }
            "kcp" -> {
                putJsonObject("kcpSettings") {
                    q["seed"]?.takeIf { it.isNotBlank() }?.let { put("seed", it) }
                    putJsonObject("header") {
                        put("type", q["headertype"]?.takeIf { it.isNotBlank() } ?: "none")
                    }
                }
            }
            "ws", "websocket" -> {
                putJsonObject("wsSettings") {
                    put("path", q["path"] ?: "/")
                    q["host"]?.takeIf { it.isNotBlank() }?.let { h ->
                        putJsonObject("headers") { put("Host", h) }
                    }
                }
            }
            "grpc" -> {
                putJsonObject("grpcSettings") {
                    put("serviceName", q["servicename"] ?: q["path"].orEmpty())
                    if (q["mode"] == "multi") put("multiMode", true)
                }
            }
        }
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> =
        rawQuery.orEmpty().split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            URLDecoder.decode(part.substring(0, idx), "UTF-8").lowercase() to
                URLDecoder.decode(part.substring(idx + 1), "UTF-8")
        }.toMap()

    private fun decodeB64Loose(text: String): String {
        val padded = text.replace('-', '+').replace('_', '/').let {
            if (it.length % 4 == 0) it else it + "=".repeat(4 - it.length % 4)
        }
        return String(java.util.Base64.getDecoder().decode(padded), Charsets.UTF_8)
    }
}

/**
 * Xray-core secondary engine running as an ON-DEMAND ISOLATED CHILD PROCESS
 * (`libxray_bin.so` packaged in `applicationInfo.nativeLibraryDir`, proven v2rayNG pattern).
 * Exposes loopback SOCKS5 `127.0.0.1:<ephemeral>` bridged via `:engine:tunbridge`
 * (`hev-socks5-tunnel`) into VegaVpnService.
 * Stopping the tunnel kills the child process and returns 100% of native RAM immediately.
 */
class XrayEngine : VpnEngine {
    override val id: EngineId = EngineId.XRAY
    override val displayName: String = EngineId.XRAY.displayName
    override val engineVersion: String = "v26.11.9 (isolated child process)"

    override val capabilities: EngineCapabilities = EngineCapabilities(
        flags = setOf(
            CapabilityFlag.FULL_TCP,
            CapabilityFlag.FULL_UDP,
            CapabilityFlag.DOMAIN_SPLIT_ROUTING,
            CapabilityFlag.TLS_ENCRYPTED,
            CapabilityFlag.AEAD_CIPHER,
            CapabilityFlag.ENCRYPTED_DNS,
            CapabilityFlag.OBFUSCATED,
            CapabilityFlag.XHTTP_TRANSPORT,
        ),
        supportsPerAppSplitTunnel = true,
        supportsCustomDns = true,
        usesTunBridge = true,
        maxRecommendedMtu = 1400,
        supportedProtocols = setOf("VLESS-XHTTP", "SplitHTTP", "VMess", "Trojan", "SS-2022", "Hysteria2"),
    )

    private val _statusFlow = MutableStateFlow(EngineRuntimeStatus(id))
    override val statusFlow: StateFlow<EngineRuntimeStatus> = _statusFlow.asStateFlow()
    private val _statsFlow = MutableStateFlow(TrafficSnapshot.EMPTY)
    override val statsFlow: StateFlow<TrafficSnapshot> = _statsFlow.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var statsJob: Job? = null
    @Volatile private var process: Process? = null
    @Volatile private var workDir: File? = null
    @Volatile private var binaryFile: File? = null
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
                IllegalStateException("Xray-core executable ($BINARY_NAME) is not packaged in nativeLibraryDir for this ABI."),
            )
        }
        Result.success(Unit)
    }

    override suspend fun validateConfiguration(raw: RawConfigPayload): ValidationResult {
        return runCatching {
            XrayConfigTranslator.buildLocalSocksConfig(raw.content, 10808)
            ValidationResult(isValid = true, engineId = id)
        }.getOrElse {
            ValidationResult(isValid = false, engineId = id, errors = listOf(it.message ?: "Invalid Xray config"))
        }
    }

    override suspend fun parseMetadata(raw: RawConfigPayload): Result<NormalizedServerProfile> =
        Result.failure(UnsupportedOperationException("Use UniversalConfigParser"))

    override suspend fun exportConfiguration(profile: NormalizedServerProfile, includeSecrets: Boolean): Result<String> =
        Result.failure(UnsupportedOperationException("Use repository raw config lookup"))

    override suspend fun probeHealth(
        profile: NormalizedServerProfile,
        credentials: ResolvedCredentials?,
        timeoutMs: Long,
    ): ProbeResult = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        runCatching {
            Socket().use { it.connect(InetSocketAddress(profile.host, profile.port), timeoutMs.toInt().coerceIn(500, 8000)) }
            val rtt = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
            ProbeResult(
                serverId = profile.id,
                reachable = true,
                latencyMs = rtt,
                probeMethod = "tcp-connect",
                verificationState = ServerVerificationState.NETWORK_REACHABLE,
            )
        }.getOrElse {
            ProbeResult(profile.id, false, lossPercent = 100f, probeMethod = "tcp-connect", error = it.message)
        }
    }

    override suspend fun startConnection(
        request: ConnectionRequest,
        tunProvider: TunInterfaceProvider,
        protector: SocketProtector,
    ): Result<ActiveSessionHandle> = withContext(Dispatchers.IO) {
        val bin = binaryFile
        if (bin == null || !bin.exists()) {
            val err = IllegalStateException("$BINARY_NAME not packaged in nativeLibraryDir")
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.ENGINE_UNAVAILABLE, err.message!!, engineId = id))
            return@withContext Result.failure(err)
        }
        val dir = workDir ?: return@withContext Result.failure(IllegalStateException("Engine not initialized"))
        val localPort = ServerSocket(0).use { it.localPort }
        val socksAuth = TunBridgeController.generateSessionCredentials()
        val jsonConfig = runCatching {
            XrayConfigTranslator.buildLocalSocksConfig(
                rawConfig = request.rawConfig,
                localSocksPort = localPort,
                socksUsername = socksAuth.username,
                socksPassword = socksAuth.password,
                tlsFragmentEnabled = request.settings.tlsFragmentEnabled,
            )
        }.getOrElse {
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.CONFIG_INVALID, it.message ?: "Xray config error", engineId = id))
            return@withContext Result.failure(it)
        }

        val configFile = File(dir, "xray-runtime.json")
        configFile.writeText(jsonConfig)
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STARTING, "Spawning isolated Xray child process on 127.0.0.1:$localPort")

        val proc = runCatching {
            ProcessBuilder(bin.absolutePath, "run", "-c", configFile.absolutePath)
                .directory(dir)
                .redirectErrorStream(true)
                .apply {
                    environment()["XRAY_LOCATION_ASSET"] = dir.absolutePath
                    environment()["GOMEMLIMIT"] = if (request.isLowRamDevice) "96MiB" else "192MiB"
                }
                .start()
        }.getOrElse { err ->
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.ENGINE_INIT_FAILED, err.message ?: "Failed spawning $BINARY_NAME", engineId = id))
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
                            logFn?.invoke("D", "xray", clean)
                        }
                    }
                }
            }
        }.apply { isDaemon = true; name = "vega-xray-log" }.start()

        if (!waitForLoopbackPort(localPort, timeoutMs = 4500L)) {
            val tailErr = synchronized(recentOutput) { recentOutput.takeLast(3).joinToString(" | ") }
            stopConnection()
            val detail = if (tailErr.isNotBlank()) "Xray failed: $tailErr" else "Xray child process failed to open SOCKS5 port 127.0.0.1:$localPort"
            val err = IllegalStateException(detail)
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.ENGINE_INIT_FAILED, detail, engineId = id))
            return@withContext Result.failure(err)
        }

        val effectiveMtu = request.profile.mtu ?: 1400
        val tunPfd = tunProvider.openTun(
            TunOptions(
                sessionName = "VEGA · ${request.profile.name}",
                mtu = effectiveMtu,
                dnsServers = listOfNotNull(request.profile.customDns, request.settings.primaryDns, request.settings.secondaryDns).distinct(),
                bypassLan = request.settings.bypassLan,
                blockIpv6OnIpv4Only = request.settings.blockIpv6OnIpv4Only,
                splitTunnelMode = request.settings.splitTunnelMode,
                splitTunnelPackages = request.settings.splitTunnelPackages,
            ),
        ).getOrElse { err ->
            stopConnection()
            return@withContext Result.failure(err)
        }

        TunBridgeController.start(
            configDir = File(dir, "tunbridge"),
            tunFd = tunPfd.detachFd(),
            config = TunBridgeController.BridgeConfig(
                mtu = 8500,
                socksPort = localPort,
                socksUsername = socksAuth.username,
                socksPassword = socksAuth.password,
                ipv6Address = if (request.settings.blockIpv6OnIpv4Only) null else "fd00:10:10::2",
                mapDnsAddress = request.settings.primaryDns,
                isLowRamDevice = request.isLowRamDevice,
                enableUdpInTcp = false,
            ),
        ).getOrElse { err ->
            stopConnection()
            return@withContext Result.failure(err)
        }

        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.CONNECTED, "Xray child process + hev-socks5-tunnel active", localSocksPort = localPort)
        startBridgeStatsPolling()
        Result.success(
            ActiveSessionHandle(
                sessionId = request.sessionId,
                engineId = id,
                localSocksPort = localPort,
                usesTunBridge = true,
                effectiveMtu = effectiveMtu,
                hasIpv6 = !request.settings.blockIpv6OnIpv4Only,
            ),
        )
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
            delay(150L)
        }
        return false
    }

    private fun startBridgeStatsPolling() {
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
        workDir?.let { File(it, "xray-runtime.json").delete() }
        _statsFlow.value = TrafficSnapshot.EMPTY
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STOPPED)
        Result.success(Unit)
    }

    override suspend fun dispose() {
        stopConnection()
    }

    companion object {
        const val BINARY_NAME = "libxray_bin.so"
    }
}
