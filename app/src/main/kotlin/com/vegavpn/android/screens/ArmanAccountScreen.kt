package com.vegavpn.android.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dokar.sonner.ToastType
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTextField
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.model.AuthRequirement
import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.CredentialKind
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.SecurityType
import com.vegavpn.core.model.TransportType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ArmanAccountViewModel @Inject constructor(
    private val repos: VegaRepositories,
) : ViewModel() {
    private val _statusEvent = MutableStateFlow<Boolean?>(null) // true = saved, false = cleared
    val statusEvent: StateFlow<Boolean?> = _statusEvent.asStateFlow()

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
            _statusEvent.value = true
        }
    }

    fun clearToken() {
        viewModelScope.launch {
            repos.deleteCredential(ARMAN_CRED_ID)
            _hasSavedToken.value = false
            _statusEvent.value = false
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
    val statusEvent by viewModel.statusEvent.collectAsStateWithLifecycle()
    var tokenInput by remember { mutableStateOf("") }
    val toaster = LocalVegaToaster.current
    val savedMsg = stringResource(DsR.string.arman_saved_msg)
    val clearedMsg = stringResource(DsR.string.arman_cleared_msg)

    VegaScreenScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(VegaTokens.SpaceLg),
            verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceMd),
        ) {
            VegaSectionHeader(title = stringResource(DsR.string.arman_title), icon = VegaIcons.User)
            TitaniumCard(modifier = Modifier.fillMaxWidth(), accentBorder = VegaColors.AmberCaution.copy(alpha = 0.55f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(VegaIcons.AlertTriangle, null, tint = VegaColors.AmberCaution, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(DsR.string.arman_distinction_title), style = MaterialTheme.typography.titleMedium, color = VegaColors.AmberCaution)
                }
                Spacer(Modifier.height(6.dp))
                Text(stringResource(DsR.string.arman_disclaimer), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                MonoMetricText(stringResource(DsR.string.arman_ports_note), color = VegaColors.AmberCaution, fontSizeSp = 11f)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(DsR.string.arman_gaming_excluded), style = MaterialTheme.typography.labelSmall, color = LocalVegaColors.current.textMuted)
            }
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (hasToken) VegaIcons.CheckCircle else VegaIcons.AlertTriangle,
                        null,
                        tint = if (hasToken) VegaColors.EmeraldPulse else VegaColors.AmberCaution,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (hasToken) DsR.string.arman_signed_in else DsR.string.arman_signed_out))
                }
                Spacer(Modifier.height(10.dp))
                VegaTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = stringResource(DsR.string.arman_token_label),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VegaPrimaryButton(
                        text = stringResource(DsR.string.arman_seal_token),
                        onClick = {
                            viewModel.saveMozillaSessionToken(tokenInput)
                            tokenInput = ""
                            toaster?.showVegaToast(savedMsg, ToastType.Success)
                        },
                        enabled = tokenInput.isNotBlank(),
                        icon = VegaIcons.Key,
                    )
                    if (hasToken) {
                        VegaSecondaryButton(
                            text = stringResource(DsR.string.arman_sign_out),
                            onClick = {
                                viewModel.clearToken()
                                toaster?.showVegaToast(clearedMsg, ToastType.Normal)
                            },
                        )
                    }
                }
                statusEvent?.let { saved ->
                    Spacer(Modifier.height(10.dp))
                    VegaStateBanner(
                        message = if (saved) savedMsg else clearedMsg,
                        isError = false,
                    )
                }
            }
        }
    }
}
