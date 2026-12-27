package com.vegavpn.core.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.diagnostics.VegaLogBuffer
import com.vegavpn.core.model.SplitTunnelMode
import com.vegavpn.core.model.TunOptions
import com.vegavpn.core.network.VegaNetworkMonitor
import com.vegavpn.engine.api.SocketProtector
import com.vegavpn.engine.api.TunInterfaceProvider
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.net.InetAddress
import javax.inject.Inject

/**
 * SOLE VpnService in the entire VEGA VPN application.
 * Android allows only one active VpnService per user profile.
 * All native engines (sing-box, Xray-core slim, OpenVPN 3, WireGuard, AmneziaWG, Arman VPN)
 * receive TUN file descriptors and socket protection strictly from this service.
 */
@AndroidEntryPoint
class VegaVpnService : VpnService(), TunInterfaceProvider, SocketProtector {

    @Inject lateinit var orchestrator: ConnectionOrchestrator
    @Inject lateinit var networkMonitor: VegaNetworkMonitor
    @Inject lateinit var logBuffer: VegaLogBuffer

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var activeTunPfd: ParcelFileDescriptor? = null

    @Volatile
    private var blackholeTunPfd: ParcelFileDescriptor? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        networkMonitor.start()
        orchestrator.attachService(this, this, this)
        logBuffer.i(TAG, "VegaVpnService created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                serviceScope.launch { orchestrator.disconnect("notification") }
            }
            ACTION_SWITCH_NEXT -> {
                serviceScope.launch { orchestrator.switchToNextBest() }
            }
            else -> {
                val notif = buildNotification("VEGA VPN", "Preparing secure tunnel…")
                startForegroundCompat(notif)
            }
        }
        return START_STICKY
    }

    override fun openTun(options: TunOptions): Result<ParcelFileDescriptor> = runCatching {
        // Close any stale blackhole or prior TUN cleanly before establishing the new interface
        closeBlackhole()
        closeActiveTun()

        val mtu = options.mtu.coerceIn(1280, 1500)
        val builder = Builder()
            .setSession(options.sessionName.ifBlank { "VEGA VPN" })
            .setMtu(mtu)
            .setBlocking(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.setMetered(options.metered) }
                .onFailure { logBuffer.w(TAG, "setMetered(${options.metered}) skipped: ${it.message}") }
        }

        // Strict IPv4 interface address sanitization (fallback 172.19.0.1/30)
        val v4Cidr = VegaVpnAddressSanitizer.parseCidr(options.ipv4Address, options.ipv4Prefix, maskHostBits = false)
            ?.takeIf { (ip, pfx) -> VegaVpnAddressSanitizer.isAllowedInterfaceAddress(ip, pfx) }
            ?: ("172.19.0.1" to 30).also {
                logBuffer.w(TAG, "Sanitized invalid IPv4 address '${options.ipv4Address}/${options.ipv4Prefix}' -> ${it.first}/${it.second}")
            }
        runCatching { builder.addAddress(v4Cidr.first, v4Cidr.second) }
            .onFailure { throw IllegalArgumentException("addAddress(v4=${v4Cidr.first}/${v4Cidr.second}) failed: ${it.message}", it) }

        // Optional IPv6 interface address (never pass empty/malformed/loopback values)
        var hasValidIpv6 = false
        val rawIpv6 = options.ipv6Address
        if (!rawIpv6.isNullOrBlank()) {
            val v6Cidr = VegaVpnAddressSanitizer.parseCidr(rawIpv6, options.ipv6Prefix, maskHostBits = false)
                ?.takeIf { (ip, pfx) -> VegaVpnAddressSanitizer.isAllowedInterfaceAddress(ip, pfx) }
            if (v6Cidr != null) {
                runCatching {
                    builder.addAddress(v6Cidr.first, v6Cidr.second)
                    hasValidIpv6 = true
                }.onFailure {
                    logBuffer.w(TAG, "addAddress(v6=${v6Cidr.first}/${v6Cidr.second}) skipped: ${it.message}")
                }
            } else {
                logBuffer.w(TAG, "Skipped invalid IPv6 address '$rawIpv6/${options.ipv6Prefix}'")
            }
        }

        // IPv4 routes + LAN bypass (canonical network prefixes, zero loopback/multicast!)
        var addedV4CatchAll = false
        val safeRoutesV4 = options.routesV4.mapNotNull { (addr, prefix) ->
            VegaVpnAddressSanitizer.parseCidr(addr, prefix, maskHostBits = true)
                ?.takeIf { (ip, pfx) -> VegaVpnAddressSanitizer.isAllowedRoutePrefix(ip, pfx) }
        }.ifEmpty { listOf("0.0.0.0" to 0) }

        if (options.bypassLan) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                safeRoutesV4.forEach { (ip, pfx) ->
                    runCatching {
                        builder.addRoute(ip, pfx)
                        if (ip == "0.0.0.0" && pfx == 0) addedV4CatchAll = true
                    }.onFailure { logBuffer.w(TAG, "addRoute(v4=$ip/$pfx) skipped: ${it.message}") }
                }
                if (addedV4CatchAll) {
                    LanRouteCalculator.lanExclusions.forEach { (rawIp, rawPfx) ->
                        val excl = VegaVpnAddressSanitizer.parseCidr(rawIp, rawPfx, maskHostBits = true)
                            ?.takeIf { (ip, pfx) -> VegaVpnAddressSanitizer.isAllowedRoutePrefix(ip, pfx) }
                        if (excl != null) {
                            runCatching {
                                val inet = VegaVpnAddressSanitizer.parseNumericInetAddress(excl.first)
                                    ?: return@runCatching
                                builder.excludeRoute(IpPrefix(inet, excl.second))
                            }.onFailure {
                                logBuffer.w(TAG, "excludeRoute(v4=${excl.first}/${excl.second}) skipped: ${it.message}")
                            }
                        }
                    }
                }
            } else {
                LanRouteCalculator.publicInternetCidrsExcludingLan().forEach { (rawIp, rawPfx) ->
                    val route = VegaVpnAddressSanitizer.parseCidr(rawIp, rawPfx, maskHostBits = true)
                        ?.takeIf { (ip, pfx) -> VegaVpnAddressSanitizer.isAllowedRoutePrefix(ip, pfx) }
                    if (route != null) {
                        runCatching { builder.addRoute(route.first, route.second) }
                            .onFailure { logBuffer.w(TAG, "addRoute(lan-bypass=${route.first}/${route.second}) skipped: ${it.message}") }
                    }
                }
            }
        } else {
            safeRoutesV4.forEach { (ip, pfx) ->
                runCatching { builder.addRoute(ip, pfx) }
                    .onFailure { logBuffer.w(TAG, "addRoute(v4=$ip/$pfx) skipped: ${it.message}") }
            }
        }

        // IPv6 dual-stack or leak-preventing catch-all route on IPv4-only tunnels
        if (hasValidIpv6 || options.blockIpv6OnIpv4Only) {
            options.routesV6.forEach { (rawIp, rawPfx) ->
                val v6Route = VegaVpnAddressSanitizer.parseCidr(rawIp, rawPfx, maskHostBits = true)
                    ?.takeIf { (ip, pfx) -> VegaVpnAddressSanitizer.isAllowedRoutePrefix(ip, pfx) }
                if (v6Route != null) {
                    runCatching { builder.addRoute(v6Route.first, v6Route.second) }
                        .onFailure { logBuffer.w(TAG, "addRoute(v6=${v6Route.first}/${v6Route.second}) skipped: ${it.message}") }
                }
            }
        }

        // Strict numeric DNS IPs only (DoH URLs, ip:port, hostnames, loopback rejected cleanly)
        val safeDns = VegaVpnAddressSanitizer.sanitizeDnsServers(options.dnsServers)
        safeDns.forEach { dns ->
            runCatching { builder.addDnsServer(dns) }
                .onFailure { logBuffer.w(TAG, "addDnsServer($dns) skipped: ${it.message}") }
        }

        // Per-app split tunneling
        when (options.splitTunnelMode) {
            SplitTunnelMode.ALLOW_LIST -> {
                options.splitTunnelPackages.forEach { pkg ->
                    if (pkg != packageName) {
                        runCatching { builder.addAllowedApplication(pkg) }
                            .onFailure { logBuffer.w(TAG, "addAllowedApplication($pkg) skipped: ${it.message}") }
                    }
                }
            }
            SplitTunnelMode.DENY_LIST -> {
                if (options.disallowOwnApp) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                        .onFailure { logBuffer.w(TAG, "addDisallowedApplication(self) skipped: ${it.message}") }
                }
                options.splitTunnelPackages.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                        .onFailure { logBuffer.w(TAG, "addDisallowedApplication($pkg) skipped: ${it.message}") }
                }
            }
            SplitTunnelMode.DISABLED -> {
                if (options.disallowOwnApp) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                        .onFailure { logBuffer.w(TAG, "addDisallowedApplication(self) skipped: ${it.message}") }
                }
            }
        }

        // Bind underlying non-VPN networks for seamless Wi-Fi <-> Cellular handoff
        runCatching {
            val nets = networkMonitor.findNonVpnUnderlyingNetworks()
            if (nets.isNotEmpty()) setUnderlyingNetworks(nets)
        }

        val pfd = runCatching { builder.establish() }.getOrElse { err ->
            logBuffer.e(TAG, "builder.establish() failed (mtu=$mtu, v4=${v4Cidr.first}/${v4Cidr.second}, dns=$safeDns)", err)
            throw err
        } ?: throw IllegalStateException("VpnService.Builder.establish() returned null (VPN permission missing or revoked)")
        activeTunPfd = pfd
        logBuffer.i(TAG, "TUN established (v4=${v4Cidr.first}/${v4Cidr.second}, mtu=$mtu, dns=${safeDns.joinToString(",")}, bypassLan=${options.bypassLan})")
        pfd
    }

    override fun setUnderlyingNetworkReady() {
        runCatching {
            val nets = networkMonitor.findNonVpnUnderlyingNetworks()
            if (nets.isNotEmpty()) setUnderlyingNetworks(nets)
        }
    }

    override fun updateBlackholeMode(enabled: Boolean): Result<Unit> = runCatching {
        if (enabled) {
            if (blackholeTunPfd != null) return@runCatching
            val builder = Builder()
                .setSession("VEGA Kill Switch")
                .setMtu(1280)
                .addAddress("10.255.255.2", 30)
                .addRoute("0.0.0.0", 0)
                .addRoute("::", 0)
            runCatching { builder.addDnsServer("1.1.1.1") }
            runCatching { builder.addDisallowedApplication(packageName) }
            blackholeTunPfd = builder.establish()
            logBuffer.w(TAG, "Kill Switch blackhole TUN engaged during failover")
        } else {
            closeBlackhole()
        }
    }

    override fun protectSocket(fd: Int): Boolean = runCatching { protect(fd) }.getOrDefault(false)

    fun updateForegroundNotification(title: String, content: String) {
        ensureNotificationChannel()
        val notif = buildNotification(title, content)
        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null) {
            runCatching { nm.notify(NOTIFICATION_ID, notif) }
                .onFailure { logBuffer.w(TAG, "notify() failed: ${it::class.java.simpleName}: ${it.message}") }
        }
    }

    fun releaseAndStopForeground() {
        closeActiveTun()
        closeBlackhole()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { stopSelf() }
    }

    override fun onRevoke() {
        logBuffer.w(TAG, "System revoked VPN permission")
        serviceScope.launch {
            orchestrator.disconnect("system_revoked")
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        closeActiveTun()
        closeBlackhole()
        orchestrator.detachService(this)
        serviceScope.cancel()
        logBuffer.i(TAG, "VegaVpnService destroyed")
        super.onDestroy()
    }

    private fun closeActiveTun() {
        val pfd = activeTunPfd
        activeTunPfd = null
        runCatching { pfd?.close() }
    }

    private fun closeBlackhole() {
        val pfd = blackholeTunPfd
        blackholeTunPfd = null
        runCatching { pfd?.close() }
    }

    private fun startForegroundCompat(notification: Notification) {
        ensureNotificationChannel()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { err ->
            logBuffer.e(TAG, "startForeground failed (${err::class.java.simpleName}): ${err.message}", err)
        }
    }

    fun ensureNotificationChannel() {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Active VPN Tunnel",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Displays active VEGA VPN connection status and quick controls"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }.onFailure { err ->
            logBuffer.w(TAG, "ensureNotificationChannel failed: ${err.message}")
        }
    }

    fun buildNotification(title: String, text: String): Notification =
        buildTunnelNotification(this, title, text)

    companion object {
        private const val TAG = "VegaVpnService"
        const val CHANNEL_ID = "vega_vpn_active"
        const val NOTIFICATION_ID = 4201
        const val ACTION_DISCONNECT = "com.vegavpn.android.action.DISCONNECT"
        const val ACTION_SWITCH_NEXT = "com.vegavpn.android.action.SWITCH_NEXT"

        fun buildTunnelNotification(context: Context, title: String, text: String): Notification {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val contentPending = launchIntent?.let {
                PendingIntent.getActivity(
                    context,
                    0,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            val disconnectPending = PendingIntent.getService(
                context,
                1,
                Intent(context, VegaVpnService::class.java).setAction(ACTION_DISCONNECT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val switchPending = PendingIntent.getService(
                context,
                2,
                Intent(context, VegaVpnService::class.java).setAction(ACTION_SWITCH_NEXT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_vpn_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(contentPending)
                .addAction(0, "Disconnect", disconnectPending)
                .addAction(0, "Switch", switchPending)
                .build()
        }
    }
}

@AndroidEntryPoint
class VegaBootReceiver : BroadcastReceiver() {
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var orchestrator: ConnectionOrchestrator

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val settings = settingsRepository.settingsFlow.first()
                if (settings.connectOnBoot && VpnService.prepare(context) == null) {
                    val lastId = settings.lastSelectedServerId
                    if (!lastId.isNullOrBlank()) {
                        orchestrator.connectServer(lastId)
                    } else {
                        orchestrator.smartConnect(settings.defaultSmartProfile)
                    }
                }
            }
            pendingResult.finish()
        }
    }
}
