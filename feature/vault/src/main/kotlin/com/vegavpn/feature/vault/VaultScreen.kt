package com.vegavpn.feature.vault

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
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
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
                label = label,
                kind = CredentialKind.USERNAME_PASSWORD,
                engineHint = EngineId.OPENVPN3,
                credentials = ResolvedCredentials(username = username, password = password),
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
    val ext = LocalVegaColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("Credential Vault", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Encrypted with Android Keystore + Google Tink AES256_GCM. Credentials are strictly opt-in and never reused across unrelated servers automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Profile Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username / Account") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password / Passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.addUserPass(label, username, password)
                        label = ""; username = ""; password = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
                ) {
                    Icon(Icons.Rounded.Key, null)
                    Text(" Seal into Vault")
                }
            }
        }
        items(creds, key = { it.id }) { meta ->
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(meta.label, style = MaterialTheme.typography.titleMedium)
                        MonoMetricText("${meta.kind.name} · user=${meta.usernameHint ?: "—"} · ${meta.assignedServerCount} linked", color = ext.textMuted, fontSizeSp = 11f)
                    }
                    IconButton(onClick = { viewModel.delete(meta.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete credential")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
