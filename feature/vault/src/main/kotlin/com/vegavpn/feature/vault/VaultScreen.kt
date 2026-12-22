package com.vegavpn.feature.vault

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.composables.core.rememberDialogState
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaDialog
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.model.CredentialKind
import com.vegavpn.core.model.CredentialProfileMeta
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ResolvedCredentials
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class VaultViewModel @Inject constructor(
    private val repos: VegaRepositories,
) : ViewModel() {
    val credentials: StateFlow<ImmutableList<CredentialProfileMeta>> = repos.observeCredentials()
        .map { it.toImmutableList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    fun addUserPass(label: String, username: String, password: String) {
        if (label.isBlank() || username.isBlank()) return
        viewModelScope.launch {
            repos.saveCredential(
                id = UUID.randomUUID().toString(),
                label = label.trim(),
                kind = CredentialKind.USERNAME_PASSWORD,
                engineHint = EngineId.OPENVPN3,
                credentials = ResolvedCredentials(username = username.trim(), password = password),
            )
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { repos.deleteCredential(id) }
    }
}

@Composable
fun VaultScreen(viewModel: VaultViewModel = hiltViewModel()) {
    val creds by viewModel.credentials.collectAsStateWithLifecycle()
    var label by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<CredentialProfileMeta?>(null) }
    val deleteDialogState = rememberDialogState(initiallyVisible = false)
    val ext = LocalVegaColors.current

    pendingDelete?.let { target ->
        VegaDialog(
            state = deleteDialogState,
            title = stringResource(DsR.string.vault_delete_title),
            onDismiss = {
                deleteDialogState.visible = false
                pendingDelete = null
            },
        ) {
            Text(
                stringResource(DsR.string.vault_delete_desc, target.label, target.assignedServerCount),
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
                VegaPrimaryButton(
                    text = stringResource(DsR.string.action_delete),
                    icon = VegaIcons.Trash,
                    onClick = {
                        viewModel.delete(target.id)
                        deleteDialogState.visible = false
                        pendingDelete = null
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = VegaTokens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(VegaIcons.Key, null, tint = VegaColors.EmeraldPulse, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(DsR.string.vault_title), style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(DsR.string.vault_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(VegaTokens.SpaceSm))
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(VegaIcons.Fingerprint, null, tint = VegaColors.EmeraldGlow, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(DsR.string.vault_biometric_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = VegaColors.EmeraldGlow,
                    )
                }
                Spacer(Modifier.height(VegaTokens.SpaceSm))
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(DsR.string.vault_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(DsR.string.vault_user_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(DsR.string.vault_pass_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                VegaPrimaryButton(
                    text = stringResource(DsR.string.vault_seal),
                    icon = VegaIcons.Lock,
                    enabled = label.isNotBlank() && username.isNotBlank(),
                    onClick = {
                        viewModel.addUserPass(label, username, password)
                        label = ""
                        username = ""
                        password = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (creds.isEmpty()) {
            item {
                VegaEmptyState(
                    icon = VegaIcons.Key,
                    title = stringResource(DsR.string.vault_empty_title),
                    description = stringResource(DsR.string.vault_empty_desc),
                )
            }
        }
        items(creds, key = { it.id }) { meta ->
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(meta.label, style = MaterialTheme.typography.titleMedium)
                        MonoMetricText(
                            stringResource(
                                DsR.string.vault_meta_line,
                                meta.kind.name,
                                meta.usernameHint ?: "—",
                                meta.assignedServerCount,
                            ),
                            color = ext.textMuted,
                            fontSizeSp = 11f,
                        )
                    }
                    IconButton(
                        onClick = {
                            pendingDelete = meta
                            deleteDialogState.visible = true
                        },
                    ) {
                        Icon(VegaIcons.Trash, contentDescription = stringResource(DsR.string.action_delete), tint = ext.textMuted)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
