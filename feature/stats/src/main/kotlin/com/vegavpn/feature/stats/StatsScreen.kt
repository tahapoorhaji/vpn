package com.vegavpn.feature.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.model.ConnectionHistoryEntry
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.core.vpn.ConnectionOrchestrator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class)
@HiltViewModel
class StatsViewModel @Inject constructor(
    private val repos: VegaRepositories,
    orchestrator: ConnectionOrchestrator,
) : ViewModel() {
    val history: StateFlow<ImmutableList<ConnectionHistoryEntry>> = repos.observeHistory(100)
        .map { it.toImmutableList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    // 500ms sampling permitted strictly on dedicated Statistics screen
    val liveTraffic: StateFlow<TrafficSnapshot> = orchestrator.trafficFlow
        .sample(500L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrafficSnapshot.EMPTY)

    fun clearHistory() {
        viewModelScope.launch { repos.clearHistory() }
    }
}

@Composable
fun StatsScreen(viewModel: StatsViewModel = hiltViewModel()) {
    val history by viewModel.history.collectAsStateWithLifecycle()
    val snap by viewModel.liveTraffic.collectAsStateWithLifecycle()
    val samples = remember { mutableStateListOf<Float>() }
    LaunchedEffect(snap.timestampEpochMs) {
        samples.add((snap.rxBytesPerSec / 1024f).coerceAtLeast(0f))
        if (samples.size > 40) samples.removeAt(0)
    }
    val ext = LocalVegaColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Statistics & History", style = MaterialTheme.typography.headlineMedium)
                TextButton(onClick = viewModel::clearHistory) { Text("Clear") }
            }
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Text("Live Downlink Throughput (KB/s)", style = MaterialTheme.typography.labelMedium, color = ext.textMuted)
                Spacer(Modifier.height(6.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                ) {
                    val maxVal = (samples.maxOrNull() ?: 10f).coerceAtLeast(10f)
                    val path = Path()
                    val stepX = if (samples.size > 1) size.width / (samples.size - 1) else size.width
                    samples.forEachIndexed { idx, v ->
                        val x = idx * stepX
                        val y = size.height - ((v / maxVal) * size.height * 0.9f)
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawLine(ext.hairline, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
                    if (samples.size >= 2) {
                        drawPath(path, color = VegaColors.EmeraldPulse, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
                MonoMetricText("Current ↓ ${snap.rxBytesPerSec / 1024} KB/s · ↑ ${snap.txBytesPerSec / 1024} KB/s", color = VegaColors.EmeraldGlow, fontSizeSp = 12f)
            }
        }
        items(history, key = { it.id }) { h ->
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(h.serverName, style = MaterialTheme.typography.bodyLarge)
                        MonoMetricText(
                            "↓ ${(h.rxBytes / 1024)}KB · ↑ ${(h.txBytes / 1024)}KB · ${h.disconnectReason}",
                            color = ext.textMuted,
                            fontSizeSp = 11f,
                        )
                    }
                    EngineBadge(h.engineId)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
