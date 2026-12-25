package com.vegavpn.feature.smartconnect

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaFilterChip
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaSlider
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.VerificationStateBadge
import com.vegavpn.core.designsystem.vegaFadingEdges
import com.vegavpn.core.model.CustomSmartProfileFilter
import com.vegavpn.core.model.RankedCandidate
import com.vegavpn.core.model.ScoringWeights
import com.vegavpn.core.model.ServerVerificationState
import com.vegavpn.core.model.SmartConnectProfileType
import com.vegavpn.core.model.UserSettings
import com.vegavpn.core.smartconnect.SmartConnectEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import javax.inject.Inject

@HiltViewModel
class SmartConnectViewModel @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val engine: SmartConnectEngine,
) : ViewModel() {
    val settings: StateFlow<UserSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _results = MutableStateFlow<ImmutableList<RankedCandidate>>(persistentListOf())
    val results: StateFlow<ImmutableList<RankedCandidate>> = _results.asStateFlow()

    private val _progress = MutableStateFlow("")
    val progress: StateFlow<String> = _progress.asStateFlow()

    private val _hasRun = MutableStateFlow(false)
    val hasRun: StateFlow<Boolean> = _hasRun.asStateFlow()

    fun selectProfile(p: SmartConnectProfileType) {
        viewModelScope.launch { settingsRepo.update { it.copy(defaultSmartProfile = p) } }
    }

    fun updateWeights(weights: ScoringWeights) {
        viewModelScope.launch { settingsRepo.update { it.copy(customWeights = weights) } }
    }

    fun updateRuleOrder(order: List<SmartConnectProfileType>) {
        viewModelScope.launch { settingsRepo.update { it.copy(smartConnectRuleOrder = order) } }
    }

    fun runLiveBenchmark() {
        viewModelScope.launch {
            _hasRun.value = true
            val s = settings.value
            val filter = if (s.defaultSmartProfile == SmartConnectProfileType.CUSTOM) {
                CustomSmartProfileFilter(s.customAllowedEngines, weights = s.customWeights)
            } else {
                null
            }
            val ranked = engine.rankCandidates(s.defaultSmartProfile, filter) { stage, checked, total ->
                _progress.value = "$stage ($checked/$total)"
            }
            _results.value = ranked.toImmutableList()
            _progress.value = ""
        }
    }
}

@Composable
fun SmartConnectScreen(viewModel: SmartConnectViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val hasRun by viewModel.hasRun.collectAsStateWithLifecycle()
    val ext = LocalVegaColors.current
    val haptics = LocalHapticFeedback.current

    var ruleOrder by remember(settings.smartConnectRuleOrder) { mutableStateOf(settings.smartConnectRuleOrder) }
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val mutable = ruleOrder.toMutableList()
        val fromIdx = mutable.indexOfFirst { "rule_${it.name}" == from.key }
        val toIdx = mutable.indexOfFirst { "rule_${it.name}" == to.key }
        if (fromIdx != -1 && toIdx != -1) {
            val moved = mutable.removeAt(fromIdx)
            mutable.add(toIdx, moved)
            ruleOrder = mutable
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            viewModel.updateRuleOrder(mutable)
        }
    }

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
                VegaSectionHeader(title = stringResource(DsR.string.nav_smart), icon = VegaIcons.Sparkles)
                Text(
                    stringResource(DsR.string.smart_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                    SmartConnectProfileType.entries.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                            row.forEach { p ->
                                VegaFilterChip(
                                    label = p.label,
                                    selected = settings.defaultSmartProfile == p,
                                    onClick = { viewModel.selectProfile(p) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val weights = if (settings.defaultSmartProfile == SmartConnectProfileType.CUSTOM) {
                        settings.customWeights
                    } else {
                        settings.defaultSmartProfile.toWeights()
                    }
                    MonoMetricText(
                        "L=%.2f J=%.2f P=%.2f T=%.2f D=%.2f R=%.2f Sec=%.2f".format(
                            weights.wLatency, weights.wJitter, weights.wPacketLoss, weights.wThroughput, weights.wDns, weights.wReliability, weights.wSecurity,
                        ),
                        color = VegaColors.EmeraldGlow,
                        fontSizeSp = 11f,
                    )
                    if (settings.defaultSmartProfile == SmartConnectProfileType.CUSTOM) {
                        Spacer(Modifier.height(8.dp))
                        WeightSlider(stringResource(DsR.string.smart_weight_latency), weights.wLatency) { viewModel.updateWeights(weights.copy(wLatency = it)) }
                        WeightSlider(stringResource(DsR.string.smart_weight_jitter), weights.wJitter) { viewModel.updateWeights(weights.copy(wJitter = it)) }
                        WeightSlider(stringResource(DsR.string.smart_weight_loss), weights.wPacketLoss) { viewModel.updateWeights(weights.copy(wPacketLoss = it)) }
                        WeightSlider(stringResource(DsR.string.smart_weight_throughput), weights.wThroughput) { viewModel.updateWeights(weights.copy(wThroughput = it)) }
                        WeightSlider(stringResource(DsR.string.smart_weight_security), weights.wSecurity) { viewModel.updateWeights(weights.copy(wSecurity = it)) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        VegaPrimaryButton(
                            text = stringResource(DsR.string.smart_run_benchmark),
                            onClick = viewModel::runLiveBenchmark,
                            icon = VegaIcons.Sparkles,
                        )
                        if (progress.isNotEmpty()) {
                            Text(progress, style = MaterialTheme.typography.labelSmall, color = ext.textMuted)
                        } else if (hasRun) {
                            Text(
                                if (results.isEmpty()) stringResource(DsR.string.smart_no_candidates)
                                else stringResource(DsR.string.smart_ranked_count, results.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textMuted,
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    stringResource(DsR.string.smart_priority_order),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(ruleOrder, key = { "rule_${it.name}" }) { rule ->
                ReorderableItem(reorderState, key = "rule_${rule.name}") { isDragging ->
                    TitaniumCard(
                        modifier = Modifier.fillMaxWidth(),
                        elevated = isDragging,
                        accentBorder = if (isDragging) VegaColors.EmeraldGlow else null,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                VegaIcons.GripVertical,
                                contentDescription = null,
                                tint = ext.textMuted,
                                modifier = Modifier
                                    .draggableHandle()
                                    .size(20.dp),
                            )
                            Spacer(Modifier.width(VegaTokens.SpaceSm))
                            Text(rule.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            MonoMetricText("L:${(rule.wLatency * 100).toInt()}%", color = VegaColors.EmeraldGlow, fontSizeSp = 11f)
                        }
                    }
                }
            }

            if (results.isEmpty()) {
                item {
                    VegaEmptyState(
                        icon = VegaIcons.Gauge,
                        title = stringResource(if (hasRun) DsR.string.smart_no_candidates else DsR.string.smart_empty_title),
                        description = stringResource(DsR.string.smart_empty_desc),
                    )
                }
            }
            items(results, key = { it.profile.id }) { cand ->
                val vLabel = stringResource(
                    when (cand.probe.verificationState) {
                        ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED -> DsR.string.verify_tunnel_verified
                        ServerVerificationState.PROTOCOL_VALIDATED -> DsR.string.verify_protocol_validated
                        ServerVerificationState.NETWORK_REACHABLE -> DsR.string.verify_network_reachable
                        ServerVerificationState.UNVERIFIED -> DsR.string.verify_unverified
                    },
                )
                TitaniumCard(modifier = Modifier.fillMaxWidth().animateItem()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cand.profile.name, style = MaterialTheme.typography.titleMedium)
                            Text(cand.reason, style = MaterialTheme.typography.labelSmall, color = ext.textMuted)
                            Spacer(Modifier.height(4.dp))
                            VerificationStateBadge(cand.probe.verificationState, vLabel)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            EngineBadge(cand.profile.engineId)
                            Spacer(Modifier.height(4.dp))
                            MonoMetricText("%.3f".format(cand.score), color = VegaColors.EmeraldGlow, fontSizeSp = 12f)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun WeightSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            MonoMetricText("%.2f".format(value), fontSizeSp = 11f)
        }
        VegaSlider(value = value, onValueChange = onChange, valueRange = 0f..1f)
    }
}
