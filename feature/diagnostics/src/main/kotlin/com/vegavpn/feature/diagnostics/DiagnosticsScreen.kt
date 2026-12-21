package com.vegavpn.feature.diagnostics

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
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
    }
}

@Composable
fun DiagnosticsScreen(viewModel: DiagnosticsViewModel = hiltViewModel()) {
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val crashes by viewModel.crashes.collectAsStateWithLifecycle()
    val leak by viewModel.leakReport.collectAsStateWithLifecycle()
    val testing by viewModel.testing.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val ext = LocalVegaColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("Diagnostics & Leak Tests", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = viewModel::runLeakTest,
                        enabled = !testing,
                        colors = ButtonDefaults.buttonColors(containerColor = VegaColors.EmeraldPulse),
                    ) {
                        Text(if (testing) "Testing…" else "Run IP / DNS Leak Test")
                    }
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(viewModel.exportRedacted())) }) {
                        Text("Copy Bundle")
                    }
                }
                leak?.let { r ->
                    Spacer(Modifier.height(10.dp))
                    MonoMetricText("IPv4: ${r.externalIpV4 ?: "—"}  (${r.country ?: "?"})", fontSizeSp = 12f)
                    MonoMetricText("IPv6: ${r.externalIpV6 ?: "Blocked / None"}", color = if (r.ipv6LeakDetected) VegaColors.CrimsonAlert else VegaColors.EmeraldGlow, fontSizeSp = 12f)
                    MonoMetricText("ASN/ISP: ${r.asn ?: "—"} ${r.isp ?: ""}".trim(), color = ext.textMuted, fontSizeSp = 11f)
                    MonoMetricText("HTTPS 204: ${if (r.http204Ok) "OK (${r.latencyMs}ms)" else "FAILED"}", color = if (r.http204Ok) VegaColors.EmeraldGlow else VegaColors.CrimsonAlert, fontSizeSp = 12f)
                    r.error?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = VegaColors.AmberCaution) }
                }
            }
            if (crashes.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                TitaniumCard(modifier = Modifier.fillMaxWidth(), accentBorder = VegaColors.CrimsonAlert.copy(alpha = 0.5f)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Offline Crash Records (${crashes.size})", style = MaterialTheme.typography.titleMedium, color = VegaColors.CrimsonAlert)
                        OutlinedButton(onClick = viewModel::clearCrashes) { Text("Clear") }
                    }
                    crashes.take(5).forEach { c ->
                        MonoMetricText("${c.exceptionType}: ${c.redactedMessage}", color = VegaColors.AmberCaution, fontSizeSp = 10.5f)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Redacted Live Logs (${logs.size})", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = viewModel::clearLogs) { Text("Clear") }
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
