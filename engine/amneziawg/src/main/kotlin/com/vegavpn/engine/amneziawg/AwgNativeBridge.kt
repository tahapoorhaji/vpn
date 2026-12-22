package com.vegavpn.engine.amneziawg

import android.util.Base64

/**
 * Isolated JNI bridge loading `libawg-go.so` compiled from amnezia-vpn/amneziawg-go
 * with distinct symbol prefix `Java_com_vegavpn_engine_amneziawg_AwgNativeBridge_*`.
 * Coexists cleanly alongside stock WireGuard `libwg-go.so` in the same process.
 */
object AwgNativeBridge {
    @Volatile
    private var loaded = false

    fun load(): Result<Unit> = runCatching {
        if (!loaded) {
            System.loadLibrary("awg-go")
            loaded = true
        }
    }

    external fun awgTurnOn(ifName: String, tunFd: Int, settings: String): Int
    external fun awgTurnOff(handle: Int)
    external fun awgGetSocketV4(handle: Int): Int
    external fun awgGetSocketV6(handle: Int): Int
    external fun awgGetConfig(handle: Int): String?
    external fun awgVersion(): String?
}

/**
 * Pure Kotlin converter from AmneziaWG INI `.conf` (v1.x / v2.x / v3.1+)
 * to UAPI userspace string accepted by amneziawg-go.
 * Validates Jmax < interface MTU to prevent DPI-exposing fragmentation.
 */
object AmneziaWgConfigConverter {
    private val awgIntKeys = setOf("jc", "jmin", "jmax", "s1", "s2", "s3", "s4")
    private val awgStringKeys = setOf("h1", "h2", "h3", "h4", "i1", "i2", "i3", "i4", "i5", "headerprotectionkey")

    data class ParsedAwgConfig(
        val uapiSettings: String,
        val ipv4Address: String,
        val ipv4Prefix: Int,
        val ipv6Address: String?,
        val ipv6Prefix: Int,
        val dnsServers: List<String>,
        val mtu: Int,
        val warnings: List<String>,
    )

    fun hasAwgParameters(rawConf: String): Boolean {
        val low = rawConf.lowercase()
        return listOf("jc", "jmin", "jmax", "s1", "s2", "s3", "s4", "h1", "h2", "h3", "h4", "disablecookies", "headerprotectionkey", "randomtrailers")
            .any { Regex("""(?m)^\s*$it\s*=""").containsMatchIn(low) }
    }

    fun base64KeyToHex(b64Key: String): String {
        val decoded = Base64.decode(b64Key.trim(), Base64.DEFAULT)
        require(decoded.size == 32) { "Key must decode to 32 bytes (got ${decoded.size})" }
        return decoded.joinToString("") { "%02x".format(it) }
    }

    fun base64KeyToHexPureJvm(b64Key: String): String {
        val decoded = java.util.Base64.getDecoder().decode(b64Key.trim())
        require(decoded.size == 32) { "Key must decode to 32 bytes (got ${decoded.size})" }
        return decoded.joinToString("") { "%02x".format(it) }
    }

    fun parse(rawConf: String, fallbackDns: List<String> = listOf("1.1.1.1")): ParsedAwgConfig {
        var section = ""
        val iface = mutableMapOf<String, String>()
        val peers = mutableListOf<MutableMap<String, String>>()
        var currentPeer: MutableMap<String, String>? = null

        rawConf.lineSequence().forEach { line ->
            val clean = line.substringBefore('#').trim()
            if (clean.isEmpty()) return@forEach
            if (clean.startsWith("[") && clean.endsWith("]")) {
                section = clean.lowercase()
                if (section == "[peer]") {
                    currentPeer = mutableMapOf<String, String>().also { peers.add(it) }
                }
                return@forEach
            }
            val eq = clean.indexOf('=')
            if (eq <= 0) return@forEach
            val k = clean.substring(0, eq).trim().lowercase()
            val v = clean.substring(eq + 1).trim()
            when (section) {
                "[interface]" -> iface[k] = v
                "[peer]" -> currentPeer?.set(k, v)
            }
        }

        val privKey = iface["privatekey"] ?: throw IllegalArgumentException("Missing [Interface] PrivateKey")
        require(peers.isNotEmpty()) { "Missing [Peer] section" }

        val isAwg = hasAwgParameters(rawConf)
        val defaultMtu = if (isAwg) 1280 else 1420
        val mtu = iface["mtu"]?.toIntOrNull()?.coerceIn(1280, 1500) ?: defaultMtu
        val warnings = mutableListOf<String>()
        val jmin = iface["jmin"]?.toIntOrNull()
        val jmax = iface["jmax"]?.toIntOrNull()
        if (jmax != null && jmax >= mtu) {
            throw IllegalArgumentException("AmneziaWG Jmax ($jmax) must be strictly less than interface MTU ($mtu)")
        }
        if (jmin != null && jmax != null && jmin > jmax) {
            throw IllegalArgumentException("AmneziaWG Jmin ($jmin) cannot exceed Jmax ($jmax)")
        }

        val addrs = iface["address"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        var v4Addr = "10.8.0.2"
        var v4Pfx = 32
        var v6Addr: String? = null
        var v6Pfx = 128
        for (a in addrs) {
            val ip = a.substringBefore('/')
            val pfx = a.substringAfter('/', if (ip.contains(':')) "128" else "32").toIntOrNull()
                ?: if (ip.contains(':')) 128 else 32
            if (ip.contains(':')) {
                v6Addr = ip; v6Pfx = pfx
            } else {
                v4Addr = ip; v4Pfx = pfx
            }
        }
        val dns = iface["dns"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
            ?: fallbackDns

        val uapi = buildString {
            appendLine("private_key=${base64KeyToHexPureJvm(privKey)}")
            iface["listenport"]?.toIntOrNull()?.let { appendLine("listen_port=$it") }
            awgIntKeys.forEach { k ->
                iface[k]?.toIntOrNull()?.let { appendLine("$k=$it") }
            }
            awgStringKeys.forEach { k ->
                iface[k]?.takeIf { it.isNotBlank() }?.let { v ->
                    val formatted = if (k == "headerprotectionkey") base64KeyToHexPureJvm(v) else v
                    appendLine("$k=$formatted")
                }
            }
            iface["disablecookies"]?.let { v ->
                if (v.equals("true", true) || v == "1" || v.equals("yes", true)) {
                    appendLine("disable_cookies=1")
                }
            }
            iface["randomtrailers"]?.let { v ->
                if (v.equals("true", true) || v == "1" || v.equals("yes", true)) {
                    appendLine("random_trailers=1")
                }
            }
            peers.forEach { peer ->
                val pub = peer["publickey"] ?: throw IllegalArgumentException("Peer missing PublicKey")
                appendLine("public_key=${base64KeyToHexPureJvm(pub)}")
                peer["presharedkey"]?.takeIf { it.isNotBlank() }?.let {
                    appendLine("preshared_key=${base64KeyToHexPureJvm(it)}")
                }
                peer["endpoint"]?.takeIf { it.isNotBlank() }?.let { appendLine("endpoint=$it") }
                peer["persistentkeepalive"]?.toIntOrNull()?.let { appendLine("persistent_keepalive_interval=$it") }
                appendLine("replace_allowed_ips=true")
                peer["allowedips"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                    appendLine("allowed_ip=$it")
                }
            }
        }
        return ParsedAwgConfig(uapi, v4Addr, v4Pfx, v6Addr, v6Pfx, dns, mtu, warnings)
    }
}
