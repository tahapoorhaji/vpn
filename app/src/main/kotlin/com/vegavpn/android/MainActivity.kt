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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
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
import com.vegavpn.core.database.OnboardingGateState
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaReducedMotion
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaGroupedSection
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaInsetDivider
import com.vegavpn.core.designsystem.VegaMotion
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaShapes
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
    private var onboardingGateState by mutableStateOf<OnboardingGateState>(OnboardingGateState.Loading)

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            pendingOnVpnGranted?.invoke()
        }
        pendingOnVpnGranted = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        // Resolve onboarding gate synchronously in <2ms via SharedPreferences mirror
        // so returning users NEVER see an OnboardingScreen flash on cold start.
        if (settingsRepository.readOnboardingAcceptedFast()) {
            onboardingGateState = OnboardingGateState.Completed
        } else {
            lifecycleScope.launch {
                val completed = runCatching { settingsRepository.current().onboardingCompleted }.getOrDefault(false)
                if (completed) settingsRepository.markOnboardingAcceptedFast()
                onboardingGateState = if (completed) OnboardingGateState.Completed else OnboardingGateState.Required
            }
        }
        splashScreen.setKeepOnScreenCondition { onboardingGateState is OnboardingGateState.Loading }

        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = UserSettings())
            val darkTheme = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            VegaTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColorEnabled,
                reducedMotionOverride = settings.reducedMotionOverride || !settings.animationsEnabled,
            ) {
                val toaster = rememberVegaToasterState()
                CompositionLocalProvider(LocalVegaToaster provides toaster) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        when (onboardingGateState) {
                            OnboardingGateState.Loading -> Unit
                            OnboardingGateState.Required -> {
                                OnboardingScreen(
                                    selectedLanguage = settings.language,
                                    onSelectLanguage = { lang ->
                                        lifecycleScope.launch {
                                            settingsRepository.update { it.copy(language = lang) }
                                            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang.tag))
                                        }
                                    },
                                    onFinish = {
                                        settingsRepository.markOnboardingAcceptedFast()
                                        onboardingGateState = OnboardingGateState.Completed
                                        lifecycleScope.launch {
                                            settingsRepository.update { it.copy(onboardingCompleted = true) }
                                        }
                                    },
                                )
                            }
                            OnboardingGateState.Completed -> {
                                VegaRootScaffold(
                                    onRequestVpnPermission = { onGranted -> requestVpnPermission(onGranted) },
                                )
                            }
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
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val reducedMotion = LocalVegaReducedMotion.current
    val haptics = LocalHapticFeedback.current
    val dir = if (isRtl) -1 else 1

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
                enterTransition = {
                    if (reducedMotion) fadeIn(tween(0))
                    else slideInHorizontally(tween(260)) { full -> (full / 6) * dir } + fadeIn(tween(220))
                },
                exitTransition = {
                    if (reducedMotion) fadeOut(tween(0))
                    else slideOutHorizontally(tween(240)) { full -> -(full / 10) * dir } + fadeOut(tween(180))
                },
                popEnterTransition = {
                    if (reducedMotion) fadeIn(tween(0))
                    else slideInHorizontally(tween(260)) { full -> -(full / 10) * dir } + fadeIn(tween(220))
                },
                popExitTransition = {
                    if (reducedMotion) fadeOut(tween(0))
                    else slideOutHorizontally(tween(240)) { full -> (full / 6) * dir } + fadeOut(tween(180))
                },
            ) {
                composable(Routes.DASHBOARD) {
                    DashboardScreen(
                        onNavigateImport = { navController.navigate(Routes.IMPORTER) },
                        onRequestVpnPermission = onRequestVpnPermission,
                        onNavigateSettings = { navController.navigate(Routes.SETTINGS) },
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
                composable(Routes.IMPORTER) {
                    ImporterScreen(
                        onImportSuccess = {
                            navController.navigate(Routes.SERVERS) {
                                popUpTo(Routes.IMPORTER) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable(Routes.SUBSCRIPTIONS) { SubscriptionsScreen() }
                composable(Routes.ENGINES) { EnginesScreen() }
                composable(Routes.VAULT) { VaultScreen() }
                composable(Routes.ARMAN_ACCOUNT) {
                    ArmanAccountScreen(onRequestVpnPermission = onRequestVpnPermission)
                }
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
            NavigationRail(containerColor = LocalVegaColors.current.surfaceLow) {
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
                VegaFloatingCapsuleNavBar(
                    tabs = tabs,
                    isSelected = { route -> currentDest?.hierarchy?.any { it.route == route } == true },
                    onSelect = navigateTab,
                )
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

/**
 * Minimalist floating continuous-squircle midnight-ink bottom navigation capsule
 * with crisp hairline border and smooth ocean-cyan active indicator.
 */
@Composable
private fun VegaFloatingCapsuleNavBar(
    tabs: List<NavTab>,
    isSelected: (String) -> Boolean,
    onSelect: (String) -> Unit,
) {
    val ext = LocalVegaColors.current
    val reducedMotion = LocalVegaReducedMotion.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = VegaTokens.SpaceLg, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = VegaShapes.navBar,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val selected = isSelected(tab.route)
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) ext.accentSoft else Color.Transparent,
                        animationSpec = VegaMotion.durationSpec(reducedMotion, 200),
                        label = "navPill",
                    )
                    val tint by animateColorAsState(
                        targetValue = if (selected) ext.glow else ext.textMuted,
                        animationSpec = VegaMotion.durationSpec(reducedMotion, 180),
                        label = "navTint",
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(VegaShapes.button)
                            .background(pillColor)
                            .then(
                                if (selected) {
                                    Modifier.border(
                                        width = 0.6.dp,
                                        color = ext.accent.copy(alpha = 0.28f),
                                        shape = VegaShapes.button,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab,
                            ) { onSelect(tab.route) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = stringResource(tab.labelRes),
                                tint = tint,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class HubEntry(
    val titleRes: Int,
    val subtitleRes: Int,
    val icon: ImageVector,
    val route: String,
    val tint: Color = VegaColors.EmeraldPulse,
)

@Composable
private fun HubMenuScreen(onNavigate: (String) -> Unit) {
    val ext = LocalVegaColors.current

    val routingGroup = listOf(
        HubEntry(DsR.string.hub_import_title, DsR.string.hub_import_desc, VegaIcons.Upload, Routes.IMPORTER, ext.accent),
        HubEntry(DsR.string.hub_sub_title, DsR.string.hub_sub_desc, VegaIcons.CloudSync, Routes.SUBSCRIPTIONS, ext.accent),
        HubEntry(DsR.string.hub_arman_title, DsR.string.hub_arman_desc, VegaIcons.User, Routes.ARMAN_ACCOUNT, ext.accent),
        HubEntry(DsR.string.hub_engines_title, DsR.string.hub_engines_desc, VegaIcons.Cpu, Routes.ENGINES, ext.accent),
    )
    val securityGroup = listOf(
        HubEntry(DsR.string.hub_vault_title, DsR.string.hub_vault_desc, VegaIcons.Key, Routes.VAULT, ext.accent),
        HubEntry(DsR.string.hub_stats_title, DsR.string.hub_stats_desc, VegaIcons.BarChart, Routes.STATS, ext.accent),
        HubEntry(DsR.string.hub_history_title, DsR.string.hub_history_desc, VegaIcons.History, Routes.HISTORY, ext.accent),
        HubEntry(DsR.string.hub_diag_title, DsR.string.hub_diag_desc, VegaIcons.Bug, Routes.DIAGNOSTICS, ext.accent),
    )
    val systemGroup = listOf(
        HubEntry(DsR.string.hub_settings_title, DsR.string.hub_settings_desc, VegaIcons.Settings, Routes.SETTINGS, ext.accent),
        HubEntry(DsR.string.hub_about_title, DsR.string.hub_about_desc, VegaIcons.Info, Routes.ABOUT, ext.accent),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = VegaTokens.SpaceLg, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        VegaSectionHeader(title = stringResource(DsR.string.nav_hub), icon = VegaIcons.Grid)

        HubGroupedSection(titleRes = DsR.string.hub_group_routing, entries = routingGroup, accentDot = false, onNavigate = onNavigate)
        HubGroupedSection(titleRes = DsR.string.hub_group_security, entries = securityGroup, accentDot = false, onNavigate = onNavigate)
        HubGroupedSection(titleRes = DsR.string.hub_group_system, entries = systemGroup, accentDot = false, onNavigate = onNavigate)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun HubGroupedSection(
    titleRes: Int,
    entries: List<HubEntry>,
    accentDot: Boolean,
    onNavigate: (String) -> Unit,
) {
    val ext = LocalVegaColors.current
    val haptics = LocalHapticFeedback.current
    VegaGroupedSection(title = stringResource(titleRes), accentDot = accentDot) {
        entries.forEachIndexed { idx, entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNavigate(entry.route)
                    }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(VegaShapes.chip)
                        .background(entry.tint.copy(alpha = 0.13f))
                        .border(0.6.dp, entry.tint.copy(alpha = 0.28f), VegaShapes.chip),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(entry.icon, null, tint = entry.tint, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(entry.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(entry.subtitleRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Icon(VegaIcons.ArrowRight, null, tint = ext.textMuted, modifier = Modifier.size(18.dp))
            }
            if (idx < entries.lastIndex) {
                VegaInsetDivider(startPadding = 62.dp)
            }
        }
    }
}
