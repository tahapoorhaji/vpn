package com.vegavpn.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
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
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTokens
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

sealed interface BackupUiStatus {
    data object ShortPassphrase : BackupUiStatus
    data object Saved : BackupUiStatus
    data class Restored(val count: Int) : BackupUiStatus
    data class ExportFailed(val reason: String) : BackupUiStatus
    data class RestoreFailed(val reason: String) : BackupUiStatus
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepo: SettingsRepository,
    private val repos: VegaRepositories,
) : ViewModel() {
    val settings: StateFlow<UserSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _backupStatus = MutableStateFlow<BackupUiStatus?>(null)
    val backupStatus: StateFlow<BackupUiStatus?> = _backupStatus.asStateFlow()

    fun update(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch {
            settingsRepo.update { it.copy(language = lang) }
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang.tag))
        }
    }

    fun exportBackup(context: Context, uri: Uri, passphrase: String) {
        if (passphrase.length < 8) {
            _backupStatus.value = BackupUiStatus.ShortPassphrase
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
                onSuccess = { BackupUiStatus.Saved },
                onFailure = { BackupUiStatus.ExportFailed(it.message.orEmpty()) },
            )
        }
    }

    fun restoreBackup(context: Context, uri: Uri, passphrase: String) {
        viewModelScope.launch {
            val readError = context.getString(DsR.string.settings_backup_read_error)
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val enc = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException(readError)
                    val plain = VegaBackupCrypto.decryptBackup(enc, passphrase.toCharArray())
                    repos.restorePlainSnapshotJson(String(plain, StandardCharsets.UTF_8))
                }
            }
            _backupStatus.value = res.fold(
                onSuccess = { count -> BackupUiStatus.Restored(count) },
                onFailure = { BackupUiStatus.RestoreFailed(it.message.orEmpty()) },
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

    androidx.compose.foundation.layout.Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = VegaTokens.SpaceLg, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceMd),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(VegaIcons.Settings, null, tint = VegaColors.EmeraldPulse, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(DsR.string.settings_title), style = MaterialTheme.typography.headlineMedium)
        }

        // Language & Theme
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(DsR.string.settings_lang_theme), style = MaterialTheme.typography.titleMedium)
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
                    val labelRes = when (mode) {
                        ThemeMode.DARK -> DsR.string.settings_theme_dark
                        ThemeMode.LIGHT -> DsR.string.settings_theme_light
                        ThemeMode.SYSTEM -> DsR.string.settings_theme_system
                    }
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.update { it.copy(themeMode = mode) } },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }
            ToggleRow(stringResource(DsR.string.settings_reduced_motion), settings.reducedMotionOverride) { v ->
                viewModel.update { it.copy(reducedMotionOverride = v) }
            }
        }

        // Security & Routing
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(DsR.string.settings_security), style = MaterialTheme.typography.titleMedium)
            ToggleRow(stringResource(DsR.string.settings_kill_switch), settings.killSwitchEnabled) { v ->
                viewModel.update { it.copy(killSwitchEnabled = v) }
            }
            ToggleRow(stringResource(DsR.string.settings_block_ipv6), settings.blockIpv6OnIpv4Only) { v ->
                viewModel.update { it.copy(blockIpv6OnIpv4Only = v) }
            }
            ToggleRow(stringResource(DsR.string.settings_bypass_lan), settings.bypassLan) { v ->
                viewModel.update { it.copy(bypassLan = v) }
            }
            ToggleRow(stringResource(DsR.string.settings_auto_reconnect), settings.autoReconnectEnabled) { v ->
                viewModel.update { it.copy(autoReconnectEnabled = v) }
            }
            ToggleRow(stringResource(DsR.string.settings_connect_boot), settings.connectOnBoot) { v ->
                viewModel.update { it.copy(connectOnBoot = v) }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VegaSecondaryButton(
                    text = stringResource(DsR.string.settings_always_on),
                    icon = VegaIcons.Lock,
                    onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    modifier = Modifier.weight(1f),
                )
                VegaSecondaryButton(
                    text = stringResource(DsR.string.settings_battery_guide),
                    icon = VegaIcons.Zap,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // DNS & Split Tunnel
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(DsR.string.settings_dns_split), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            LtrIsolated {
                OutlinedTextField(
                    value = primaryDnsText,
                    onValueChange = { primaryDnsText = it; viewModel.update { s -> s.copy(primaryDns = it.trim()) } },
                    label = { Text(stringResource(DsR.string.settings_primary_dns)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            ToggleRow(stringResource(DsR.string.settings_prefer_doh), settings.preferDoh) { v ->
                viewModel.update { it.copy(preferDoh = v) }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SplitTunnelMode.entries.forEach { m ->
                    val labelRes = when (m) {
                        SplitTunnelMode.DISABLED -> DsR.string.settings_split_disabled
                        SplitTunnelMode.ALLOW_LIST -> DsR.string.settings_split_allowlist
                        SplitTunnelMode.DENY_LIST -> DsR.string.settings_split_denylist
                    }
                    FilterChip(
                        selected = settings.splitTunnelMode == m,
                        onClick = { viewModel.update { it.copy(splitTunnelMode = m) } },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }
            if (settings.splitTunnelMode != SplitTunnelMode.DISABLED) {
                Spacer(Modifier.height(6.dp))
                LtrIsolated {
                    OutlinedTextField(
                        value = splitPkgText,
                        onValueChange = {
                            splitPkgText = it
                            val pkgs = it.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet()
                            viewModel.update { s -> s.copy(splitTunnelPackages = pkgs) }
                        },
                        label = { Text(stringResource(DsR.string.settings_packages_hint)) },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Encrypted Backup (.vegabak)
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(DsR.string.settings_backup_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text(stringResource(DsR.string.settings_passphrase_hint)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VegaPrimaryButton(
                    text = stringResource(DsR.string.action_export),
                    icon = VegaIcons.Archive,
                    onClick = { exportLauncher.launch("vega-backup.vegabak") },
                    enabled = passphrase.length >= 8,
                    modifier = Modifier.weight(1f),
                )
                VegaSecondaryButton(
                    text = stringResource(DsR.string.action_restore),
                    icon = VegaIcons.Upload,
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    enabled = passphrase.length >= 8,
                    modifier = Modifier.weight(1f),
                )
            }
            backupStatus?.let { status ->
                Spacer(Modifier.height(8.dp))
                val (msg, isError) = when (status) {
                    BackupUiStatus.ShortPassphrase -> stringResource(DsR.string.settings_backup_short_pass) to true
                    BackupUiStatus.Saved -> stringResource(DsR.string.settings_backup_saved) to false
                    is BackupUiStatus.Restored -> stringResource(DsR.string.settings_backup_restored, status.count) to false
                    is BackupUiStatus.ExportFailed -> stringResource(DsR.string.settings_backup_export_failed, status.reason) to true
                    is BackupUiStatus.RestoreFailed -> stringResource(DsR.string.settings_backup_restore_failed, status.reason) to true
                }
                VegaStateBanner(message = msg, isError = isError)
            }
        }

        // About & Privacy
        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(DsR.string.settings_about_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(DsR.string.settings_about_body),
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
