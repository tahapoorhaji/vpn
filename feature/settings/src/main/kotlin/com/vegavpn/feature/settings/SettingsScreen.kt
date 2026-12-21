package com.vegavpn.feature.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.crypto.VegaBackupCrypto
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.model.AppLanguage
import com.vegavpn.core.model.SplitTunnelMode
import com.vegavpn.core.model.ThemeMode
import com.vegavpn.core.model.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val repos: VegaRepositories,
) : ViewModel() {
    val settings: StateFlow<UserSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _backupStatus = MutableStateFlow<String?>(null)
    val backupStatus: StateFlow<String?> = _backupStatus.asStateFlow()

    fun update(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch {
            settingsRepo.update { it.copy(language = lang) }
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang.tag))
        }
    }

    fun exportBackup(context: android.content.Context, uri: Uri, passphrase: String) {
        if (passphrase.length < 8) {
            _backupStatus.value = "Passphrase must be at least 8 characters"
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val plain = repos.exportPlainSnapshotJson().toByteArray(StandardCharsets.UTF_8)
                    val enc = VegaBackupCrypto.encryptBackup(plain, passphrase.toCharArray())
                    context.contentResolver.openOutputStream(uri)?.use { it.write(enc) }
                }
            }
            _backupStatus.value = res.fold(
                onSuccess = { "Encrypted backup (.vegabak) saved" },
                onFailure = { "Export failed: ${it.message}" },
            )
        }
    }

    fun restoreBackup(context: android.content.Context, uri: Uri, passphrase: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val enc = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Unable to read backup file")
                    val plain = VegaBackupCrypto.decryptBackup(enc, passphrase.toCharArray())
                    repos.restorePlainSnapshotJson(String(plain, StandardCharsets.UTF_8))
                }
            }
            _backupStatus.value = res.fold(
                onSuccess = { count -> "Restored $count servers from encrypted backup" },
                onFailure = { "Restore failed: ${it.message}" },
            )
        }
    }
}

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val backupStatus by viewModel.backupStatus.collectAsStateWithLifecycle()
    var passphrase by remember { mutableStateOf("") }
    var splitPkgText by remember(settings.splitTunnelPackages) {
        mutableStateOf(settings.splitTunnelPackages.joinToString("\n"))
    }
    var primaryDnsText by remember(settings.primaryDns) { mutableStateOf(settings.primaryDns) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) viewModel.exportBackup(context, uri, passphrase)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.restoreBackup(context, uri, passphrase)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        // Language & Theme
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text("Language & Appearance", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = settings.language == lang,
                        onClick = { viewModel.setLanguage(lang) },
                        label = { Text(lang.nativeName) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.update { it.copy(themeMode = mode) } },
                        label = { Text(mode.name.lowercase().replaceFirstChar(Char::uppercase)) },
                    )
                }
            }
            ToggleRow("Reduced Motion Fallback", settings.reducedMotionOverride) { v ->
                viewModel.update { it.copy(reducedMotionOverride = v) }
            }
        }

        // Security & Routing
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text("Security & Network", style = MaterialTheme.typography.titleMedium)
            ToggleRow("Kill Switch (blackhole during failover)", settings.killSwitchEnabled) { v ->
                viewModel.update { it.copy(killSwitchEnabled = v) }
            }
            ToggleRow("Block IPv6 on IPv4-only tunnels", settings.blockIpv6OnIpv4Only) { v ->
                viewModel.update { it.copy(blockIpv6OnIpv4Only = v) }
            }
            ToggleRow("Bypass LAN / Local Subnets", settings.bypassLan) { v ->
                viewModel.update { it.copy(bypassLan = v) }
            }
            ToggleRow("Auto-reconnect on drop", settings.autoReconnectEnabled) { v ->
                viewModel.update { it.copy(autoReconnectEnabled = v) }
            }
            ToggleRow("Connect on Boot (opt-in)", settings.connectOnBoot) { v ->
                viewModel.update { it.copy(connectOnBoot = v) }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { Text("Always-On / Lockdown") }
                OutlinedButton(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }) { Text("Battery Guide") }
            }
        }

        // DNS & Split Tunnel
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text("DNS & Per-App Split Tunnel", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = primaryDnsText,
                onValueChange = { primaryDnsText = it; viewModel.update { s -> s.copy(primaryDns = it.trim()) } },
                label = { Text("Primary DNS") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            ToggleRow("Prefer DNS-over-HTTPS (DoH)", settings.preferDoh) { v ->
                viewModel.update { it.copy(preferDoh = v) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SplitTunnelMode.entries.forEach { m ->
                    FilterChip(
                        selected = settings.splitTunnelMode == m,
                        onClick = { viewModel.update { it.copy(splitTunnelMode = m) } },
                        label = { Text(m.name.replace('_', ' ')) },
                    )
                }
            }
            if (settings.splitTunnelMode != SplitTunnelMode.DISABLED) {
                OutlinedTextField(
                    value = splitPkgText,
                    onValueChange = {
                        splitPkgText = it
                        val pkgs = it.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet()
                        viewModel.update { s -> s.copy(splitTunnelPackages = pkgs) }
                    },
                    label = { Text("Package IDs (one per line)") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Encrypted Backup (.vegabak)
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text("Encrypted Backup (.vegabak)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text("Passphrase (min 8 chars)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { exportLauncher.launch("vega-backup.vegabak") },
                    enabled = passphrase.length >= 8,
                    colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
                ) { Text("Export") }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    enabled = passphrase.length >= 8,
                ) { Text("Restore") }
            }
            backupStatus?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = VegaColors.EmeraldGlow)
            }
        }

        // About & Privacy
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text("About & Zero-Telemetry Privacy", style = MaterialTheme.typography.titleMedium)
            Text(
                "VEGA VPN · GNU GPL v3.0 or later (GPL-3.0-or-later).\n" +
                    "Zero ads · Zero analytics · Zero tracking SDKs · Zero Firebase · Zero mandatory cloud accounts. " +
                    "All configurations, credentials, and logs remain strictly local on your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = LocalVegaColors.current.textMuted,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
