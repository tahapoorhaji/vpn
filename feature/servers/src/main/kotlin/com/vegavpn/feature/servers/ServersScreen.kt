package com.vegavpn.feature.servers

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dokar.sonner.ToastType
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaFilterChip
import com.vegavpn.core.designsystem.VegaFloatingActionButton
import com.vegavpn.core.designsystem.VegaIconButton
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSearchBar
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaSpinner
import com.vegavpn.core.designsystem.VegaTextButton
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.VerificationStateBadge
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.designsystem.vegaFadingEdges
import com.vegavpn.core.designsystem.vegaHorizontalFadingEdges
import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.ConnectionState
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ServerListItem
import com.vegavpn.core.model.ServerVerificationState
import com.vegavpn.core.vpn.ConnectionOrchestrator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import javax.inject.Inject

enum class ServerSortMode { LATENCY, NAME, RELIABILITY }

@Immutable
data class ServersUiState(
    val query: String = "",
    val favoritesOnly: Boolean = false,
    val selectedEngineFilter: EngineId? = null,
    val sortMode: ServerSortMode = ServerSortMode.LATENCY,
    val connectingServerId: String? = null,
    val vpnServers: ImmutableList<ServerListItem> = persistentListOf(),
)

@HiltViewModel
class ServersViewModel @Inject constructor(
    private val repos: VegaRepositories,
    private val orchestrator: ConnectionOrchestrator,
) : ViewModel() {
    private val searchQuery = MutableStateFlow("")
    private val favoritesOnly = MutableStateFlow(false)
    private val selectedEngine = MutableStateFlow<EngineId?>(null)
    private val sortMode = MutableStateFlow(ServerSortMode.LATENCY)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ServersUiState> = combine(
        combine(searchQuery, favoritesOnly, selectedEngine, sortMode) { q, fav, eng, sort ->
            FilterParams(q, fav, eng, sort)
        },
        searchQuery.flatMapLatest { q -> repos.searchVpnServersFts(q) },
        orchestrator.connectionState,
    ) { fp, vpnList, conn ->
        val activeId = (conn as? ConnectionState.Connected)?.session?.serverId
        val connectingId = when (conn) {
            is ConnectionState.Connecting -> conn.serverId
            is ConnectionState.VerifyingTraffic -> conn.serverId
            else -> null
        }
        val filteredVpn = vpnList
            .filter { p -> (!fp.favoritesOnly || p.isFavorite) && (fp.engine == null || p.engineId == fp.engine) }
            .let { list ->
                when (fp.sort) {
                    ServerSortMode.LATENCY -> list.sortedWith(
                        compareByDescending<NormalizedServerProfile> { it.isFavorite }
                            .thenBy { it.favoriteOrder }
                            .thenBy { it.lastLatencyMs ?: Int.MAX_VALUE },
                    )
                    ServerSortMode.NAME -> list.sortedBy { it.name.lowercase() }
                    ServerSortMode.RELIABILITY -> list.sortedByDescending { it.reliabilityScore }
                }
            }
        ServersUiState(
            query = fp.query,
            favoritesOnly = fp.favoritesOnly,
            selectedEngineFilter = fp.engine,
            sortMode = fp.sort,
            connectingServerId = connectingId,
            vpnServers = filteredVpn.map { p ->
                ServerListItem(
                    id = p.id,
                    name = p.name,
                    host = p.host,
                    port = p.port,
                    engineId = p.engineId,
                    protocolLabel = p.protocol.label,
                    transportLabel = p.transport.label,
                    securityLabel = p.security.label,
                    countryCode = p.countryCode,
                    isFavorite = p.isFavorite,
                    isActive = p.id == activeId,
                    isMissingCredentials = p.isMissingCredentials,
                    isRestrictedPorts = CapabilityFlag.RESTRICTED_PORTS in p.capabilityFlags,
                    lastLatencyMs = p.lastLatencyMs,
                    reliabilityScore = p.reliabilityScore,
                    warningCount = p.warnings.size,
                    tags = p.tags.toImmutableList(),
                    verificationState = p.verificationState,
                )
            }.toImmutableList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ServersUiState())

    private data class FilterParams(
        val query: String,
        val favoritesOnly: Boolean,
        val engine: EngineId?,
        val sort: ServerSortMode,
    )

    fun setQuery(q: String) { searchQuery.value = q }
    fun toggleFavoritesFilter() { favoritesOnly.value = !favoritesOnly.value }
    fun setEngineFilter(engineId: EngineId?) { selectedEngine.value = if (selectedEngine.value == engineId) null else engineId }
    fun setSortMode(mode: ServerSortMode) { sortMode.value = mode }
    fun toggleFavorite(id: String, current: Boolean) { viewModelScope.launch { repos.setFavorite(id, !current) } }
    fun reorderFavorites(orderedIds: List<String>) { viewModelScope.launch { repos.reorderFavorites(orderedIds) } }
    fun delete(id: String) { viewModelScope.launch { repos.deleteServer(id) } }
    fun connect(
        id: String,
        requestVpnPermission: (() -> Unit) -> Unit,
        onResult: (Boolean, String?) -> Unit = { _, _ -> },
    ) {
        requestVpnPermission {
            viewModelScope.launch {
                val res = orchestrator.connectServer(id)
                onResult(res.isSuccess, res.exceptionOrNull()?.message)
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ServersScreen(
    onNavigateImport: () -> Unit,
    onNavigateSubscriptions: () -> Unit,
    onRequestVpnPermission: (onGranted: () -> Unit) -> Unit,
    onOpenDetails: (String) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: ServersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val toaster = LocalVegaToaster.current
    val connectedToastFmt = stringResource(DsR.string.servers_connected_toast)
    val connectingToastFmt = stringResource(DsR.string.servers_connecting_toast)
    val chipScrollState = rememberScrollState()

    var localVpnList by remember(state.vpnServers) { mutableStateOf(state.vpnServers.toList()) }
    val lazyListState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val mutable = localVpnList.toMutableList()
        val fromIdx = mutable.indexOfFirst { it.id == from.key }
        val toIdx = mutable.indexOfFirst { it.id == to.key }
        if (fromIdx != -1 && toIdx != -1 && mutable[fromIdx].isFavorite && mutable[toIdx].isFavorite) {
            val moved = mutable.removeAt(fromIdx)
            mutable.add(toIdx, moved)
            localVpnList = mutable
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.reorderFavorites(mutable.filter { it.isFavorite }.map { it.id })
        }
    }

    VegaScreenScaffold(
        floatingActionButton = {
            VegaFloatingActionButton(
                icon = VegaIcons.Plus,
                contentDescription = stringResource(DsR.string.quick_import),
                onClick = onNavigateImport,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = VegaTokens.SpaceLg),
        ) {
            Spacer(Modifier.height(10.dp))
            VegaSectionHeader(
                title = stringResource(DsR.string.servers_tab_vpn, state.vpnServers.size),
                icon = VegaIcons.Server,
                trailing = {
                    VegaTextButton(
                        text = stringResource(DsR.string.servers_subscriptions),
                        icon = VegaIcons.CloudSync,
                        onClick = onNavigateSubscriptions,
                    )
                },
            )
            Spacer(Modifier.height(8.dp))
            VegaSearchBar(
                query = state.query,
                onQueryChange = viewModel::setQuery,
                placeholder = stringResource(DsR.string.servers_search_hint),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .vegaHorizontalFadingEdges(chipScrollState)
                    .horizontalScroll(chipScrollState),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VegaFilterChip(
                    label = stringResource(DsR.string.servers_filter_all),
                    selected = !state.favoritesOnly && state.selectedEngineFilter == null,
                    onClick = {
                        if (state.favoritesOnly) viewModel.toggleFavoritesFilter()
                        viewModel.setEngineFilter(null)
                    },
                )
                VegaFilterChip(
                    label = stringResource(DsR.string.servers_filter_favorites),
                    selected = state.favoritesOnly,
                    icon = VegaIcons.Heart,
                    onClick = viewModel::toggleFavoritesFilter,
                )
                VegaFilterChip(
                    label = stringResource(DsR.string.servers_sort_latency),
                    selected = state.sortMode == ServerSortMode.LATENCY,
                    onClick = { viewModel.setSortMode(ServerSortMode.LATENCY) },
                )
                VegaFilterChip(
                    label = stringResource(DsR.string.servers_sort_name),
                    selected = state.sortMode == ServerSortMode.NAME,
                    onClick = { viewModel.setSortMode(ServerSortMode.NAME) },
                )
                VegaFilterChip(
                    label = stringResource(DsR.string.servers_sort_reliability),
                    selected = state.sortMode == ServerSortMode.RELIABILITY,
                    onClick = { viewModel.setSortMode(ServerSortMode.RELIABILITY) },
                )
                EngineId.entries.filter { it.isDeviceWideVpn }.forEach { eng ->
                    VegaFilterChip(
                        label = eng.shortLabel,
                        selected = state.selectedEngineFilter == eng,
                        onClick = { viewModel.setEngineFilter(eng) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            if (localVpnList.isEmpty()) {
                VegaEmptyState(
                    icon = VegaIcons.Server,
                    title = stringResource(DsR.string.no_servers_title),
                    description = stringResource(
                        if (state.query.isNotBlank() || state.favoritesOnly || state.selectedEngineFilter != null) {
                            DsR.string.servers_empty_filtered
                        } else {
                            DsR.string.no_servers_yet
                        },
                    ),
                    actionLabel = stringResource(DsR.string.quick_import),
                    onAction = onNavigateImport,
                )
            } else {
                LazyColumn(
                    state = lazyListState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .vegaFadingEdges(lazyListState),
                ) {
                    items(
                        items = localVpnList,
                        key = { it.id },
                        contentType = { it.engineId },
                    ) { item ->
                        ReorderableItem(reorderState, key = item.id) { isDragging ->
                            val isConnecting = state.connectingServerId == item.id
                            val sharedMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                                with(sharedTransitionScope) {
                                    Modifier
                                        .fillMaxWidth()
                                        .animateItem()
                                        .sharedElement(
                                            rememberSharedContentState(key = "server-card-${item.id}"),
                                            animatedVisibilityScope = animatedVisibilityScope,
                                        )
                                }
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                            }
                            ServerRowCard(
                                item = item,
                                isDragging = isDragging,
                                isConnecting = isConnecting,
                                dragHandleModifier = if (item.isFavorite) Modifier.draggableHandle() else null,
                                modifier = sharedMod,
                                onDetails = { onOpenDetails(item.id) },
                                onConnect = {
                                    toaster?.showVegaToast(connectingToastFmt.format(item.name), ToastType.Normal)
                                    viewModel.connect(item.id, onRequestVpnPermission) { ok, err ->
                                        if (ok) {
                                            toaster?.showVegaToast(connectedToastFmt.format(item.name), ToastType.Success)
                                        } else if (!err.isNullOrBlank()) {
                                            toaster?.showVegaToast(err, ToastType.Error)
                                        }
                                    }
                                },
                                onFavorite = { viewModel.toggleFavorite(item.id, item.isFavorite) },
                                onDelete = { viewModel.delete(item.id) },
                            )
                        }
                    }
                    item(key = "bottom_spacer") { Spacer(Modifier.height(88.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ServerRowCard(
    item: ServerListItem,
    isDragging: Boolean,
    isConnecting: Boolean = false,
    dragHandleModifier: Modifier?,
    modifier: Modifier = Modifier,
    onDetails: () -> Unit,
    onConnect: () -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = LocalVegaColors.current
    val vLabel = stringResource(
        when (item.verificationState) {
            ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED -> DsR.string.verify_tunnel_verified
            ServerVerificationState.PROTOCOL_VALIDATED -> DsR.string.verify_protocol_validated
            ServerVerificationState.NETWORK_REACHABLE -> DsR.string.verify_network_reachable
            ServerVerificationState.UNVERIFIED -> DsR.string.verify_unverified
        },
    )
    TitaniumCard(
        modifier = modifier,
        elevated = isDragging || isConnecting,
        hero = item.isActive || isConnecting,
        accentBorder = when {
            isDragging -> ext.accent
            isConnecting -> ext.glow
            item.isActive -> ext.connected
            else -> null
        },
        onClick = onDetails,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dragHandleModifier != null) {
                Icon(
                    VegaIcons.GripVertical,
                    contentDescription = null,
                    tint = ext.textMuted,
                    modifier = dragHandleModifier
                        .size(20.dp)
                        .padding(end = 2.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                LtrIsolated {
                    Text(
                        "${item.host}:${item.port} · ${item.protocolLabel}/${item.transportLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    EngineBadge(item.engineId)
                    VerificationStateBadge(item.verificationState, vLabel)
                    item.lastLatencyMs?.let {
                        MonoMetricText("${it}ms", color = VegaColors.EmeraldGlow, fontSizeSp = 11f)
                    }
                }
                if (item.isMissingCredentials || item.isRestrictedPorts) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(if (item.isMissingCredentials) DsR.string.servers_needs_creds else DsR.string.servers_restricted_ports),
                        style = MaterialTheme.typography.labelSmall,
                        color = VegaColors.AmberCaution,
                    )
                }
            }
            VegaIconButton(
                icon = VegaIcons.Heart,
                contentDescription = stringResource(DsR.string.action_favorite),
                tint = if (item.isFavorite) ext.accent else ext.textMuted,
                onClick = onFavorite,
                size = 34.dp,
            )
            if (isConnecting) {
                Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                    VegaSpinner(size = 18.dp)
                }
            } else {
                VegaIconButton(
                    icon = if (item.isActive) VegaIcons.CheckCircle else VegaIcons.Play,
                    contentDescription = stringResource(DsR.string.action_connect),
                    tint = VegaColors.EmeraldPulse,
                    onClick = onConnect,
                    size = 34.dp,
                )
            }
            VegaIconButton(
                icon = VegaIcons.Trash,
                contentDescription = stringResource(DsR.string.action_delete),
                tint = ext.textMuted,
                onClick = onDelete,
                size = 34.dp,
            )
        }
    }
}
