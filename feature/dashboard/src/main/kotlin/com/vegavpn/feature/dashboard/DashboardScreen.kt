package com.vegavpn.feature.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dokar.sonner.ToastType
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.OrbVisualState
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.SmartConnectOrb
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaAnimatedCounter
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaDangerButton
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaFilterChip
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaRingBufferSparkline
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaShapes
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTabBar
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.VerificationStateBadge
import com.vegavpn.core.designsystem.copyTextToClipboard
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.designsystem.vegaHorizontalFadingEdges
import com.vegavpn.core.designsystem.vegaVerticalFadingEdges
import com.vegavpn.core.diagnostics.OfflineCrashRecorder
import com.vegavpn.core.model.ConnectionState
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ServerVerificationState
import com.vegavpn.core.model.SmartConnectProfileType
import com.vegavpn.core.model.SplitTunnelMode
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.core.network.NetworkSnapshot
import com.vegavpn.core.network.VegaNetworkMonitor
import com.vegavpn.core.vpn.ConnectionOrchestrator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Root Dashboard state.
 * STRICT ANTI-LAG GUARANTEE: Contains ZERO live rxBps/txBps/duration fields!
 * Root Dashboard recompositions during active traffic remain 0.
 */
@Immutable
data class RecentServerCardModel(
    val id: String,
    val name: String,
    val host: String,
    val engineId: EngineId,
    val latencyMs: Int?,
    val verificationState: ServerVerificationState,
)

@Immutable
data class DashboardUiState(
    val connectionState: ConnectionState = ConnectionState.Idle,
    val selectedProfile: SmartConnectProfileType = SmartConnectProfileType.AUTO,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.DISABLED,
    val totalServerCount: Int = 0,
    val killSwitchEnabled: Boolean = true,
    val networkLabel: String = "",
    val networkAvailable: Boolean = true,
    val activeOrLastServer: RecentServerCardModel? = null,
    val recentVerified: ImmutableList<RecentServerCardModel> = persistentListOf(),
)

@OptIn(FlowPreview::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val orchestrator: ConnectionOrchestrator,
    private val repos: VegaRepositories,
    private val settingsRepository: SettingsRepository,
    private val crashRecorder: OfflineCrashRecorder,
    networkMonitor: VegaNetworkMonitor,
) : ViewModel() {

    private val _lastCrashLog = MutableStateFlow(crashRecorder.readLastCrashLog())
    val lastCrashLog: StateFlow<String?> = _lastCrashLog.asStateFlow()

    fun clearLastCrashLog() {
        crashRecorder.clearLastCrashLog()
        _lastCrashLog.value = null
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        orchestrator.connectionState,
        settingsRepository.settingsFlow,
        repos.observeVpnServers(),
        networkMonitor.snapshot,
    ) { conn, settings, allServers, net: NetworkSnapshot ->
        val recents = allServers
            .filter { it.lastConnectedAtEpochMs != null }
            .sortedByDescending { it.lastConnectedAtEpochMs ?: 0L }
            .take(3)
        val pinned = allServers.firstOrNull { it.id == settings.lastConnectedServerId }
            ?: allServers.firstOrNull { it.id == settings.lastSelectedServerId }
            ?: recents.firstOrNull()
            ?: allServers.firstOrNull()
        val mappedPinned = pinned?.let {
            RecentServerCardModel(
                id = it.id,
                name = it.name,
                host = it.host,
                engineId = it.engineId,
                latencyMs = it.lastLatencyMs,
                verificationState = it.verificationState,
            )
        }
        DashboardUiState(
            connectionState = conn,
            selectedProfile = settings.defaultSmartProfile,
            splitTunnelMode = settings.splitTunnelMode,
            totalServerCount = allServers.size,
            killSwitchEnabled = settings.killSwitchEnabled,
            networkLabel = if (net.isAvailable) net.transportLabel else "",
            networkAvailable = net.isAvailable,
            activeOrLastServer = mappedPinned,
            recentVerified = (if (recents.isNotEmpty()) recents else allServers.take(3)).map {
                RecentServerCardModel(
                    id = it.id,
                    name = it.name,
                    host = it.host,
                    engineId = it.engineId,
                    latencyMs = it.lastLatencyMs,
                    verificationState = it.verificationState,
                )
            }.toImmutableList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    // STRICTLY ISOLATED telemetry stream sampled at 1,000ms (read ONLY inside LiveTelemetryBar leaf)
    val telemetryFlow: StateFlow<TrafficSnapshot> = orchestrator.trafficFlow
        .sample(1_000L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrafficSnapshot.EMPTY)

    fun selectProfile(profile: SmartConnectProfileType) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(defaultSmartProfile = profile) }
        }
    }

    fun setSplitTunnelMode(mode: SplitTunnelMode) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(splitTunnelMode = mode) }
        }
    }

    fun onOrbClick(requestVpnPermission: (() -> Unit) -> Unit) {
        val current = uiState.value.connectionState
        if (current is ConnectionState.Connected ||
            current is ConnectionState.Connecting ||
            current is ConnectionState.Probing ||
            current is ConnectionState.VerifyingTraffic ||
            current is ConnectionState.Reconnecting
        ) {
            viewModelScope.launch { orchestrator.disconnect("user_orb") }
            return
        }
        requestVpnPermission {
            viewModelScope.launch {
                orchestrator.smartConnect(uiState.value.selectedProfile)
            }
        }
    }

    fun connectRecent(serverId: String, requestVpnPermission: (() -> Unit) -> Unit) {
        requestVpnPermission {
            viewModelScope.launch {
                orchestrator.connectServer(serverId)
            }
        }
    }
}

@Composable
fun DashboardScreen(
    onNavigateImport: () -> Unit,
    onRequestVpnPermission: (onGranted: () -> Unit) -> Unit,
    onNavigateSettings: () -> Unit = {},
    onRootRecomposeTick: (() -> Unit)? = null,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    onRootRecomposeTick?.invoke()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lastCrashLog by viewModel.lastCrashLog.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val toaster = LocalVegaToaster.current
    val crashCopiedMsg = stringResource(DsR.string.crash_copied_toast)
    val ext = LocalVegaColors.current

    val orbState = when (state.connectionState) {
        is ConnectionState.Idle -> OrbVisualState.IDLE
        is ConnectionState.PreparingPermission, is ConnectionState.Probing -> OrbVisualState.PROBING
        is ConnectionState.Connecting -> OrbVisualState.CONNECTING
        is ConnectionState.VerifyingTraffic -> OrbVisualState.VERIFYING
        is ConnectionState.Connected -> OrbVisualState.CONNECTED
        is ConnectionState.Reconnecting, is ConnectionState.WaitingForNetwork, is ConnectionState.Disconnecting -> OrbVisualState.RECONNECTING
        is ConnectionState.Error -> OrbVisualState.ERROR
    }
    val statusText = when (val c = state.connectionState) {
        is ConnectionState.Idle -> stringResource(DsR.string.status_unprotected)
        is ConnectionState.PreparingPermission -> stringResource(DsR.string.status_connecting)
        is ConnectionState.Probing -> "${c.stage} ${if (c.total > 0) "${c.checked}/${c.total}" else ""}".trim()
        is ConnectionState.Connecting -> stringResource(DsR.string.status_connecting)
        is ConnectionState.VerifyingTraffic -> stringResource(DsR.string.status_verifying)
        is ConnectionState.Connected -> stringResource(DsR.string.status_protected)
        is ConnectionState.Reconnecting -> "${stringResource(DsR.string.status_reconnecting)} (${c.attempt}/${c.maxAttempts})"
        is ConnectionState.WaitingForNetwork -> stringResource(DsR.string.status_waiting_network)
        is ConnectionState.Disconnecting -> stringResource(DsR.string.status_disconnecting)
        is ConnectionState.Error -> stringResource(DsR.string.status_error)
    }
    val orbHint = when (state.connectionState) {
        is ConnectionState.Connected -> stringResource(DsR.string.orb_tap_disconnect)
        is ConnectionState.Connecting, is ConnectionState.Probing, is ConnectionState.VerifyingTraffic -> stringResource(DsR.string.orb_tap_cancel)
        else -> stringResource(DsR.string.orb_tap_connect)
    }
    val networkText = state.networkLabel.ifBlank {
        stringResource(if (state.networkAvailable) DsR.string.network_checking else DsR.string.network_offline)
    }

    val verticalScrollState = rememberScrollState()
    val profileScrollState = rememberScrollState()
    val ambientGlowColor by animateColorAsState(
        targetValue = when (orbState) {
            OrbVisualState.CONNECTED -> Color(0xFF10B981).copy(alpha = 0.22f)
            OrbVisualState.CONNECTING, OrbVisualState.PROBING, OrbVisualState.VERIFYING -> Color(0xFF2DD4BF).copy(alpha = 0.14f)
            OrbVisualState.RECONNECTING -> Color(0xFFE5B567).copy(alpha = 0.14f)
            OrbVisualState.ERROR -> VegaColors.CrimsonAlert.copy(alpha = 0.16f)
            OrbVisualState.IDLE -> Color.Transparent
        },
        animationSpec = tween(500),
        label = "dashboardAmbientGlow",
    )
    val pillBgColor by animateColorAsState(
        targetValue = when (orbState) {
            OrbVisualState.CONNECTED -> Color(0xFF0D3B2C)
            OrbVisualState.CONNECTING, OrbVisualState.PROBING, OrbVisualState.VERIFYING -> Color(0xFF132A27)
            OrbVisualState.RECONNECTING -> Color(0xFF2B2415)
            OrbVisualState.ERROR -> VegaColors.CrimsonAlert.copy(alpha = 0.16f)
            OrbVisualState.IDLE -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(420),
        label = "dashboardStatusPillBg",
    )
    val pillTextColor by animateColorAsState(
        targetValue = when (orbState) {
            OrbVisualState.CONNECTED -> Color(0xFF6EE7B7)
            OrbVisualState.CONNECTING, OrbVisualState.PROBING, OrbVisualState.VERIFYING -> Color(0xFF5EEAD4)
            OrbVisualState.RECONNECTING -> Color(0xFFFCD34D)
            OrbVisualState.ERROR -> VegaColors.CrimsonAlert
            OrbVisualState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(350),
        label = "dashboardStatusPillFg",
    )
    val pillLabel = when (orbState) {
        OrbVisualState.CONNECTED -> stringResource(DsR.string.status_pill_connected)
        OrbVisualState.CONNECTING, OrbVisualState.PROBING, OrbVisualState.VERIFYING, OrbVisualState.RECONNECTING -> statusText
        OrbVisualState.ERROR -> stringResource(DsR.string.status_error)
        OrbVisualState.IDLE -> stringResource(DsR.string.status_pill_disconnected)
    }
    val routingTabs = listOf(
        stringResource(DsR.string.routing_mode_all),
        stringResource(DsR.string.routing_mode_selected),
        stringResource(DsR.string.routing_mode_proxy),
    )
    val selectedRoutingIdx = when (state.splitTunnelMode) {
        SplitTunnelMode.DISABLED -> 0
        SplitTunnelMode.ALLOW_LIST -> 1
        SplitTunnelMode.DENY_LIST -> 2
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Subtle radial ambient glow behind top/orb area (ZERO green when disconnected)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(ambientGlowColor, Color.Transparent),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .vegaVerticalFadingEdges(verticalScrollState, edgeHeight = 16.dp)
                .verticalScroll(verticalScrollState)
                .padding(horizontal = VegaTokens.SpaceLg, vertical = VegaTokens.SpaceMd),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        if (!lastCrashLog.isNullOrBlank()) {
            TitaniumCard(
                modifier = Modifier.fillMaxWidth(),
                accentBorder = VegaColors.CrimsonAlert.copy(alpha = 0.65f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(VegaIcons.ShieldAlert, contentDescription = null, tint = VegaColors.CrimsonAlert, modifier = Modifier.size(18.dp))
                    Text(
                        text = stringResource(DsR.string.crash_banner_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = VegaColors.CrimsonAlert,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(DsR.string.crash_banner_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VegaSecondaryButton(
                        text = stringResource(DsR.string.crash_copy_log),
                        icon = VegaIcons.Copy,
                        onClick = {
                            copyTextToClipboard(context, "vega-crash-log", lastCrashLog.orEmpty())
                            toaster?.showVegaToast(crashCopiedMsg, ToastType.Success)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    VegaDangerButton(
                        text = stringResource(DsR.string.crash_clear_log),
                        icon = VegaIcons.Trash,
                        onClick = viewModel::clearLastCrashLog,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val protected = state.connectionState is ConnectionState.Connected
                Icon(
                    imageVector = if (protected) VegaIcons.Lock else VegaIcons.Shield,
                    contentDescription = null,
                    tint = if (protected) ext.connected else ext.accent,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(DsR.string.brand_name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(VegaShapes.pill)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(VegaTokens.HairlineWidth, ext.hairline, VegaShapes.pill)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (state.networkAvailable) ext.connected else ext.textMuted),
                )
                Spacer(Modifier.width(6.dp))
                Text(networkText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Spacer(Modifier.height(14.dp))

        // Unmistakable state status pill + isolated live session duration timer when Connected
        Row(
            modifier = Modifier
                .clip(VegaShapes.pill)
                .background(pillBgColor)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(pillTextColor),
            )
            Text(
                text = pillLabel,
                style = MaterialTheme.typography.labelLarge,
                color = pillTextColor,
                maxLines = 1,
            )
            if (orbState == OrbVisualState.CONNECTED) {
                ConnectedDurationPill(telemetryFlow = viewModel.telemetryFlow, color = pillTextColor)
            }
        }

        Spacer(Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.Center,
        ) {
            SmartConnectOrb(
                visualState = orbState,
                statusLabel = statusText,
                actionHint = orbHint,
                onClick = { viewModel.onOrbClick(onRequestVpnPermission) },
                size = 240.dp,
            )
        }

        Spacer(Modifier.height(14.dp))

        AnimatedContent(
            targetState = state.connectionState,
            modifier = Modifier.animateContentSize(),
            transitionSpec = { (fadeIn() + slideInVertically { it / 4 }) togetherWith (fadeOut() + slideOutVertically { -it / 4 }) },
            label = "activeServerCard",
        ) { conn ->
            when (conn) {
                is ConnectionState.Connected -> TitaniumCard(modifier = Modifier.fillMaxWidth(), elevated = true, hero = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(conn.session.serverName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            LtrIsolated {
                                Text(
                                    "${conn.session.host}:${conn.session.port} · ${conn.session.protocol.label} · ${conn.session.security.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        EngineBadge(conn.session.engineId)
                    }
                    conn.session.verifiedLatencyMs?.let { rtt ->
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(VegaIcons.Gauge, null, tint = VegaColors.EmeraldGlow, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(DsR.string.verified_tun_rtt, rtt),
                                style = MaterialTheme.typography.labelSmall,
                                color = VegaColors.EmeraldGlow,
                            )
                        }
                    }
                }
                is ConnectionState.Error -> VegaStateBanner(
                    message = conn.error.message,
                    isError = true,
                    actionLabel = stringResource(DsR.string.action_retry),
                    onAction = { viewModel.onOrbClick(onRequestVpnPermission) },
                )
                else -> {
                    val lastSrv = state.activeOrLastServer
                    if (lastSrv != null) {
                        TitaniumCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { viewModel.connectRecent(lastSrv.id, onRequestVpnPermission) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(DsR.string.dashboard_last_server),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.glow,
                                    )
                                    Text(
                                        text = lastSrv.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    LtrIsolated {
                                        Text(
                                            text = lastSrv.host,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                EngineBadge(lastSrv.engineId)
                            }
                        }
                    } else {
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // 3-way Routing Mode Selector right on Dashboard (All Apps / Selected Apps / Exclude Selected)
        VegaTabBar(
            tabs = routingTabs,
            selectedIndex = selectedRoutingIdx,
            onSelect = { idx ->
                val mode = when (idx) {
                    1 -> SplitTunnelMode.ALLOW_LIST
                    2 -> SplitTunnelMode.DENY_LIST
                    else -> SplitTunnelMode.DISABLED
                }
                viewModel.setSplitTunnelMode(mode)
                if (idx == 1) onNavigateSettings()
            },
        )

        Spacer(Modifier.height(12.dp))

        val profiles = remember {
            listOf(
                SmartConnectProfileType.AUTO,
                SmartConnectProfileType.GAMING,
                SmartConnectProfileType.STREAMING,
                SmartConnectProfileType.BROWSING,
                SmartConnectProfileType.DOWNLOAD,
                SmartConnectProfileType.PRIVACY,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .vegaHorizontalFadingEdges(profileScrollState)
                .horizontalScroll(profileScrollState),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            profiles.forEach { profile ->
                VegaFilterChip(
                    label = profile.label,
                    selected = state.selectedProfile == profile,
                    onClick = { viewModel.selectProfile(profile) },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Strictly isolated leaf composable reading trafficFlow (1,000ms sample)
        // + zero-allocation Ring-Buffer Canvas Sparkline
        LiveTelemetryBar(telemetryFlow = viewModel.telemetryFlow)

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(DsR.string.recent_verified), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(DsR.string.nodes_count, state.totalServerCount),
                style = MaterialTheme.typography.labelSmall,
                color = ext.textMuted,
            )
        }
        Spacer(Modifier.height(8.dp))

        if (state.totalServerCount == 0) {
            VegaEmptyState(
                icon = VegaIcons.Server,
                title = stringResource(DsR.string.no_servers_title),
                description = stringResource(DsR.string.no_servers_yet),
                actionLabel = stringResource(DsR.string.quick_import),
                onAction = onNavigateImport,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.recentVerified.forEach { card ->
                    val vLabel = stringResource(
                        when (card.verificationState) {
                            ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED -> DsR.string.verify_tunnel_verified
                            ServerVerificationState.PROTOCOL_VALIDATED -> DsR.string.verify_protocol_validated
                            ServerVerificationState.NETWORK_REACHABLE -> DsR.string.verify_network_reachable
                            ServerVerificationState.UNVERIFIED -> DsR.string.verify_unverified
                        },
                    )
                    TitaniumCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { viewModel.connectRecent(card.id, onRequestVpnPermission) },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(card.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                LtrIsolated {
                                    Text(card.host, style = MaterialTheme.typography.labelSmall, color = ext.textMuted, maxLines = 1)
                                }
                                Spacer(Modifier.height(4.dp))
                                VerificationStateBadge(card.verificationState, vLabel)
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                EngineBadge(card.engineId)
                                Spacer(Modifier.height(4.dp))
                                MonoMetricText(
                                    card.latencyMs?.let { "${it}ms" } ?: stringResource(DsR.string.metric_na),
                                    color = VegaColors.EmeraldGlow,
                                    fontSizeSp = 12f,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

/**
 * Isolated leaf timer pill so live second ticks NEVER recompose root DashboardScreen.
 */
@Composable
private fun ConnectedDurationPill(
    telemetryFlow: StateFlow<TrafficSnapshot>,
    color: Color,
) {
    val snap by telemetryFlow.collectAsStateWithLifecycle()
    LtrIsolated {
        MonoMetricText(
            text = "· ${formatDuration(snap.sessionDurationSec)}",
            color = color,
            fontSizeSp = 11.5f,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Tiny isolated leaf composable! ONLY this composable recomposes when live speed ticks.
 * Includes a zero-allocation Ring-Buffer GPU Canvas Sparkline.
 * Root DashboardScreen recomposition count during active traffic = 0.
 */
@Composable
fun LiveTelemetryBar(
    telemetryFlow: StateFlow<TrafficSnapshot>,
    modifier: Modifier = Modifier,
) {
    val snap by telemetryFlow.collectAsStateWithLifecycle()
    val ext = LocalVegaColors.current
    val ring = remember { FloatArray(32) }
    var writeIdx by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }

    LaunchedEffect(snap.timestampEpochMs) {
        if (snap.timestampEpochMs > 0L) {
            ring[writeIdx % ring.size] = (snap.rxBytesPerSec / 1024f).coerceAtLeast(0f)
            writeIdx = (writeIdx + 1) % ring.size
            if (count < ring.size) count++
        }
    }

    TitaniumCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TelemetryTile(
                icon = VegaIcons.ArrowDown,
                label = stringResource(DsR.string.telemetry_download),
                value = formatRate(snap.rxBytesPerSec),
                tint = VegaColors.EmeraldGlow,
                modifier = Modifier.weight(1f),
            )
            TelemetryTile(
                icon = VegaIcons.ArrowUp,
                label = stringResource(DsR.string.telemetry_upload),
                value = formatRate(snap.txBytesPerSec),
                tint = VegaColors.CyanAccent,
                modifier = Modifier.weight(1f),
            )
            TelemetryTile(
                icon = VegaIcons.Clock,
                label = stringResource(DsR.string.telemetry_duration),
                value = formatDuration(snap.sessionDurationSec),
                tint = ext.textMuted,
                modifier = Modifier.weight(1f),
            )
            TelemetryTile(
                icon = VegaIcons.Activity,
                label = stringResource(DsR.string.telemetry_total),
                value = formatBytes(snap.totalRxBytes + snap.totalTxBytes),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        VegaRingBufferSparkline(
            buffer = ring,
            writeIndex = writeIdx,
            sampleCount = count,
            strokeColor = VegaColors.EmeraldPulse,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
        )
    }
}

@Composable
private fun TelemetryTile(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.height(4.dp))
        VegaAnimatedCounter(text = value, fontSizeSp = 12f, fontWeight = FontWeight.SemiBold)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = LocalVegaColors.current.textMuted, maxLines = 1)
    }
}

private fun formatRate(bps: Long): String = when {
    bps >= 1_048_576L -> "%.1fM/s".format(bps / 1_048_576.0)
    bps >= 1024L -> "%.0fK/s".format(bps / 1024.0)
    else -> "${bps}B/s"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.2fG".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.1fM".format(bytes / 1_048_576.0)
    bytes >= 1024L -> "%.0fK".format(bytes / 1024.0)
    else -> "${bytes}B"
}

private fun formatDuration(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
