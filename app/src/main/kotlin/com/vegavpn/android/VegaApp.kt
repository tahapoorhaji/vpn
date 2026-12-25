package com.vegavpn.android

import android.app.Application
import android.content.Context
import android.os.StrictMode
import android.util.Log
import com.vegavpn.core.database.VegaDatabase
import com.vegavpn.core.diagnostics.OfflineCrashRecorder
import com.vegavpn.core.diagnostics.VegaLogBuffer
import com.vegavpn.core.model.EngineId
import com.vegavpn.engine.amneziawg.AmneziaWgEngine
import com.vegavpn.engine.api.VpnEngine
import com.vegavpn.engine.arman.ArmanVpnEngine
import com.vegavpn.engine.openvpn.OpenVpn3Engine
import com.vegavpn.engine.singbox.SingBoxEngine
import com.vegavpn.engine.xray.XrayEngine
import dagger.MapKey
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import javax.inject.Singleton

@HiltAndroidApp
class VegaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 1. Install synchronous local-only redacted crash recorder FIRST (zero telemetry)
        OfflineCrashRecorder(this).installUncaughtHandler()

        // 2. Safely preload SQLCipher BEFORE any Hilt singleton opens VegaDatabase
        runCatching {
            System.loadLibrary("sqlcipher")
        }.onFailure { err ->
            Log.e("VegaApp", "SQLCipher native preload failed: ${err.message}", err)
        }

        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .build(),
            )
        }
        // Zero heavy VPN engine initialization in Application.onCreate().
        // All 5 native VPN engines remain 0% CPU / 0 resident child processes until requested.
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface VegaDatabaseEntryPoint {
    fun vegaDatabase(): VegaDatabase
}

@MapKey
annotation class EngineKey(val value: EngineId)

@Module
@InstallIn(SingletonComponent::class)
object AppEnginesModule {
    @Provides
    @Singleton
    fun provideLogBuffer(): VegaLogBuffer = VegaLogBuffer(maxEntries = 1000)

    @Provides
    @Singleton
    fun provideCrashRecorder(@ApplicationContext context: Context): OfflineCrashRecorder =
        OfflineCrashRecorder(context)

    @Provides @IntoMap @EngineKey(EngineId.SING_BOX) @Singleton
    fun provideSingBox(): VpnEngine = SingBoxEngine()

    @Provides @IntoMap @EngineKey(EngineId.XRAY) @Singleton
    fun provideXray(): VpnEngine = XrayEngine()

    @Provides @IntoMap @EngineKey(EngineId.OPENVPN3) @Singleton
    fun provideOpenVpn(): VpnEngine = OpenVpn3Engine()

    // Unified WireGuard + AmneziaWG engine powered by single libawg-go.so (zero duplicate wireguard-go)
    @Provides
    @Singleton
    fun provideUnifiedAwgEngine(): AmneziaWgEngine = AmneziaWgEngine()

    @Provides @IntoMap @EngineKey(EngineId.WIREGUARD) @Singleton
    fun provideWireGuard(unified: AmneziaWgEngine): VpnEngine = unified

    @Provides @IntoMap @EngineKey(EngineId.AMNEZIAWG) @Singleton
    fun provideAmneziaWg(unified: AmneziaWgEngine): VpnEngine = unified

    @Provides @IntoMap @EngineKey(EngineId.ARMAN_VPN) @Singleton
    fun provideArman(): VpnEngine = ArmanVpnEngine()
}
