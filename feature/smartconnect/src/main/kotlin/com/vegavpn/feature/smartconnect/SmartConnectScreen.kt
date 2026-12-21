package com.vegavpn.feature.smartconnect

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.vegavpn.core.model.CustomSmartProfileFilter
import com.vegavpn.core.model.RankedCandidate
import com.vegavpn.core.model.ScoringWeights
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

    fun selectProfile(p: SmartConnectProfileType) {
        viewModelScope.launch { settingsRepo.update { it.copy(defaultSmartProfile = p) } }
    }

    fun updateWeights(weights: ScoringWeights) {
        viewModelScope.launch { settingsRepo.update { it.copy(customWeights = weights) } }
    }

    fun runLiveBenchmark() {
        viewModelScope.launch {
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
            _progress.value = if (ranked.isEmpty()) "No reachable candidates" else "Ranked ${ranked.size} servers"
        }
    }
}

@Composable
fun SmartConnectScreen(viewModel: SmartConnectViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val ext = LocalVegaColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text(stringResource(DsR.string.nav_smart), style = MaterialTheme.typography.headlineMedium)
            Text(
                "7-stage protocol-aware ranking with 60s dwell & 20% hysteresis anti-flap.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                val rows = SmartConnectProfileType.entries.chunked(4)
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { p ->
                            FilterChip(
                                selected = settings.defaultSmartProfile == p,
                                onClick = { viewModel.selectProfile(p) },
                                label = { Text(p.label, maxLines = 1) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                val weights = if (settings.defaultSmartProfile == SmartConnectProfileType.CUSTOM) settings.customWeights else settings.defaultSmartProfile.toWeights()
                MonoMetricText(
                    "L=%.2f J=%.2f P=%.2f T=%.2f D=%.2f R=%.2f Sec=%.2f".format(
                        weights.wLatency, weights.wJitter, weights.wPacketLoss, weights.wThroughput, weights.wDns, weights.wReliability, weights.wSecurity,
                    ),
                    color = VegaColors.EmeraldGlow,
                    fontSizeSp = 11f,
                )
                if (settings.defaultSmartProfile == SmartConnectProfileType.CUSTOM) {
                    Spacer(Modifier.height(8.dp))
                    WeightSlider("Latency", weights.wLatency) { viewModel.updateWeights(weights.copy(wLatency = it)) }
                    WeightSlider("Jitter", weights.wJitter) { viewModel.updateWeights(weights.copy(wJitter = it)) }
                    WeightSlider("Packet Loss", weights.wPacketLoss) { viewModel.updateWeights(weights.copy(wPacketLoss = it)) }
                    WeightSlider("Throughput", weights.wThroughput) { viewModel.updateWeights(weights.copy(wThroughput = it)) }
                    WeightSlider("Security", weights.wSecurity) { viewModel.updateWeights(weights.copy(wSecurity = it)) }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = viewModel::runLiveBenchmark,
                        colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
                    ) {
                        Text("Run Live Benchmark")
                    }
                    if (progress.isNotEmpty()) {
                        Text(progress, style = MaterialTheme.typography.labelSmall, color = ext.textMuted)
                    }
                }
            }
        }
        items(results, key = { it.profile.id }) { cand ->
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cand.profile.name, style = MaterialTheme.typography.titleMedium)
                        Text(cand.reason, style = MaterialTheme.typography.labelSmall, color = ext.textMuted)
                    }
                    EngineBadge(cand.profile.engineId)
                    MonoMetricText("  %.3f".format(cand.score), color = VegaColors.EmeraldGlow, fontSizeSp = 12f)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun WeightSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            MonoMetricText("%.2f".format(value), fontSizeSp = 11f)
        }
        Slider(value = value, onValueChange = onChange, valueRange = 0f..1f)
    }
}
