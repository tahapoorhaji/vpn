package com.vegavpn.engine.singbox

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.lang.reflect.Proxy
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Primary proxy & modern TUN engine wrapping SagerNet/sing-box v1.14.10 (`libbox.aar`).
 * Aligned directly with the v1.14.10 `CommandServer` + `CommandServerHandler` +
 * `PlatformInterface` + `SetupOptions` + `OverrideOptions` API (`BoxService` was removed
 * in v1.14.10). Uses reflection only against `io.nekohasekai.libbox.*` so the Kotlin
 * module builds cleanly even when `libbox.aar` is not staged locally, while binding
 * directly to the real `CommandServer` runtime when packaged.
 * ZERO fake connections.
 */
class SingBoxEngine : VpnEngine {
    override val id: EngineId = EngineId.SING_BOX
    override val displayName: String = EngineId.SING_BOX.displayName
    override val engineVersion: String
        get() = runCatching {
            val libbox = Class.forName("io.nekohasekai.libbox.Libbox")
            libbox.getMethod("version").invoke(null) as? String ?: "1.14.10"
        }.getOrDefault("1.14.10 (libbox.aar pending build)")

    override val capabilities: EngineCapabilities = EngineCapabilities(
        flags = setOf(
            CapabilityFlag.FULL_TCP,
            CapabilityFlag.FULL_UDP,
            CapabilityFlag.IPV6_NATIVE,
            CapabilityFlag.DOMAIN_SPLIT_ROUTING,
            CapabilityFlag.TLS_ENCRYPTED,
            CapabilityFlag.AEAD_CIPHER,
            CapabilityFlag.ENCRYPTED_DNS,
            CapabilityFlag.OBFUSCATED,
            CapabilityFlag.WARP_NATIVE,
        ),
        supportsPerAppSplitTunnel = true,
        supportsCustomDns = true,
        usesTunBridge = false,
        maxRecommendedMtu = 1400,
        supportedProtocols = setOf("VLESS", "VMess", "Trojan", "Shadowsocks", "SS-2022", "Hysteria2", "TUIC", "AnyTLS", "SOCKS5", "HTTP", "WARP"),
    )

    private val _statusFlow = MutableStateFlow(EngineRuntimeStatus(id))
    override val statusFlow: StateFlow<EngineRuntimeStatus> = _statusFlow.asStateFlow()
    private val _statsFlow = MutableStateFlow(TrafficSnapshot.EMPTY)
    override val statsFlow: StateFlow<TrafficSnapshot> = _statsFlow.asStateFlow()

    @Volatile private var commandServerInstance: Any? = null
    @Volatile private var initialized = false

    fun isNativeLibraryPackaged(): Boolean =
        runCatching { Class.forName("io.nekohasekai.libbox.Libbox"); true }.getOrDefault(false)

    override suspend fun initialize(context: EngineInitContext): Result<Unit> = withContext(Dispatchers.IO) {
        if (initialized) return@withContext Result.success(Unit)
        if (!isNativeLibraryPackaged()) {
            return@withContext Result.failure(
                IllegalStateException("sing-box native library (libbox.aar) is not packaged in this build."),
            )
        }
        runCatching {
            val libbox = Class.forName("io.nekohasekai.libbox.Libbox")
            val setupOptsClass = Class.forName("io.nekohasekai.libbox.SetupOptions")
            val opts = setupOptsClass.getDeclaredConstructor().newInstance()
            setupOptsClass.getMethod("setBasePath", String::class.java).invoke(opts, context.workingDir.absolutePath)
            setupOptsClass.getMethod("setWorkingPath", String::class.java).invoke(opts, context.workingDir.absolutePath)
            setupOptsClass.getMethod("setTempPath", String::class.java).invoke(opts, context.cacheDir.absolutePath)
            runCatching { setupOptsClass.getMethod("setFixAndroidStack", Boolean::class.javaPrimitiveType).invoke(opts, true) }
            // v1.14.10 replaces setMemoryLimit(bool) with OOM killer memory limit on SetupOptions.
            if (context.isLowRamDevice) {
                runCatching { setupOptsClass.getMethod("setOomKillerEnabled", Boolean::class.javaPrimitiveType).invoke(opts, true) }
                runCatching { setupOptsClass.getMethod("setOomMemoryLimit", Long::class.javaPrimitiveType).invoke(opts, 64L * 1024L * 1024L) }
            }
            libbox.getMethod("setup", setupOptsClass).invoke(null, opts)
            initialized = true
        }
    }

    override suspend fun validateConfiguration(raw: RawConfigPayload): ValidationResult {
        return runCatching {
            val text = raw.content.trim()
            if (!text.startsWith("{")) {
                ValidationResult(isValid = text.contains("://"), engineId = id)
            } else {
                if (isNativeLibraryPackaged()) {
                    val libbox = Class.forName("io.nekohasekai.libbox.Libbox")
                    libbox.getMethod("checkConfig", String::class.java).invoke(null, text)
                }
                ValidationResult(isValid = true, engineId = id)
            }
        }.getOrElse {
            ValidationResult(isValid = false, engineId = id, errors = listOf(it.cause?.message ?: it.message ?: "Invalid sing-box config"))
        }
    }

    override suspend fun parseMetadata(raw: RawConfigPayload): Result<NormalizedServerProfile> =
        Result.failure(UnsupportedOperationException("Use UniversalConfigParser for metadata normalization"))

    override suspend fun exportConfiguration(profile: NormalizedServerProfile, includeSecrets: Boolean): Result<String> =
        Result.failure(UnsupportedOperationException("Use repository raw config lookup for lossless export"))

    override suspend fun probeHealth(
        profile: NormalizedServerProfile,
        credentials: ResolvedCredentials?,
        timeoutMs: Long,
    ): ProbeResult = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(profile.host, profile.port), timeoutMs.toInt().coerceIn(500, 8000))
            }
            val rtt = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
            ProbeResult(profile.id, true, rtt, probeMethod = "tcp-connect")
        }.getOrElse {
            ProbeResult(profile.id, false, lossPercent = 100f, probeMethod = "tcp-connect", error = it.message)
        }
    }

    override suspend fun startConnection(
        request: ConnectionRequest,
        tunProvider: TunInterfaceProvider,
        protector: SocketProtector,
    ): Result<ActiveSessionHandle> = withContext(Dispatchers.IO) {
        if (!isNativeLibraryPackaged()) {
            val err = IllegalStateException("libbox.aar not packaged in this APK")
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.ENGINE_UNAVAILABLE, err.message!!, engineId = id))
            return@withContext Result.failure(err)
        }
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STARTING, "Building sing-box config")
        val configJson = runCatching {
            SingBoxConfigTranslator.translateUriToConfig(
                rawConfig = request.rawConfig,
                protocol = request.profile.protocol,
                settings = request.settings,
                mtu = request.profile.mtu ?: 1400,
            )
        }.getOrElse {
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.CONFIG_INVALID, it.message ?: "Translation error", engineId = id))
            return@withContext Result.failure(it)
        }

        runCatching {
            val handlerClass = Class.forName("io.nekohasekai.libbox.CommandServerHandler")
            val platformInterfaceClass = Class.forName("io.nekohasekai.libbox.PlatformInterface")
            val overrideOptsClass = Class.forName("io.nekohasekai.libbox.OverrideOptions")

            val handlerProxy = Proxy.newProxyInstance(
                handlerClass.classLoader,
                arrayOf(handlerClass),
            ) { _, method, _ ->
                when (method.name) {
                    "serviceStop" -> {
                        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STOPPED)
                        null
                    }
                    "serviceReload" -> null
                    "getSystemProxyStatus" -> null
                    "setSystemProxyEnabled" -> null
                    "triggerNativeCrash" -> null
                    "writeDebugMessage" -> null
                    "connectSSHAgent" -> -1
                    else -> defaultReturn(method.returnType)
                }
            }

            val platformProxy = Proxy.newProxyInstance(
                platformInterfaceClass.classLoader,
                arrayOf(platformInterfaceClass),
            ) { _, method, args ->
                when (method.name) {
                    "autoDetectInterfaceControl" -> {
                        val fd = (args?.getOrNull(0) as? Int) ?: -1
                        protector.protectSocket(fd)
                        null
                    }
                    "openTun" -> {
                        val pfd = tunProvider.openTun(
                            TunOptions(
                                sessionName = "VEGA · ${request.profile.name}",
                                mtu = request.profile.mtu ?: 1400,
                                dnsServers = listOfNotNull(request.profile.customDns, request.settings.primaryDns, request.settings.secondaryDns).distinct(),
                                bypassLan = request.settings.bypassLan,
                                blockIpv6OnIpv4Only = request.settings.blockIpv6OnIpv4Only,
                                splitTunnelMode = request.settings.splitTunnelMode,
                                splitTunnelPackages = request.settings.splitTunnelPackages,
                            ),
                        ).getOrThrow()
                        pfd.detachFd()
                    }
                    "usePlatformAutoDetectInterfaceControl" -> true
                    "underNetworkExtension", "underAppStore", "includeAllNetworks", "usePlatformShell", "usePlatformBridge" -> false
                    "tailscaleHostname", "readSystemSSHHostKey", "lookupSFTPServer" -> ""
                    "localDNSTransport", "findConnectionOwner", "getInterfaces", "readWIFIState", "openShellSession", "lookupUser", "createBridge" -> null
                    "clearDNSCache", "sendNotification", "cancelNotification", "startDefaultInterfaceMonitor", "closeDefaultInterfaceMonitor", "startNeighborMonitor", "closeNeighborMonitor", "registerMyInterface", "checkPlatformShell" -> null
                    else -> defaultReturn(method.returnType)
                }
            }

            val libbox = Class.forName("io.nekohasekai.libbox.Libbox")
            val newServer = libbox.getMethod("newCommandServer", handlerClass, platformInterfaceClass)
            val commandServer = newServer.invoke(null, handlerProxy, platformProxy)
            commandServer.javaClass.getMethod("start").invoke(commandServer)

            val overrideOpts = overrideOptsClass.getDeclaredConstructor().newInstance()
            runCatching { overrideOptsClass.getMethod("setAutoRedirect", Boolean::class.javaPrimitiveType).invoke(overrideOpts, false) }
            commandServer.javaClass
                .getMethod("startOrReloadService", String::class.java, overrideOptsClass)
                .invoke(commandServer, configJson, overrideOpts)

            commandServerInstance = commandServer
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.CONNECTED, "sing-box active")
            ActiveSessionHandle(
                sessionId = request.sessionId,
                engineId = id,
                effectiveMtu = request.profile.mtu ?: 1400,
                hasIpv6 = !request.settings.blockIpv6OnIpv4Only,
            )
        }.onFailure { err ->
            stopConnection()
            _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.ERROR, error = VegaError(ErrorCode.TUN_CREATE_FAILED, err.cause?.message ?: err.message ?: "sing-box start failed", engineId = id))
        }
    }

    override suspend fun stopConnection(): Result<Unit> = withContext(Dispatchers.IO) {
        val srv = commandServerInstance
        commandServerInstance = null
        if (srv != null) {
            runCatching { srv.javaClass.getMethod("closeService").invoke(srv) }
            runCatching { srv.javaClass.getMethod("close").invoke(srv) }
        }
        _statsFlow.value = TrafficSnapshot.EMPTY
        _statusFlow.value = EngineRuntimeStatus(id, EngineRuntimeStatus.Phase.STOPPED)
        Result.success(Unit)
    }

    override suspend fun dispose() {
        stopConnection()
    }

    private fun defaultReturn(returnType: Class<*>): Any? = when (returnType) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        String::class.java -> ""
        else -> null
    }
}
