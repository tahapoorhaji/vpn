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

        val builder = Builder()
            .setSession(options.sessionName)
            .setMtu(options.mtu.coerceIn(1280, 1500))
            .setBlocking(false)
            .addAddress(options.ipv4Address, options.ipv4Prefix)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(options.metered)
        }

        val ipv6 = options.ipv6Address
        if (!ipv6.isNullOrBlank()) {
            builder.addAddress(ipv6, options.ipv6Prefix)
        }

        // IPv4 routes + LAN bypass
        if (options.bypassLan) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                options.routesV4.forEach { (addr, prefix) -> builder.addRoute(addr, prefix) }
                LanRouteCalculator.lanExclusions.forEach { (addr, prefix) ->
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(addr), prefix))
                }
            } else {
                LanRouteCalculator.publicInternetCidrsExcludingLan().forEach { (addr, prefix) ->
                    builder.addRoute(addr, prefix)
                }
            }
        } else {
            options.routesV4.forEach { (addr, prefix) -> builder.addRoute(addr, prefix) }
        }

        // IPv6 dual-stack or leak-preventing catch-all route on IPv4-only tunnels
        if (!options.ipv6Address.isNullOrBlank() || options.blockIpv6OnIpv4Only) {
            options.routesV6.forEach { (addr, prefix) ->
                runCatching { builder.addRoute(addr, prefix) }
            }
        }

        // Force DNS through tunnel
        options.dnsServers.forEach { dns ->
            runCatching { builder.addDnsServer(dns) }
        }

        // Per-app split tunneling
        when (options.splitTunnelMode) {
            SplitTunnelMode.ALLOW_LIST -> {
                options.splitTunnelPackages.forEach { pkg ->
                    if (pkg != packageName) {
                        runCatching { builder.addAllowedApplication(pkg) }
                    }
                }
            }
            SplitTunnelMode.DENY_LIST -> {
                if (options.disallowOwnApp) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
                options.splitTunnelPackages.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            SplitTunnelMode.DISABLED -> {
                if (options.disallowOwnApp) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
            }
        }

        // Bind underlying non-VPN networks for seamless Wi-Fi <-> Cellular handoff
        runCatching {
            val nets = networkMonitor.findNonVpnUnderlyingNetworks()
            if (nets.isNotEmpty()) setUnderlyingNetworks(nets)
        }

        val pfd = builder.establish()
            ?: throw IllegalStateException("VpnService.Builder.establish() returned null (VPN permission missing or revoked)")
        activeTunPfd = pfd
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
                .addDnsServer("127.0.0.1")
            runCatching { builder.addDisallowedApplication(packageName) }
            blackholeTunPfd = builder.establish()
            logBuffer.w(TAG, "Kill Switch blackhole TUN engaged during failover")
        } else {
            closeBlackhole()
        }
    }

    override fun protectSocket(fd: Int): Boolean = runCatching { protect(fd) }.getOrDefault(false)

    fun updateForegroundNotification(title: String, content: String) {
        val notif = buildNotification(title, content)
        startForegroundCompat(notif)
    }

    fun releaseAndStopForeground() {
        closeActiveTun()
        closeBlackhole()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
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
    }

    private fun buildNotification(title: String, text: String): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val contentPending = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            Intent(this, VegaVpnService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val switchPending = PendingIntent.getService(
            this,
            2,
            Intent(this, VegaVpnService::class.java).setAction(ACTION_SWITCH_NEXT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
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

    companion object {
        private const val TAG = "VegaVpnService"
        const val CHANNEL_ID = "vega_vpn_active"
        const val NOTIFICATION_ID = 4201
        const val ACTION_DISCONNECT = "com.vegavpn.android.action.DISCONNECT"
        const val ACTION_SWITCH_NEXT = "com.vegavpn.android.action.SWITCH_NEXT"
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
