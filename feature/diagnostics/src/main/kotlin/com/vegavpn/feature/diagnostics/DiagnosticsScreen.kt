package com.vegavpn.feature.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dokar.sonner.ToastType
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaDangerButton
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaGroupedSection
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTextButton
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.copyTextToClipboard
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.designsystem.vegaFadingEdges
import com.vegavpn.core.diagnostics.DiagnosticLogEntry
import com.vegavpn.core.diagnostics.LogLevel
import com.vegavpn.core.diagnostics.OfflineCrashRecorder
import com.vegavpn.core.diagnostics.VegaLogBuffer
import com.vegavpn.core.model.ConnectionState
import com.vegavpn.core.model.LeakTestReport
import com.vegavpn.core.model.OfflineCrashRecord
import com.vegavpn.core.network.ConnectivityVerifier
import com.vegavpn.core.vpn.ConnectionOrchestrator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val logBuffer: VegaLogBuffer,
    private val crashRecorder: OfflineCrashRecorder,
    private val verifier: ConnectivityVerifier,
    private val orchestrator: ConnectionOrchestrator,
) : ViewModel() {
    val logs: StateFlow<ImmutableList<DiagnosticLogEntry>> = logBuffer.entriesFlow

    private val _crashes = MutableStateFlow<ImmutableList<OfflineCrashRecord>>(crashRecorder.listCrashes().toImmutableList())
    val crashes: StateFlow<ImmutableList<OfflineCrashRecord>> = _crashes.asStateFlow()

    private val _lastCrashLog = MutableStateFlow(crashRecorder.readLastCrashLog())
    val lastCrashLog: StateFlow<String?> = _lastCrashLog.asStateFlow()

    private val _leakReport = MutableStateFlow<LeakTestReport?>(null)
    val leakReport: StateFlow<LeakTestReport?> = _leakReport.asStateFlow()

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    fun runLeakTest() {
        viewModelScope.launch {
            _testing.value = true
            val connected = orchestrator.connectionState.value is ConnectionState.Connected
            _leakReport.value = verifier.runLeakTest(isVpnConnected = connected)
            _testing.value = false
        }
    }

    fun exportRedacted(): String = logBuffer.exportRedactedText(
        mapOf(
            "vpn_state" to orchestrator.connectionState.value::class.java.simpleName,
            "offline_crashes" to _crashes.value.size.toString(),
        ),
    )

    fun clearLogs() = logBuffer.clear()

    fun clearCrashes() {
        crashRecorder.clearAll()
        _crashes.value = persistentListOf()
        _lastCrashLog.value = null
    }

    fun clearLastCrashLog() {
        crashRecorder.clearLastCrashLog()
        _lastCrashLog.value = null
    }
}

@Composable
fun DiagnosticsScreen(viewModel: DiagnosticsViewModel = hiltViewModel()) {
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val crashes by viewModel.crashes.collectAsStateWithLifecycle()
    val lastCrashLog by viewModel.lastCrashLog.collectAsStateWithLifecycle()
    val leak by viewModel.leakReport.collectAsStateWithLifecycle()
    val testing by viewModel.testing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val toaster = LocalVegaToaster.current
    val copiedMsg = stringResource(DsR.string.toast_copied)
    val crashCopiedMsg = stringResource(DsR.string.crash_copied_toast)
    val ext = LocalVegaColors.current

    val listState = rememberLazyListState()
    VegaScreenScaffold {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .vegaFadingEdges(listState)
            .padding(horizontal = VegaTokens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            VegaSectionHeader(title = stringResource(DsR.string.diag_title), icon = VegaIcons.Bug)
            Spacer(Modifier.height(8.dp))
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VegaPrimaryButton(
                        text = stringResource(if (testing) DsR.string.diag_testing else DsR.string.diag_run_leak),
                        onClick = viewModel::runLeakTest,
                        enabled = !testing,
                        icon = VegaIcons.Globe,
                        modifier = Modifier.weight(1f),
                    )
                    VegaSecondaryButton(
                        text = stringResource(DsR.string.diag_copy_bundle),
                        onClick = {
                            copyTextToClipboard(context, "vega-diagnostics", viewModel.exportRedacted())
                            toaster?.showVegaToast(copiedMsg, ToastType.Success)
                        },
                        icon = VegaIcons.Copy,
                    )
                }
                leak?.let { r ->
                    Spacer(Modifier.height(10.dp))
                    MonoMetricText("IPv4: ${r.externalIpV4 ?: "—"}  (${r.country ?: "?"})", fontSizeSp = 12f)
                    MonoMetricText(
                        "IPv6: ${r.externalIpV6 ?: stringResource(DsR.string.diag_ipv6_blocked)}",
                        color = if (r.ipv6LeakDetected) VegaColors.CrimsonAlert else VegaColors.EmeraldGlow,
                        fontSizeSp = 12f,
                    )
                    MonoMetricText("ASN/ISP: ${r.asn ?: "—"} ${r.isp ?: ""}".trim(), color = ext.textMuted, fontSizeSp = 11f)
                    MonoMetricText(
                        "HTTPS 204: ${if (r.http204Ok) stringResource(DsR.string.diag_ok, r.latencyMs ?: 0) else stringResource(DsR.string.diag_failed)}",
                        color = if (r.http204Ok) VegaColors.EmeraldGlow else VegaColors.CrimsonAlert,
                        fontSizeSp = 12f,
                    )
                    r.error?.let {
                        Spacer(Modifier.height(6.dp))
                        VegaStateBanner(message = it, isError = false, isWarning = true)
                    }
                }
            }
            if (!lastCrashLog.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                VegaGroupedSection(title = stringResource(DsR.string.crash_banner_title)) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.padding(VegaTokens.SpaceLg),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(DsR.string.crash_banner_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = VegaColors.CrimsonAlert,
                        )
                        LtrIsolated {
                            Text(
                                text = lastCrashLog.orEmpty().take(1800),
                                style = com.vegavpn.core.designsystem.VegaMonoStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            VegaSecondaryButton(
                                text = stringResource(DsR.string.crash_copy_log),
                                icon = VegaIcons.Copy,
                                onClick = {
                                    copyTextToClipboard(context, "vega-crash-log", lastCrashLog.orEmpty())
                                    toaster?.showVegaToast(crashCopiedMsg, ToastType.Success)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            VegaDangerButton(
                                text = stringResource(DsR.string.crash_clear_log),
                                icon = VegaIcons.Trash,
                                onClick = viewModel::clearLastCrashLog,
                            )
                        }
                    }
                }
            }
            if (crashes.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                TitaniumCard(modifier = Modifier.fillMaxWidth(), accentBorder = VegaColors.CrimsonAlert.copy(alpha = 0.5f)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(DsR.string.diag_crashes_title, crashes.size), style = MaterialTheme.typography.titleMedium, color = VegaColors.CrimsonAlert)
                        VegaTextButton(text = stringResource(DsR.string.action_clear), color = VegaColors.CrimsonAlert, onClick = viewModel::clearCrashes)
                    }
                    crashes.take(5).forEach { c ->
                        MonoMetricText("${c.exceptionType}: ${c.redactedMessage}", color = VegaColors.AmberCaution, fontSizeSp = 10.5f)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(DsR.string.diag_logs_title, logs.size), style = MaterialTheme.typography.titleMedium)
                if (logs.isNotEmpty()) {
                    VegaTextButton(text = stringResource(DsR.string.action_clear), color = VegaColors.CrimsonAlert, onClick = viewModel::clearLogs)
                }
            }
        }
        if (logs.isEmpty()) {
            item {
                VegaEmptyState(
                    icon = VegaIcons.Bug,
                    title = stringResource(DsR.string.diag_logs_empty),
                    description = stringResource(DsR.string.settings_about_body),
                )
            }
        }
        items(logs.asReversed(), key = { it.id }) { entry ->
            val color = when (entry.level) {
                LogLevel.ERROR -> VegaColors.CrimsonAlert
                LogLevel.WARN -> VegaColors.AmberCaution
                LogLevel.INFO -> VegaColors.EmeraldGlow
                LogLevel.DEBUG -> ext.textMuted
            }
            LtrIsolated {
                MonoMetricText(
                    text = "[${entry.level.short}/${entry.tag}] ${entry.message}",
                    color = color,
                    fontSizeSp = 10.5f,
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    }
}
