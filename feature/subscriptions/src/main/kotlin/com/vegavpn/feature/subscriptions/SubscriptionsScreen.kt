package com.vegavpn.feature.subscriptions

import android.content.Context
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.model.SubscriptionModel
import com.vegavpn.core.parser.ImportAndSubscriptionManager
import com.vegavpn.core.parser.SubscriptionScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    private val repos: VegaRepositories,
    private val manager: ImportAndSubscriptionManager,
) : ViewModel() {
    val subscriptions: StateFlow<ImmutableList<SubscriptionModel>> = repos.observeSubscriptions()
        .map { it.toImmutableList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    fun add(context: Context, name: String, url: String, wifiOnly: Boolean) {
        viewModelScope.launch {
            val (sub, _) = manager.addAndRefreshSubscription(name, url, refreshIntervalHours = 6, wifiOnly = wifiOnly)
            SubscriptionScheduler.schedulePeriodic(context, sub.id, sub.refreshIntervalHours, sub.wifiOnly)
        }
    }

    fun refresh(id: String) {
        viewModelScope.launch { manager.refreshSubscription(id) }
    }

    fun delete(context: Context, id: String) {
        viewModelScope.launch {
            SubscriptionScheduler.cancel(context, id)
            repos.deleteSubscription(id, deleteServers = true)
        }
    }
}

@Composable
fun SubscriptionsScreen(viewModel: SubscriptionsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val subs by viewModel.subscriptions.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var wifiOnly by remember { mutableStateOf(true) }
    val ext = LocalVegaColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("Subscriptions", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Subscription URL (encrypted at rest)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Wi-Fi only auto-refresh (6h)")
                    Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (url.startsWith("http")) {
                            viewModel.add(context, name, url, wifiOnly)
                            name = ""; url = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
                ) {
                    Text("Add & Sync")
                }
            }
        }
        items(subs, key = { it.id }) { sub ->
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sub.name, style = MaterialTheme.typography.titleMedium)
                        LtrIsolated {
                            Text(sub.maskedUrl, style = MaterialTheme.typography.labelSmall, color = ext.textMuted)
                        }
                    }
                    IconButton(onClick = { viewModel.refresh(sub.id) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = VegaColors.EmeraldGlow)
                    }
                    IconButton(onClick = { viewModel.delete(context, sub.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete")
                    }
                }
                MonoMetricText(
                    "${sub.serverCount} nodes · HTTP ${sub.lastHttpStatus ?: "—"} · ${sub.lastLatencyMs ?: "—"}ms",
                    color = if (sub.lastError != null) VegaColors.CrimsonAlert else VegaColors.EmeraldGlow,
                    fontSizeSp = 11f,
                )
                sub.lastError?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = VegaColors.CrimsonAlert)
                }
                val total = sub.totalQuotaBytes
                if (total != null && total > 0L) {
                    val used = (sub.uploadBytes ?: 0L) + (sub.downloadBytes ?: 0L)
                    val frac = (used.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth(), color = VegaColors.EmeraldPulse)
                    MonoMetricText(
                        "Quota: %.2f / %.2f GB".format(used / 1_073_741_824.0, total / 1_073_741_824.0),
                        color = ext.textMuted,
                        fontSizeSp = 11f,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
