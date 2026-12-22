package com.vegavpn.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class SmartConnectProfileType(
    val label: String,
    val wLatency: Float,
    val wJitter: Float,
    val wPacketLoss: Float,
    val wThroughput: Float,
    val wDns: Float,
    val wReliability: Float,
    val wSecurity: Float,
    val requiresFullUdp: Boolean = false,
    val excludesArman: Boolean = false,
    val includesMtProto: Boolean = false,
    val requiresEncryptedSecurity: Boolean = false,
) {
    AUTO("Auto", 0.25f, 0.10f, 0.20f, 0.15f, 0.10f, 0.15f, 0.05f),
    GAMING("Gaming", 0.35f, 0.25f, 0.25f, 0.05f, 0.05f, 0.05f, 0.00f, requiresFullUdp = true, excludesArman = true),
    STREAMING("Streaming", 0.10f, 0.05f, 0.15f, 0.45f, 0.05f, 0.20f, 0.00f),
    BROWSING("Browsing", 0.25f, 0.05f, 0.15f, 0.10f, 0.25f, 0.15f, 0.05f),
    DOWNLOAD("Download", 0.05f, 0.05f, 0.15f, 0.55f, 0.05f, 0.15f, 0.00f),
    PRIVACY("Privacy", 0.10f, 0.05f, 0.10f, 0.10f, 0.15f, 0.15f, 0.35f, requiresEncryptedSecurity = true),
    TELEGRAM("Telegram", 0.35f, 0.15f, 0.20f, 0.10f, 0.10f, 0.10f, 0.00f, includesMtProto = true),
    CUSTOM("Custom", 0.25f, 0.10f, 0.20f, 0.15f, 0.10f, 0.15f, 0.05f);

    fun toWeights(): ScoringWeights = ScoringWeights(
        wLatency = wLatency,
        wJitter = wJitter,
        wPacketLoss = wPacketLoss,
        wThroughput = wThroughput,
        wDns = wDns,
        wReliability = wReliability,
        wSecurity = wSecurity,
    )
}

@Immutable
@Serializable
data class ScoringWeights(
    val wLatency: Float = 0.25f,
    val wJitter: Float = 0.10f,
    val wPacketLoss: Float = 0.20f,
    val wThroughput: Float = 0.15f,
    val wDns: Float = 0.10f,
    val wReliability: Float = 0.15f,
    val wSecurity: Float = 0.05f,
) {
    fun normalized(): ScoringWeights {
        val sum = (wLatency + wJitter + wPacketLoss + wThroughput + wDns + wReliability + wSecurity)
            .coerceAtLeast(0.0001f)
        return copy(
            wLatency = wLatency / sum,
            wJitter = wJitter / sum,
            wPacketLoss = wPacketLoss / sum,
            wThroughput = wThroughput / sum,
            wDns = wDns / sum,
            wReliability = wReliability / sum,
            wSecurity = wSecurity / sum,
        )
    }
}

@Immutable
@Serializable
data class CustomSmartProfileFilter(
    val allowedEngines: Set<EngineId> = EngineId.entries.filter { it.isDeviceWideVpn }.toSet(),
    val requiredTags: Set<String> = emptySet(),
    val weights: ScoringWeights = ScoringWeights(),
)

@Immutable
data class RankedCandidate(
    val profile: NormalizedServerProfile,
    val probe: ProbeResult,
    val score: Float,
    val reason: String,
)

@Serializable
enum class SplitTunnelMode {
    DISABLED,
    ALLOW_LIST,
    DENY_LIST,
}

@Serializable
enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM,
}

@Serializable
enum class AppLanguage(val tag: String, val nativeName: String) {
    ENGLISH("en", "English"),
    PERSIAN("fa", "فارسی"),
}

@Immutable
@Serializable
data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val killSwitchEnabled: Boolean = true,
    val autoReconnectEnabled: Boolean = true,
    val autoFailoverEnabled: Boolean = true,
    val bypassLan: Boolean = true,
    val blockIpv6OnIpv4Only: Boolean = true,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.DISABLED,
    val splitTunnelPackages: Set<String> = emptySet(),
    val primaryDns: String = "1.1.1.1",
    val secondaryDns: String = "9.9.9.9",
    val dohUrl: String = "https://cloudflare-dns.com/dns-query",
    val preferDoh: Boolean = true,
    val enableThroughputProbeOnCellular: Boolean = false,
    val connectOnBoot: Boolean = false,
    val defaultSmartProfile: SmartConnectProfileType = SmartConnectProfileType.AUTO,
    val customWeights: ScoringWeights = ScoringWeights(),
    val customAllowedEngines: Set<EngineId> = EngineId.entries.filter { it.isDeviceWideVpn }.toSet(),
    val lastSelectedServerId: String? = null,
    val biometricRevealEnabled: Boolean = false,
    val reducedMotionOverride: Boolean = false,
    val onboardingCompleted: Boolean = false,
    // Version 2 Throughput & Anti-DPI Engine Settings
    val tunStack: TunStackMode = TunStackMode.MIXED,
    val fakeIpEnabled: Boolean = true,
    val preferIpv4Dns: Boolean = true,
    val tlsFragmentEnabled: Boolean = false,
    val ovpnMobileMssfix: Boolean = false,
    val ovpnLegacyCompression: Boolean = false,
    val smartConnectRuleOrder: List<SmartConnectProfileType> = listOf(
        SmartConnectProfileType.AUTO,
        SmartConnectProfileType.GAMING,
        SmartConnectProfileType.STREAMING,
        SmartConnectProfileType.BROWSING,
        SmartConnectProfileType.DOWNLOAD,
        SmartConnectProfileType.PRIVACY,
        SmartConnectProfileType.TELEGRAM,
    ),
)

@Immutable
@Serializable
data class TunOptions(
    val sessionName: String = "VEGA VPN",
    val mtu: Int = 1400,
    val ipv4Address: String = "10.10.10.2",
    val ipv4Prefix: Int = 30,
    val ipv6Address: String? = null,
    val ipv6Prefix: Int = 126,
    val routesV4: List<Pair<String, Int>> = listOf("0.0.0.0" to 0),
    val routesV6: List<Pair<String, Int>> = listOf("::" to 0),
    val dnsServers: List<String> = listOf("1.1.1.1", "9.9.9.9"),
    val bypassLan: Boolean = true,
    val blockIpv6OnIpv4Only: Boolean = true,
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.DISABLED,
    val splitTunnelPackages: Set<String> = emptySet(),
    val disallowOwnApp: Boolean = true,
    val metered: Boolean = false,
)

@Immutable
@Serializable
data class LeakTestReport(
    val externalIpV4: String? = null,
    val externalIpV6: String? = null,
    val country: String? = null,
    val asn: String? = null,
    val isp: String? = null,
    val dnsResolverIps: List<String> = emptyList(),
    val http204Ok: Boolean = false,
    val latencyMs: Int? = null,
    val ipv6LeakDetected: Boolean = false,
    val dnsLeakSuspected: Boolean = false,
    val testedThroughVpn: Boolean = false,
    val error: String? = null,
    val testedAtEpochMs: Long = System.currentTimeMillis(),
)
