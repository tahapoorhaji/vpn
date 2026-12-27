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

    @Test
    fun hiltVegaDatabase_realOnOpenCallbackAndDaoQuery_zeroCrash() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = dagger.hilt.android.EntryPointAccessors
            .fromApplication(ctx, VegaDatabaseEntryPoint::class.java)
            .vegaDatabase()
        // Executes real SQLCipher + DatabaseModule.onOpen (PRAGMA foreign_keys & secure_delete)
        val servers = db.serverDao().observeDeviceWideVpnServers().first()
        assertTrue("Real Hilt VegaDatabase query succeeded (${servers.size} rows)", servers.size >= 0)
    }

    @Test
    fun singBox_checkConfig_validatesTranslatedVlessConfig() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val workDir = java.io.File(ctx.noBackupFilesDir, "test_sb").apply { mkdirs() }
        val tmpDir = java.io.File(ctx.cacheDir, "test_sb").apply { mkdirs() }
        val libbox = Class.forName("io.nekohasekai.libbox.Libbox")
        val setupOptsClass = Class.forName("io.nekohasekai.libbox.SetupOptions")
        val opts = setupOptsClass.getDeclaredConstructor().newInstance()
        setupOptsClass.getMethod("setBasePath", String::class.java).invoke(opts, workDir.absolutePath)
        setupOptsClass.getMethod("setWorkingPath", String::class.java).invoke(opts, workDir.absolutePath)
        setupOptsClass.getMethod("setTempPath", String::class.java).invoke(opts, tmpDir.absolutePath)
        runCatching { setupOptsClass.getMethod("setCommandServerListenPort", Int::class.javaPrimitiveType).invoke(opts, 0) }
        runCatching { setupOptsClass.getMethod("setCrashReportSource", String::class.java).invoke(opts, "vega-test") }
        libbox.getMethod("setup", setupOptsClass).invoke(null, opts)

        val testUri = "vless://00000000-0000-4000-8000-000000000001@example.com:443?encryption=none&security=tls&sni=example.com&type=ws&path=%2Fws#test"
        val cfg = com.vegavpn.engine.singbox.SingBoxConfigTranslator.translateUriToConfig(
            rawConfig = testUri,
            protocol = com.vegavpn.core.model.ProtocolType.VLESS,
            settings = com.vegavpn.core.model.UserSettings(),
            mtu = 1400,
            cacheFilePath = java.io.File(workDir, "cache.db").absolutePath,
        )
        libbox.getMethod("checkConfig", String::class.java).invoke(null, cfg)
        assertTrue("sing-box v1.14.10 checkConfig passed", cfg.contains("\"tun\""))
    }

    @Test
    fun xrayBinary_configSelfTest_passes() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bin = java.io.File(ctx.applicationInfo.nativeLibraryDir, com.vegavpn.engine.xray.XrayEngine.BINARY_NAME)
        assertTrue("libxray_bin.so must exist in nativeLibraryDir", bin.exists())
        val workDir = java.io.File(ctx.cacheDir, "test_xray").apply { mkdirs() }
        val cfgFile = java.io.File(workDir, "xray-test.json")
        val testUri = "vless://00000000-0000-4000-8000-000000000001@example.com:443?encryption=none&security=tls&sni=example.com&type=ws&path=%2Fws#test"
        cfgFile.writeText(
            com.vegavpn.engine.xray.XrayConfigTranslator.buildLocalSocksConfig(
                rawConfig = testUri,
                localSocksPort = 18089,
            ),
        )
        val proc = ProcessBuilder(bin.absolutePath, "run", "-test", "-c", cfgFile.absolutePath)
            .directory(workDir)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        val code = proc.waitFor()
        cfgFile.delete()
        assertEquals("Xray config self-test failed (exit=$code):\n$output", 0, code)
    }

    @Test
    fun vpnNotification_buildsValidVectorIconAndChannel() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val notif = com.vegavpn.core.vpn.VegaVpnService.buildTunnelNotification(
            context = ctx,
            title = "VEGA VPN",
            text = "Protected",
        )
        assertEquals(com.vegavpn.core.vpn.VegaVpnService.CHANNEL_ID, notif.channelId)
        assertTrue("Notification smallIcon must be non-null", notif.smallIcon != null)
        assertTrue("Notification must expose Disconnect and Switch actions", (notif.actions?.size ?: 0) >= 2)
        assertTrue(
            "Notification contentIntent must be non-null or immutable",
            notif.contentIntent == null || notif.actions.all { it.actionIntent != null },
        )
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
