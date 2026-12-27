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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dokar.sonner.ToastType
import com.vegavpn.core.crypto.VegaBackupCrypto
import com.vegavpn.core.database.SettingsRepository
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaFilterChip
import com.vegavpn.core.designsystem.VegaGroupedSection
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaInsetDivider
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaSwitch
import com.vegavpn.core.designsystem.VegaTextField
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.model.AppLanguage
import com.vegavpn.core.model.SplitTunnelMode
import com.vegavpn.core.model.ThemeMode
import com.vegavpn.core.model.TunStackMode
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
    val toaster = LocalVegaToaster.current
    val tlsFragmentToast = stringResource(DsR.string.settings_tls_fragment_toast)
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

    VegaScreenScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VegaTokens.SpaceLg, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceMd),
        ) {
            VegaSectionHeader(title = stringResource(DsR.string.settings_title), icon = VegaIcons.Settings)

            // Language & Theme
            VegaGroupedSection(title = stringResource(DsR.string.settings_lang_theme), accentDot = true) {
                Column(modifier = Modifier.padding(VegaTokens.SpaceLg)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            VegaFilterChip(
                                label = lang.nativeName,
                                selected = settings.language == lang,
                                onClick = { viewModel.setLanguage(lang) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            val labelRes = when (mode) {
                                ThemeMode.DARK -> DsR.string.settings_theme_dark
                                ThemeMode.LIGHT -> DsR.string.settings_theme_light
                                ThemeMode.SYSTEM -> DsR.string.settings_theme_system
                            }
                            VegaFilterChip(
                                label = stringResource(labelRes),
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.update { it.copy(themeMode = mode) } },
                            )
                        }
                    }
                }
                VegaInsetDivider()
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    BoxToggleRow(stringResource(DsR.string.settings_dynamic_color), settings.dynamicColorEnabled) { v ->
                        viewModel.update { it.copy(dynamicColorEnabled = v) }
                    }
                    VegaInsetDivider()
                }
                BoxToggleRow(stringResource(DsR.string.settings_animations), settings.animationsEnabled) { v ->
                    viewModel.update { it.copy(animationsEnabled = v) }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_reduced_motion), settings.reducedMotionOverride) { v ->
                    viewModel.update { it.copy(reducedMotionOverride = v) }
                }
            }

            // V2 Throughput & Anti-DPI Engine Tuning
            VegaGroupedSection(title = stringResource(DsR.string.settings_engine_perf_title)) {
                Column(modifier = Modifier.padding(horizontal = VegaTokens.SpaceLg, vertical = 12.dp)) {
                    Text(
                        stringResource(DsR.string.settings_tun_stack_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalVegaColors.current.textMuted,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TunStackMode.entries.forEach { stack ->
                            val stackRes = when (stack) {
                                TunStackMode.MIXED -> DsR.string.settings_stack_mixed
                                TunStackMode.SYSTEM -> DsR.string.settings_stack_system
                                TunStackMode.GVISOR -> DsR.string.settings_stack_gvisor
                            }
                            VegaFilterChip(
                                label = stringResource(stackRes),
                                selected = settings.tunStack == stack,
                                onClick = { viewModel.update { it.copy(tunStack = stack) } },
                            )
                        }
                    }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_fakeip_dns), settings.fakeIpEnabled) { v ->
                    viewModel.update { it.copy(fakeIpEnabled = v) }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_prefer_ipv4_dns), settings.preferIpv4Dns) { v ->
                    viewModel.update { it.copy(preferIpv4Dns = v) }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_tls_fragment), settings.tlsFragmentEnabled) { v ->
                    viewModel.update { it.copy(tlsFragmentEnabled = v) }
                    if (v) {
                        toaster?.showVegaToast(tlsFragmentToast, ToastType.Warning)
                    }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_ovpn_mssfix), settings.ovpnMobileMssfix) { v ->
                    viewModel.update { it.copy(ovpnMobileMssfix = v) }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_ovpn_legacy_comp), settings.ovpnLegacyCompression) { v ->
                    viewModel.update { it.copy(ovpnLegacyCompression = v) }
                }
            }

            // Security & Routing
            VegaGroupedSection(title = stringResource(DsR.string.settings_security)) {
                BoxToggleRow(stringResource(DsR.string.settings_kill_switch), settings.killSwitchEnabled) { v ->
                    viewModel.update { it.copy(killSwitchEnabled = v) }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_block_ipv6), settings.blockIpv6OnIpv4Only) { v ->
                    viewModel.update { it.copy(blockIpv6OnIpv4Only = v) }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_bypass_lan), settings.bypassLan) { v ->
                    viewModel.update { it.copy(bypassLan = v) }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_auto_reconnect), settings.autoReconnectEnabled) { v ->
                    viewModel.update { it.copy(autoReconnectEnabled = v) }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_connect_boot), settings.connectOnBoot) { v ->
                    viewModel.update { it.copy(connectOnBoot = v) }
                }
                VegaInsetDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VegaTokens.SpaceLg, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
            VegaGroupedSection(title = stringResource(DsR.string.settings_dns_split)) {
                Column(modifier = Modifier.padding(horizontal = VegaTokens.SpaceLg, vertical = 12.dp)) {
                    LtrIsolated {
                        VegaTextField(
                            value = primaryDnsText,
                            onValueChange = { primaryDnsText = it; viewModel.update { s -> s.copy(primaryDns = it.trim()) } },
                            label = stringResource(DsR.string.settings_primary_dns),
                            singleLine = true,
                            monospace = true,
                        )
                    }
                }
                VegaInsetDivider()
                BoxToggleRow(stringResource(DsR.string.settings_prefer_doh), settings.preferDoh) { v ->
                    viewModel.update { it.copy(preferDoh = v) }
                }
                VegaInsetDivider()
                Column(modifier = Modifier.padding(horizontal = VegaTokens.SpaceLg, vertical = 12.dp)) {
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
                            VegaFilterChip(
                                label = stringResource(labelRes),
                                selected = settings.splitTunnelMode == m,
                                onClick = { viewModel.update { it.copy(splitTunnelMode = m) } },
                            )
                        }
                    }
                    if (settings.splitTunnelMode != SplitTunnelMode.DISABLED) {
                        Spacer(Modifier.height(8.dp))
                        LtrIsolated {
                            VegaTextField(
                                value = splitPkgText,
                                onValueChange = {
                                    splitPkgText = it
                                    val pkgs = it.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet()
                                    viewModel.update { s -> s.copy(splitTunnelPackages = pkgs) }
                                },
                                label = stringResource(DsR.string.settings_packages_hint),
                                singleLine = false,
                                minLines = 2,
                                maxLines = 5,
                                monospace = true,
                            )
                        }
                    }
                }
            }

            // Encrypted Backup (.vegabak)
            VegaGroupedSection(title = stringResource(DsR.string.settings_backup_title)) {
                Column(modifier = Modifier.padding(VegaTokens.SpaceLg)) {
                    VegaTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = stringResource(DsR.string.settings_passphrase_hint),
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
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
            }

            // About & Privacy
            VegaGroupedSection(title = stringResource(DsR.string.settings_about_title)) {
                Text(
                    stringResource(DsR.string.settings_about_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalVegaColors.current.textMuted,
                    modifier = Modifier.padding(VegaTokens.SpaceLg),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BoxToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VegaTokens.SpaceLg, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        VegaSwitch(checked = checked, onCheckedChange = onChange)
    }
}
