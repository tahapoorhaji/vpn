package com.vegavpn.feature.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.OrbVisualState
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.SmartConnectOrb
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.model.ConnectionState
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.SmartConnectProfileType
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.core.network.NetworkSnapshot
import com.vegavpn.core.network.VegaNetworkMonitor
import com.vegavpn.core.vpn.ConnectionOrchestrator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
)

@Immutable
data class DashboardUiState(
    val connectionState: ConnectionState = ConnectionState.Idle,
    val selectedProfile: SmartConnectProfileType = SmartConnectProfileType.AUTO,
    val totalServerCount: Int = 0,
    val killSwitchEnabled: Boolean = true,
    val networkLabel: String = "Checking…",
    val networkAvailable: Boolean = true,
    val recentVerified: ImmutableList<RecentServerCardModel> = persistentListOf(),
)

@OptIn(FlowPreview::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val orchestrator: ConnectionOrchestrator,
    private val repos: VegaRepositories,
    private val settingsRepository: SettingsRepository,
    networkMonitor: VegaNetworkMonitor,
) : ViewModel() {

    val uiState: StateFlow<DashboardUiState> = combine(
        orchestrator.connectionState,
        settingsRepository.settingsFlow,
        repos.observeServerCount(),
        repos.observeRecentVerified(3),
        networkMonitor.snapshot,
    ) { conn, settings, count, recents, net: NetworkSnapshot ->
        DashboardUiState(
            connectionState = conn,
            selectedProfile = settings.defaultSmartProfile,
            totalServerCount = count,
            killSwitchEnabled = settings.killSwitchEnabled,
            networkLabel = if (net.isAvailable) net.transportLabel else "Offline",
            networkAvailable = net.isAvailable,
            recentVerified = recents.map {
                RecentServerCardModel(
                    id = it.id,
                    name = it.name,
                    host = it.host,
                    engineId = it.engineId,
                    latencyMs = it.lastLatencyMs,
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
    onRootRecomposeTick: (() -> Unit)? = null,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    onRootRecomposeTick?.invoke()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ext = LocalVegaColors.current

    val orbState = when (state.connectionState) {
        is ConnectionState.Idle -> OrbVisualState.IDLE
        is ConnectionState.PreparingPermission, is ConnectionState.Probing -> OrbVisualState.PROBING
        is ConnectionState.Connecting, is ConnectionState.VerifyingTraffic, is ConnectionState.Reconnecting -> OrbVisualState.CONNECTING
        is ConnectionState.Connected -> OrbVisualState.CONNECTED
        is ConnectionState.WaitingForNetwork, is ConnectionState.Disconnecting -> OrbVisualState.WARNING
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Security Status Header
        TitaniumCard(
            modifier = Modifier.fillMaxWidth(),
            accentBorder = if (orbState == OrbVisualState.CONNECTED) VegaColors.EmeraldPulse.copy(alpha = 0.45f) else null,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val protected = state.connectionState is ConnectionState.Connected
                    Icon(
                        imageVector = if (protected) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = if (protected) VegaColors.EmeraldPulse else ext.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(DsR.string.brand_name),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ext.elevatedSurface)
                        .border(1.dp, ext.hairline, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (state.networkAvailable) VegaColors.EmeraldPulse else VegaColors.AmberCaution),
                    )
                    Spacer(Modifier.width(6.dp))
                    LtrIsolated {
                        Text(state.networkLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // Hero Smart Connect Orb
        Box(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.Center,
        ) {
            SmartConnectOrb(
                visualState = orbState,
                statusLabel = statusText,
                actionHint = orbHint,
                onClick = { viewModel.onOrbClick(onRequestVpnPermission) },
                size = 216.dp,
            )
        }

        Spacer(Modifier.height(14.dp))

        // Animated active server / error stage card
        AnimatedContent(
            targetState = state.connectionState,
            transitionSpec = { (fadeIn() + slideInVertically { it / 4 }) togetherWith (fadeOut() + slideOutVertically { -it / 4 }) },
            label = "activeServerCard",
        ) { conn ->
            when (conn) {
                is ConnectionState.Connected -> TitaniumCard(modifier = Modifier.fillMaxWidth(), elevated = true) {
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
                            Icon(Icons.Rounded.Speed, null, tint = VegaColors.EmeraldGlow, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            MonoMetricText("Verified TUN RTT: ${rtt} ms", color = VegaColors.EmeraldGlow, fontSizeSp = 12f)
                        }
                    }
                }
                is ConnectionState.Error -> TitaniumCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentBorder = VegaColors.CrimsonAlert.copy(alpha = 0.55f),
                ) {
                    Text(conn.error.message, style = MaterialTheme.typography.bodyMedium, color = VegaColors.CrimsonAlert)
                }
                else -> Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(14.dp))

        // Quick Profile Chips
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
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            profiles.forEach { profile ->
                FilterChip(
                    selected = state.selectedProfile == profile,
                    onClick = { viewModel.selectProfile(profile) },
                    label = { Text(profile.label, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = VegaColors.EmeraldPulse.copy(alpha = 0.18f),
                        selectedLabelColor = VegaColors.EmeraldGlow,
                    ),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Strictly isolated leaf composable reading trafficFlow (1,000ms sample)
        LiveTelemetryBar(telemetryFlow = viewModel.telemetryFlow)

        Spacer(Modifier.height(18.dp))

        // Recent Verified Servers or Empty State CTA
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(DsR.string.recent_verified),
                style = MaterialTheme.typography.titleMedium,
            )
            MonoMetricText("${state.totalServerCount} nodes", color = ext.textMuted, fontSizeSp = 12f)
        }
        Spacer(Modifier.height(8.dp))

        if (state.totalServerCount == 0) {
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(DsR.string.no_servers_yet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onNavigateImport,
                    colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(DsR.string.quick_import))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.recentVerified.forEach { card ->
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
                            }
                            Spacer(Modifier.width(8.dp))
                            EngineBadge(card.engineId)
                            Spacer(Modifier.width(8.dp))
                            MonoMetricText(card.latencyMs?.let { "${it}ms" } ?: "—", color = VegaColors.EmeraldGlow, fontSizeSp = 12f)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Tiny isolated leaf composable! ONLY this composable recomposes when live speed ticks.
 * Root DashboardScreen recomposition count during active traffic = 0.
 */
@Composable
fun LiveTelemetryBar(
    telemetryFlow: StateFlow<TrafficSnapshot>,
    modifier: Modifier = Modifier,
) {
    val snap by telemetryFlow.collectAsStateWithLifecycle()
    val ext = LocalVegaColors.current
    TitaniumCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TelemetryTile(
                icon = Icons.Rounded.ArrowDownward,
                label = stringResource(DsR.string.telemetry_download),
                value = formatRate(snap.rxBytesPerSec),
                tint = VegaColors.EmeraldGlow,
                modifier = Modifier.weight(1f),
            )
            TelemetryTile(
                icon = Icons.Rounded.ArrowUpward,
                label = stringResource(DsR.string.telemetry_upload),
                value = formatRate(snap.txBytesPerSec),
                tint = VegaColors.CyanAccent,
                modifier = Modifier.weight(1f),
            )
            TelemetryTile(
                icon = Icons.Rounded.Timer,
                label = stringResource(DsR.string.telemetry_duration),
                value = formatDuration(snap.sessionDurationSec),
                tint = ext.textMuted,
                modifier = Modifier.weight(1f),
            )
            TelemetryTile(
                icon = Icons.Rounded.DataUsage,
                label = stringResource(DsR.string.telemetry_total),
                value = formatBytes(snap.totalRxBytes + snap.totalTxBytes),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TelemetryTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.height(4.dp))
        MonoMetricText(text = value, fontSizeSp = 12f, fontWeight = FontWeight.SemiBold)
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
