package com.vegavpn.android.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaIcons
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
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
    val ext = LocalVegaColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(DsR.string.history_title), style = MaterialTheme.typography.headlineMedium)
                if (itemsList.isNotEmpty()) {
                    TextButton(onClick = viewModel::clearAll) {
                        Icon(VegaIcons.Trash, null, modifier = Modifier.size(16.dp))
                        Text(" ${stringResource(DsR.string.action_clear)}")
                    }
                }
            }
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
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(h.serverName, style = MaterialTheme.typography.bodyLarge)
                        MonoMetricText("${fmt.format(Date(h.startedAtEpochMs))} · ${h.disconnectReason}", color = ext.textMuted, fontSizeSp = 11f)
                        MonoMetricText("↓ ${h.rxBytes / 1024} KB · ↑ ${h.txBytes / 1024} KB", color = VegaColors.EmeraldGlow, fontSizeSp = 11f)
                    }
                    EngineBadge(h.engineId)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
