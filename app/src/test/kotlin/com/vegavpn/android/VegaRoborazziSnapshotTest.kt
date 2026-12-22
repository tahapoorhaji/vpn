package com.vegavpn.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.vegavpn.android.screens.OnboardingScreen
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.OrbVisualState
import com.vegavpn.core.designsystem.SmartConnectOrb
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaEmptyState
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTheme
import com.vegavpn.core.designsystem.VerificationStateBadge
import com.vegavpn.core.model.AppLanguage
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ServerVerificationState
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.feature.dashboard.LiveTelemetryBar
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Automated JVM Visual Regression tests (Dark LTR, Light LTR, Persian RTL)
 * executed on GitHub Actions Ubuntu runners via Roborazzi + Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class VegaRoborazziSnapshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dashboardComponents_darkLtr() {
        val flow = MutableStateFlow(TrafficSnapshot(rxBytesPerSec = 4_200_000, txBytesPerSec = 920_000, totalRxBytes = 84_000_000, totalTxBytes = 12_000_000, sessionDurationSec = 145))
        composeRule.setContent {
            VegaTheme(darkTheme = true, reducedMotionOverride = true) {
                Box(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        SmartConnectOrb(OrbVisualState.CONNECTED, "Protected", "Tap to Disconnect", onClick = {})
                        Spacer(Modifier.height(12.dp))
                        LiveTelemetryBar(flow)
                        Spacer(Modifier.height(12.dp))
                        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EngineBadge(EngineId.SING_BOX)
                                VerificationStateBadge(ServerVerificationState.TUNNEL_TRAFFIC_VERIFIED, "TUN Verified")
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("VEGA VPN · Obsidian & Emerald")
                        }
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/dashboard_dark_ltr.png")
    }

    @Test
    fun dashboardComponents_lightLtr() {
        val flow = MutableStateFlow(TrafficSnapshot(rxBytesPerSec = 1_500_000, txBytesPerSec = 350_000, sessionDurationSec = 60))
        composeRule.setContent {
            VegaTheme(darkTheme = false, reducedMotionOverride = true) {
                Box(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        SmartConnectOrb(OrbVisualState.IDLE, "Unprotected", "Tap to Smart Connect", onClick = {})
                        Spacer(Modifier.height(12.dp))
                        LiveTelemetryBar(flow)
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/dashboard_light_ltr.png")
    }

    @Test
    fun dashboardComponents_darkPersianRtl() {
        val flow = MutableStateFlow(TrafficSnapshot(rxBytesPerSec = 2_400_000, txBytesPerSec = 512_000, sessionDurationSec = 95))
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                VegaTheme(darkTheme = true, reducedMotionOverride = true) {
                    Box(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            SmartConnectOrb(OrbVisualState.CONNECTED, "محافظت‌شده", "برای قطع اتصال لمس کنید", onClick = {})
                            Spacer(Modifier.height(12.dp))
                            LiveTelemetryBar(flow)
                        }
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/dashboard_dark_fa_rtl.png")
    }

    @Test
    fun designSystemStates_darkAndLight() {
        composeRule.setContent {
            VegaTheme(darkTheme = true, reducedMotionOverride = true) {
                Column(
                    modifier = Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VegaStateBanner(message = "TUN traffic verified via HTTPS 204", isError = false)
                    VegaStateBanner(message = "Arman VPN uses restricted ports", isError = false, isWarning = true)
                    VegaStateBanner(message = "Authentication failed — check Vault", isError = true)
                    VegaEmptyState(
                        icon = VegaIcons.Server,
                        title = "No servers yet",
                        description = "Import configs or add a subscription URL.",
                        actionLabel = "Import",
                        onAction = {},
                    )
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/ds_states_dark.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "fa-w412dp-h915dp-xxhdpi")
    fun onboarding_persianRtl_dark() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                VegaTheme(darkTheme = true, reducedMotionOverride = true) {
                    Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                        OnboardingScreen(
                            selectedLanguage = AppLanguage.PERSIAN,
                            onSelectLanguage = {},
                            onFinish = {},
                        )
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/snapshots/onboarding_dark_fa_rtl.png")
    }
}
