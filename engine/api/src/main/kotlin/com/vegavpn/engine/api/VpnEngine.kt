package com.vegavpn.engine.api

import android.content.Context
import android.os.ParcelFileDescriptor
import com.vegavpn.core.model.EngineCapabilities
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.EngineRuntimeStatus
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProbeResult
import com.vegavpn.core.model.RawConfigPayload
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.core.model.TunOptions
import com.vegavpn.core.model.UserSettings
import com.vegavpn.core.model.ValidationResult
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Provides Android VpnService TUN file descriptors owned strictly by VegaVpnService.
 * Native engines NEVER register their own VpnService.
 */
interface TunInterfaceProvider {
    fun openTun(options: TunOptions): Result<ParcelFileDescriptor>
    fun setUnderlyingNetworkReady()
    fun updateBlackholeMode(enabled: Boolean): Result<Unit>
}

/**
 * Protects outbound engine sockets from looping back into the active TUN interface.
 */
interface SocketProtector {
    fun protectSocket(fd: Int): Boolean
}

data class EngineInitContext(
    val appContext: Context,
    val workingDir: File,
    val cacheDir: File,
    val isLowRamDevice: Boolean,
    val logger: (level: String, tag: String, message: String) -> Unit,
)

data class ConnectionRequest(
    val sessionId: String,
    val profile: NormalizedServerProfile,
    val rawConfig: String,
    val credentials: ResolvedCredentials?,
    val settings: UserSettings,
    val isLowRamDevice: Boolean,
)

data class ActiveSessionHandle(
    val sessionId: String,
    val engineId: EngineId,
    val localSocksPort: Int? = null,
    val usesTunBridge: Boolean = false,
    val effectiveMtu: Int = 1400,
    val hasIpv6: Boolean = false,
)

interface VpnEngine {
    val id: EngineId
    val displayName: String
    val engineVersion: String
    val capabilities: EngineCapabilities

    suspend fun initialize(context: EngineInitContext): Result<Unit>
    suspend fun validateConfiguration(raw: RawConfigPayload): ValidationResult
    suspend fun parseMetadata(raw: RawConfigPayload): Result<NormalizedServerProfile>
    suspend fun exportConfiguration(profile: NormalizedServerProfile, includeSecrets: Boolean): Result<String>
    suspend fun probeHealth(
        profile: NormalizedServerProfile,
        credentials: ResolvedCredentials?,
        timeoutMs: Long,
    ): ProbeResult

    suspend fun startConnection(
        request: ConnectionRequest,
        tunProvider: TunInterfaceProvider,
        protector: SocketProtector,
    ): Result<ActiveSessionHandle>

    suspend fun stopConnection(): Result<Unit>

    val statusFlow: StateFlow<EngineRuntimeStatus>
    val statsFlow: StateFlow<TrafficSnapshot>

    suspend fun dispose()
}

/**
 * Runtime self-check metadata reported in the Engine Library screen.
 */
data class NativeLibraryStatus(
    val engineId: EngineId,
    val libraryName: String,
    val loaded: Boolean,
    val versionText: String,
    val detail: String,
)
