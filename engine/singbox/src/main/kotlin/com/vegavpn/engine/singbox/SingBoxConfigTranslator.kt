package com.vegavpn.engine.singbox

import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.UserSettings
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
 * Hysteria2, TUIC, AnyTLS, SOCKS5, HTTP CONNECT, WARP) into strict sing-box 1.14+ JSON configs.
 */
object SingBoxConfigTranslator {
    fun translateUriToConfig(
        rawConfig: String,
        protocol: ProtocolType,
        settings: UserSettings,
        mtu: Int = 1400,
    ): String {
        val trimmed = rawConfig.trim()
        if (trimmed.startsWith("{")) {
            return trimmed
        }
        val outbound = when (protocol) {
            ProtocolType.VLESS -> buildVlessOutbound(trimmed)
            ProtocolType.VMESS -> buildVmessOutbound(trimmed)
            ProtocolType.TROJAN -> buildTrojanOutbound(trimmed)
            ProtocolType.SHADOWSOCKS, ProtocolType.SHADOWSOCKS_2022 -> buildShadowsocksOutbound(trimmed)
            ProtocolType.HYSTERIA2 -> buildHysteria2Outbound(trimmed)
            ProtocolType.TUIC -> buildTuicOutbound(trimmed)
            ProtocolType.ANYTLS -> buildAnyTlsOutbound(trimmed)
            ProtocolType.SOCKS5 -> buildSocksOutbound(trimmed)
            ProtocolType.HTTP_PROXY -> buildHttpOutbound(trimmed)
            else -> throw IllegalArgumentException("Unsupported sing-box URI protocol: $protocol")
        }

        val dnsAddress = if (settings.preferDoh && settings.dohUrl.isNotBlank()) settings.dohUrl else settings.primaryDns
        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "warn")
                put("timestamp", true)
            }
            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(
                        buildJsonObject {
                            put("tag", "remote-dns")
                            put("address", dnsAddress)
                            put("detour", "proxy")
                        },
                    )
                    add(
                        buildJsonObject {
                            put("tag", "local-dns")
                            put("address", settings.primaryDns)
                            put("detour", "direct")
                        },
                    )
                }
                put("final", "remote-dns")
                put("strategy", if (settings.blockIpv6OnIpv4Only) "ipv4_only" else "prefer_ipv4")
            }
            putJsonArray("inbounds") {
                add(
                    buildJsonObject {
                        put("type", "tun")
                        put("tag", "tun-in")
                        put("interface_name", "tun0")
                        put("address", buildJsonArray { add(JsonPrimitive("172.19.0.1/30")) })
                        put("mtu", mtu.coerceIn(1280, 1500))
                        put("auto_route", true)
                        put("strict_route", true)
                        put("stack", "gvisor")
                        put("sniff", true)
                    },
                )
            }
            putJsonArray("outbounds") {
                add(outbound)
                add(buildJsonObject { put("type", "direct"); put("tag", "direct") })
                add(buildJsonObject { put("type", "block"); put("tag", "block") })
                add(buildJsonObject { put("type", "dns"); put("tag", "dns-out") })
            }
            putJsonObject("route") {
                put("auto_detect_interface", true)
                put("final", "proxy")
                putJsonArray("rules") {
                    add(
                        buildJsonObject {
                            put("protocol", "dns")
                            put("outbound", "dns-out")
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

    private fun buildVlessOutbound(raw: String): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val q = parseQuery(uri.rawQuery)
        val security = q["security"]?.lowercase() ?: "none"
        val transportType = q["type"]?.lowercase() ?: "tcp"
        return buildJsonObject {
            put("type", "vless")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", uri.port)
            put("uuid", uri.userInfo)
            q["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
            if (security == "tls" || security == "reality") {
                put("tls", buildTlsObject(q, uri.host, isReality = security == "reality"))
            }
            buildTransportObject(transportType, q)?.let { put("transport", it) }
        }
    }

    private fun buildVmessOutbound(raw: String): JsonObject {
        val b64 = raw.substringAfter("://").substringBefore('#').trim()
        val padded = b64.replace('-', '+').replace('_', '/').let { if (it.length % 4 == 0) it else it + "=".repeat(4 - it.length % 4) }
        val json = kotlinx.serialization.json.Json.parseToJsonElement(String(Base64.getDecoder().decode(padded), StandardCharsets.UTF_8)) as JsonObject
        val host = json["add"]?.let { (it as JsonPrimitive).content } ?: error("VMess missing add")
        val port = json["port"]?.let { (it as JsonPrimitive).content.toInt() } ?: error("VMess missing port")
        val id = json["id"]?.let { (it as JsonPrimitive).content } ?: error("VMess missing id")
        val aid = json["aid"]?.let { (it as JsonPrimitive).content.toIntOrNull() } ?: 0
        val tls = json["tls"]?.let { (it as JsonPrimitive).content.equals("tls", true) } ?: false
        val net = json["net"]?.let { (it as JsonPrimitive).content.lowercase() } ?: "tcp"
        val sni = json["sni"]?.let { (it as JsonPrimitive).content } ?: json["host"]?.let { (it as JsonPrimitive).content } ?: host
        val path = json["path"]?.let { (it as JsonPrimitive).content }.orEmpty()
        return buildJsonObject {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("uuid", id)
            put("security", "auto")
            put("alter_id", aid)
            if (tls) {
                putJsonObject("tls") {
                    put("enabled", true)
                    put("server_name", sni)
                    putJsonObject("utls") { put("enabled", true); put("fingerprint", "chrome") }
                }
            }
            buildTransportObject(net, mapOf("path" to path, "host" to sni))?.let { put("transport", it) }
        }
    }

    private fun buildTrojanOutbound(raw: String): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val q = parseQuery(uri.rawQuery)
        val isReality = q["security"]?.equals("reality", true) == true
        return buildJsonObject {
            put("type", "trojan")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", uri.port)
            put("password", uri.userInfo)
            put("tls", buildTlsObject(q, uri.host, isReality = isReality))
            buildTransportObject(q["type"]?.lowercase() ?: "tcp", q)?.let { put("transport", it) }
        }
    }

    private fun buildShadowsocksOutbound(raw: String): JsonObject {
        val withoutFrag = raw.substringBefore('#').substringAfter("ss://")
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
        }
    }

    private fun buildHysteria2Outbound(raw: String): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val q = parseQuery(uri.rawQuery)
        return buildJsonObject {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", uri.port)
            put("password", uri.userInfo.orEmpty())
            q["obfs"]?.takeIf { it.isNotBlank() }?.let { obfsType ->
                putJsonObject("obfs") {
                    put("type", obfsType)
                    q["obfs-password"]?.let { put("password", it) }
                }
            }
            putJsonObject("tls") {
                put("enabled", true)
                put("server_name", q["sni"] ?: uri.host)
                if (q["insecure"] == "1") put("insecure", true)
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
            put("congestion_control", q["congestion_control"] ?: "bbr")
            putJsonObject("tls") {
                put("enabled", true)
                put("server_name", q["sni"] ?: uri.host)
                put("alpn", buildJsonArray {
                    (q["alpn"] ?: "h3").split(',').forEach { add(JsonPrimitive(it.trim())) }
                })
            }
        }
    }

    private fun buildAnyTlsOutbound(raw: String): JsonObject {
        val uri = URI(raw.replace(" ", "%20"))
        val q = parseQuery(uri.rawQuery)
        return buildJsonObject {
            put("type", "anytls")
            put("tag", "proxy")
            put("server", uri.host)
            put("server_port", uri.port)
            put("password", uri.userInfo.orEmpty())
            put("tls", buildTlsObject(q, uri.host, isReality = false))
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
            if (!user.isNullOrBlank()) {
                put("username", user.substringBefore(':'))
                if (user.contains(':')) put("password", user.substringAfter(':'))
            }
            if (isTls) {
                putJsonObject("tls") { put("enabled", true); put("server_name", uri.host) }
            }
        }
    }

    private fun buildTlsObject(q: Map<String, String>, host: String, isReality: Boolean): JsonObject = buildJsonObject {
        put("enabled", true)
        put("server_name", q["sni"] ?: host)
        if (q["insecure"] == "1" || q["allowinsecure"] == "1") put("insecure", true)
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
