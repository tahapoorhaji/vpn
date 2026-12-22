package com.vegavpn.feature.servers

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.VerificationStateBadge
import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.ConnectionState
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ServerListItem
import com.vegavpn.core.model.ServerVerificationState
import com.vegavpn.core.vpn.ConnectionOrchestrator
import com.vegavpn.engine.mtproto.MtProtoParser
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
import javax.inject.Inject

enum class ServerSortMode { LATENCY, NAME, RELIABILITY }

@Immutable
data class ServersUiState(
    val query: String = "",
    val favoritesOnly: Boolean = false,
    val selectedEngineFilter: EngineId? = null,
    val sortMode: ServerSortMode = ServerSortMode.LATENCY,
    val vpnServers: ImmutableList<ServerListItem> = persistentListOf(),
    val mtProtoProxies: ImmutableList<ServerListItem> = persistentListOf(),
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
        repos.observeMtProtoProxies(),
        orchestrator.connectionState,
    ) { fp, vpnList, mtpList, conn ->
        val activeId = (conn as? ConnectionState.Connected)?.session?.serverId
        val needle = fp.query.trim().lowercase()
        val filteredVpn = vpnList
            .filter { p -> (!fp.favoritesOnly || p.isFavorite) && (fp.engine == null || p.engineId == fp.engine) }
            .let { list ->
                when (fp.sort) {
                    ServerSortMode.LATENCY -> list.sortedWith(compareByDescending<com.vegavpn.core.model.NormalizedServerProfile> { it.isFavorite }.thenBy { it.lastLatencyMs ?: Int.MAX_VALUE })
                    ServerSortMode.NAME -> list.sortedBy { it.name.lowercase() }
                    ServerSortMode.RELIABILITY -> list.sortedByDescending { it.reliabilityScore }
                }
            }
        val filteredMtp = mtpList.filter { p ->
            (!fp.favoritesOnly || p.isFavorite) && (needle.isEmpty() || p.name.lowercase().contains(needle) || p.host.lowercase().contains(needle))
        }
        ServersUiState(
            query = fp.query,
            favoritesOnly = fp.favoritesOnly,
            selectedEngineFilter = fp.engine,
            sortMode = fp.sort,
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
            mtProtoProxies = filteredMtp.map { p ->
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
                    isActive = false,
                    isMissingCredentials = false,
                    isRestrictedPorts = false,
                    lastLatencyMs = p.lastLatencyMs,
                    reliabilityScore = p.reliabilityScore,
                    warningCount = 0,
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
    fun delete(id: String) { viewModelScope.launch { repos.deleteServer(id) } }
    fun connect(id: String, requestVpnPermission: (() -> Unit) -> Unit) {
        requestVpnPermission { viewModelScope.launch { orchestrator.connectServer(id) } }
    }
    suspend fun getRawConfig(id: String): String? = repos.getServerRawConfig(id)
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
    var selectedTab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNavigateImport,
                containerColor = VegaColors.EmeraldPulse,
            ) {
                Icon(VegaIcons.Plus, contentDescription = stringResource(DsR.string.quick_import))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = VegaTokens.SpaceLg),
        ) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(DsR.string.nav_servers), style = MaterialTheme.typography.headlineMedium)
                TextButton(onClick = onNavigateSubscriptions) {
                    Text(stringResource(DsR.string.servers_subscriptions), color = VegaColors.EmeraldGlow)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                leadingIcon = { Icon(VegaIcons.Search, null, modifier = Modifier.size(18.dp)) },
                placeholder = { Text(stringResource(DsR.string.servers_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(stringResource(DsR.string.servers_tab_vpn, state.vpnServers.size)) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(stringResource(DsR.string.servers_tab_mtproto, state.mtProtoProxies.size)) })
            }
            Spacer(Modifier.height(8.dp))

            if (selectedTab == 0) {
                // Multi-facet filter, engine tags & sort chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = !state.favoritesOnly && state.selectedEngineFilter == null,
                        onClick = { if (state.favoritesOnly) viewModel.toggleFavoritesFilter(); viewModel.setEngineFilter(null) },
                        label = { Text(stringResource(DsR.string.servers_filter_all)) },
                    )
                    FilterChip(
                        selected = state.favoritesOnly,
                        onClick = viewModel::toggleFavoritesFilter,
                        label = { Text(stringResource(DsR.string.servers_filter_favorites)) },
                    )
                    FilterChip(
                        selected = state.sortMode == ServerSortMode.LATENCY,
                        onClick = { viewModel.setSortMode(ServerSortMode.LATENCY) },
                        label = { Text(stringResource(DsR.string.servers_sort_latency)) },
                    )
                    FilterChip(
                        selected = state.sortMode == ServerSortMode.NAME,
                        onClick = { viewModel.setSortMode(ServerSortMode.NAME) },
                        label = { Text(stringResource(DsR.string.servers_sort_name)) },
                    )
                    FilterChip(
                        selected = state.sortMode == ServerSortMode.RELIABILITY,
                        onClick = { viewModel.setSortMode(ServerSortMode.RELIABILITY) },
                        label = { Text(stringResource(DsR.string.servers_sort_reliability)) },
                    )
                    EngineId.entries.filter { it.isDeviceWideVpn }.forEach { eng ->
                        FilterChip(
                            selected = state.selectedEngineFilter == eng,
                            onClick = { viewModel.setEngineFilter(eng) },
                            label = { Text(eng.shortLabel) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))

                if (state.vpnServers.isEmpty()) {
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
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(
                            items = state.vpnServers,
                            key = { it.id },
                            contentType = { it.engineId },
                        ) { item ->
                            val sharedMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                                with(sharedTransitionScope) {
                                    Modifier.fillMaxWidth().sharedElement(
                                        rememberSharedContentState(key = "server-card-${item.id}"),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                    )
                                }
                            } else {
                                Modifier.fillMaxWidth()
                            }
                            ServerRowCard(
                                item = item,
                                modifier = sharedMod,
                                onDetails = { onOpenDetails(item.id) },
                                onConnect = { viewModel.connect(item.id, onRequestVpnPermission) },
                                onFavorite = { viewModel.toggleFavorite(item.id, item.isFavorite) },
                                onDelete = { viewModel.delete(item.id) },
                            )
                        }
                        item(key = "bottom_spacer") { Spacer(Modifier.height(80.dp)) }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    VegaStateBanner(
                        message = stringResource(DsR.string.mtproto_badge_warning),
                        isError = false,
                        isWarning = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (state.mtProtoProxies.isEmpty()) {
                        VegaEmptyState(
                            icon = VegaIcons.Send,
                            title = stringResource(DsR.string.mtproto_empty_title),
                            description = stringResource(DsR.string.mtproto_empty_desc),
                            actionLabel = stringResource(DsR.string.quick_import),
                            onAction = onNavigateImport,
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(
                                items = state.mtProtoProxies,
                                key = { it.id },
                                contentType = { it.engineId },
                            ) { item ->
                                TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            LtrIsolated {
                                                Text("${item.host}:${item.port} · ${item.transportLabel}", style = MaterialTheme.typography.labelSmall, color = LocalVegaColors.current.textMuted)
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    val raw = viewModel.getRawConfig(item.id) ?: return@launch
                                                    val link = if (raw.startsWith("tg://", true)) raw else MtProtoParser.buildTelegramDeepLink(item.host, item.port, "")
                                                    clipboard.setText(AnnotatedString(link))
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                                    }
                                                }
                                            },
                                        ) {
                                            Icon(VegaIcons.Send, contentDescription = stringResource(DsR.string.mtproto_open_telegram), tint = VegaColors.CyanAccent, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { viewModel.delete(item.id) }) {
                                            Icon(VegaIcons.Trash, contentDescription = stringResource(DsR.string.action_delete), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerRowCard(
    item: ServerListItem,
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
        accentBorder = if (item.isActive) VegaColors.EmeraldPulse else null,
        onClick = onDetails,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
            IconButton(onClick = onFavorite) {
                Icon(
                    imageVector = VegaIcons.Heart,
                    contentDescription = stringResource(DsR.string.action_favorite),
                    tint = if (item.isFavorite) VegaColors.CrimsonAlert else ext.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onConnect) {
                Icon(VegaIcons.Play, contentDescription = stringResource(DsR.string.action_connect), tint = VegaColors.EmeraldPulse, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete) {
                Icon(VegaIcons.Trash, contentDescription = stringResource(DsR.string.action_delete), tint = ext.textMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}
