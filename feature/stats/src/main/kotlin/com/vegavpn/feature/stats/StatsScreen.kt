package com.vegavpn.feature.stats

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaReducedMotion
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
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
    val reducedMotion = LocalVegaReducedMotion.current
    val ext = LocalVegaColors.current

    val bandwidthSamples = remember { mutableStateListOf<Float>() }
    val bandwidthProducer = remember { CartesianChartModelProducer() }
    val latencyProducer = remember { CartesianChartModelProducer() }
    val engineProducer = remember { CartesianChartModelProducer() }

    LaunchedEffect(snap.timestampEpochMs) {
        if (snap.timestampEpochMs > 0L) {
            bandwidthSamples.add((snap.rxBytesPerSec / 1024f).coerceAtLeast(0f))
            if (bandwidthSamples.size > 32) bandwidthSamples.removeAt(0)
            if (bandwidthSamples.isNotEmpty()) {
                bandwidthProducer.runTransaction {
                    lineModel { series(bandwidthSamples.toList()) }
                }
            }
        }
    }

    LaunchedEffect(history) {
        val latencies = history.mapNotNull { it.averageLatencyMs?.toFloat() }.takeLast(20)
        if (latencies.isNotEmpty()) {
            latencyProducer.runTransaction {
                lineModel { series(latencies) }
            }
        }
        val engineCounts = history.groupingBy { it.engineId }.eachCount().values.map { it.toFloat() }
        if (engineCounts.isNotEmpty()) {
            engineProducer.runTransaction {
                columnModel { series(engineCounts) }
            }
        }
    }

    val animSpec = if (reducedMotion) tween<Float>(0) else tween<Float>(280)
    val emeraldLine = LineCartesianLayer.LineProvider.series(
        LineCartesianLayer.rememberLine(LineCartesianLayer.LineFill.single(Fill(VegaColors.EmeraldPulse))),
    )
    val cyanLine = LineCartesianLayer.LineProvider.series(
        LineCartesianLayer.rememberLine(LineCartesianLayer.LineFill.single(Fill(VegaColors.CyanAccent))),
    )

    val listState = rememberLazyListState()
    VegaScreenScaffold {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .vegaFadingEdges(listState)
                .padding(horizontal = VegaTokens.SpaceLg),
            verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceMd),
        ) {
            item {
                Spacer(Modifier.height(10.dp))
                VegaSectionHeader(
                    title = stringResource(DsR.string.stats_title),
                    icon = VegaIcons.BarChart,
                    trailing = {
                        if (history.isNotEmpty()) {
                            VegaTextButton(
                                text = stringResource(DsR.string.action_clear),
                                icon = VegaIcons.Trash,
                                color = VegaColors.CrimsonAlert,
                                onClick = viewModel::clearHistory,
                            )
                        }
                    },
                )
            }

            item {
                TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DsR.string.stats_downlink_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    if (bandwidthSamples.size >= 2) {
                        LtrIsolated {
                            CartesianChartHost(
                                chart = rememberCartesianChart(
                                    rememberLineCartesianLayer(lineProvider = emeraldLine),
                                    startAxis = VerticalAxis.rememberStart(),
                                    bottomAxis = HorizontalAxis.rememberBottom(),
                                ),
                                modelProducer = bandwidthProducer,
                                animationSpec = animSpec,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp),
                            )
                        }
                    } else {
                        Text(stringResource(DsR.string.stats_no_chart_data), style = MaterialTheme.typography.bodyMedium, color = ext.textMuted)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(DsR.string.stats_current_rate, snap.rxBytesPerSec / 1024, snap.txBytesPerSec / 1024),
                        style = MaterialTheme.typography.labelSmall,
                        color = VegaColors.EmeraldGlow,
                    )
                }
            }

            if (history.any { it.averageLatencyMs != null }) {
                item {
                    TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(DsR.string.stats_latency_title), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        LtrIsolated {
                            CartesianChartHost(
                                chart = rememberCartesianChart(
                                    rememberLineCartesianLayer(lineProvider = cyanLine),
                                    startAxis = VerticalAxis.rememberStart(),
                                    bottomAxis = HorizontalAxis.rememberBottom(),
                                ),
                                modelProducer = latencyProducer,
                                animationSpec = animSpec,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(150.dp),
                            )
                        }
                    }
                }
            }

            if (history.isNotEmpty()) {
                item {
                    TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(DsR.string.stats_engine_title), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        LtrIsolated {
                            CartesianChartHost(
                                chart = rememberCartesianChart(
                                    rememberColumnCartesianLayer(),
                                    startAxis = VerticalAxis.rememberStart(),
                                    bottomAxis = HorizontalAxis.rememberBottom(),
                                ),
                                modelProducer = engineProducer,
                                animationSpec = animSpec,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(150.dp),
                            )
                        }
                    }
                }
            } else {
                item {
                    VegaEmptyState(
                        icon = VegaIcons.BarChart,
                        title = stringResource(DsR.string.history_empty_title),
                        description = stringResource(DsR.string.stats_no_chart_data),
                    )
                }
            }

            items(history, key = { it.id }) { h ->
                VegaListItem(
                    title = h.serverName,
                    ltrMeta = "↓ ${h.rxBytes / 1024}KB · ↑ ${h.txBytes / 1024}KB · ${h.disconnectReason}",
                    trailing = { EngineBadge(h.engineId) },
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
