package com.vegavpn.android.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.http.SslError
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dokar.sonner.ToastType
import com.vegavpn.core.database.VegaRepositories
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.MonoMetricText
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaShapes
import com.vegavpn.core.designsystem.VegaSpinner
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTextField
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.model.AuthRequirement
import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.ConnectionState
import com.vegavpn.core.model.CredentialKind
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.SecurityType
import com.vegavpn.core.model.TransportType
import com.vegavpn.core.vpn.ConnectionOrchestrator
import com.vegavpn.engine.arman.ArmanVpnEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

sealed interface FirefoxAuthUiState {
    data object Idle : FirefoxAuthUiState
    data object Linking : FirefoxAuthUiState
    data class Error(val message: String) : FirefoxAuthUiState
}

@HiltViewModel
class ArmanAccountViewModel @Inject constructor(
    private val repos: VegaRepositories,
    private val orchestrator: ConnectionOrchestrator,
) : ViewModel() {
    private val _signedInEmail = MutableStateFlow<String?>(null)
    val signedInEmail: StateFlow<String?> = _signedInEmail.asStateFlow()

    private val _hasSavedToken = MutableStateFlow(false)
    val hasSavedToken: StateFlow<Boolean> = _hasSavedToken.asStateFlow()

    private val _authState = MutableStateFlow<FirefoxAuthUiState>(FirefoxAuthUiState.Idle)
    val authState: StateFlow<FirefoxAuthUiState> = _authState.asStateFlow()

    private val _relayTestResult = MutableStateFlow<String?>(null)
    val relayTestResult: StateFlow<String?> = _relayTestResult.asStateFlow()

    private val _isTesting = MutableStateFlow(false)
    val isTesting: StateFlow<Boolean> = _isTesting.asStateFlow()

    val connectionState: StateFlow<ConnectionState> = orchestrator.connectionState

    init {
        viewModelScope.launch {
            val cred = repos.resolveCredential(ARMAN_CRED_ID)
            val saved = !cred?.oauthToken.isNullOrBlank()
            _hasSavedToken.value = saved
            _signedInEmail.value = cred?.username?.takeIf { it.isNotBlank() }
            if (saved && repos.getServer(ARMAN_PROFILE_ID) == null) {
                ensureRelayServerRecord()
            }
        }
    }

    fun connectRelay(onRequestVpnPermission: (onGranted: () -> Unit) -> Unit, onFeedback: (Boolean, String?) -> Unit) {
        if (!_hasSavedToken.value) {
            onFeedback(false, "auth_required")
            return
        }
        onRequestVpnPermission {
            viewModelScope.launch {
                ensureRelayServerRecord()
                val res = orchestrator.connectServer(ARMAN_PROFILE_ID)
                onFeedback(res.isSuccess, res.exceptionOrNull()?.message)
            }
        }
    }

    fun disconnectRelay() {
        viewModelScope.launch { orchestrator.disconnect("firefox_screen") }
    }

    fun testRelay() {
        if (_isTesting.value) return
        viewModelScope.launch {
            _isTesting.value = true
            _relayTestResult.value = null
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val start = System.nanoTime()
                    java.net.Socket().use { s ->
                        s.connect(java.net.InetSocketAddress("accounts.firefox.com", 443), 4000)
                    }
                    ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
                }
            }
            _isTesting.value = false
            _relayTestResult.value = res.fold(
                onSuccess = { ms -> "OK · ${ms}ms" },
                onFailure = { err -> "ERR · ${err.message ?: err::class.java.simpleName}" },
            )
        }
    }

    /**
     * Exchanges the real FxA WebChannel sessionToken captured from Mozilla's official
     * accounts.firefox.com page using upstream `arman-vpn-client/core/internal/fxa`.
     */
    fun completeBrowserSignIn(
        context: Context,
        email: String,
        sessionToken: String,
        onFinished: (Boolean) -> Unit,
    ) {
        if (_authState.value is FirefoxAuthUiState.Linking) return
        _authState.value = FirefoxAuthUiState.Linking
        viewModelScope.launch {
            val res = ArmanVpnEngine.exchangeFirefoxSession(
                appContext = context.applicationContext,
                email = email,
                sessionToken = sessionToken,
            )
            res.onSuccess { tok ->
                persistTokens(
                    email = tok.email,
                    accessToken = tok.accessToken,
                    refreshToken = tok.refreshToken,
                    scope = tok.scope,
                )
                _authState.value = FirefoxAuthUiState.Idle
                onFinished(true)
            }.onFailure { err ->
                _authState.value = FirefoxAuthUiState.Error(err.message.orEmpty())
                onFinished(false)
            }
        }
    }

    fun saveManualToken(token: String) {
        if (token.isBlank()) return
        viewModelScope.launch {
            persistTokens(email = "", accessToken = token.trim(), refreshToken = "", scope = "profile vpn")
            _authState.value = FirefoxAuthUiState.Idle
        }
    }

    private suspend fun persistTokens(
        email: String,
        accessToken: String,
        refreshToken: String,
        scope: String,
    ) {
        val extras = buildMap {
            if (refreshToken.isNotBlank()) put("refresh_token", refreshToken)
            if (scope.isNotBlank()) put("scope", scope)
        }
        repos.saveCredential(
            id = ARMAN_CRED_ID,
            label = "Firefox Account",
            kind = CredentialKind.MOZILLA_OAUTH_TOKEN,
            engineHint = EngineId.ARMAN_VPN,
            credentials = ResolvedCredentials(
                username = email.ifBlank { null },
                oauthToken = accessToken,
                extraFields = extras,
            ),
        )
        ensureRelayServerRecord()
        _hasSavedToken.value = true
        _signedInEmail.value = email.ifBlank { null }
    }

    private suspend fun ensureRelayServerRecord() {
        val profile = NormalizedServerProfile(
            id = ARMAN_PROFILE_ID,
            canonicalHash = "arman-fastly-default-profile",
            name = "Firefox Relay",
            engineId = EngineId.ARMAN_VPN,
            protocol = ProtocolType.ARMAN_FASTLY,
            transport = TransportType.QUIC,
            security = SecurityType.TLS,
            host = "mozilla-fastly-gateway",
            port = 443,
            credentialProfileId = ARMAN_CRED_ID,
            authRequirement = AuthRequirement.REQUIRED_MOZILLA_ACCOUNT,
            capabilityFlags = setOf(
                CapabilityFlag.FULL_TCP,
                CapabilityFlag.TLS_ENCRYPTED,
                CapabilityFlag.RESTRICTED_PORTS,
                CapabilityFlag.ACCOUNT_BASED,
            ),
            tags = listOf("firefox", "restricted-ports"),
            hasInlineSecrets = false,
            createdAtEpochMs = System.currentTimeMillis(),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        repos.saveServer(profile, "arman-managed://mozilla-fastly")
    }

    fun clearToken() {
        viewModelScope.launch {
            repos.deleteCredential(ARMAN_CRED_ID)
            _hasSavedToken.value = false
            _signedInEmail.value = null
            _authState.value = FirefoxAuthUiState.Idle
        }
    }

    companion object {
        const val ARMAN_CRED_ID = "arman-mozilla-oauth-v1"
        const val ARMAN_PROFILE_ID = "arman-default-node"
    }
}

@Composable
fun ArmanAccountScreen(
    onRequestVpnPermission: (onGranted: () -> Unit) -> Unit = { it() },
    viewModel: ArmanAccountViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val toaster = LocalVegaToaster.current
    val ext = LocalVegaColors.current

    val hasToken by viewModel.hasSavedToken.collectAsStateWithLifecycle()
    val email by viewModel.signedInEmail.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val connState by viewModel.connectionState.collectAsStateWithLifecycle()
    val testResult by viewModel.relayTestResult.collectAsStateWithLifecycle()
    val isTesting by viewModel.isTesting.collectAsStateWithLifecycle()

    var showBrowserDialog by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var tokenInput by remember { mutableStateOf("") }

    val savedMsg = stringResource(DsR.string.arman_saved_msg)
    val clearedMsg = stringResource(DsR.string.arman_cleared_msg)
    val failedMsg = stringResource(DsR.string.fxa_sign_in_failed)
    val signInFirstMsg = stringResource(DsR.string.fxa_sign_in_first_toast)
    val relayConnected = connState is ConnectionState.Connected &&
        (connState as ConnectionState.Connected).session.serverId == ArmanAccountViewModel.ARMAN_PROFILE_ID
    val relayConnecting = (connState is ConnectionState.Connecting &&
        (connState as ConnectionState.Connecting).serverId == ArmanAccountViewModel.ARMAN_PROFILE_ID) ||
        (connState is ConnectionState.VerifyingTraffic &&
            (connState as ConnectionState.VerifyingTraffic).serverId == ArmanAccountViewModel.ARMAN_PROFILE_ID)

    VegaScreenScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VegaTokens.SpaceLg, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceMd),
        ) {
            VegaSectionHeader(title = stringResource(DsR.string.arman_title), icon = VegaIcons.User)

            Text(
                text = stringResource(DsR.string.arman_disclaimer),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            TitaniumCard(modifier = Modifier.fillMaxWidth(), hero = hasToken, accentBorder = if (relayConnected) ext.connected else null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (hasToken) ext.connected.copy(alpha = 0.14f) else ext.accentSoft)
                            .border(
                                1.dp,
                                if (hasToken) ext.connected.copy(alpha = 0.45f) else ext.accent.copy(alpha = 0.35f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (hasToken) VegaIcons.CheckCircle else VegaIcons.Globe,
                            contentDescription = null,
                            tint = if (hasToken) ext.connected else ext.glow,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(if (hasToken) DsR.string.arman_signed_in else DsR.string.arman_signed_out),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (hasToken && !email.isNullOrBlank()) {
                            LtrIsolated {
                                Text(
                                    text = email.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            Text(
                                text = stringResource(DsR.string.arman_gaming_excluded),
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.textMuted,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                when (val st = authState) {
                    FirefoxAuthUiState.Linking -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            VegaSpinner(size = 18.dp)
                            Text(
                                text = stringResource(DsR.string.fxa_linking),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is FirefoxAuthUiState.Error -> {
                        VegaStateBanner(
                            message = st.message.ifBlank { failedMsg },
                            isError = true,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    FirefoxAuthUiState.Idle -> Unit
                }

                if (hasToken) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        VegaPrimaryButton(
                            text = stringResource(
                                when {
                                    relayConnected -> DsR.string.orb_tap_disconnect
                                    relayConnecting -> DsR.string.status_connecting
                                    else -> DsR.string.action_connect
                                },
                            ),
                            icon = if (relayConnected) VegaIcons.Power else VegaIcons.Play,
                            enabled = !relayConnecting,
                            onClick = {
                                if (relayConnected) {
                                    viewModel.disconnectRelay()
                                } else {
                                    viewModel.connectRelay(onRequestVpnPermission) { ok, err ->
                                        if (!ok) {
                                            toaster?.showVegaToast(
                                                if (err == "auth_required") signInFirstMsg else (err ?: failedMsg),
                                                ToastType.Error,
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        VegaSecondaryButton(
                            text = stringResource(if (isTesting) DsR.string.diag_testing else DsR.string.fxa_test_btn),
                            icon = VegaIcons.Gauge,
                            enabled = !isTesting,
                            onClick = viewModel::testRelay,
                        )
                    }
                    if (!testResult.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        MonoMetricText(
                            text = testResult.orEmpty(),
                            color = if (testResult?.startsWith("OK") == true) ext.connected else ext.danger,
                            fontSizeSp = 12f,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        VegaSecondaryButton(
                            text = stringResource(DsR.string.fxa_sign_in_btn),
                            icon = VegaIcons.Globe,
                            onClick = { showBrowserDialog = true },
                            modifier = Modifier.weight(1f),
                        )
                        VegaSecondaryButton(
                            text = stringResource(DsR.string.arman_sign_out),
                            onClick = {
                                viewModel.clearToken()
                                toaster?.showVegaToast(clearedMsg, ToastType.Normal)
                            },
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        VegaPrimaryButton(
                            text = stringResource(DsR.string.fxa_sign_in_btn),
                            icon = VegaIcons.Globe,
                            onClick = { showBrowserDialog = true },
                            enabled = authState !is FirefoxAuthUiState.Linking,
                            modifier = Modifier.weight(1f),
                        )
                        VegaSecondaryButton(
                            text = stringResource(if (isTesting) DsR.string.diag_testing else DsR.string.fxa_test_btn),
                            icon = VegaIcons.Gauge,
                            enabled = !isTesting,
                            onClick = viewModel::testRelay,
                        )
                    }
                    if (!testResult.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        MonoMetricText(
                            text = testResult.orEmpty(),
                            color = if (testResult?.startsWith("OK") == true) ext.connected else ext.danger,
                            fontSizeSp = 12f,
                        )
                    }
                }
            }

            // Collapsed advanced fallback — never the primary sign-in UI
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(DsR.string.fxa_advanced_toggle),
                        style = MaterialTheme.typography.labelLarge,
                        color = ext.textMuted,
                    )
                    Icon(
                        imageVector = if (showAdvanced) VegaIcons.ArrowUp else VegaIcons.ArrowDown,
                        contentDescription = null,
                        tint = ext.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                AnimatedVisibility(visible = showAdvanced) {
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        VegaTextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it },
                            label = stringResource(DsR.string.arman_token_label),
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                        )
                        Spacer(Modifier.height(10.dp))
                        VegaSecondaryButton(
                            text = stringResource(DsR.string.arman_seal_token),
                            icon = VegaIcons.Key,
                            enabled = tokenInput.isNotBlank(),
                            onClick = {
                                viewModel.saveManualToken(tokenInput)
                                tokenInput = ""
                                toaster?.showVegaToast(savedMsg, ToastType.Success)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (showBrowserDialog) {
        FirefoxSignInDialog(
            isLinking = authState is FirefoxAuthUiState.Linking,
            onDismiss = { showBrowserDialog = false },
            onSessionCaptured = { capturedEmail, sessionToken ->
                viewModel.completeBrowserSignIn(
                    context = context,
                    email = capturedEmail,
                    sessionToken = sessionToken,
                ) { ok ->
                    if (ok) {
                        showBrowserDialog = false
                        toaster?.showVegaToast(savedMsg, ToastType.Success)
                    } else {
                        showBrowserDialog = false
                        toaster?.showVegaToast(failedMsg, ToastType.Error)
                    }
                }
            },
        )
    }
}

/**
 * In-app WebView mirroring upstream `arman-vpn-client/app/lib/ui/browser_signin.dart`:
 * Loads Mozilla's official `accounts.firefox.com` page and listens for the `fxaccounts:login`
 * WebChannel message so email verification codes, 2FA, and checks happen natively on Mozilla's page.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun FirefoxSignInDialog(
    isLinking: Boolean,
    onDismiss: () -> Unit,
    onSessionCaptured: (email: String, sessionToken: String) -> Unit,
) {
    val ext = LocalVegaColors.current
    val context = LocalContext.current
    val tokenRegex = remember { Regex("^[0-9a-f]{64}$") }
    var lastToken by remember { mutableStateOf("") }
    var pageLoading by remember { mutableStateOf(true) }
    var webError by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ext.surfaceLow)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(DsR.string.fxa_web_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isLinking || pageLoading) {
                        VegaSpinner(size = 16.dp)
                    }
                    Box(
                        modifier = Modifier
                            .clip(VegaShapes.chip)
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(ArmanVpnEngine.FXA_LOGIN_URL))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                            .padding(6.dp),
                    ) {
                        Icon(VegaIcons.Globe, contentDescription = stringResource(DsR.string.fxa_open_browser), tint = ext.glow, modifier = Modifier.size(18.dp))
                    }
                    Box(
                        modifier = Modifier
                            .clip(VegaShapes.chip)
                            .clickable(onClick = onDismiss)
                            .padding(6.dp),
                    ) {
                        Icon(VegaIcons.Close, contentDescription = stringResource(DsR.string.action_close), tint = ext.textMuted, modifier = Modifier.size(20.dp))
                    }
                }
            }
            if (!webError.isNullOrBlank()) {
                Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    VegaStateBanner(
                        message = webError.orEmpty(),
                        isError = true,
                        actionLabel = stringResource(DsR.string.fxa_open_browser),
                        onAction = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(ArmanVpnEngine.FXA_LOGIN_URL))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                    )
                }
            }
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        runCatching { cm.setAcceptThirdPartyCookies(this, true) }
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = ArmanVpnEngine.FXA_MOBILE_USER_AGENT
                        val webViewRef = this

                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun postMessage(raw: String) {
                                    runCatching {
                                        val wrapper = JSONObject(raw)
                                        if (wrapper.optString("kind") != "webchannel") return
                                        val detail = wrapper.optJSONObject("detail") ?: return
                                        val id = detail.optString("id")
                                        val msg = detail.optJSONObject("message") ?: return
                                        val command = msg.optString("command")
                                        val messageId = msg.opt("messageId")
                                        when (command) {
                                            "fxaccounts:fxa_status" -> {
                                                val js = "window.__vegaReply(${JSONObject.quote(id)}, ${JSONObject.quote(messageId?.toString() ?: "")}, 'fxaccounts:fxa_status', {capabilities:{}, signedInUser:null});"
                                                webViewRef.post { webViewRef.evaluateJavascript(js, null) }
                                            }
                                            "fxaccounts:can_link_account" -> {
                                                val js = "window.__vegaReply(${JSONObject.quote(id)}, ${JSONObject.quote(messageId?.toString() ?: "")}, 'fxaccounts:can_link_account', {ok:true});"
                                                webViewRef.post { webViewRef.evaluateJavascript(js, null) }
                                            }
                                            "fxaccounts:login", "fxaccounts:oauth_login" -> {
                                                val data = msg.optJSONObject("data") ?: return
                                                val tok = data.optString("sessionToken").ifBlank { data.optString("token") }
                                                if (tokenRegex.matches(tok) && tok != lastToken) {
                                                    lastToken = tok
                                                    val em = data.optString("email")
                                                    webViewRef.post { onSessionCaptured(em, tok) }
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            "VegaFxaBridge",
                        )

                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                webViewRef.post { pageLoading = true; webError = null }
                                view?.evaluateJavascript(FXA_HOOK_JS, null)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                webViewRef.post { pageLoading = false }
                                view?.evaluateJavascript(FXA_HOOK_JS, null)
                            }

                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                super.onReceivedError(view, request, error)
                                if (request?.isForMainFrame == true) {
                                    val msg = error?.description?.toString().orEmpty()
                                    webViewRef.post {
                                        pageLoading = false
                                        webError = msg.ifBlank { "Page failed to load" }
                                    }
                                }
                            }

                            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                                handler?.cancel()
                                webViewRef.post {
                                    pageLoading = false
                                    webError = "TLS certificate error on accounts.firefox.com"
                                }
                            }
                        }
                        loadUrl(ArmanVpnEngine.FXA_LOGIN_URL)
                    }
                },
            )
        }
    }
}

private const val FXA_HOOK_JS = """
(function () {
  if (window.__vegaHooked) return;
  window.__vegaHooked = true;
  var onChannel = function (e) {
    var d = e.detail;
    if (typeof d === 'string') { try { d = JSON.parse(d); } catch (err) { return; } }
    if (d && d.message) {
      try { VegaFxaBridge.postMessage(JSON.stringify({ kind: 'webchannel', detail: d })); } catch (err) {}
    }
  };
  window.addEventListener('WebChannelMessageToChrome', onChannel);
  document.addEventListener('WebChannelMessageToChrome', onChannel);
  window.__vegaReply = function (id, messageId, command, data) {
    var detail = { id: id, message: { messageId: messageId, command: command, data: data } };
    window.dispatchEvent(new CustomEvent('WebChannelMessageToContent', { detail: detail }));
    document.dispatchEvent(new CustomEvent('WebChannelMessageToContent', { detail: detail }));
  };
})();
"""
