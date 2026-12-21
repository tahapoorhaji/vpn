package com.vegavpn.feature.servers

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Warning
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
import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.ConnectionState
import com.vegavpn.core.model.ServerListItem
import com.vegavpn.core.vpn.ConnectionOrchestrator
import com.vegavpn.engine.mtproto.MtProtoParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class ServersUiState(
    val query: String = "",
    val vpnServers: ImmutableList<ServerListItem> = persistentListOf(),
    val mtProtoProxies: ImmutableList<ServerListItem> = persistentListOf(),
)

@HiltViewModel
class ServersViewModel @Inject constructor(
    private val repos: VegaRepositories,
    private val orchestrator: ConnectionOrchestrator,
) : ViewModel() {
    private val searchQuery = MutableStateFlow("")

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ServersUiState> = combine(
        searchQuery,
        searchQuery.flatMapLatest { q -> repos.searchVpnServersFts(q) },
        repos.observeMtProtoProxies(),
        orchestrator.connectionState,
    ) { q, vpnList, mtpList, conn ->
        val activeId = (conn as? ConnectionState.Connected)?.session?.serverId
        val needle = q.trim().lowercase()
        val matchMtp: (com.vegavpn.core.model.NormalizedServerProfile) -> Boolean = { p ->
            needle.isEmpty() || p.name.lowercase().contains(needle) || p.host.lowercase().contains(needle)
        }
        ServersUiState(
            query = q,
            vpnServers = vpnList.map { p ->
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
            mtProtoProxies = mtpList.filter(matchMtp).map { p ->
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
                )
            }.toImmutableList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ServersUiState())

    fun setQuery(q: String) {
        searchQuery.value = q
    }

    fun toggleFavorite(id: String, current: Boolean) {
        viewModelScope.launch { repos.setFavorite(id, !current) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repos.deleteServer(id) }
    }

    fun connect(id: String, requestVpnPermission: (() -> Unit) -> Unit) {
        requestVpnPermission {
            viewModelScope.launch { orchestrator.connectServer(id) }
        }
    }

    suspend fun getRawConfig(id: String): String? = repos.getServerRawConfig(id)
}

@Composable
fun ServersScreen(
    onNavigateImport: () -> Unit,
    onNavigateSubscriptions: () -> Unit,
    onRequestVpnPermission: (onGranted: () -> Unit) -> Unit,
    onOpenDetails: (String) -> Unit = {},
    viewModel: ServersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNavigateImport,
                containerColor = VegaColors.EmeraldPulse,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(DsR.string.quick_import))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(DsR.string.nav_servers), style = MaterialTheme.typography.headlineMedium)
                TextButton(onClick = onNavigateSubscriptions) {
                    Text("Subscriptions", color = VegaColors.EmeraldGlow)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text("Filter name, host, engine…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("VPN (${state.vpnServers.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Telegram MTProto (${state.mtProtoProxies.size})") })
            }
            Spacer(Modifier.height(10.dp))

            if (selectedTab == 0) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(
                        items = state.vpnServers,
                        key = { it.id },
                        contentType = { it.engineId },
                    ) { item ->
                        ServerRowCard(
                            item = item,
                            onDetails = { onOpenDetails(item.id) },
                            onConnect = { viewModel.connect(item.id, onRequestVpnPermission) },
                            onFavorite = { viewModel.toggleFavorite(item.id, item.isFavorite) },
                            onDelete = { viewModel.delete(item.id) },
                        )
                    }
                    item(key = "bottom_spacer") { Spacer(Modifier.height(80.dp)) }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    TitaniumCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentBorder = VegaColors.AmberCaution.copy(alpha = 0.5f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, null, tint = VegaColors.AmberCaution, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(DsR.string.mtproto_badge_warning),
                                style = MaterialTheme.typography.labelMedium,
                                color = VegaColors.AmberCaution,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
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
                                        Icon(Icons.Rounded.Send, contentDescription = "Open in Telegram", tint = VegaColors.CyanAccent)
                                    }
                                    IconButton(onClick = { viewModel.delete(item.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete")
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
    onDetails: () -> Unit,
    onConnect: () -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit,
) {
    val ext = LocalVegaColors.current
    TitaniumCard(
        modifier = Modifier.fillMaxWidth(),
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
                    if (item.isMissingCredentials) {
                        Text("Needs Vault creds", style = MaterialTheme.typography.labelSmall, color = VegaColors.AmberCaution)
                    }
                    if (item.isRestrictedPorts) {
                        Text("Restricted ports", style = MaterialTheme.typography.labelSmall, color = VegaColors.AmberCaution)
                    }
                    item.lastLatencyMs?.let {
                        MonoMetricText("${it}ms", color = VegaColors.EmeraldGlow, fontSizeSp = 11f)
                    }
                }
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    imageVector = if (item.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (item.isFavorite) VegaColors.CrimsonAlert else ext.textMuted,
                )
            }
            IconButton(onClick = onConnect) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Connect", tint = VegaColors.EmeraldPulse)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = ext.textMuted)
            }
        }
    }
}
