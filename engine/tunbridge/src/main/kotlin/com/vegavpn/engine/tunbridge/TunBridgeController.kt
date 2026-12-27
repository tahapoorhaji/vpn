package com.vegavpn.engine.tunbridge

import android.util.Log
import hev.htproxy.TProxyService
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thread-safe JNI wrapper around heiher/hev-socks5-tunnel 2.21.0.
 * Bridges Android VpnService Layer-3 TUN file descriptors to local SOCKS5 proxies
 * (used by Xray-core slim, Arman VPN Go core, and raw SOCKS5/HTTP proxies).
 */
object TunBridgeController {
    private const val TAG = "VegaTunBridge"
    private val mutex = Mutex()
    private val running = AtomicBoolean(false)
    private val nativeLoaded = AtomicBoolean(false)

    data class BridgeConfig(
        val mtu: Int = 8500,
        val ipv4Address: String = "10.10.10.2",
        val ipv6Address: String? = "fd00:10:10::2",
        val socksAddress: String = "127.0.0.1",
        val socksPort: Int,
        val socksUsername: String? = null,
        val socksPassword: String? = null,
        val mapDnsAddress: String? = null,
        val isLowRamDevice: Boolean = false,
        val enableUdpInTcp: Boolean = false,
    )

    data class SocksSessionCredentials(
        val username: String,
        val password: String,
    )

    /**
     * Generates ephemeral per-session loopback SOCKS5 credentials so other local apps
     * cannot piggyback on the active child-process proxy port.
     */
    fun generateSessionCredentials(): SocksSessionCredentials {
        val rnd = java.security.SecureRandom()
        val uBytes = ByteArray(9).also { rnd.nextBytes(it) }
        val pBytes = ByteArray(18).also { rnd.nextBytes(it) }
        val enc = java.util.Base64.getUrlEncoder().withoutPadding()
        return SocksSessionCredentials(
            username = "v_${enc.encodeToString(uBytes)}",
            password = enc.encodeToString(pBytes),
        )
    }

    data class BridgeStats(
        val txPackets: Long,
        val txBytes: Long,
        val rxPackets: Long,
        val rxBytes: Long,
    )

    fun ensureNativeLoaded(): Result<Unit> = runCatching {
        if (!nativeLoaded.get()) {
            // TProxyService static initializer loads libhev-socks5-tunnel.so
            Class.forName("hev.htproxy.TProxyService")
            System.loadLibrary("hev-socks5-tunnel")
            nativeLoaded.set(true)
        }
    }

    fun isRunning(): Boolean = running.get()

    fun buildYamlConfig(config: BridgeConfig): String {
        val taskStackSize = if (config.isLowRamDevice) 28672 else 86016
        val tcpBufferSize = if (config.isLowRamDevice) 8192 else 65536
        val maxSessions = if (config.isLowRamDevice) 1200 else 4096
        val connectTimeoutMs = 10000
        val tcpRwTimeoutMs = 300000
        val udpRwTimeoutMs = 30000
        val udpNewTimeoutMs = 10000
        val udpCopyBufferNums = 10
        val udpMode = if (config.enableUdpInTcp) "tcp" else "udp"

        return buildString {
            appendLine("tunnel:")
            appendLine("  name: tun0")
            appendLine("  mtu: ${config.mtu.coerceIn(1280, 9000)}")
            appendLine("  multi-queue: false")
            appendLine("  ipv4: ${config.ipv4Address}")
            if (!config.ipv6Address.isNullOrBlank()) {
                appendLine("  ipv6: '${config.ipv6Address}'")
            }
            appendLine("socks5:")
            appendLine("  port: ${config.socksPort}")
            appendLine("  address: ${config.socksAddress}")
            appendLine("  udp: '$udpMode'")
            if (!config.socksUsername.isNullOrBlank()) {
                appendLine("  username: '${escapeYaml(config.socksUsername)}'")
            }
            if (!config.socksPassword.isNullOrBlank()) {
                appendLine("  password: '${escapeYaml(config.socksPassword)}'")
            }
            if (!config.mapDnsAddress.isNullOrBlank()) {
                appendLine("mapdns:")
                appendLine("  address: ${config.mapDnsAddress}")
                appendLine("  port: 53")
                appendLine("  network: 100.64.0.0")
                appendLine("  netmask: 255.255.0.0")
                appendLine("  cache-size: ${if (config.isLowRamDevice) 2048 else 8192}")
            }
            appendLine("misc:")
            appendLine("  task-stack-size: $taskStackSize")
            appendLine("  tcp-buffer-size: $tcpBufferSize")
            appendLine("  max-session-count: $maxSessions")
            appendLine("  connect-timeout: $connectTimeoutMs")
            appendLine("  tcp-read-write-timeout: $tcpRwTimeoutMs")
            appendLine("  udp-read-write-timeout: $udpRwTimeoutMs")
            appendLine("  udp-new-timeout: $udpNewTimeoutMs")
            appendLine("  udp-copy-buffer-nums: $udpCopyBufferNums")
            appendLine("  log-level: warn")
        }
    }

    suspend fun start(
        configDir: File,
        tunFd: Int,
        config: BridgeConfig,
    ): Result<Unit> = mutex.withLock {
        if (running.get()) {
            Log.w(TAG, "Bridge already active; stopping previous instance first")
            stopInternal()
        }
        ensureNativeLoaded().getOrElse { return Result.failure(it) }
        return runCatching {
            require(tunFd >= 0) { "Invalid TUN file descriptor: $tunFd" }
            configDir.mkdirs()
            val configFile = File(configDir, "hev-socks5-tunnel.yml")
            configFile.writeText(buildYamlConfig(config))
            val started = TProxyService.TProxyStartService(configFile.absolutePath, tunFd)
            if (!started) {
                throw IllegalStateException("TProxyStartService returned false (fd=$tunFd)")
            }
            running.set(true)
        }
    }

    suspend fun stop(): Result<Unit> = mutex.withLock {
        stopInternal()
    }

    private fun stopInternal(): Result<Unit> = runCatching {
        if (running.getAndSet(false)) {
            TProxyService.TProxyStopService()
        }
    }

    fun getStats(): BridgeStats {
        if (!running.get() || !nativeLoaded.get()) {
            return BridgeStats(0L, 0L, 0L, 0L)
        }
        val raw = runCatching { TProxyService.TProxyGetStats() }.getOrNull() ?: return BridgeStats(0L, 0L, 0L, 0L)
        return if (raw.size >= 4) {
            BridgeStats(
                txPackets = raw[0].coerceAtLeast(0L),
                txBytes = raw[1].coerceAtLeast(0L),
                rxPackets = raw[2].coerceAtLeast(0L),
                rxBytes = raw[3].coerceAtLeast(0L),
            )
        } else {
            BridgeStats(0L, 0L, 0L, 0L)
        }
    }

    private fun escapeYaml(value: String): String = value.replace("'", "''")
}
