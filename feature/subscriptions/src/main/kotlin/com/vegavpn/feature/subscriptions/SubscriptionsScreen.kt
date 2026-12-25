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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.composeunstyled.rememberDialogState
import com.dokar.sonner.ToastType
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaDangerButton
import com.vegavpn.core.designsystem.VegaDialog
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaIconButton
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaProgressBar
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaSwitch
import com.vegavpn.core.designsystem.VegaTextField
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.designsystem.vegaFadingEdges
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
import java.util.Locale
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
    val toaster = LocalVegaToaster.current
    val subs by viewModel.subscriptions.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val savedMsg = stringResource(DsR.string.details_saved)
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var wifiOnly by remember { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<SubscriptionModel?>(null) }
    val deleteDialogState = rememberDialogState(initiallyVisible = false)
    val ext = LocalVegaColors.current

    pendingDelete?.let { target ->
        VegaDialog(
            state = deleteDialogState,
            title = stringResource(DsR.string.sub_delete_title),
            onDismiss = {
                deleteDialogState.visible = false
                pendingDelete = null
            },
        ) {
            Text(
                stringResource(DsR.string.sub_delete_desc, target.name),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(VegaTokens.SpaceSm))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VegaSecondaryButton(
                    text = stringResource(DsR.string.action_cancel),
                    onClick = {
                        deleteDialogState.visible = false
                        pendingDelete = null
                    },
                    modifier = Modifier.weight(1f),
                )
                VegaDangerButton(
                    text = stringResource(DsR.string.action_delete),
                    icon = VegaIcons.Trash,
                    onClick = {
                        viewModel.delete(context, target.id)
                        deleteDialogState.visible = false
                        pendingDelete = null
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    VegaScreenScaffold {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .vegaFadingEdges(listState)
            .padding(horizontal = VegaTokens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            VegaSectionHeader(title = stringResource(DsR.string.sub_title), icon = VegaIcons.CloudSync)
            Spacer(Modifier.height(VegaTokens.SpaceSm))
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                VegaTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(DsR.string.sub_name_hint),
                    singleLine = true,
                )
                Spacer(Modifier.height(6.dp))
                LtrIsolated {
                    VegaTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = stringResource(DsR.string.sub_url_hint),
                        singleLine = true,
                        monospace = true,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(DsR.string.sub_wifi_only),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    VegaSwitch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                }
                Spacer(Modifier.height(10.dp))
                VegaPrimaryButton(
                    text = stringResource(DsR.string.sub_add_sync),
                    icon = VegaIcons.Plus,
                    enabled = url.trim().startsWith("http", ignoreCase = true),
                    onClick = {
                        viewModel.add(context, name, url.trim(), wifiOnly)
                        name = ""
                        url = ""
                        toaster?.showVegaToast(savedMsg, ToastType.Success)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (subs.isEmpty()) {
            item {
                VegaEmptyState(
                    icon = VegaIcons.CloudSync,
                    title = stringResource(DsR.string.sub_empty_title),
                    description = stringResource(DsR.string.sub_empty_desc),
                )
            }
        }
        items(subs, key = { it.id }) { sub ->
            TitaniumCard(modifier = Modifier.fillMaxWidth().animateItem()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sub.name, style = MaterialTheme.typography.titleMedium)
                        LtrIsolated {
                            Text(sub.maskedUrl, style = MaterialTheme.typography.labelSmall, color = ext.textMuted)
                        }
                    }
                    VegaIconButton(
                        icon = VegaIcons.Refresh,
                        contentDescription = stringResource(DsR.string.action_refresh),
                        tint = VegaColors.EmeraldGlow,
                        onClick = { viewModel.refresh(sub.id) },
                    )
                    VegaIconButton(
                        icon = VegaIcons.Trash,
                        contentDescription = stringResource(DsR.string.action_delete),
                        tint = ext.textMuted,
                        onClick = {
                            pendingDelete = sub
                            deleteDialogState.visible = true
                        },
                    )
                }
                MonoMetricText(
                    stringResource(
                        DsR.string.sub_status_line,
                        sub.serverCount,
                        sub.lastHttpStatus?.toString() ?: "—",
                        sub.lastLatencyMs?.toString() ?: "—",
                    ),
                    color = if (sub.lastError != null) VegaColors.CrimsonAlert else VegaColors.EmeraldGlow,
                    fontSizeSp = 11f,
                )
                sub.lastError?.let {
                    Spacer(Modifier.height(6.dp))
                    VegaStateBanner(message = it, isError = true)
                }
                val total = sub.totalQuotaBytes
                if (total != null && total > 0L) {
                    val used = (sub.uploadBytes ?: 0L) + (sub.downloadBytes ?: 0L)
                    val frac = (used.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    Spacer(Modifier.height(6.dp))
                    VegaProgressBar(progress = frac)
                    Spacer(Modifier.height(4.dp))
                    MonoMetricText(
                        stringResource(
                            DsR.string.sub_quota_line,
                            String.format(Locale.US, "%.2f", used / 1_073_741_824.0),
                            String.format(Locale.US, "%.2f", total / 1_073_741_824.0),
                        ),
                        color = ext.textMuted,
                        fontSizeSp = 11f,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    }
}
