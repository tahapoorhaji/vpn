package com.vegavpn.core.vpn

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Pure JVM IP / CIDR / DNS sanitizer protecting Android `VpnService.Builder`
 * against `IllegalArgumentException: Bad address` across API 26–36 (especially API 33+).
 *
 * Never triggers DNS lookups: strictly validates numeric IPv4/IPv6 syntax before
 * invoking `InetAddress.getByName`.
 */
object VegaVpnAddressSanitizer {
    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
    private val IPV6_CHARS_REGEX = Regex("^[0-9a-fA-F:]+(\\.\\d{1,3}){0,3}$")

    /**
     * Extracts a pure numeric IPv4 or IPv6 literal, rejecting hostnames, URLs (`https://...`),
     * and CIDR strings. Strips optional bracketed/unbracketed `:port` suffixes.
     */
    fun sanitizeNumericIp(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim()
        if (s.contains("://") || s.contains('/')) return null

        // Strip [ipv6]:port or [ipv6]
        if (s.startsWith("[")) {
            val end = s.indexOf(']')
            if (end <= 1) return null
            s = s.substring(1, end)
        } else {
            // Strip ipv4:port (only when there is exactly one ':')
            val firstColon = s.indexOf(':')
            if (firstColon > 0 && firstColon == s.lastIndexOf(':')) {
                s = s.substring(0, firstColon)
            }
        }

        // Strip IPv6 zone ID if present (e.g. fe80::1%wlan0)
        val zoneIdx = s.indexOf('%')
        if (zoneIdx >= 0) {
            s = s.substring(0, zoneIdx)
        }

        return if (isValidNumericIpv4(s) || isValidNumericIpv6(s)) s else null
    }

    /**
     * Parses `"ip/prefix"` or `"ip"` with optional fallback [defaultPrefix].
     * When [maskHostBits] is true, masks off host bits so `addRoute` / `excludeRoute`
     * always receive canonical network prefixes (e.g. `10.5.0.1/24` -> `10.5.0.0/24`).
     */
    fun parseCidr(
        rawAddress: String?,
        defaultPrefix: Int? = null,
        maskHostBits: Boolean = false,
    ): Pair<String, Int>? {
        if (rawAddress.isNullOrBlank()) return null
        val trimmed = rawAddress.trim()
        if (trimmed.contains("://")) return null

        val hasSlash = trimmed.contains('/')
        val ipPart = if (hasSlash) trimmed.substringBefore('/') else trimmed
        val prefixPart = if (hasSlash) trimmed.substringAfter('/').toIntOrNull() ?: return null else defaultPrefix ?: return null

        val ip = sanitizeNumericIp(ipPart) ?: return null
        val isV4 = isValidNumericIpv4(ip)
        val maxPrefix = if (isV4) 32 else 128
        if (prefixPart !in 0..maxPrefix) return null

        if (!maskHostBits) return ip to prefixPart

        val bytes = parseNumericBytes(ip) ?: return null
        maskBytesInPlace(bytes, prefixPart)
        val canonical = runCatching { InetAddress.getByAddress(bytes).hostAddress }.getOrNull() ?: return null
        return canonical to prefixPart
    }

    /**
     * Returns true iff `(ip, prefix)` is safe to pass to Android `VpnService.Builder.addAddress`.
     * Rejects loopback (`127/8`, `::1`), wildcard (`0.0.0.0`, `::`), and multicast addresses.
     */
    fun isAllowedInterfaceAddress(ip: String, prefix: Int): Boolean {
        val addr = parseNumericInetAddress(ip) ?: return false
        val maxPrefix = if (addr is Inet4Address) 32 else 128
        if (prefix !in 1..maxPrefix) return false
        return !addr.isLoopbackAddress && !addr.isAnyLocalAddress && !addr.isMulticastAddress
    }

    /**
     * Returns true iff `(ip, prefix)` is safe to pass to Android `VpnService.Builder.addRoute`
     * or `excludeRoute` (API 33+). Rejects loopback (`127.0.0.0/8`, `::1`) and multicast
     * (`224.0.0.0/4`, `ff00::/8`), which throw `IllegalArgumentException: Bad address` on Android 13+.
     */
    fun isAllowedRoutePrefix(ip: String, prefix: Int): Boolean {
        val addr = parseNumericInetAddress(ip) ?: return false
        val maxPrefix = if (addr is Inet4Address) 32 else 128
        if (prefix !in 0..maxPrefix) return false
        if (addr.isLoopbackAddress || addr.isMulticastAddress) return false
        // Explicitly reject entire 127.0.0.0/8 and 224.0.0.0/4 blocks even for network address 127.0.0.0
        if (addr is Inet4Address) {
            val first = addr.address[0].toInt() and 0xFF
            if (first == 127 || first in 224..239) return false
        }
        return true
    }

    /**
     * Filters DNS entries strictly to non-loopback, non-wildcard numeric IPv4/IPv6 literals.
     * Falls back to `["1.1.1.1", "8.8.8.8"]` if none remain valid.
     */
    fun sanitizeDnsServers(rawList: List<String>): List<String> {
        val valid = rawList.mapNotNull { raw ->
            val ip = sanitizeNumericIp(raw) ?: return@mapNotNull null
            val addr = parseNumericInetAddress(ip) ?: return@mapNotNull null
            if (addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isMulticastAddress) null else ip
        }.distinct()
        return valid.ifEmpty { listOf("1.1.1.1", "8.8.8.8") }
    }

    fun parseNumericInetAddress(ip: String): InetAddress? {
        if (!isValidNumericIpv4(ip) && !isValidNumericIpv6(ip)) return null
        return runCatching { InetAddress.getByName(ip) }.getOrNull()
    }

    private fun isValidNumericIpv4(s: String): Boolean {
        val m = IPV4_REGEX.matchEntire(s) ?: return false
        return (1..4).all { i ->
            val part = m.groupValues[i]
            val num = part.toIntOrNull() ?: return false
            num in 0..255
        }
    }

    private fun isValidNumericIpv6(s: String): Boolean {
        if (!s.contains(':') || !IPV6_CHARS_REGEX.matches(s)) return false
        return runCatching { InetAddress.getByName(s) is Inet6Address }.getOrDefault(false)
    }

    private fun parseNumericBytes(ip: String): ByteArray? =
        parseNumericInetAddress(ip)?.address?.copyOf()

    private fun maskBytesInPlace(bytes: ByteArray, prefixLength: Int) {
        var remaining = prefixLength
        for (i in bytes.indices) {
            when {
                remaining >= 8 -> remaining -= 8
                remaining <= 0 -> bytes[i] = 0
                else -> {
                    val mask = (0xFF shl (8 - remaining)) and 0xFF
                    bytes[i] = (bytes[i].toInt() and mask).toByte()
                    remaining = 0
                }
            }
        }
    }
}
