package com.vegavpn.engine.singbox

import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.TransportType
import com.vegavpn.core.model.UserSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Translates VEGA proxy URIs (VLESS REALITY/Vision, VMess, Trojan, SS/SS-2022,
 * Hysteria2, TUIC, AnyTLS, SOCKS5, HTTP CONNECT) into strictly modern
 * SagerNet/sing-box v1.14.10 JSON configs.
 *
 * ZERO deprecated v1.11/v1.12 fields:
 * - NO `independent_cache`
 * - NO `store_rdrc`
 * - NO legacy inbound `sniff`
 * - NO legacy `domain_strategy` on outbounds
 * - Uses modern typed DNS servers + `domain_resolver` + Route Rule Actions
 *   (`action: "sniff"`, `action: "resolve"`, `action: "hijack-dns"`)
 * - Uses `experimental.cache_file` (`enabled`, `store_dns`, `store_fakeip`)
 * - Uses `stack: "mixed"` (or user-selected `system` / `gvisor`) and TUN `mtu: 9000`
 * - Hysteria2 defaults to adaptive BBR when `up_mbps`/`down_mbps` are absent
 * - Optional TLS fragmentation (OFF by default)
 */
object SingBoxConfigTranslator {
    fun isMuxSafe(protocol: ProtocolType, transport: TransportType, flow: String?): Boolean {
        if (!flow.isNullOrBlank() && flow.contains("vision", ignoreCase = true)) return false
        return when {
            protocol == ProtocolType.HYSTERIA2 || protocol == ProtocolType.TUIC -> false
            transport == TransportType.GRPC || transport == TransportType.H2 ||
                transport == TransportType.XHTTP || transport == TransportType.QUIC -> false
            else -> true
        }
    }

    fun translateUriToConfig(
        rawConfig: String,
        protocol: ProtocolType,
        settings: UserSettings,
        mtu: Int = 1400,
        cacheFilePath: String? = null,
    ): String {
        val trimmed = rawConfig.trim()
        if (trimmed.startsWith("{")) {
            return trimmed
        }
        val fragmentOn = settings.tlsFragmentEnabled
        val outbound = when (protocol) {
            ProtocolType.VLESS -> buildVlessOutbound(trimmed, fragmentOn)
            ProtocolType.VMESS -> buildVmessOutbound(trimmed, fragmentOn)
            ProtocolType.TROJAN -> buildTrojanOutbound(trimmed, fragmentOn)
            ProtocolType.SHADOWSOCKS, ProtocolType.SHADOWSOCKS_2022 -> buildShadowsocksOutbound(trimmed)
            ProtocolType.HYSTERIA2 -> buildHysteria2Outbound(trimmed)
            ProtocolType.TUIC -> buildTuicOutbound(trimmed)
            ProtocolType.ANYTLS -> buildAnyTlsOutbound(trimmed, fragmentOn)
            ProtocolType.SOCKS5 -> buildSocksOutbound(trimmed)
            ProtocolType.HTTP_PROXY -> buildHttpOutbound(trimmed)
            else -> throw IllegalArgumentException("Unsupported sing-box URI protocol: $protocol")
        }

        val dnsStrategy = when {
            settings.blockIpv6OnIpv4Only -> "ipv4_only"
            settings.preferIpv4Dns -> "prefer_ipv4"
            else -> "prefer_ipv6"
        }
        val tunMtu = if (mtu in 1280..9000) mtu else 1400

        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "warn")
                put("timestamp", true)
            }
            putJsonObject("experimental") {
                putJsonObject("cache_file") {
                    put("enabled", true)
                    if (!cacheFilePath.isNullOrBlank()) {
                        put("path", cacheFilePath)
                    }
                    put("store_dns", true)
                    put("store_fakeip", settings.fakeIpEnabled)
                }
            }
            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(buildRemoteDnsServer(settings))
                    add(
                        buildJsonObject {
                            put("tag", "local-dns")
                            put("type", "udp")
                            put("server", settings.primaryDns.ifBlank { "1.1.1.1" })
                            put("server_port", 53)
                        },
                    )
                    if (settings.fakeIpEnabled) {
                        add(
                            buildJsonObject {
                                put("tag", "fakeip-dns")
                                put("type", "fakeip")
                                put("inet4_range", "198.18.0.0/15")
                                if (!settings.blockIpv6OnIpv4Only) {
                                    put("inet6_range", "fc00::/18")
                                }
                            },
                        )
                    }
                }
                putJsonArray("rules") {
                    if (settings.fakeIpEnabled) {
                        add(
                            buildJsonObject {
                                putJsonArray("query_type") {
                                    add(JsonPrimitive("A"))
                                    if (!settings.blockIpv6OnIpv4Only) add(JsonPrimitive("AAAA"))
                                }
                                put("server", "fakeip-dns")
                            },
                        )
                    }
                }
                put("final", "remote-dns")
                put("strategy", dnsStrategy)
                putJsonObject("optimistic") {
                    put("enabled", true)
                    put("timeout", "3d")
                }
            }
            putJsonArray("inbounds") {
                add(
                    buildJsonObject {
                        put("type", "tun")
                        put("tag", "tun-in")
                        put("interface_name", "tun0")
                        putJsonArray("address") {
                            add(JsonPrimitive("172.19.0.1/30"))
                            if (!settings.blockIpv6OnIpv4Only) {
                                add(JsonPrimitive("fdfe:dcba:9876::1/126"))
                            }
                        }
                        put("mtu", tunMtu)
                        put("auto_route", true)
                        put("strict_route", true)
                        put("stack", settings.tunStack.singBoxValue)
                    },
                )
            }
            putJsonArray("outbounds") {
                add(outbound)
                add(buildJsonObject { put("type", "direct"); put("tag", "direct") })
            }
            putJsonObject("route") {
                put("auto_detect_interface", true)
                put("default_domain_resolver", "local-dns")
                put("final", "proxy")
                putJsonArray("rules") {
                    add(
                        buildJsonObject {
                            put("action", "sniff")
                            put("timeout", "300ms")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("protocol", "dns")
                            put("action", "hijack-dns")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("action", "resolve")
                            put("strategy", dnsStrategy)
                        },
                    )
                    if (settings.bypassLan) {
                        add(
                            buildJsonObject {
                                put("ip_is_private", true)
                                put("outbound", "direct")
                            },
                        )
                    }
                }
            }
        }
        return root.toString()
    }

    private fun buildRemoteDnsServer(settings: UserSettings): JsonObject {
        val doh = settings.dohUrl.trim()
        if (settings.preferDoh && doh.startsWith("https://", ignoreCase = true)) {
            val uri = runCatching { URI(doh) }.getOrNull()
            if (uri != null && !uri.host.isNullOrBlank()) {
                return buildJsonObject {
                    put("tag", "remote-dns")
                    put("type", "https")
                    put("server", uri.host)
                    put("server_port", if (uri.port > 0) uri.port else 443)
                    put("path", uri.rawPath.takeIf { !it.isNullOrBlank() } ?: "/dns-query")
                    put("detour", "proxy")
                    put("domain_resolver", "local-dns")
                }
            }
        }
        return buildJsonObject {
            put("tag", "remote-dns")
            put("type", "udp")
            put("server", settings.primaryDns.ifBlank { "1.1.1.1" })
            put("server_port", 53)
            put("detour", "proxy")
        }
    }

    private fun buildVlessOutbound(raw: String, fragmentOn: Boolean): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("VLESS URI missing host")
        val q = parseQuery(uri.rawQuery)
        val security = q["security"]?.lowercase() ?: "none"
        val transportType = q["type"]?.lowercase() ?: "tcp"
        if (transportType == "xhttp" || transportType == "splithttp") {
            throw IllegalArgumentException("XHTTP/SplitHTTP transport requires Xray-core")
        }
        val port = if (uri.port > 0) uri.port else if (security == "tls" || security == "reality") 443 else 80
        val uuid = uri.userInfo?.takeIf { it.isNotBlank() } ?: error("VLESS URI missing UUID")
        return buildJsonObject {
            put("type", "vless")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("uuid", uuid)
            put("domain_resolver", "local-dns")
            q["flow"]?.takeIf { it.isNotBlank() && transportType == "tcp" }?.let { put("flow", it) }
            if (security == "tls" || security == "reality") {
                put("tls", buildTlsObject(q, host, isReality = security == "reality", fragmentOn = fragmentOn))
            }
            buildTransportObject(transportType, q)?.let { put("transport", it) }
        }
    }

    private fun buildVmessOutbound(raw: String, fragmentOn: Boolean): JsonObject {
        val json = Json.parseToJsonElement(decodeB64(raw.substringAfter("://").substringBefore('#').trim())) as JsonObject
        val host = json["add"]?.let { (it as JsonPrimitive).content } ?: error("VMess missing add")
        val port = json["port"]?.let { (it as JsonPrimitive).content.toInt() } ?: error("VMess missing port")
        val id = json["id"]?.let { (it as JsonPrimitive).content } ?: error("VMess missing id")
        val aid = json["aid"]?.let { (it as JsonPrimitive).content.toIntOrNull() } ?: 0
        val tls = json["tls"]?.let { (it as JsonPrimitive).content.equals("tls", true) } ?: false
        val net = json["net"]?.let { (it as JsonPrimitive).content.lowercase() } ?: "tcp"
        val sni = json["sni"]?.let { (it as JsonPrimitive).content } ?: json["host"]?.let { (it as JsonPrimitive).content } ?: host
        val path = json["path"]?.let { (it as JsonPrimitive).content }.orEmpty()
        val fp = json["fp"]?.let { (it as JsonPrimitive).content }?.takeIf { it.isNotBlank() } ?: "chrome"
        val alpn = json["alpn"]?.let { (it as JsonPrimitive).content }.orEmpty()
        return buildJsonObject {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("uuid", id)
            put("security", "auto")
            put("alter_id", aid)
            put("domain_resolver", "local-dns")
            if (tls) {
                putJsonObject("tls") {
                    put("enabled", true)
                    put("server_name", sni)
                    if (fragmentOn) {
                        put("fragment", true)
                        put("fragment_fallback_delay", "500ms")
                    }
                    if (alpn.isNotBlank()) {
                        putJsonArray("alpn") { alpn.split(',').forEach { add(JsonPrimitive(it.trim())) } }
                    }
                    putJsonObject("utls") { put("enabled", true); put("fingerprint", fp) }
                }
            }
            buildTransportObject(net, mapOf("path" to path, "host" to sni))?.let { put("transport", it) }
        }
    }

    private fun buildTrojanOutbound(raw: String, fragmentOn: Boolean): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val host = uri.host?.takeIf { it.isNotBlank() } ?: error("Trojan URI missing host")
        val port = if (uri.port > 0) uri.port else 443
        val q = parseQuery(uri.rawQuery)
        val isReality = q["security"]?.equals("reality", true) == true
        return buildJsonObject {
            put("type", "trojan")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("password", uri.userInfo.orEmpty())
            put("domain_resolver", "local-dns")
            put("tls", buildTlsObject(q, host, isReality = isReality, fragmentOn = fragmentOn))
            buildTransportObject(q["type"]?.lowercase() ?: "tcp", q)?.let { put("transport", it) }
        }
    }

    private fun buildShadowsocksOutbound(raw: String): JsonObject {
        val withoutFrag = raw.substringBefore('#').substringAfter("ss://")
        val queryPart = withoutFrag.substringAfter('?', "")
        val q = parseQuery(queryPart)
        val (method, password, host, port) = if (withoutFrag.contains('@')) {
            val u = withoutFrag.substringBefore('@')
            val hp = withoutFrag.substringAfter('@').substringBefore('?')
            val dec = if (u.contains(':')) u else decodeB64(u)
            val h = if (hp.startsWith("[")) hp.substringBefore("]:").removePrefix("[") else hp.substringBeforeLast(':')
            listOf(dec.substringBefore(':'), dec.substringAfter(':'), h, hp.substringAfterLast(':'))
        } else {
            val dec = decodeB64(withoutFrag.substringBefore('?'))
            val u = dec.substringBeforeLast('@')
            val hp = dec.substringAfterLast('@')
            val h = if (hp.startsWith("[")) hp.substringBefore("]:").removePrefix("[") else hp.substringBeforeLast(':')
            listOf(u.substringBefore(':'), u.substringAfter(':'), h, hp.substringAfterLast(':'))
        }
        return buildJsonObject {
            put("type", "shadowsocks")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port.toInt())
            put("method", method)
            put("password", password)
            put("domain_resolver", "local-dns")
            q["plugin"]?.takeIf { it.isNotBlank() }?.let { pluginStr ->
                put("plugin", pluginStr.substringBefore(';'))
                val opts = pluginStr.substringAfter(';', "")
                if (opts.isNotBlank()) put("plugin_opts", opts)
            }
        }
    }

    /**
     * Hysteria2 outbound: uses adaptive BBR when `up_mbps` / `down_mbps` are absent
     * (never hardcodes Brutal bandwidth guesses). Preserves `obfs`, `hop_interval`, `alpn`, `sni`, `insecure`.
     */
    private fun buildHysteria2Outbound(raw: String): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val q = parseQuery(uri.rawQuery)
        val up = (q["up_mbps"] ?: q["upmbps"])?.toIntOrNull()?.takeIf { it > 0 }
        val down = (q["down_mbps"] ?: q["downmbps"])?.toIntOrNull()?.takeIf { it > 0 }
        return buildJsonObject {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", uri.port)
            put("password", uri.userInfo.orEmpty())
            put("domain_resolver", "local-dns")
            if (up != null) put("up_mbps", up)
            if (down != null) put("down_mbps", down)
            q["mport"]?.takeIf { it.isNotBlank() }?.let { mport ->
                putJsonArray("server_ports") {
                    mport.split(',').map { it.trim().replace('-', ':') }.filter { it.isNotEmpty() }.forEach {
                        add(JsonPrimitive(it))
                    }
                }
            }
            q["hop_interval"]?.takeIf { it.isNotBlank() }?.let { put("hop_interval", it) }
            q["obfs"]?.takeIf { it.isNotBlank() }?.let { obfsType ->
                putJsonObject("obfs") {
                    put("type", obfsType)
                    q["obfs-password"]?.let { put("password", it) }
                }
            }
            putJsonObject("tls") {
                put("enabled", true)
                put("server_name", q["sni"] ?: uri.host)
                if (q["insecure"] == "1" || q["allowinsecure"] == "1") put("insecure", true)
                q["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
                    putJsonArray("alpn") { alpn.split(',').forEach { add(JsonPrimitive(it.trim())) } }
                }
            }
        }
    }

    private fun buildTuicOutbound(raw: String): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val q = parseQuery(uri.rawQuery)
        val user = uri.userInfo.orEmpty()
        return buildJsonObject {
            put("type", "tuic")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", uri.port)
            put("uuid", user.substringBefore(':'))
            put("password", user.substringAfter(':', ""))
            put("domain_resolver", "local-dns")
            put("congestion_control", q["congestion_control"] ?: "bbr")
            q["udp_relay_mode"]?.takeIf { it.isNotBlank() }?.let { put("udp_relay_mode", it) }
            if (q["zero_rtt_handshake"] == "1" || q["reduce_rtt"] == "1") {
                put("zero_rtt_handshake", true)
            }
            putJsonObject("tls") {
                put("enabled", true)
                put("server_name", q["sni"] ?: uri.host)
                if (q["insecure"] == "1" || q["allow_insecure"] == "1") put("insecure", true)
                put("alpn", buildJsonArray {
                    (q["alpn"] ?: "h3").split(',').forEach { add(JsonPrimitive(it.trim())) }
                })
            }
        }
    }

    private fun buildAnyTlsOutbound(raw: String, fragmentOn: Boolean): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val q = parseQuery(uri.rawQuery)
        return buildJsonObject {
            put("type", "anytls")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", uri.port)
            put("password", uri.userInfo.orEmpty())
            put("domain_resolver", "local-dns")
            q["idle_session_check_interval"]?.takeIf { it.isNotBlank() }?.let { put("idle_session_check_interval", it) }
            q["min_idle_session"]?.toIntOrNull()?.let { put("min_idle_session", it) }
            put("tls", buildTlsObject(q, uri.host, isReality = false, fragmentOn = fragmentOn))
        }
    }

    private fun buildSocksOutbound(raw: String): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val user = uri.userInfo
        return buildJsonObject {
            put("type", "socks")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", if (uri.port > 0) uri.port else 1080)
            put("version", "5")
            put("domain_resolver", "local-dns")
            if (!user.isNullOrBlank()) {
                put("username", user.substringBefore(':'))
                if (user.contains(':')) put("password", user.substringAfter(':'))
            }
        }
    }

    private fun buildHttpOutbound(raw: String): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val isTls = raw.startsWith("https://", true)
        val user = uri.userInfo
        return buildJsonObject {
            put("type", "http")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", if (uri.port > 0) uri.port else if (isTls) 443 else 80)
            put("domain_resolver", "local-dns")
            if (!user.isNullOrBlank()) {
                put("username", user.substringBefore(':'))
                if (user.contains(':')) put("password", user.substringAfter(':'))
            }
            if (isTls) {
                putJsonObject("tls") { put("enabled", true); put("server_name", uri.host) }
            }
        }
    }

    private fun buildTlsObject(
        q: Map<String, String>,
        host: String,
        isReality: Boolean,
        fragmentOn: Boolean,
    ): JsonObject = buildJsonObject {
        put("enabled", true)
        put("server_name", q["sni"] ?: host)
        if (q["insecure"] == "1" || q["allowinsecure"] == "1") put("insecure", true)
        if (fragmentOn && !isReality) {
            put("fragment", true)
            put("fragment_fallback_delay", "500ms")
        }
        q["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
            putJsonArray("alpn") { alpn.split(',').forEach { add(JsonPrimitive(it.trim())) } }
        }
        val fp = q["fp"]?.takeIf { it.isNotBlank() } ?: "chrome"
        putJsonObject("utls") { put("enabled", true); put("fingerprint", fp) }
        if (isReality) {
            putJsonObject("reality") {
                put("enabled", true)
                put("public_key", q["pbk"].orEmpty())
                put("short_id", q["sid"].orEmpty())
            }
        }
    }

    private fun buildTransportObject(type: String, q: Map<String, String>): JsonObject? = when (type) {
        "ws", "websocket" -> buildJsonObject {
            put("type", "ws")
            put("path", q["path"] ?: "/")
            q["host"]?.takeIf { it.isNotBlank() }?.let { h ->
                putJsonObject("headers") { put("Host", h) }
            }
        }
        "grpc" -> buildJsonObject {
            put("type", "grpc")
            put("service_name", q["servicename"] ?: q["serviceName"] ?: q["path"].orEmpty())
        }
        "httpupgrade" -> buildJsonObject {
            put("type", "httpupgrade")
            put("path", q["path"] ?: "/")
            q["host"]?.takeIf { it.isNotBlank() }?.let { put("host", it) }
        }
        "h2", "http" -> buildJsonObject {
            put("type", "http")
            put("path", q["path"] ?: "/")
            q["host"]?.takeIf { it.isNotBlank() }?.let { h ->
                putJsonArray("host") { add(JsonPrimitive(h)) }
            }
        }
        else -> null
    }

    private fun parseQuery(query: String?): Map<String, String> =
        if (query.isNullOrBlank()) emptyMap()
        else query.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            URLDecoder.decode(part.substring(0, idx), "UTF-8").lowercase() to
                URLDecoder.decode(part.substring(idx + 1), "UTF-8")
        }.toMap()

    private fun decodeB64(text: String): String {
        val padded = text.replace('-', '+').replace('_', '/').let {
            if (it.length % 4 == 0) it else it + "=".repeat(4 - it.length % 4)
        }
        return String(Base64.getDecoder().decode(padded), StandardCharsets.UTF_8)
    }
}
