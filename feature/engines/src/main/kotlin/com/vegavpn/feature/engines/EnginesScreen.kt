package com.vegavpn.feature.engines

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Icon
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
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTokens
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
    val isDeviceWideVpn: Boolean,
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
            isDeviceWideVpn = eid.isDeviceWideVpn,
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
            .padding(horizontal = VegaTokens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(VegaIcons.Cpu, null, tint = VegaColors.EmeraldPulse, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(DsR.string.engines_title), style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(DsR.string.engines_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(VegaTokens.SpaceSm))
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
                val modeText = stringResource(if (card.isDeviceWideVpn) DsR.string.engines_mode_vpn else DsR.string.engines_mode_app)
                val bridgeText = if (card.usesTunBridge) " · ${stringResource(DsR.string.engines_via_bridge)}" else ""
                Text(
                    "$modeText$bridgeText",
                    style = MaterialTheme.typography.labelMedium,
                    color = VegaColors.EmeraldGlow,
                )
                Spacer(Modifier.height(4.dp))
                LtrIsolated {
                    Text(card.protocols, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(card.repoUrl, style = MaterialTheme.typography.labelSmall, color = ext.textMuted)
                }
                if (card.id == EngineId.ARMAN_VPN) {
                    Spacer(Modifier.height(8.dp))
                    VegaStateBanner(
                        message = stringResource(DsR.string.arman_disclaimer),
                        isError = false,
                        isWarning = true,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
