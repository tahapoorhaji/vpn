package com.vegavpn.android

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.model.AppLanguage
import com.vegavpn.core.model.AuthRequirement
import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.ConnectionHistoryEntry
import com.vegavpn.core.model.CredentialKind
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.SecurityType
import com.vegavpn.core.model.ServerVerificationState
import com.vegavpn.core.model.TransportType
import com.vegavpn.core.vpn.ConnectionOrchestrator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

// === 1. Onboarding Screen ===
@Composable
fun OnboardingScreen(
    onSelectLanguage: (AppLanguage) -> Unit,
    onFinish: () -> Unit,
) {
    val ext = LocalVegaColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Shield, null, tint = VegaColors.EmeraldPulse, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(14.dp))
        Text(stringResource(DsR.string.brand_name), style = MaterialTheme.typography.displayLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(DsR.string.brand_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text("Three Separated Modes", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text("• Device-Wide VPN Tunnel (sing-box, Xray, OpenVPN 3, WG/AmneziaWG, Arman VPN)", style = MaterialTheme.typography.bodyMedium)
            Text("• Per-App Split-Tunnel Routing (Android VpnService allow/deny list)", style = MaterialTheme.typography.bodyMedium)
            Text("• Telegram MTProto (App-Specific Proxy only — never scored as VPN)", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Text("Zero ads · Zero telemetry · Hardware-backed Keystore + Tink + SQLCipher", style = MaterialTheme.typography.labelSmall, color = VegaColors.EmeraldGlow)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppLanguage.entries.forEach { lang ->
                FilterChip(
                    selected = false,
                    onClick = { onSelectLanguage(lang) },
                    label = { Text(lang.nativeName) },
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onFinish,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
        ) {
            Text("Get Started")
        }
    }
}

// === 5. Server Details Screen (with offline ZXing QR export + 3-state verification badge) ===
@HiltViewModel
class ServerDetailsViewModel @Inject constructor(
    private val repos: VegaRepositories,
    private val orchestrator: ConnectionOrchestrator,
) : ViewModel() {
    private val _profile = MutableStateFlow<NormalizedServerProfile?>(null)
    val profile: StateFlow<NormalizedServerProfile?> = _profile.asStateFlow()

    private val _qrBitmap = MutableStateFlow<Bitmap?>(null)
    val qrBitmap: StateFlow<Bitmap?> = _qrBitmap.asStateFlow()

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
        }
    }

    fun connect(serverId: String, requestVpnPermission: (() -> Unit) -> Unit) {
        requestVpnPermission {
            viewModelScope.launch { orchestrator.connectServer(serverId) }
        }
    }
}

@Composable
fun ServerDetailsScreen(
    serverId: String,
    onRequestVpnPermission: (onGranted: () -> Unit) -> Unit,
    viewModel: ServerDetailsViewModel = hiltViewModel(),
) {
    LaunchedEffect(serverId) { viewModel.load(serverId) }
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val qr by viewModel.qrBitmap.collectAsStateWithLifecycle()
    val p = profile ?: run {
        Column(Modifier.fillMaxSize().padding(16.dp)) { Text("Loading server…") }
        return
    }
    var name by remember(p.id) { mutableStateOf(p.name) }
    var dns by remember(p.id) { mutableStateOf(p.customDns.orEmpty()) }
    var mtu by remember(p.id) { mutableStateOf(p.mtu?.toString().orEmpty()) }
    val ext = LocalVegaColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(p.name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            EngineBadge(p.engineId)
        }
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            val vColor = when (p.verificationState) {
                ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED -> VegaColors.EmeraldGlow
                ServerVerificationState.PROTOCOL_VALIDATED -> VegaColors.CyanAccent
                ServerVerificationState.NETWORK_REACHABLE -> VegaColors.AmberCaution
                ServerVerificationState.UNVERIFIED -> ext.textMuted
            }
            Text("Verification: ${p.verificationState.label}", color = vColor, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            LtrIsolated {
                MonoMetricText("${p.host}:${p.port} · ${p.protocol.label} / ${p.transport.label} / ${p.security.label}", fontSizeSp = 12f)
            }
            MonoMetricText(
                "Latency: ${p.lastLatencyMs?.let { "${it}ms" } ?: "N/A"} · Jitter: ${p.lastJitterMs?.let { "${it}ms" } ?: "N/A"} · Loss: ${p.lastLossPercent?.let { "${it}%" } ?: "N/A"}",
                color = ext.textMuted,
                fontSizeSp = 11f,
            )
            p.warnings.forEach { w ->
                Spacer(Modifier.height(4.dp))
                Text("⚠ $w", style = MaterialTheme.typography.labelSmall, color = VegaColors.AmberCaution)
            }
        }
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text("Overrides", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = dns, onValueChange = { dns = it }, label = { Text("Custom DNS (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = mtu, onValueChange = { mtu = it }, label = { Text("MTU (1280-1500)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.saveOverrides(p.id, name, dns, mtu) }) { Text("Save") }
                Button(
                    onClick = { viewModel.connect(p.id, onRequestVpnPermission) },
                    colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
                ) { Text("Connect") }
                OutlinedButton(onClick = { viewModel.generateQr(p.id) }) {
                    Icon(Icons.Rounded.QrCode2, null)
                    Spacer(Modifier.width(4.dp))
                    Text("QR")
                }
            }
        }
        qr?.let { bmp ->
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Image(bitmap = bmp.asImageBitmap(), contentDescription = "Server QR Code", modifier = Modifier.size(220.dp).align(Alignment.CenterHorizontally))
            }
        }
    }
}

// === 9. Arman VPN Login & Account Screen ===
@HiltViewModel
class ArmanAccountViewModel @Inject constructor(
    private val repos: VegaRepositories,
) : ViewModel() {
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val _hasSavedToken = MutableStateFlow(false)
    val hasSavedToken: StateFlow<Boolean> = _hasSavedToken.asStateFlow()

    init {
        viewModelScope.launch {
            _hasSavedToken.value = !repos.resolveCredential(ARMAN_CRED_ID)?.oauthToken.isNullOrBlank()
        }
    }

    fun saveMozillaSessionToken(token: String) {
        if (token.isBlank()) return
        viewModelScope.launch {
            repos.saveCredential(
                id = ARMAN_CRED_ID,
                label = "Arman VPN (Mozilla Account)",
                kind = CredentialKind.MOZILLA_OAUTH_TOKEN,
                engineHint = EngineId.ARMAN_VPN,
                credentials = ResolvedCredentials(oauthToken = token.trim()),
            )
            // Ensure an Arman VPN profile exists linking strictly to this Vault token
            val profile = NormalizedServerProfile(
                id = ARMAN_PROFILE_ID,
                canonicalHash = "arman-fastly-default-profile",
                name = "Arman VPN (Mozilla Fastly)",
                engineId = EngineId.ARMAN_VPN,
                protocol = ProtocolType.ARMAN_FASTLY,
                transport = TransportType.QUIC,
                security = SecurityType.TLS,
                host = "mozilla-fastly-gateway",
                port = 443,
                credentialProfileId = ARMAN_CRED_ID,
                authRequirement = AuthRequirement.REQUIRED_MOZILLA_ACCOUNT,
                capabilityFlags = setOf(CapabilityFlag.FULL_TCP, CapabilityFlag.TLS_ENCRYPTED, CapabilityFlag.RESTRICTED_PORTS, CapabilityFlag.ACCOUNT_BASED),
                tags = listOf("arman", "restricted-ports"),
                hasInlineSecrets = false,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            repos.saveServer(profile, "arman-managed://mozilla-fastly")
            _hasSavedToken.value = true
            _status.value = "Session token sealed in Android Keystore + Tink Vault. Ready for Arman core."
        }
    }

    fun clearToken() {
        viewModelScope.launch {
            repos.deleteCredential(ARMAN_CRED_ID)
            _hasSavedToken.value = false
            _status.value = "Mozilla Account token cleared from Vault."
        }
    }

    companion object {
        const val ARMAN_CRED_ID = "arman-mozilla-oauth-v1"
        const val ARMAN_PROFILE_ID = "arman-default-node"
    }
}

@Composable
fun ArmanAccountScreen(viewModel: ArmanAccountViewModel = hiltViewModel()) {
    val hasToken by viewModel.hasSavedToken.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    var tokenInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AccountCircle, null, tint = VegaColors.EmeraldPulse, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(8.dp))
            Text("Arman VPN Account", style = MaterialTheme.typography.headlineMedium)
        }
        TitaniumCard(modifier = Modifier.fillMaxWidth(), accentBorder = VegaColors.AmberCaution.copy(alpha = 0.55f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Warning, null, tint = VegaColors.AmberCaution)
                Spacer(Modifier.width(8.dp))
                Text("Service Distinction", style = MaterialTheme.typography.titleMedium, color = VegaColors.AmberCaution)
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(DsR.string.arman_disclaimer), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            MonoMetricText("TCP: 80, 443, 8080, 8443 | UDP: 80, 443, 3478, 8080, 8443, 49152-65534", color = VegaColors.AmberCaution, fontSizeSp = 11f)
            Text("Automatically excluded from Smart Connect Gaming profile.", style = MaterialTheme.typography.labelSmall, color = LocalVegaColors.current.textMuted)
        }
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (hasToken) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    null,
                    tint = if (hasToken) VegaColors.EmeraldPulse else VegaColors.AmberCaution,
                )
                Spacer(Modifier.width(8.dp))
                Text(if (hasToken) "Mozilla session token stored in Vault" else "Not signed in (no token saved)")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = tokenInput,
                onValueChange = { tokenInput = it },
                label = { Text("Mozilla Account OAuth / Session Token") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.saveMozillaSessionToken(tokenInput); tokenInput = "" },
                    enabled = tokenInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
                ) { Text("Seal Token in Vault") }
                if (hasToken) {
                    OutlinedButton(onClick = viewModel::clearToken) { Text("Sign Out") }
                }
            }
            status?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = VegaColors.EmeraldGlow)
            }
        }
    }
}

// === 11. Connection History Screen ===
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
                Text("Connection History", style = MaterialTheme.typography.headlineMedium)
                TextButton(onClick = viewModel::clearAll) {
                    Icon(Icons.Rounded.DeleteOutline, null)
                    Text(" Clear")
                }
            }
        }
        if (itemsList.isEmpty()) {
            item {
                TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                    Text("No sessions recorded yet.", color = ext.textMuted)
                }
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

// === 15. About & Open Source Licenses Screen (AboutLibraries automated) ===
@Composable
fun AboutLicensesScreen() {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(10.dp))
        Text("About & Open Source Licenses", style = MaterialTheme.typography.headlineMedium)
        Text(
            "VEGA VPN v1.0.0 · Zero Ads · Zero Telemetry · Local-First Encrypted Storage",
            style = MaterialTheme.typography.labelMedium,
            color = VegaColors.EmeraldGlow,
        )
        Spacer(Modifier.height(8.dp))
        LibrariesContainer(modifier = Modifier.fillMaxSize())
    }
}
