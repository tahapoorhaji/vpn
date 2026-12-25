package com.vegavpn.android.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaListItem
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaTextButton
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.vegaFadingEdges
import com.vegavpn.core.model.ConnectionHistoryEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val repos: VegaRepositories,
) : ViewModel() {
    val entries: StateFlow<ImmutableList<ConnectionHistoryEntry>> = repos.observeHistory(250)
        .map { it.toImmutableList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    fun clearAll() {
        viewModelScope.launch { repos.clearHistory() }
    }
}

@Composable
fun ConnectionHistoryScreen(viewModel: HistoryViewModel = hiltViewModel()) {
    val itemsList by viewModel.entries.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    VegaScreenScaffold {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .vegaFadingEdges(listState)
                .padding(horizontal = VegaTokens.SpaceLg),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Spacer(Modifier.height(10.dp))
                VegaSectionHeader(
                    title = stringResource(DsR.string.history_title),
                    icon = VegaIcons.History,
                    trailing = {
                        if (itemsList.isNotEmpty()) {
                            VegaTextButton(
                                text = stringResource(DsR.string.action_clear),
                                icon = VegaIcons.Trash,
                                color = VegaColors.CrimsonAlert,
                                onClick = viewModel::clearAll,
                            )
                        }
                    },
                )
            }
            if (itemsList.isEmpty()) {
                item {
                    VegaEmptyState(
                        icon = VegaIcons.History,
                        title = stringResource(DsR.string.history_empty_title),
                        description = stringResource(DsR.string.history_empty_desc),
                    )
                }
            }
            items(itemsList, key = { it.id }) { h ->
                VegaListItem(
                    title = h.serverName,
                    modifier = Modifier.animateItem(),
                    ltrMeta = "${fmt.format(Date(h.startedAtEpochMs))} · ${h.disconnectReason} · ↓ ${h.rxBytes / 1024} KB · ↑ ${h.txBytes / 1024} KB",
                    trailing = { EngineBadge(h.engineId) },
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
