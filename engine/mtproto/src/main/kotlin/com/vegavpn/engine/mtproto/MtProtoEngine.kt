package com.vegavpn.engine.mtproto

import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.EngineCapabilities
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.EngineRuntimeStatus
import com.vegavpn.core.model.ErrorCode
import com.vegavpn.core.model.MtProtoSecretType
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProbeResult
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.RawConfigPayload
import com.vegavpn.core.model.ResolvedCredentials
import com.vegavpn.core.model.SecurityType
import com.vegavpn.core.model.TrafficSnapshot
import com.vegavpn.core.model.TransportType
import com.vegavpn.core.model.ValidationResult
import com.vegavpn.core.model.VegaError
import com.vegavpn.engine.api.ActiveSessionHandle
import com.vegavpn.engine.api.ConnectionRequest
import com.vegavpn.engine.api.EngineInitContext
import com.vegavpn.engine.api.SocketProtector
import com.vegavpn.engine.api.TunInterfaceProvider
import com.vegavpn.engine.api.VpnEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID

/**
 * Pure Kotlin MTProto Proxy Manager (strictly Application-Specific Proxy for Telegram).
 * Zero native bloat. Reference: https://github.com/9seconds/mtg (MIT) + tg://proxy spec.
 * NEVER creates a VpnService TUN or scores as a device-wide VPN.
 */
data class ParsedMtProtoSecret(
    val normalizedHex: String,
    val type: MtProtoSecretType,
    val fakeTlsSni: String? = null,
)

object MtProtoParser {
    private val hexRegex = Regex("^[0-9a-fA-F]+$")

    fun parseSecret(rawSecret: String): Result<ParsedMtProtoSecret> {
        val secret = rawSecret.trim()
        if (secret.isEmpty()) return Result.failure(IllegalArgumentException("Empty MTProto secret"))

        // Some links pass base64url secrets; decode cleanly to hex when needed
        val hexCandidate = if (hexRegex.matches(secret)) {
            secret.lowercase()
        } else {
            runCatching {
                val padded = secret.replace('-', '+').replace('_', '/').let {
                    val rem = it.length % 4
                    if (rem == 0) it else it + "=".repeat(4 - rem)
                }
                val bytes = java.util.Base64.getDecoder().decode(padded)
                bytes.joinToString("") { "%02x".format(it) }
            }.getOrElse {
                return Result.failure(IllegalArgumentException("MTProto secret must be hex or base64url"))
            }
        }

        return when {
            hexCandidate.length == 32 -> {
                Result.success(ParsedMtProtoSecret(hexCandidate, MtProtoSecretType.STANDARD))
            }
            hexCandidate.length == 34 && hexCandidate.startsWith("dd") -> {
                Result.success(ParsedMtProtoSecret(hexCandidate, MtProtoSecretType.PADDED_DD))
            }
            hexCandidate.length >= 36 && hexCandidate.startsWith("ee") && hexCandidate.length % 2 == 0 -> {
                val domainHex = hexCandidate.substring(34)
                val domainBytes = domainHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                val sni = String(domainBytes, StandardCharsets.UTF_8)
                if (sni.isBlank() || !sni.contains('.') || sni.any { it.code < 33 || it.code > 126 }) {
                    return Result.failure(IllegalArgumentException("Invalid Fake-TLS (ee) SNI domain in MTProto secret"))
                }
                Result.success(ParsedMtProtoSecret(hexCandidate, MtProtoSecretType.FAKE_TLS_EE, sni))
            }
            else -> Result.failure(
                IllegalArgumentException("Unsupported MTProto secret length (${hexCandidate.length} hex chars). Expected 32 (std), 34 (dd), or 36+ (ee)."),
            )
        }
    }

    fun isMtProtoUri(input: String): Boolean {
        val t = input.trim().lowercase()
        return t.startsWith("tg://proxy?") || t.startsWith("https://t.me/proxy?") || t.startsWith("http://t.me/proxy?")
    }

    fun parseUri(raw: String, sourceLabel: String = "mtproto"): Result<NormalizedServerProfile> {
        val trimmed = raw.trim()
        if (!isMtProtoUri(trimmed)) {
            return Result.failure(IllegalArgumentException("Not a valid tg://proxy or t.me/proxy link"))
        }
        val query = trimmed.substringAfter('?', "")
        val params = query.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val k = URLDecoder.decode(part.substring(0, idx), "UTF-8").lowercase()
            val v = URLDecoder.decode(part.substring(idx + 1), "UTF-8")
            k to v
        }.toMap()

        val server = params["server"]?.trim().orEmpty()
        val port = params["port"]?.toIntOrNull() ?: -1
        val rawSecret = params["secret"]?.trim().orEmpty()
        if (server.isBlank()) return Result.failure(IllegalArgumentException("Missing 'server' parameter"))
        if (port !in 1..65535) return Result.failure(IllegalArgumentException("Invalid port: $port"))

        val parsedSecret = parseSecret(rawSecret).getOrElse { return Result.failure(it) }
        val transport = when (parsedSecret.type) {
            MtProtoSecretType.STANDARD -> TransportType.MTPROTO_STANDARD
            MtProtoSecretType.PADDED_DD -> TransportType.MTPROTO_DD
            MtProtoSecretType.FAKE_TLS_EE -> TransportType.MTPROTO_EE
        }
        val security = if (parsedSecret.type == MtProtoSecretType.FAKE_TLS_EE) SecurityType.TLS else SecurityType.NONE
        val canonical = "mtproto|$server|$port|${parsedSecret.normalizedHex}"
        val hash = sha256Hex(canonical)
        val displaySecret = "${parsedSecret.normalizedHex.take(6)}…${parsedSecret.normalizedHex.takeLast(4)}"
        val name = params["name"]?.takeIf { it.isNotBlank() }
            ?: "MTProto $server:$port${parsedSecret.fakeTlsSni?.let { " ($it)" } ?: ""}"

        return Result.success(
            NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = hash,
                name = name,
                engineId = EngineId.MTPROTO,
                protocol = ProtocolType.MTPROTO,
                transport = transport,
                security = security,
                host = server,
                port = port,
                sni = parsedSecret.fakeTlsSni,
                tags = listOf("telegram", "app-proxy"),
                capabilityFlags = setOf(CapabilityFlag.APP_SPECIFIC_ONLY, CapabilityFlag.FULL_TCP),
                mtProtoSecretType = parsedSecret.type,
                mtProtoDisplaySecret = displaySecret,
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    fun buildTelegramDeepLink(host: String, port: Int, secretHex: String): String {
        val s = URLEncoder.encode(host, "UTF-8")
        val sec = URLEncoder.encode(secretHex, "UTF-8")
        return "tg://proxy?server=$s&port=$port&secret=$sec"
    }

    fun buildHttpsDeepLink(host: String, port: Int, secretHex: String): String {
        val s = URLEncoder.encode(host, "UTF-8")
        val sec = URLEncoder.encode(secretHex, "UTF-8")
        return "https://t.me/proxy?server=$s&port=$port&secret=$sec"
    }

    private fun sha256Hex(input: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

class MtProtoEngine : VpnEngine {
    override val id: EngineId = EngineId.MTPROTO
    override val displayName: String = EngineId.MTPROTO.displayName
    override val engineVersion: String = "1.0-kotlin (mtg v2.3.0 spec)"
    override val capabilities: EngineCapabilities = EngineCapabilities(
        flags = setOf(CapabilityFlag.APP_SPECIFIC_ONLY, CapabilityFlag.FULL_TCP),
        supportsPerAppSplitTunnel = false,
        supportsCustomDns = false,
        usesTunBridge = false,
        supportedProtocols = setOf("MTProto"),
    )

    private val _statusFlow = MutableStateFlow(EngineRuntimeStatus(id))
    override val statusFlow: StateFlow<EngineRuntimeStatus> = _statusFlow.asStateFlow()

    private val _statsFlow = MutableStateFlow(TrafficSnapshot.EMPTY)
    override val statsFlow: StateFlow<TrafficSnapshot> = _statsFlow.asStateFlow()

    override suspend fun initialize(context: EngineInitContext): Result<Unit> = Result.success(Unit)

    override suspend fun validateConfiguration(raw: RawConfigPayload): ValidationResult {
        val parsed = MtProtoParser.parseUri(raw.content, raw.sourceLabel)
        return parsed.fold(
            onSuccess = {
                ValidationResult(isValid = true, engineId = EngineId.MTPROTO)
            },
            onFailure = {
                ValidationResult(isValid = false, engineId = EngineId.MTPROTO, errors = listOf(it.message ?: "Invalid MTProto link"))
            },
        )
    }

    override suspend fun parseMetadata(raw: RawConfigPayload): Result<NormalizedServerProfile> =
        MtProtoParser.parseUri(raw.content, raw.sourceLabel)

    override suspend fun exportConfiguration(profile: NormalizedServerProfile, includeSecrets: Boolean): Result<String> {
        val placeholder = profile.mtProtoDisplaySecret ?: "00000000000000000000000000000000"
        return Result.success(MtProtoParser.buildTelegramDeepLink(profile.host, profile.port, placeholder))
    }

    override suspend fun probeHealth(
        profile: NormalizedServerProfile,
        credentials: ResolvedCredentials?,
        timeoutMs: Long,
    ): ProbeResult = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        val result = runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(profile.host, profile.port), timeoutMs.toInt().coerceIn(500, 10_000))
            }
            val rtt = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
            ProbeResult(
                serverId = profile.id,
                reachable = true,
                latencyMs = rtt,
                probeMethod = if (profile.mtProtoSecretType == MtProtoSecretType.FAKE_TLS_EE) "mtproto-ee-tcp" else "mtproto-tcp",
            )
        }
        result.getOrElse { err ->
            ProbeResult(
                serverId = profile.id,
                reachable = false,
                lossPercent = 100f,
                probeMethod = "mtproto-tcp",
                error = err.message ?: "TCP unreachable",
            )
        }
    }

    override suspend fun startConnection(
        request: ConnectionRequest,
        tunProvider: TunInterfaceProvider,
        protector: SocketProtector,
    ): Result<ActiveSessionHandle> {
        return Result.failure(
            IllegalStateException(
                VegaError(
                    code = ErrorCode.UNSUPPORTED_OPTION,
                    message = "MTProto is a Telegram-only App-Specific Proxy and cannot start a device-wide VPN tunnel.",
                    engineId = EngineId.MTPROTO,
                ).message,
            ),
        )
    }

    override suspend fun stopConnection(): Result<Unit> = Result.success(Unit)
    override suspend fun dispose() = Unit
}
