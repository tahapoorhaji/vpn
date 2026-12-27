package com.vegavpn.core.vpn

/**
 * Computes IPv4 CIDR routes excluding private/LAN ranges on API 26–32
 * where VpnService.Builder.excludeRoute() is unavailable.
 * On API 33+, VegaVpnService uses excludeRoute() natively.
 */
object LanRouteCalculator {
    private val lanSubnets: List<LongRange> = listOf(
        cidrToRange("10.0.0.0", 8),
        cidrToRange("127.0.0.0", 8),
        cidrToRange("169.254.0.0", 16),
        cidrToRange("172.16.0.0", 12),
        cidrToRange("192.168.0.0", 16),
        cidrToRange("224.0.0.0", 4),
    ).sortedBy { it.first }

    /**
     * Valid unicast RFC1918 / link-local LAN prefixes safe for Android 13+ `VpnService.Builder.excludeRoute()`.
     * Excludes loopback (`127.0.0.0/8`) and multicast (`224.0.0.0/4`), which trigger
     * `IllegalArgumentException: Bad address` inside AOSP `VpnService.Builder.check()`.
     */
    val lanExclusions: List<Pair<String, Int>> = listOf(
        "10.0.0.0" to 8,
        "169.254.0.0" to 16,
        "172.16.0.0" to 12,
        "192.168.0.0" to 16,
    )

    fun publicInternetCidrsExcludingLan(): List<Pair<String, Int>> {
        val allowed = mutableListOf<LongRange>()
        var cursor = 0L
        val maxIp = 0xFFFF_FFFFL
        for (ex in lanSubnets) {
            if (ex.first > cursor) {
                allowed.add(cursor..(ex.first - 1L))
            }
            cursor = maxOf(cursor, ex.last + 1L)
        }
        if (cursor <= maxIp) {
            allowed.add(cursor..maxIp)
        }
        return allowed.flatMap { rangeToCidrs(it.first, it.last) }
    }

    private fun cidrToRange(ip: String, prefix: Int): LongRange {
        val parts = ip.split('.').map { it.toLong() }
        val addr = (parts[0] shl 24) or (parts[1] shl 16) or (parts[2] shl 8) or parts[3]
        val mask = if (prefix == 0) 0L else (0xFFFF_FFFFL shl (32 - prefix)) and 0xFFFF_FFFFL
        val start = addr and mask
        val end = start or (mask.inv() and 0xFFFF_FFFFL)
        return start..end
    }

    private fun rangeToCidrs(startIp: Long, endIp: Long): List<Pair<String, Int>> {
        val result = mutableListOf<Pair<String, Int>>()
        var start = startIp
        while (start <= endIp) {
            var maxSize = 32
            while (maxSize > 0) {
                val mask = (0xFFFF_FFFFL shl (32 - (maxSize - 1))) and 0xFFFF_FFFFL
                if ((start and mask) != start) break
                maxSize--
            }
            val remaining = endIp - start + 1L
            val maxDiff = 32 - (63 - java.lang.Long.numberOfLeadingZeros(remaining))
            val prefix = maxOf(maxSize, maxDiff)
            result.add(longToIp(start) to prefix)
            val blockSize = 1L shl (32 - prefix)
            start += blockSize
        }
        return result
    }

    private fun longToIp(v: Long): String =
        "${(v shr 24) and 0xFF}.${(v shr 16) and 0xFF}.${(v shr 8) and 0xFF}.${v and 0xFF}"
}
