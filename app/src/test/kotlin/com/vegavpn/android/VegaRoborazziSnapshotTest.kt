package com.vegavpn.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.OrbVisualState
import com.vegavpn.core.designsystem.SmartConnectOrb
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaTheme
import com.vegavpn.core.model.EngineId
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
                            EngineBadge(EngineId.SING_BOX)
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
}
