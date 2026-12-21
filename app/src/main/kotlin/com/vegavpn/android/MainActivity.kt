package com.vegavpn.android

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaTheme
import com.vegavpn.core.model.ThemeMode
import com.vegavpn.core.model.UserSettings
import com.vegavpn.core.parser.ImportAndSubscriptionManager
import com.vegavpn.feature.dashboard.DashboardScreen
import com.vegavpn.feature.diagnostics.DiagnosticsScreen
import com.vegavpn.feature.engines.EnginesScreen
import com.vegavpn.feature.importer.ImporterScreen
import com.vegavpn.feature.servers.ServersScreen
import com.vegavpn.feature.settings.SettingsScreen
import com.vegavpn.feature.smartconnect.SmartConnectScreen
import com.vegavpn.feature.stats.StatsScreen
import com.vegavpn.feature.subscriptions.SubscriptionsScreen
import com.vegavpn.feature.vault.VaultScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

private object Routes {
    const val ONBOARDING = "onboarding"
    const val DASHBOARD = "dashboard"
    const val SERVERS = "servers"
    const val SERVER_DETAILS = "server_details/{serverId}"
    const val SMART = "smart"
    const val HUB = "hub"
    const val IMPORTER = "importer"
    const val SUBSCRIPTIONS = "subscriptions"
    const val ENGINES = "engines"
    const val VAULT = "vault"
    const val ARMAN_ACCOUNT = "arman_account"
    const val STATS = "stats"
    const val HISTORY = "history"
    const val DIAGNOSTICS = "diagnostics"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
}

private data class NavTab(val route: String, val labelRes: Int, val icon: ImageVector)

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var importManager: ImportAndSubscriptionManager

    private var pendingOnVpnGranted: (() -> Unit)? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            pendingOnVpnGranted?.invoke()
        }
        pendingOnVpnGranted = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = UserSettings())
            val darkTheme = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            VegaTheme(darkTheme = darkTheme, reducedMotionOverride = settings.reducedMotionOverride) {
                if (!settings.onboardingCompleted) {
                    OnboardingScreen(
                        onSelectLanguage = { lang ->
                            lifecycleScope.launch {
                                settingsRepository.update { it.copy(language = lang) }
                                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang.tag))
                            }
                        },
                        onFinish = {
                            lifecycleScope.launch {
                                settingsRepository.update { it.copy(onboardingCompleted = true) }
                            }
                        },
                    )
                } else {
                    VegaRootScaffold(
                        onRequestVpnPermission = { onGranted -> requestVpnPermission(onGranted) },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun requestVpnPermission(onGranted: () -> Unit) {
        val prep = VpnService.prepare(this)
        if (prep == null) {
            onGranted()
        } else {
            pendingOnVpnGranted = onGranted
            vpnPermissionLauncher.launch(prep)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!text.isNullOrBlank()) {
                    lifecycleScope.launch { importManager.importText(text, "share-intent") }
                }
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.dataString
                if (!uri.isNullOrBlank() && uri.contains("://")) {
                    lifecycleScope.launch { importManager.importText(uri, "deep-link") }
                }
            }
        }
    }
}

@Composable
private fun VegaRootScaffold(
    onRequestVpnPermission: (onGranted: () -> Unit) -> Unit,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentDest = backStack?.destination
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    val tabs = listOf(
        NavTab(Routes.DASHBOARD, DsR.string.nav_dashboard, Icons.Rounded.Dashboard),
        NavTab(Routes.SERVERS, DsR.string.nav_servers, Icons.Rounded.Dns),
        NavTab(Routes.SMART, DsR.string.nav_smart, Icons.Rounded.AutoAwesome),
        NavTab(Routes.HUB, DsR.string.nav_hub, Icons.Rounded.GridView),
    )

    val navigateTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navGraph: @Composable (Modifier) -> Unit = { mod ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = mod,
        ) {
            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    onNavigateImport = { navController.navigate(Routes.IMPORTER) },
                    onRequestVpnPermission = onRequestVpnPermission,
                )
            }
            composable(Routes.SERVERS) {
                ServersScreen(
                    onNavigateImport = { navController.navigate(Routes.IMPORTER) },
                    onNavigateSubscriptions = { navController.navigate(Routes.SUBSCRIPTIONS) },
                    onRequestVpnPermission = onRequestVpnPermission,
                    onOpenDetails = { sid -> navController.navigate("server_details/$sid") },
                )
            }
            composable(
                route = Routes.SERVER_DETAILS,
                arguments = listOf(navArgument("serverId") { type = NavType.StringType }),
            ) { entry ->
                val sid = entry.arguments?.getString("serverId").orEmpty()
                ServerDetailsScreen(serverId = sid, onRequestVpnPermission = onRequestVpnPermission)
            }
            composable(Routes.SMART) { SmartConnectScreen() }
            composable(Routes.HUB) { HubMenuScreen(onNavigate = { navController.navigate(it) }) }
            composable(Routes.IMPORTER) { ImporterScreen() }
            composable(Routes.SUBSCRIPTIONS) { SubscriptionsScreen() }
            composable(Routes.ENGINES) { EnginesScreen() }
            composable(Routes.VAULT) { VaultScreen() }
            composable(Routes.ARMAN_ACCOUNT) { ArmanAccountScreen() }
            composable(Routes.STATS) { StatsScreen() }
            composable(Routes.HISTORY) { ConnectionHistoryScreen() }
            composable(Routes.DIAGNOSTICS) { DiagnosticsScreen() }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(Routes.ABOUT) { AboutLicensesScreen() }
        }
    }

    if (isTablet) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                Spacer(Modifier.height(12.dp))
                tabs.forEach { tab ->
                    val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                    NavigationRailItem(
                        selected = selected,
                        onClick = { navigateTab(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                        label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                    )
                }
            }
            navGraph(Modifier.weight(1f))
        }
    } else {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { tab ->
                        val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                            label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                navGraph(Modifier.fillMaxSize())
            }
        }
    }
}

private data class HubEntry(val title: String, val subtitle: String, val icon: ImageVector, val route: String)

@Composable
private fun HubMenuScreen(onNavigate: (String) -> Unit) {
    val entries = listOf(
        HubEntry("Universal Import", "Clipboard, text, QR camera, folder, safe ZIP", Icons.Rounded.UploadFile, Routes.IMPORTER),
        HubEntry("Subscriptions", "Encrypted URLs, quotas & auto-sync", Icons.Rounded.CloudSync, Routes.SUBSCRIPTIONS),
        HubEntry("Arman VPN Account", "Mozilla Account session & restricted ports", Icons.Rounded.AccountCircle, Routes.ARMAN_ACCOUNT),
        HubEntry("Engine Library", "sing-box, Xray, OpenVPN 3, WG/AWG, Arman, MTProto", Icons.Rounded.Memory, Routes.ENGINES),
        HubEntry("Credential Vault", "Keystore + Tink AES256_GCM secrets", Icons.Rounded.Key, Routes.VAULT),
        HubEntry("Statistics", "Live throughput sparkline & session metrics", Icons.Rounded.BarChart, Routes.STATS),
        HubEntry("Connection History", "Full session audit trail & byte counters", Icons.Rounded.History, Routes.HISTORY),
        HubEntry("Diagnostics & Crashes", "IP/DNS leak test, redacted logs & crash viewer", Icons.Rounded.BugReport, Routes.DIAGNOSTICS),
        HubEntry("Settings & Backup", "Split tunnel, DNS, Kill Switch, RTL, .vegabak", Icons.Rounded.Settings, Routes.SETTINGS),
        HubEntry("About & Licenses", "Automated AboutLibraries & Privacy Policy", Icons.Rounded.Info, Routes.ABOUT),
    )
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text(stringResource(DsR.string.nav_hub), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
        }
        items(entries, key = { it.route }) { entry ->
            TitaniumCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onNavigate(entry.route) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(entry.icon, null, tint = VegaColors.EmeraldPulse)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium)
                        Text(entry.subtitle, style = MaterialTheme.typography.labelSmall, color = LocalVegaColors.current.textMuted)
                    }
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = LocalVegaColors.current.textMuted)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
