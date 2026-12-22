package com.vegavpn.android

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.vegavpn.android.screens.AboutLicensesScreen
import com.vegavpn.android.screens.ArmanAccountScreen
import com.vegavpn.android.screens.ConnectionHistoryScreen
import com.vegavpn.android.screens.OnboardingScreen
import com.vegavpn.android.screens.ServerDetailsScreen
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaListItem
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaTheme
import com.vegavpn.core.designsystem.VegaToastHost
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.rememberVegaToasterState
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
                val toaster = rememberVegaToasterState()
                CompositionLocalProvider(LocalVegaToaster provides toaster) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (!settings.onboardingCompleted) {
                            OnboardingScreen(
                                selectedLanguage = settings.language,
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
                        VegaToastHost(toaster = toaster)
                    }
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
                } else {
                    @Suppress("DEPRECATION")
                    val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    if (stream != null) importUriStream(stream)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val streams = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                streams.forEach(::importUriStream)
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data
                val uriStr = intent.dataString
                when {
                    data != null && (data.scheme == "content" || data.scheme == "file") -> importUriStream(data)
                    !uriStr.isNullOrBlank() && uriStr.contains("://") -> {
                        lifecycleScope.launch { importManager.importText(uriStr, "deep-link") }
                    }
                }
            }
        }
    }

    private fun importUriStream(uri: Uri) {
        lifecycleScope.launch {
            runCatching {
                val name = uri.lastPathSegment ?: "shared-config"
                val mime = contentResolver.getType(uri).orEmpty()
                val isZip = mime.contains("zip", ignoreCase = true) || name.endsWith(".zip", ignoreCase = true)
                contentResolver.openInputStream(uri)?.use { stream ->
                    if (isZip) {
                        importManager.importZip(stream, name)
                    } else {
                        val bytes = stream.readBytes()
                        if (bytes.size <= 10 * 1024 * 1024) {
                            importManager.importText(bytes.toString(Charsets.UTF_8), name)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun VegaRootScaffold(
    onRequestVpnPermission: (onGranted: () -> Unit) -> Unit,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentDest = backStack?.destination
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val haptics = LocalHapticFeedback.current

    val tabs = listOf(
        NavTab(Routes.DASHBOARD, DsR.string.nav_dashboard, VegaIcons.Dashboard),
        NavTab(Routes.SERVERS, DsR.string.nav_servers, VegaIcons.Server),
        NavTab(Routes.SMART, DsR.string.nav_smart, VegaIcons.Sparkles),
        NavTab(Routes.HUB, DsR.string.nav_hub, VegaIcons.Grid),
    )

    val navigateTab: (String) -> Unit = { route ->
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navGraph: @Composable (Modifier) -> Unit = { mod ->
        SharedTransitionLayout(modifier = mod) {
            NavHost(
                navController = navController,
                startDestination = Routes.DASHBOARD,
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
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
                    )
                }
                composable(
                    route = Routes.SERVER_DETAILS,
                    arguments = listOf(navArgument("serverId") { type = NavType.StringType }),
                ) { entry ->
                    val sid = entry.arguments?.getString("serverId").orEmpty()
                    ServerDetailsScreen(
                        serverId = sid,
                        onRequestVpnPermission = onRequestVpnPermission,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
                    )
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

private data class HubEntry(val titleRes: Int, val subtitleRes: Int, val icon: ImageVector, val route: String)

@Composable
private fun HubMenuScreen(onNavigate: (String) -> Unit) {
    val entries = listOf(
        HubEntry(DsR.string.hub_import_title, DsR.string.hub_import_desc, VegaIcons.Upload, Routes.IMPORTER),
        HubEntry(DsR.string.hub_sub_title, DsR.string.hub_sub_desc, VegaIcons.CloudSync, Routes.SUBSCRIPTIONS),
        HubEntry(DsR.string.hub_arman_title, DsR.string.hub_arman_desc, VegaIcons.User, Routes.ARMAN_ACCOUNT),
        HubEntry(DsR.string.hub_engines_title, DsR.string.hub_engines_desc, VegaIcons.Cpu, Routes.ENGINES),
        HubEntry(DsR.string.hub_vault_title, DsR.string.hub_vault_desc, VegaIcons.Key, Routes.VAULT),
        HubEntry(DsR.string.hub_stats_title, DsR.string.hub_stats_desc, VegaIcons.BarChart, Routes.STATS),
        HubEntry(DsR.string.hub_history_title, DsR.string.hub_history_desc, VegaIcons.History, Routes.HISTORY),
        HubEntry(DsR.string.hub_diag_title, DsR.string.hub_diag_desc, VegaIcons.Bug, Routes.DIAGNOSTICS),
        HubEntry(DsR.string.hub_settings_title, DsR.string.hub_settings_desc, VegaIcons.Settings, Routes.SETTINGS),
        HubEntry(DsR.string.hub_about_title, DsR.string.hub_about_desc, VegaIcons.Info, Routes.ABOUT),
    )
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = VegaTokens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            VegaSectionHeader(title = stringResource(DsR.string.nav_hub), icon = VegaIcons.Grid)
            Spacer(Modifier.height(4.dp))
        }
        items(entries, key = { it.route }) { entry ->
            VegaListItem(
                title = stringResource(entry.titleRes),
                subtitle = stringResource(entry.subtitleRes),
                leadingIcon = entry.icon,
                onClick = { onNavigate(entry.route) },
                trailing = {
                    Icon(VegaIcons.ArrowRight, null, tint = LocalVegaColors.current.textMuted)
                },
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
