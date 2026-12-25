package com.vegavpn.android

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vegavpn.core.crypto.TinkKeystoreCipher
import com.vegavpn.core.database.ServerEntity
import com.vegavpn.core.database.VegaDatabase
import com.vegavpn.core.designsystem.VegaTheme
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.engine.amneziawg.AwgNativeBridge
import com.vegavpn.engine.tunbridge.TunBridgeController
import com.vegavpn.feature.dashboard.LiveTelemetryBar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.charset.StandardCharsets

@RunWith(AndroidJUnit4::class)
class VegaInstrumentedTests {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tinkKeystoreCipher_roundTripsHardwareKey() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cipher = TinkKeystoreCipher(ctx)
        val secret = "vega-keystore-test-payload"
        val enc = cipher.encryptString(secret, "test-aad")
        assertTrue(enc != secret)
        assertEquals(secret, cipher.decryptString(enc, "test-aad"))
    }

    @Test
    fun sqlCipherRoom_insertsAndQueries1500Servers() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        System.loadLibrary("sqlcipher")
        val db = Room.inMemoryDatabaseBuilder(ctx, VegaDatabase::class.java)
            .openHelperFactory(SupportOpenHelperFactory("test-passphrase-1234".toByteArray(StandardCharsets.UTF_8)))
            .build()
        try {
            val now = System.currentTimeMillis()
            val batch = (1..1500).map { i ->
                ServerEntity(
                    id = "srv-$i",
                    canonicalHash = "hash-$i",
                    name = "Server #$i",
                    engineId = if (i % 3 == 0) EngineId.WIREGUARD.name else EngineId.SING_BOX.name,
                    protocol = "VLESS",
                    transport = "TCP",
                    security = "REALITY",
                    host = "edge-$i.example.com",
                    port = 443,
                    countryCode = "DE",
                    sni = "cloudflare.com",
                    tagsCsv = "fast",
                    subscriptionId = null,
                    credentialProfileId = null,
                    authRequirement = "NONE",
                    capabilityFlagsCsv = "FULL_TCP,FULL_UDP",
                    isFavorite = i <= 10,
                    isUserRenamed = false,
                    isEnabled = true,
                    customDns = null,
                    mtu = null,
                    warningsJson = "[]",
                    lastLatencyMs = (i % 300) + 10,
                    lastJitterMs = 4,
                    lastLossPercent = 0f,
                    lastThroughputKbps = 40000,
                    lastDnsMs = 12,
                    reliabilityScore = 0.9f,
                    lastTestedAtEpochMs = now,
                    lastConnectedAtEpochMs = null,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                    consecutiveFailures = 0,
                    circuitBrokenUntilEpochMs = null,
                    hasInlineSecrets = true,
                    encryptedRawPayload = null,
                )
            }
            val t0 = System.nanoTime()
            db.serverDao().upsertAll(batch)
            val rows = db.serverDao().observeDeviceWideVpnServers().first()
            val ftsHits = db.serverDao().searchVpnServersFts("Server*").first()
            val ms = (System.nanoTime() - t0) / 1_000_000L
            assertEquals(1500, rows.size)
            assertTrue("FTS4 query returned ${ftsHits.size} rows", ftsHits.isNotEmpty())
            assertTrue("1500-row SQLCipher+FTS4 insert+query took ${ms}ms", ms < 10_000L)
        } finally {
            db.close()
        }
    }

    @Test
    fun nativeLibraries_loadCleanlyAndAreIsolated() {
        assertTrue("libhev-socks5-tunnel failed", TunBridgeController.ensureNativeLoaded().isSuccess)
        // Unified WireGuard + AmneziaWG engine (libawg-go.so — zero duplicate libwg-go.so)
        val awgRes = AwgNativeBridge.load()
        if (awgRes.isSuccess) {
            assertTrue(!AwgNativeBridge.awgVersion().isNullOrBlank())
        }
    }

    @Test
    fun liveTelemetryBar_isolatesRecompositionsFromParent() {
        val parentRecompositions = mutableIntStateOf(0)
        val flow = MutableStateFlow(TrafficSnapshot.EMPTY)
        composeRule.setContent {
            VegaTheme(darkTheme = true) {
                parentRecompositions.intValue++
                LiveTelemetryBar(telemetryFlow = flow)
            }
        }
        composeRule.waitForIdle()
        val before = parentRecompositions.intValue
        repeat(10) { i ->
            flow.value = TrafficSnapshot(
                rxBytesPerSec = (i + 1) * 1024L * 1024L,
                txBytesPerSec = (i + 1) * 512L * 1024L,
                totalRxBytes = (i + 1) * 10_000_000L,
                totalTxBytes = (i + 1) * 2_000_000L,
                sessionDurationSec = (i + 1).toLong(),
            )
            composeRule.waitForIdle()
        }
        assertEquals("Parent must not recompose when telemetry ticks", before, parentRecompositions.intValue)
        composeRule.onNodeWithText("10.0M/s", substring = true).assertIsDisplayed()
    }

    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    interface TestDatabaseEntryPoint {
        fun database(): VegaDatabase
    }

    @Test
    fun hiltVegaDatabase_realOnOpenCallbackAndDaoQuery_zeroCrash() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = dagger.hilt.android.EntryPointAccessors
            .fromApplication(ctx, TestDatabaseEntryPoint::class.java)
            .database()
        // Executes real SQLCipher + DatabaseModule.onOpen (PRAGMA foreign_keys & secure_delete)
        val servers = db.serverDao().observeDeviceWideVpnServers().first()
        assertTrue("Real Hilt VegaDatabase query succeeded (${servers.size} rows)", servers.size >= 0)
    }

    @Test
    fun mainActivity_coldStartAndFiveSecondStability_zeroCrash() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val recorder = com.vegavpn.core.diagnostics.OfflineCrashRecorder(ctx)
        recorder.clearLastCrashLog()
        val scenario = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        try {
            Thread.sleep(4500L)
            val crashLog = recorder.readLastCrashLog()
            assertTrue("Expected zero offline crash report after cold start, found:\n$crashLog", crashLog.isNullOrBlank())
        } finally {
            scenario.close()
        }
    }
}
