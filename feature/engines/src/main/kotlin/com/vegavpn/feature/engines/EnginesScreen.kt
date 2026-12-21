package com.vegavpn.feature.engines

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.model.EngineId
import com.vegavpn.engine.api.VpnEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import javax.inject.Inject

@Immutable
data class EngineCardInfo(
    val id: EngineId,
    val displayName: String,
    val version: String,
    val license: String,
    val modeLabel: String,
    val usesTunBridge: Boolean,
    val protocols: String,
    val repoUrl: String,
)

@HiltViewModel
class EnginesViewModel @Inject constructor(
    engines: Map<EngineId, @JvmSuppressWildcards VpnEngine>,
) : ViewModel() {
    val engineCards: ImmutableList<EngineCardInfo> = EngineId.entries.mapNotNull { eid ->
        val eng = engines[eid] ?: return@mapNotNull null
        EngineCardInfo(
            id = eid,
            displayName = eng.displayName,
            version = eng.engineVersion,
            license = eid.licenseSpdx,
            modeLabel = if (eid.isDeviceWideVpn) "Device-Wide VPN" else "App-Specific Proxy (Telegram)",
            usesTunBridge = eng.capabilities.usesTunBridge,
            protocols = eng.capabilities.supportedProtocols.joinToString(" · "),
            repoUrl = eid.upstreamRepo,
        )
    }.toImmutableList()
}

@Composable
fun EnginesScreen(viewModel: EnginesViewModel = hiltViewModel()) {
    val ext = LocalVegaColors.current
    val cards = remember(viewModel) { viewModel.engineCards }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("Engine Library", style = MaterialTheme.typography.headlineMedium)
            Text(
                "All engines share the single VegaVpnService TUN owner. Umbrella license: GPL-3.0-or-later.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
        items(cards, key = { it.id }) { card ->
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(card.displayName, style = MaterialTheme.typography.titleMedium)
                    EngineBadge(card.id)
                }
                Spacer(Modifier.height(4.dp))
                MonoMetricText("v${card.version} · ${card.license}", color = ext.textMuted, fontSizeSp = 11f)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${card.modeLabel}${if (card.usesTunBridge) " · via hev-socks5-tunnel" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    color = VegaColors.EmeraldGlow,
                )
                Spacer(Modifier.height(4.dp))
                Text(card.protocols, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LtrIsolated {
                    Text(card.repoUrl, style = MaterialTheme.typography.labelSmall, color = ext.textMuted)
                }
                if (card.id == EngineId.ARMAN_VPN) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(DsR.string.arman_disclaimer),
                        style = MaterialTheme.typography.labelSmall,
                        color = VegaColors.AmberCaution,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
