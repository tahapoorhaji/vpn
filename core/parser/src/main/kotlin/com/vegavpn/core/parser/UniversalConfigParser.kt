package com.vegavpn.core.parser

import com.vegavpn.core.model.AuthRequirement
import com.vegavpn.core.model.CapabilityFlag
import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ImportItemResult
import com.vegavpn.core.model.ImportReport
import com.vegavpn.core.model.NormalizedServerProfile
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.SecurityType
import com.vegavpn.core.model.TransportType
import com.vegavpn.engine.mtproto.MtProtoParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID

/**
 * Pure parser outputs ready for deduplication & encrypted Room commit.
 */
data class ParsedConfigCandidate(
    val profile: NormalizedServerProfile,
    val rawConfig: String,
    val sourceLabel: String,
)

/**
 * Universal 10-step auto-detecting configuration parser covering:
 * - Proxy URIs: vless://, vmess://, trojan://, ss://, hy2://, hysteria2://, tuic://, anytls://, socks://, socks5://, http(s)://
 * - Telegram: tg://proxy, https://t.me/proxy (strictly routed to MTPROTO)
 * - OpenVPN (.ovpn) — lossless preservation + deprecated directive warnings
 * - WireGuard (.conf) & AmneziaWG (.conf) — distinct auto-routing + Jmax < MTU check
 * - sing-box JSON, Xray JSON, SIP008 JSON
 * - Clash / Mihomo YAML (lightweight line/block parser without heavy reflection libs)
 * - Base64-encoded bundles
 */
object UniversalConfigParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val awgKeys = setOf(
        "jc", "jmin", "jmax", "s1", "s2", "s3", "s4",
        "h1", "h2", "h3", "h4", "i1", "i2", "i3", "i4", "i5",
        "disablecookies", "headerprotectionkey", "randomtrailers",
    )
    private val proxySchemes = listOf(
        "vless://", "vmess://", "trojan://", "ss://",
        "hy2://", "hysteria2://", "tuic://", "anytls://",
        "socks://", "socks5://", "socks5h://", "tg://proxy?",
        "https://t.me/proxy?", "http://t.me/proxy?",
    )

    fun parseBatch(
        rawInput: String,
        sourceLabel: String = "import",
        subscriptionId: String? = null,
    ): Pair<List<ParsedConfigCandidate>, ImportReport> {
        val t0 = System.currentTimeMillis()
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            val report = ImportReport(0, 0, 0, 0, 1, 0, listOf(
                ImportItemResult(sourceLabel, ImportItemResult.Status.FAILED, message = "Input is empty"),
            ), 0L)
            return emptyList<ParsedConfigCandidate>() to report
        }

        // Unwrap pure Base64 bundle if applicable
        val expandedText = maybeDecodeBase64Bundle(trimmed)

        val candidates = mutableListOf<ParsedConfigCandidate>()
        val items = mutableListOf<ImportItemResult>()

        when {
            looksLikeOpenVpn(expandedText) -> {
                handleSingle(parseOpenVpn(expandedText, sourceLabel, subscriptionId), sourceLabel, candidates, items)
            }
            looksLikeWireGuardConfig(expandedText) -> {
                handleSingle(parseWireGuardOrAwg(expandedText, sourceLabel, subscriptionId), sourceLabel, candidates, items)
            }
            expandedText.startsWith("{") || expandedText.startsWith("[") -> {
                parseJsonBundle(expandedText, sourceLabel, subscriptionId, candidates, items)
            }
            looksLikeClashYaml(expandedText) -> {
                parseClashYaml(expandedText, sourceLabel, subscriptionId, candidates, items)
            }
            else -> {
                val lines = expandedText.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
                    .toList()
                for ((idx, line) in lines.withIndex()) {
                    val label = if (lines.size == 1) sourceLabel else "$sourceLabel#${idx + 1}"
                    handleSingle(parseSingleUri(line, label, subscriptionId), label, candidates, items)
                }
            }
        }

        val failedCount = items.count { it.status == ImportItemResult.Status.FAILED }
        val warningCount = items.sumOf { it.warnings.size }
        val report = ImportReport(
            totalFound = items.size,
            importedCount = candidates.size,
            updatedCount = 0,
            duplicateCount = 0,
            failedCount = failedCount,
            warningCount = warningCount,
            items = items,
            durationMs = (System.currentTimeMillis() - t0).coerceAtLeast(0L),
        )
        return candidates to report
    }

    private fun handleSingle(
        result: Result<ParsedConfigCandidate>,
        label: String,
        candidates: MutableList<ParsedConfigCandidate>,
        items: MutableList<ImportItemResult>,
    ) {
        result.fold(
            onSuccess = { cand ->
                candidates.add(cand)
                items.add(
                    ImportItemResult(
                        sourceLabel = label,
                        status = ImportItemResult.Status.IMPORTED,
                        serverName = cand.profile.name,
                        engineId = cand.profile.engineId,
                        protocol = cand.profile.protocol,
                        message = "Parsed for ${cand.profile.engineId.shortLabel}",
                        warnings = cand.profile.warnings,
                    ),
                )
            },
            onFailure = { err ->
                items.add(
                    ImportItemResult(
                        sourceLabel = label,
                        status = ImportItemResult.Status.FAILED,
                        message = err.message ?: "Unrecognized format",
                    ),
                )
            },
        )
    }

    fun maybeDecodeBase64Bundle(text: String): String {
        val compact = text.replace("\\s".toRegex(), "")
        if (compact.length < 16) return text
        if (proxySchemes.any { text.contains(it, ignoreCase = true) }) return text
        if (looksLikeOpenVpn(text) || looksLikeWireGuardConfig(text) || text.startsWith("{") || text.startsWith("[")) return text
        if (looksLikeClashYaml(text)) return text
        val normalized = compact.replace('-', '+').replace('_', '/').let {
            val rem = it.length % 4
            if (rem == 0) it else it + "=".repeat(4 - rem)
        }
        return runCatching {
            val decoded = String(Base64.getDecoder().decode(normalized), StandardCharsets.UTF_8)
            if (proxySchemes.any { decoded.contains(it, ignoreCase = true) } || looksLikeClashYaml(decoded) || decoded.trimStart().startsWith("{")) {
                decoded
            } else {
                text
            }
        }.getOrDefault(text)
    }

    fun looksLikeOpenVpn(text: String): Boolean {
        val low = text.lowercase()
        return (low.contains("remote ") || low.contains("<ca>") || low.contains("<connection>")) &&
            (low.contains("client") || low.contains("dev tun") || low.contains("proto ") || low.contains("cipher ") || low.contains("auth-user-pass"))
    }

    fun looksLikeWireGuardConfig(text: String): Boolean =
        text.contains("[Interface]", ignoreCase = true) && text.contains("[Peer]", ignoreCase = true)

    fun looksLikeClashYaml(text: String): Boolean =
        Regex("""(?m)^proxies:\s*$""").containsMatchIn(text)

    fun parseSingleUri(
        uriText: String,
        sourceLabel: String,
        subscriptionId: String?,
    ): Result<ParsedConfigCandidate> = runCatching {
        val lower = uriText.lowercase()
        when {
            MtProtoParser.isMtProtoUri(uriText) -> {
                val p = MtProtoParser.parseUri(uriText, sourceLabel).getOrThrow()
                    .copy(subscriptionId = subscriptionId)
                ParsedConfigCandidate(p, uriText, sourceLabel)
            }
            lower.startsWith("vless://") -> parseVless(uriText, sourceLabel, subscriptionId)
            lower.startsWith("vmess://") -> parseVmess(uriText, sourceLabel, subscriptionId)
            lower.startsWith("trojan://") -> parseTrojan(uriText, sourceLabel, subscriptionId)
            lower.startsWith("ss://") -> parseShadowsocks(uriText, sourceLabel, subscriptionId)
            lower.startsWith("hy2://") || lower.startsWith("hysteria2://") -> parseHysteria2(uriText, sourceLabel, subscriptionId)
            lower.startsWith("tuic://") -> parseTuic(uriText, sourceLabel, subscriptionId)
            lower.startsWith("anytls://") -> parseAnyTls(uriText, sourceLabel, subscriptionId)
            lower.startsWith("socks://") || lower.startsWith("socks5://") || lower.startsWith("socks5h://") ->
                parseGenericProxy(uriText, ProtocolType.SOCKS5, sourceLabel, subscriptionId)
            lower.startsWith("http://") || lower.startsWith("https://") ->
                parseGenericProxy(uriText, ProtocolType.HTTP_PROXY, sourceLabel, subscriptionId)
            else -> throw IllegalArgumentException("Unsupported URI scheme")
        }
    }

    private fun parseVless(raw: String, sourceLabel: String, subId: String?): ParsedConfigCandidate {
        val uri = parseLooseUri(raw)
        val uuid = uri.userInfo.orEmpty()
        require(uuid.isNotBlank()) { "VLESS missing UUID" }
        val host = uri.host.orEmpty()
        require(host.isNotBlank()) { "VLESS missing host" }
        require(uri.port in 1..65535) { "VLESS invalid port: ${uri.port}" }
        val q = parseQuery(uri.rawQuery)
        val type = q["type"]?.lowercase() ?: "tcp"
        val securityParam = q["security"]?.lowercase() ?: "none"
        val flow = q["flow"].orEmpty()

        val transport = mapTransport(type)
        val security = when {
            securityParam == "reality" -> SecurityType.REALITY
            flow.contains("vision", ignoreCase = true) -> SecurityType.XTLS_VISION
            securityParam == "tls" -> SecurityType.TLS
            else -> SecurityType.NONE
        }
        // Auto-engine routing: XHTTP / SplitHTTP -> Xray-core slim; everything else -> sing-box
        val engine = if (transport == TransportType.XHTTP || !q["extra"].isNullOrBlank()) {
            EngineId.XRAY
        } else {
            EngineId.SING_BOX
        }
        val flags = buildSet {
            add(CapabilityFlag.FULL_TCP)
            add(CapabilityFlag.FULL_UDP)
            add(CapabilityFlag.DOMAIN_SPLIT_ROUTING)
            add(CapabilityFlag.ENCRYPTED_DNS)
            if (security != SecurityType.NONE) add(CapabilityFlag.TLS_ENCRYPTED)
            if (security == SecurityType.REALITY) add(CapabilityFlag.OBFUSCATED)
            if (engine == EngineId.XRAY) add(CapabilityFlag.XHTTP_TRANSPORT)
            if (security == SecurityType.NONE) add(CapabilityFlag.PLAIN_TEXT_PROXY)
        }
        val warnings = mutableListOf<String>()
        if (security == SecurityType.NONE) warnings.add("VLESS connection has no TLS/REALITY encryption")

        val name = decodeFragment(uri.rawFragment) ?: "VLESS $host:${uri.port}"
        return ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("vless|$host|${uri.port}|$uuid|$type|$securityParam|${q["sni"] ?: ""}|${q["path"] ?: ""}"),
                name = name,
                engineId = engine,
                protocol = ProtocolType.VLESS,
                transport = transport,
                security = security,
                host = host,
                port = uri.port,
                sni = q["sni"] ?: q["host"],
                subscriptionId = subId,
                capabilityFlags = flags,
                warnings = warnings,
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseVmess(raw: String, sourceLabel: String, subId: String?): ParsedConfigCandidate {
        val b64 = raw.substringAfter("://").substringBefore('#').trim()
        val padded = b64.replace('-', '+').replace('_', '/').let {
            val rem = it.length % 4
            if (rem == 0) it else it + "=".repeat(4 - rem)
        }
        val decoded = String(Base64.getDecoder().decode(padded), StandardCharsets.UTF_8)
        val obj = json.parseToJsonElement(decoded).jsonObject
        val host = obj["add"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val port = obj["port"]?.jsonPrimitive?.intOrNull ?: obj["port"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: -1
        val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        require(host.isNotBlank() && port in 1..65535 && id.isNotBlank()) { "Invalid VMess JSON fields" }
        val net = obj["net"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: "tcp"
        val tls = obj["tls"]?.jsonPrimitive?.contentOrNull?.lowercase() == "tls"
        val name = obj["ps"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "VMess $host:$port"
        val sni = obj["sni"]?.jsonPrimitive?.contentOrNull ?: obj["host"]?.jsonPrimitive?.contentOrNull
        val transport = mapTransport(net)
        val engine = if (transport == TransportType.XHTTP) EngineId.XRAY else EngineId.SING_BOX
        return ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("vmess|$host|$port|$id|$net|$tls|${obj["path"]?.jsonPrimitive?.contentOrNull ?: ""}"),
                name = name,
                engineId = engine,
                protocol = ProtocolType.VMESS,
                transport = transport,
                security = if (tls) SecurityType.TLS else SecurityType.NONE,
                host = host,
                port = port,
                sni = sni,
                subscriptionId = subId,
                capabilityFlags = buildSet {
                    add(CapabilityFlag.FULL_TCP)
                    add(CapabilityFlag.FULL_UDP)
                    add(CapabilityFlag.DOMAIN_SPLIT_ROUTING)
                    add(CapabilityFlag.ENCRYPTED_DNS)
                    if (tls) add(CapabilityFlag.TLS_ENCRYPTED) else add(CapabilityFlag.AEAD_CIPHER)
                },
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseTrojan(raw: String, sourceLabel: String, subId: String?): ParsedConfigCandidate {
        val uri = parseLooseUri(raw)
        val password = uri.userInfo.orEmpty()
        val host = uri.host.orEmpty()
        require(password.isNotBlank() && host.isNotBlank() && uri.port in 1..65535) { "Invalid Trojan URI" }
        val q = parseQuery(uri.rawQuery)
        val transport = mapTransport(q["type"]?.lowercase() ?: "tcp")
        val security = if (q["security"]?.lowercase() == "reality") SecurityType.REALITY else SecurityType.TLS
        val name = decodeFragment(uri.rawFragment) ?: "Trojan $host:${uri.port}"
        return ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("trojan|$host|${uri.port}|$password|${q["sni"] ?: ""}|${q["type"] ?: ""}"),
                name = name,
                engineId = if (transport == TransportType.XHTTP) EngineId.XRAY else EngineId.SING_BOX,
                protocol = ProtocolType.TROJAN,
                transport = transport,
                security = security,
                host = host,
                port = uri.port,
                sni = q["sni"] ?: q["peer"],
                subscriptionId = subId,
                capabilityFlags = setOf(
                    CapabilityFlag.FULL_TCP,
                    CapabilityFlag.FULL_UDP,
                    CapabilityFlag.DOMAIN_SPLIT_ROUTING,
                    CapabilityFlag.TLS_ENCRYPTED,
                    CapabilityFlag.ENCRYPTED_DNS,
                ),
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseShadowsocks(raw: String, sourceLabel: String, subId: String?): ParsedConfigCandidate {
        val fragment = raw.substringAfter('#', "").takeIf { it.isNotEmpty() }?.let { URLDecoder.decode(it, "UTF-8") }
        val withoutFrag = raw.substringBefore('#').substringAfter("ss://")
        val (method, password, host, port) = if (withoutFrag.contains('@')) {
            val userPart = withoutFrag.substringBefore('@')
            val hostPart = withoutFrag.substringAfter('@').substringBefore('?')
            val decodedUser = if (userPart.contains(':')) userPart else decodeBase64Flexible(userPart)
            val m = decodedUser.substringBefore(':')
            val p = decodedUser.substringAfter(':')
            val h = if (hostPart.startsWith("[")) hostPart.substringBefore("]:").removePrefix("[") else hostPart.substringBeforeLast(':')
            val pt = hostPart.substringAfterLast(':').toIntOrNull() ?: -1
            listOf(m, p, h, pt.toString())
        } else {
            val decoded = decodeBase64Flexible(withoutFrag.substringBefore('?'))
            val userPart = decoded.substringBeforeLast('@')
            val hostPart = decoded.substringAfterLast('@')
            val m = userPart.substringBefore(':')
            val p = userPart.substringAfter(':')
            val h = if (hostPart.startsWith("[")) hostPart.substringBefore("]:").removePrefix("[") else hostPart.substringBeforeLast(':')
            val pt = hostPart.substringAfterLast(':').toIntOrNull() ?: -1
            listOf(m, p, h, pt.toString())
        }
        val portInt = port.toInt()
        require(host.isNotBlank() && portInt in 1..65535 && method.isNotBlank()) { "Invalid Shadowsocks URI" }
        val is2022 = method.startsWith("2022-", ignoreCase = true)
        val isAead = is2022 || method.contains("gcm", ignoreCase = true) || method.contains("poly1305", ignoreCase = true)
        val warnings = mutableListOf<String>()
        if (!isAead) warnings.add("Legacy non-AEAD Shadowsocks cipher '$method' is deprecated")
        return ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("ss|$host|$portInt|$method|$password"),
                name = fragment ?: "${if (is2022) "SS-2022" else "SS"} $host:$portInt",
                engineId = EngineId.SING_BOX,
                protocol = if (is2022) ProtocolType.SHADOWSOCKS_2022 else ProtocolType.SHADOWSOCKS,
                transport = TransportType.TCP,
                security = if (isAead) SecurityType.NOISE_AEAD else SecurityType.NONE,
                host = host,
                port = portInt,
                subscriptionId = subId,
                capabilityFlags = buildSet {
                    add(CapabilityFlag.FULL_TCP)
                    add(CapabilityFlag.FULL_UDP)
                    add(CapabilityFlag.DOMAIN_SPLIT_ROUTING)
                    if (isAead) add(CapabilityFlag.AEAD_CIPHER) else add(CapabilityFlag.PLAIN_TEXT_PROXY)
                    add(CapabilityFlag.ENCRYPTED_DNS)
                },
                warnings = warnings,
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseHysteria2(raw: String, sourceLabel: String, subId: String?): ParsedConfigCandidate {
        val uri = parseLooseUri(raw)
        val host = uri.host.orEmpty()
        require(host.isNotBlank() && uri.port in 1..65535) { "Invalid Hysteria2 URI" }
        val q = parseQuery(uri.rawQuery)
        val name = decodeFragment(uri.rawFragment) ?: "Hysteria2 $host:${uri.port}"
        return ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("hy2|$host|${uri.port}|${uri.userInfo ?: ""}|${q["sni"] ?: ""}"),
                name = name,
                engineId = EngineId.SING_BOX,
                protocol = ProtocolType.HYSTERIA2,
                transport = TransportType.QUIC,
                security = SecurityType.TLS,
                host = host,
                port = uri.port,
                sni = q["sni"],
                subscriptionId = subId,
                capabilityFlags = setOf(
                    CapabilityFlag.FULL_TCP,
                    CapabilityFlag.FULL_UDP,
                    CapabilityFlag.DOMAIN_SPLIT_ROUTING,
                    CapabilityFlag.TLS_ENCRYPTED,
                    CapabilityFlag.ENCRYPTED_DNS,
                    CapabilityFlag.OBFUSCATED,
                ),
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseTuic(raw: String, sourceLabel: String, subId: String?): ParsedConfigCandidate {
        val uri = parseLooseUri(raw)
        val host = uri.host.orEmpty()
        require(host.isNotBlank() && uri.port in 1..65535) { "Invalid TUIC URI" }
        val q = parseQuery(uri.rawQuery)
        return ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("tuic|$host|${uri.port}|${uri.userInfo ?: ""}|${q["sni"] ?: ""}"),
                name = decodeFragment(uri.rawFragment) ?: "TUIC $host:${uri.port}",
                engineId = EngineId.SING_BOX,
                protocol = ProtocolType.TUIC,
                transport = TransportType.QUIC,
                security = SecurityType.TLS,
                host = host,
                port = uri.port,
                sni = q["sni"],
                subscriptionId = subId,
                capabilityFlags = setOf(
                    CapabilityFlag.FULL_TCP,
                    CapabilityFlag.FULL_UDP,
                    CapabilityFlag.DOMAIN_SPLIT_ROUTING,
                    CapabilityFlag.TLS_ENCRYPTED,
                    CapabilityFlag.ENCRYPTED_DNS,
                ),
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseAnyTls(raw: String, sourceLabel: String, subId: String?): ParsedConfigCandidate {
        val uri = parseLooseUri(raw)
        val host = uri.host.orEmpty()
        require(host.isNotBlank() && uri.port in 1..65535) { "Invalid AnyTLS URI" }
        val q = parseQuery(uri.rawQuery)
        return ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("anytls|$host|${uri.port}|${uri.userInfo ?: ""}|${q["sni"] ?: ""}"),
                name = decodeFragment(uri.rawFragment) ?: "AnyTLS $host:${uri.port}",
                engineId = EngineId.SING_BOX,
                protocol = ProtocolType.ANYTLS,
                transport = TransportType.TCP,
                security = SecurityType.TLS,
                host = host,
                port = uri.port,
                sni = q["sni"],
                subscriptionId = subId,
                capabilityFlags = setOf(
                    CapabilityFlag.FULL_TCP,
                    CapabilityFlag.FULL_UDP,
                    CapabilityFlag.DOMAIN_SPLIT_ROUTING,
                    CapabilityFlag.TLS_ENCRYPTED,
                    CapabilityFlag.ENCRYPTED_DNS,
                ),
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseGenericProxy(raw: String, proto: ProtocolType, sourceLabel: String, subId: String?): ParsedConfigCandidate {
        val uri = parseLooseUri(raw)
        val host = uri.host.orEmpty()
        val port = if (uri.port in 1..65535) uri.port else if (raw.startsWith("https://")) 443 else 1080
        require(host.isNotBlank()) { "Missing proxy host" }
        val isTls = raw.startsWith("https://", ignoreCase = true)
        return ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("${proto.name}|$host|$port|${uri.userInfo ?: ""}"),
                name = decodeFragment(uri.rawFragment) ?: "${proto.label} $host:$port",
                engineId = EngineId.SING_BOX,
                protocol = proto,
                transport = TransportType.TCP,
                security = if (isTls) SecurityType.TLS else SecurityType.NONE,
                host = host,
                port = port,
                subscriptionId = subId,
                capabilityFlags = buildSet {
                    add(CapabilityFlag.FULL_TCP)
                    if (proto == ProtocolType.SOCKS5) add(CapabilityFlag.FULL_UDP)
                    if (isTls) add(CapabilityFlag.TLS_ENCRYPTED) else add(CapabilityFlag.PLAIN_TEXT_PROXY)
                },
                warnings = if (!isTls) listOf("Unencrypted proxy transport; excluded from Privacy profile") else emptyList(),
                hasInlineSecrets = !uri.userInfo.isNullOrBlank(),
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    /**
     * Lossless .ovpn parser. NEVER strips certs, keys, ciphers, or auth directives.
     */
    fun parseOpenVpn(raw: String, sourceLabel: String, subId: String?): Result<ParsedConfigCandidate> = runCatching {
        val lines = raw.lineSequence().map { it.trim() }.toList()
        val remoteLine = lines.firstOrNull { it.startsWith("remote ", ignoreCase = true) }
            ?: throw IllegalArgumentException("OpenVPN config missing 'remote' directive")
        val remoteParts = remoteLine.split(Regex("\\s+"))
        val host = remoteParts.getOrNull(1).orEmpty()
        val port = remoteParts.getOrNull(2)?.toIntOrNull() ?: 1194
        val protoToken = remoteParts.getOrNull(3)
            ?: lines.firstOrNull { it.startsWith("proto ", ignoreCase = true) }?.substringAfter(' ')?.trim()
            ?: "udp"
        val isTcp = protoToken.contains("tcp", ignoreCase = true)

        val warnings = mutableListOf<String>()
        if (lines.any { it.startsWith("comp-lzo", ignoreCase = true) }) {
            warnings.add("Deprecated OpenVPN 2.x directive 'comp-lzo' detected (OpenVPN 3 prefers compression disabled)")
        }
        if (lines.any { it.contains("BF-CBC", ignoreCase = true) || it.contains("DES-", ignoreCase = true) }) {
            warnings.add("Legacy weak cipher detected (BF-CBC/DES); modern servers require AES-GCM or ChaCha20-Poly1305")
        }
        if (lines.any { it.startsWith("ns-cert-type", ignoreCase = true) }) {
            warnings.add("Deprecated directive 'ns-cert-type' detected (use 'remote-cert-tls server')")
        }

        val security = when {
            raw.contains("<tls-crypt-v2>", ignoreCase = true) || lines.any { it.startsWith("tls-crypt-v2", ignoreCase = true) } ->
                SecurityType.OPENVPN_TLS_CRYPT_V2
            raw.contains("<tls-crypt>", ignoreCase = true) || lines.any { it.startsWith("tls-crypt", ignoreCase = true) } ->
                SecurityType.OPENVPN_TLS_CRYPT
            raw.contains("<tls-auth>", ignoreCase = true) || lines.any { it.startsWith("tls-auth", ignoreCase = true) } ->
                SecurityType.OPENVPN_TLS_AUTH
            else -> SecurityType.OPENVPN_CERT
        }
        val needsUserPass = lines.any {
            val l = it.lowercase()
            l == "auth-user-pass" || l.startsWith("auth-user-pass ")
        } && !raw.contains("<auth-user-pass>", ignoreCase = true)

        val hasInlineCertKey = raw.contains("<cert>", ignoreCase = true) && raw.contains("<key>", ignoreCase = true)
        val hasInlineCa = raw.contains("<ca>", ignoreCase = true)
        val authReq = when {
            needsUserPass -> AuthRequirement.REQUIRED_USER_PASS
            !hasInlineCertKey && !hasInlineCa -> AuthRequirement.REQUIRED_CERT_OR_KEY
            else -> AuthRequirement.NONE
        }

        val name = sourceLabel.substringAfterLast('/').substringBeforeLast('.').takeIf { it.isNotBlank() }
            ?: "OpenVPN $host:$port"

        ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("ovpn|$host|$port|$protoToken|${sha256(raw)}"),
                name = name,
                engineId = EngineId.OPENVPN3,
                protocol = ProtocolType.OPENVPN,
                transport = if (isTcp) TransportType.TCP else TransportType.UDP,
                security = security,
                host = host,
                port = port,
                subscriptionId = subId,
                authRequirement = authReq,
                capabilityFlags = setOf(
                    CapabilityFlag.FULL_TCP,
                    CapabilityFlag.FULL_UDP,
                    CapabilityFlag.TLS_ENCRYPTED,
                    CapabilityFlag.AEAD_CIPHER,
                    CapabilityFlag.ENCRYPTED_DNS,
                ).let { if (needsUserPass) it + CapabilityFlag.REQUIRES_CREDENTIALS else it },
                warnings = warnings,
                hasInlineSecrets = hasInlineCertKey || hasInlineCa,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    /**
     * Distinguishes stock WireGuard vs AmneziaWG by checking ANY AWG obfuscation parameter.
     * Enforces Jmax < MTU validation rule.
     */
    fun parseWireGuardOrAwg(raw: String, sourceLabel: String, subId: String?): Result<ParsedConfigCandidate> = runCatching {
        var section = ""
        val interfaceMap = mutableMapOf<String, String>()
        val peerEndpoints = mutableListOf<String>()
        var peerCount = 0

        raw.lineSequence().forEach { line ->
            val clean = line.substringBefore('#').trim()
            if (clean.isEmpty()) return@forEach
            if (clean.startsWith("[") && clean.endsWith("]")) {
                section = clean.lowercase()
                if (section == "[peer]") peerCount++
                return@forEach
            }
            val eqIdx = clean.indexOf('=')
            if (eqIdx <= 0) return@forEach
            val key = clean.substring(0, eqIdx).trim().lowercase()
            val value = clean.substring(eqIdx + 1).trim()
            when (section) {
                "[interface]" -> interfaceMap[key] = value
                "[peer]" -> if (key == "endpoint") peerEndpoints.add(value)
            }
        }

        require(!interfaceMap["privatekey"].isNullOrBlank()) { "WireGuard/AmneziaWG config missing PrivateKey" }
        require(peerCount >= 1 && peerEndpoints.isNotEmpty()) { "WireGuard/AmneziaWG config missing [Peer] Endpoint" }

        val firstEndpoint = peerEndpoints.first()
        val host = if (firstEndpoint.startsWith("[")) {
            firstEndpoint.substringBefore("]:").removePrefix("[")
        } else {
            firstEndpoint.substringBeforeLast(':')
        }
        val port = firstEndpoint.substringAfterLast(':').toIntOrNull() ?: 51820
        require(host.isNotBlank() && port in 1..65535) { "Invalid endpoint: $firstEndpoint" }

        val isAwg = interfaceMap.keys.any { it in awgKeys }
        val mtu = interfaceMap["mtu"]?.toIntOrNull() ?: if (isAwg) 1280 else 1420
        val warnings = mutableListOf<String>()
        if (isAwg) {
            val jmax = interfaceMap["jmax"]?.toIntOrNull()
            val jmin = interfaceMap["jmin"]?.toIntOrNull()
            if (jmax != null && jmax >= mtu) {
                warnings.add("AmneziaWG Jmax ($jmax) must be strictly less than interface MTU ($mtu) to avoid DPI-exposing fragmentation")
            }
            if (jmin != null && jmax != null && jmin > jmax) {
                throw IllegalArgumentException("AmneziaWG Jmin ($jmin) cannot exceed Jmax ($jmax)")
            }
        }

        val engine = if (isAwg) EngineId.AMNEZIAWG else EngineId.WIREGUARD
        val protocol = if (isAwg) ProtocolType.AMNEZIAWG else ProtocolType.WIREGUARD
        val baseName = sourceLabel.substringAfterLast('/').substringBeforeLast('.').takeIf { it.isNotBlank() }
        val name = baseName ?: "${protocol.label} $host:$port"
        val ipv6 = interfaceMap["address"]?.contains(':') == true

        ParsedConfigCandidate(
            profile = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("${engine.name}|$host|$port|${sha256(raw)}"),
                name = name,
                engineId = engine,
                protocol = protocol,
                transport = TransportType.UDP,
                security = SecurityType.NOISE_AEAD,
                host = host,
                port = port,
                mtu = mtu,
                subscriptionId = subId,
                tags = buildList {
                    if (isAwg) add("obfuscated")
                    if (peerCount > 1) add("multi-peer-$peerCount")
                },
                capabilityFlags = buildSet {
                    add(CapabilityFlag.FULL_TCP)
                    add(CapabilityFlag.FULL_UDP)
                    add(CapabilityFlag.AEAD_CIPHER)
                    add(CapabilityFlag.ENCRYPTED_DNS)
                    if (ipv6) add(CapabilityFlag.IPV6_NATIVE)
                    if (isAwg) add(CapabilityFlag.OBFUSCATED)
                },
                warnings = warnings,
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
            rawConfig = raw,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseJsonBundle(
        raw: String,
        sourceLabel: String,
        subId: String?,
        candidates: MutableList<ParsedConfigCandidate>,
        items: MutableList<ImportItemResult>,
    ) {
        val result = runCatching { json.parseToJsonElement(raw) }.getOrElse {
            items.add(ImportItemResult(sourceLabel, ImportItemResult.Status.FAILED, message = "Invalid JSON: ${it.message}"))
            return
        }
        val obj = result as? JsonObject ?: run {
            items.add(ImportItemResult(sourceLabel, ImportItemResult.Status.FAILED, message = "Unsupported JSON array root"))
            return
        }
        val outbounds = obj["outbounds"]?.jsonArray
        val servers = obj["servers"]?.jsonArray
        when {
            outbounds != null -> {
                val isXray = outbounds.any {
                    val o = it.jsonObject
                    o["protocol"] != null || o["streamSettings"] != null
                }
                val engine = if (isXray) EngineId.XRAY else EngineId.SING_BOX
                val firstRemote = outbounds.firstOrNull {
                    val t = it.jsonObject["type"]?.jsonPrimitive?.contentOrNull ?: it.jsonObject["protocol"]?.jsonPrimitive?.contentOrNull ?: ""
                    t !in setOf("direct", "block", "dns", "freedom", "blackhole", "selector", "urltest")
                }?.jsonObject
                val host = firstRemote?.get("server")?.jsonPrimitive?.contentOrNull ?: "custom-json"
                val port = firstRemote?.get("server_port")?.jsonPrimitive?.intOrNull ?: 443
                val name = "${engine.shortLabel} JSON ($host)"
                val p = NormalizedServerProfile(
                    id = UUID.randomUUID().toString(),
                    canonicalHash = sha256("json|${engine.name}|${sha256(raw)}"),
                    name = name,
                    engineId = engine,
                    protocol = ProtocolType.VLESS,
                    transport = TransportType.TCP,
                    security = SecurityType.TLS,
                    host = host,
                    port = port,
                    subscriptionId = subId,
                    capabilityFlags = setOf(
                        CapabilityFlag.FULL_TCP,
                        CapabilityFlag.FULL_UDP,
                        CapabilityFlag.DOMAIN_SPLIT_ROUTING,
                        CapabilityFlag.ENCRYPTED_DNS,
                    ),
                    hasInlineSecrets = true,
                    createdAtEpochMs = System.currentTimeMillis(),
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
                candidates.add(ParsedConfigCandidate(p, raw, sourceLabel))
                items.add(ImportItemResult(sourceLabel, ImportItemResult.Status.IMPORTED, p.name, engine, p.protocol, "Imported ${engine.shortLabel} JSON config"))
            }
            servers != null -> {
                // SIP008 Shadowsocks JSON
                servers.forEachIndexed { idx, elem ->
                    val s = elem.jsonObject
                    val host = s["server"]?.jsonPrimitive?.contentOrNull ?: return@forEachIndexed
                    val port = s["server_port"]?.jsonPrimitive?.intOrNull ?: return@forEachIndexed
                    val method = s["method"]?.jsonPrimitive?.contentOrNull ?: "aes-256-gcm"
                    val pass = s["password"]?.jsonPrimitive?.contentOrNull ?: ""
                    val remarks = s["remarks"]?.jsonPrimitive?.contentOrNull ?: "SIP008 $host:$port"
                    val userInfo = Base64.getUrlEncoder().withoutPadding().encodeToString("$method:$pass".toByteArray())
                    val ssUri = "ss://$userInfo@$host:$port#${java.net.URLEncoder.encode(remarks, "UTF-8")}"
                    handleSingle(parseSingleUri(ssUri, "$sourceLabel[$idx]", subId), "$sourceLabel[$idx]", candidates, items)
                }
            }
            else -> {
                items.add(ImportItemResult(sourceLabel, ImportItemResult.Status.FAILED, message = "JSON lacks 'outbounds' or SIP008 'servers'"))
            }
        }
    }

    private fun parseClashYaml(
        raw: String,
        sourceLabel: String,
        subId: String?,
        candidates: MutableList<ParsedConfigCandidate>,
        items: MutableList<ImportItemResult>,
    ) {
        val loaded: Any? = runCatching<Any?> {
            val settings = it.krzeminski.snakeyaml.engine.kmp.api.LoadSettings()
            it.krzeminski.snakeyaml.engine.kmp.api.Load(settings).loadOne(raw)
        }.getOrElse { err ->
            items.add(ImportItemResult(sourceLabel, ImportItemResult.Status.FAILED, message = "YAML parse error: ${err.message}"))
            return
        }
        val rootMap = loaded as? Map<*, *> ?: run {
            items.add(ImportItemResult(sourceLabel, ImportItemResult.Status.FAILED, message = "Clash YAML root must be a mapping"))
            return
        }
        val proxiesList = rootMap["proxies"] as? List<*> ?: run {
            items.add(ImportItemResult(sourceLabel, ImportItemResult.Status.FAILED, message = "Clash YAML missing 'proxies' list"))
            return
        }
        if (proxiesList.isEmpty()) {
            items.add(ImportItemResult(sourceLabel, ImportItemResult.Status.FAILED, message = "Clash YAML contained no proxy entries"))
            return
        }
        proxiesList.forEachIndexed { idx, entry ->
            val rawMap = entry as? Map<*, *> ?: return@forEachIndexed
            val map = rawMap.entries.associate { (k, v) -> k.toString().lowercase() to v?.toString().orEmpty() }
            val type = map["type"]?.lowercase().orEmpty()
            val host = map["server"].orEmpty()
            val port = map["port"]?.toIntOrNull() ?: -1
            val name = map["name"]?.takeIf { it.isNotBlank() } ?: "$type $host:$port"
            if (host.isBlank() || port !in 1..65535) {
                items.add(ImportItemResult("$sourceLabel[$idx]", ImportItemResult.Status.FAILED, message = "Invalid Clash proxy '$name'"))
                return@forEachIndexed
            }
            val proto = when (type) {
                "vless" -> ProtocolType.VLESS
                "vmess" -> ProtocolType.VMESS
                "trojan" -> ProtocolType.TROJAN
                "ss" -> ProtocolType.SHADOWSOCKS
                "hysteria2", "hy2" -> ProtocolType.HYSTERIA2
                "tuic" -> ProtocolType.TUIC
                "wireguard" -> ProtocolType.WIREGUARD
                "socks5" -> ProtocolType.SOCKS5
                "http" -> ProtocolType.HTTP_PROXY
                else -> ProtocolType.UNKNOWN
            }
            if (proto == ProtocolType.UNKNOWN) {
                items.add(ImportItemResult("$sourceLabel[$idx]", ImportItemResult.Status.FAILED, message = "Unsupported Clash type: $type"))
                return@forEachIndexed
            }
            val engine = if (proto == ProtocolType.WIREGUARD) EngineId.WIREGUARD else EngineId.SING_BOX
            val tlsEnabled = map["tls"].equals("true", ignoreCase = true)
            val p = NormalizedServerProfile(
                id = UUID.randomUUID().toString(),
                canonicalHash = sha256("clash|$type|$host|$port|$name"),
                name = name,
                engineId = engine,
                protocol = proto,
                transport = mapTransport(map["network"] ?: "tcp"),
                security = if (tlsEnabled) SecurityType.TLS else SecurityType.NONE,
                host = host,
                port = port,
                sni = map["servername"] ?: map["sni"],
                subscriptionId = subId,
                capabilityFlags = setOf(CapabilityFlag.FULL_TCP, CapabilityFlag.FULL_UDP, CapabilityFlag.DOMAIN_SPLIT_ROUTING),
                hasInlineSecrets = true,
                createdAtEpochMs = System.currentTimeMillis(),
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            val serializedEntry = kotlinx.serialization.json.buildJsonObject {
                map.forEach { (k, v) -> put(k, kotlinx.serialization.json.JsonPrimitive(v)) }
            }.toString()
            candidates.add(ParsedConfigCandidate(p, serializedEntry, "$sourceLabel[$idx]"))
            items.add(ImportItemResult("$sourceLabel[$idx]", ImportItemResult.Status.IMPORTED, p.name, engine, proto, "Imported from Clash YAML (snakeyaml-engine-kmp)"))
        }
    }

    private fun mapTransport(type: String): TransportType = when (type.lowercase()) {
        "ws", "websocket" -> TransportType.WS
        "grpc" -> TransportType.GRPC
        "httpupgrade" -> TransportType.HTTP_UPGRADE
        "xhttp", "splithttp" -> TransportType.XHTTP
        "h2", "http" -> TransportType.H2
        "quic", "h3" -> TransportType.QUIC
        "udp" -> TransportType.UDP
        else -> TransportType.TCP
    }

    private fun parseLooseUri(raw: String): URI {
        val sanitized = raw.replace(" ", "%20").replace("|", "%7C")
        return URI(sanitized)
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val k = URLDecoder.decode(part.substring(0, idx), "UTF-8").lowercase()
            val v = URLDecoder.decode(part.substring(idx + 1), "UTF-8")
            k to v
        }.toMap()
    }

    private fun decodeFragment(frag: String?): String? =
        frag?.takeIf { it.isNotBlank() }?.let {
            runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
        }

    private fun decodeBase64Flexible(input: String): String {
        val padded = input.replace('-', '+').replace('_', '/').let {
            val rem = it.length % 4
            if (rem == 0) it else it + "=".repeat(4 - rem)
        }
        return String(Base64.getDecoder().decode(padded), StandardCharsets.UTF_8)
    }

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
