package com.vegavpn.android.screens

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dokar.sonner.ToastType
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaFilterChip
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaSkeletonCard
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTextField
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.VerificationStateBadge
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.model.EngineOverrideMode
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.ServerVerificationState
import com.vegavpn.core.vpn.ConnectionOrchestrator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class ServerDetailsViewModel @Inject constructor(
    private val repos: VegaRepositories,
    private val orchestrator: ConnectionOrchestrator,
) : ViewModel() {
    private val _profile = MutableStateFlow<NormalizedServerProfile?>(null)
    val profile: StateFlow<NormalizedServerProfile?> = _profile.asStateFlow()

    private val _qrBitmap = MutableStateFlow<Bitmap?>(null)
    val qrBitmap: StateFlow<Bitmap?> = _qrBitmap.asStateFlow()

    private val _savedFlag = MutableStateFlow(false)
    val savedFlag: StateFlow<Boolean> = _savedFlag.asStateFlow()

    private val _benchmarkingCore = MutableStateFlow(false)
    val benchmarkingCore: StateFlow<Boolean> = _benchmarkingCore.asStateFlow()

    fun load(serverId: String) {
        viewModelScope.launch {
            _profile.value = repos.getServer(serverId)
        }
    }

    fun generateQr(serverId: String) {
        viewModelScope.launch {
            val raw = repos.getServerRawConfig(serverId) ?: return@launch
            if (raw.length > 2000) return@launch
            val bmp = withContext(Dispatchers.Default) {
                runCatching {
                    val matrix = MultiFormatWriter().encode(raw, BarcodeFormat.QR_CODE, 512, 512)
                    val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                    for (x in 0 until 512) {
                        for (y in 0 until 512) {
                            out.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                        }
                    }
                    out
                }.getOrNull()
            }
            _qrBitmap.value = bmp
        }
    }

    fun saveOverrides(serverId: String, name: String, dns: String, mtuText: String) {
        viewModelScope.launch {
            if (name.isNotBlank()) repos.renameServer(serverId, name)
            repos.updateServerOverrides(serverId, dns, mtuText.toIntOrNull()?.coerceIn(1280, 1500))
            _profile.value = repos.getServer(serverId)
            _savedFlag.value = true
        }
    }

    fun setEngineOverride(serverId: String, mode: EngineOverrideMode) {
        viewModelScope.launch {
            repos.updatePreferredEngineOverride(serverId, mode)
            _profile.value = repos.getServer(serverId)
        }
    }

    fun autoPickFastestCore(serverId: String, onDone: (Result<EngineOverrideMode>) -> Unit) {
        viewModelScope.launch {
            _benchmarkingCore.value = true
            val res = orchestrator.benchmarkBestCore(serverId)
            _profile.value = repos.getServer(serverId)
            _benchmarkingCore.value = false
            onDone(res)
        }
    }

    fun connect(serverId: String, requestVpnPermission: (() -> Unit) -> Unit) {
        requestVpnPermission {
            viewModelScope.launch { orchestrator.connectServer(serverId) }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ServerDetailsScreen(
    serverId: String,
    onRequestVpnPermission: (onGranted: () -> Unit) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: ServerDetailsViewModel = hiltViewModel(),
) {
    LaunchedEffect(serverId) { viewModel.load(serverId) }
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val qr by viewModel.qrBitmap.collectAsStateWithLifecycle()
    val saved by viewModel.savedFlag.collectAsStateWithLifecycle()
    val benchmarkingCore by viewModel.benchmarkingCore.collectAsStateWithLifecycle()
    val toaster = LocalVegaToaster.current
    val savedToast = stringResource(DsR.string.details_saved)
    val corePickedFmt = stringResource(DsR.string.details_core_picked)
    val coreFailedMsg = stringResource(DsR.string.details_core_failed)

    val p = profile ?: run {
        VegaScreenScaffold {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(VegaTokens.SpaceLg),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(DsR.string.details_loading), style = MaterialTheme.typography.titleMedium)
                VegaSkeletonCard(height = 110.dp)
                VegaSkeletonCard(height = 200.dp)
            }
        }
        return
    }

    var name by remember(p.id) { mutableStateOf(p.name) }
    var dns by remember(p.id) { mutableStateOf(p.customDns.orEmpty()) }
    var mtu by remember(p.id) { mutableStateOf(p.mtu?.toString().orEmpty()) }
    val ext = LocalVegaColors.current
    val naText = stringResource(DsR.string.metric_na)
    val verifyLabel = stringResource(
        when (p.verificationState) {
            ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED -> DsR.string.verify_tunnel_verified
            ServerVerificationState.PROTOCOL_VALIDATED -> DsR.string.verify_protocol_validated
            ServerVerificationState.NETWORK_REACHABLE -> DsR.string.verify_network_reachable
            ServerVerificationState.UNVERIFIED -> DsR.string.verify_unverified
        },
    )

    val cardModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier
                .fillMaxWidth()
                .sharedElement(
                    rememberSharedContentState(key = "server-card-${p.id}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                )
        }
    } else {
        Modifier.fillMaxWidth()
    }

    VegaScreenScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(VegaTokens.SpaceLg),
            verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceMd),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                EngineBadge(p.engineId)
            }

            TitaniumCard(modifier = cardModifier, elevated = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(VegaTokens.SpaceSm), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(DsR.string.details_verification, verifyLabel), style = MaterialTheme.typography.titleMedium)
                    VerificationStateBadge(p.verificationState, verifyLabel)
                }
                Spacer(Modifier.height(6.dp))
                LtrIsolated {
                    MonoMetricText("${p.host}:${p.port} · ${p.protocol.label} / ${p.transport.label} / ${p.security.label}", fontSizeSp = 12f)
                }
                Spacer(Modifier.height(4.dp))
                val latStr = p.lastLatencyMs?.let { "$it ms" } ?: naText
                val jitStr = p.lastJitterMs?.let { "$it ms" } ?: naText
                val lossStr = p.lastLossPercent?.let { "$it%" } ?: naText
                Text(
                    stringResource(DsR.string.details_metrics_line, latStr, jitStr, lossStr),
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMuted,
                )
                p.warnings.forEach { w ->
                    Spacer(Modifier.height(6.dp))
                    VegaStateBanner(message = w, isError = false, isWarning = true)
                }
            }

            if (saved) {
                VegaStateBanner(message = savedToast, isError = false)
            }

            // Dual-compatible core override & sequential benchmark (VLESS)
            if (p.protocol == ProtocolType.VLESS) {
                TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(DsR.string.details_engine_override), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EngineOverrideMode.entries.forEach { mode ->
                            VegaFilterChip(
                                label = mode.label,
                                selected = p.preferredEngineOverride == mode,
                                onClick = { viewModel.setEngineOverride(p.id, mode) },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    VegaSecondaryButton(
                        text = stringResource(if (benchmarkingCore) DsR.string.details_picking_core else DsR.string.details_pick_fastest_core),
                        icon = VegaIcons.Gauge,
                        enabled = !benchmarkingCore,
                        onClick = {
                            viewModel.autoPickFastestCore(p.id) { res ->
                                res.onSuccess { winner ->
                                    toaster?.showVegaToast(corePickedFmt.format(winner.label), ToastType.Success)
                                }.onFailure {
                                    toaster?.showVegaToast(coreFailedMsg, ToastType.Warning)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(DsR.string.details_overrides), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                VegaTextField(value = name, onValueChange = { name = it }, label = stringResource(DsR.string.details_display_name), singleLine = true)
                Spacer(Modifier.height(8.dp))
                LtrIsolated {
                    VegaTextField(value = dns, onValueChange = { dns = it }, label = stringResource(DsR.string.details_custom_dns), singleLine = true, monospace = true)
                }
                Spacer(Modifier.height(8.dp))
                LtrIsolated {
                    VegaTextField(value = mtu, onValueChange = { mtu = it }, label = stringResource(DsR.string.details_mtu), singleLine = true, monospace = true)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    VegaPrimaryButton(
                        text = stringResource(DsR.string.action_connect),
                        onClick = { viewModel.connect(p.id, onRequestVpnPermission) },
                        icon = VegaIcons.Play,
                        modifier = Modifier.weight(1f),
                    )
                    VegaSecondaryButton(
                        text = stringResource(DsR.string.action_save),
                        onClick = {
                            viewModel.saveOverrides(p.id, name, dns, mtu)
                            toaster?.showVegaToast(savedToast, ToastType.Success)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                VegaSecondaryButton(
                    text = stringResource(DsR.string.details_qr),
                    onClick = { viewModel.generateQr(p.id) },
                    icon = VegaIcons.QrCode,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            qr?.let { bmp ->
                TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(DsR.string.details_qr_desc),
                        modifier = Modifier
                            .size(220.dp)
                            .align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
    }
}
