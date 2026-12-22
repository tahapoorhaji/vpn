package com.vegavpn.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * All supported networking backends in VEGA VPN.
 * MTProto is strictly an Application-Specific Proxy (Telegram only)
 * and MUST NEVER be conflated with device-wide VPN tunnel engines.
 */
@Serializable
enum class EngineId(
    val displayName: String,
    val shortLabel: String,
    val mode: NetworkingMode,
    val licenseSpdx: String,
    val upstreamRepo: String,
) {
    SING_BOX(
        displayName = "sing-box (libbox)",
        shortLabel = "sing-box",
        mode = NetworkingMode.DEVICE_WIDE_VPN,
        licenseSpdx = "GPL-3.0-or-later",
        upstreamRepo = "https://github.com/SagerNet/sing-box",
    ),
    XRAY(
        displayName = "Xray-core (Slim)",
        shortLabel = "Xray",
        mode = NetworkingMode.DEVICE_WIDE_VPN,
        licenseSpdx = "MPL-2.0 / LGPL-3.0",
        upstreamRepo = "https://github.com/XTLS/Xray-core",
    ),
    OPENVPN3(
        displayName = "OpenVPN 3 Core",
        shortLabel = "OpenVPN 3",
        mode = NetworkingMode.DEVICE_WIDE_VPN,
        licenseSpdx = "MPL-2.0 OR AGPL-3.0-only",
        upstreamRepo = "https://github.com/OpenVPN/openvpn3",
    ),
    WIREGUARD(
        displayName = "WireGuard",
        shortLabel = "WireGuard",
        mode = NetworkingMode.DEVICE_WIDE_VPN,
        licenseSpdx = "Apache-2.0",
        upstreamRepo = "https://github.com/WireGuard/wireguard-android",
    ),
    AMNEZIAWG(
        displayName = "AmneziaWG",
        shortLabel = "AmneziaWG",
        mode = NetworkingMode.DEVICE_WIDE_VPN,
        licenseSpdx = "Apache-2.0 / MIT",
        upstreamRepo = "https://github.com/amnezia-vpn/amneziawg-go",
    ),
    ARMAN_VPN(
        displayName = "Arman VPN (Mozilla/Fastly)",
        shortLabel = "Arman",
        mode = NetworkingMode.DEVICE_WIDE_VPN,
        licenseSpdx = "GPL-3.0",
        upstreamRepo = "https://github.com/armanlife/arman-vpn-client",
    ),
    MTPROTO(
        displayName = "MTProto (Telegram Proxy)",
        shortLabel = "MTProto",
        mode = NetworkingMode.APP_SPECIFIC_PROXY,
        licenseSpdx = "MIT (ref)",
        upstreamRepo = "https://github.com/9seconds/mtg",
    );

    val isDeviceWideVpn: Boolean get() = mode == NetworkingMode.DEVICE_WIDE_VPN
}

/**
 * Three strictly separated networking modes.
 */
@Serializable
enum class NetworkingMode {
    DEVICE_WIDE_VPN,
    PER_APP_SPLIT_TUNNEL,
    APP_SPECIFIC_PROXY,
}

@Serializable
enum class CapabilityFlag {
    FULL_TCP,
    FULL_UDP,
    IPV6_NATIVE,
    DOMAIN_SPLIT_ROUTING,
    TLS_ENCRYPTED,
    AEAD_CIPHER,
    ENCRYPTED_DNS,
    OBFUSCATED,
    ACCOUNT_BASED,
    RESTRICTED_PORTS,
    XHTTP_TRANSPORT,
    WARP_NATIVE,
    APP_SPECIFIC_ONLY,
    REQUIRES_CREDENTIALS,
    PLAIN_TEXT_PROXY,
}

@Immutable
@Serializable
data class EngineCapabilities(
    val flags: Set<CapabilityFlag>,
    val supportsPerAppSplitTunnel: Boolean = true,
    val supportsCustomDns: Boolean = true,
    val usesTunBridge: Boolean = false,
    val maxRecommendedMtu: Int = 1500,
    val supportedProtocols: Set<String> = emptySet(),
    val allowedTcpPorts: Set<Int> = emptySet(),
    val allowedUdpPortRanges: List<String> = emptyList(),
) {
    fun has(flag: CapabilityFlag): Boolean = flag in flags
    val isRestrictedPorts: Boolean get() = CapabilityFlag.RESTRICTED_PORTS in flags
    val supportsFullUdp: Boolean get() = CapabilityFlag.FULL_UDP in flags
}

@Serializable
enum class ProtocolType(val label: String) {
    VLESS("VLESS"),
    VMESS("VMess"),
    TROJAN("Trojan"),
    SHADOWSOCKS("Shadowsocks"),
    SHADOWSOCKS_2022("SS-2022"),
    HYSTERIA2("Hysteria2"),
    TUIC("TUIC"),
    ANYTLS("AnyTLS"),
    SOCKS5("SOCKS5"),
    HTTP_PROXY("HTTP"),
    WARP("WARP"),
    WIREGUARD("WireGuard"),
    AMNEZIAWG("AmneziaWG"),
    OPENVPN("OpenVPN"),
    ARMAN_FASTLY("Arman/Fastly"),
    MTPROTO("MTProto"),
    UNKNOWN("Unknown"),
}

@Serializable
enum class TransportType(val label: String) {
    TCP("TCP"),
    UDP("UDP"),
    WS("WebSocket"),
    GRPC("gRPC"),
    HTTP_UPGRADE("HTTPUpgrade"),
    XHTTP("XHTTP/SplitHTTP"),
    H2("HTTP/2"),
    QUIC("QUIC/H3"),
    MTPROTO_STANDARD("Standard"),
    MTPROTO_DD("Padded (dd)"),
    MTPROTO_EE("Fake-TLS (ee)"),
    NONE("Direct"),
}

@Serializable
enum class SecurityType(val label: String) {
    REALITY("REALITY"),
    TLS("TLS"),
    XTLS_VISION("XTLS-Vision"),
    ECH("ECH"),
    NOISE_AEAD("AEAD"),
    OPENVPN_TLS_CRYPT_V2("tls-crypt-v2"),
    OPENVPN_TLS_CRYPT("tls-crypt"),
    OPENVPN_TLS_AUTH("tls-auth"),
    OPENVPN_CERT("X.509"),
    NONE("None"),
}

@Serializable
enum class CredentialKind {
    USERNAME_PASSWORD,
    CLIENT_CERTIFICATE,
    PRIVATE_KEY_PASSPHRASE,
    MOZILLA_OAUTH_TOKEN,
    API_TOKEN,
}

@Serializable
enum class AuthRequirement {
    NONE,
    OPTIONAL,
    REQUIRED_USER_PASS,
    REQUIRED_CERT_OR_KEY,
    REQUIRED_MOZILLA_ACCOUNT,
}

@Serializable
enum class EngineOverrideMode(val label: String) {
    AUTO("Auto"),
    SING_BOX("sing-box"),
    XRAY("Xray-core"),
}

@Serializable
enum class TunStackMode(val singBoxValue: String, val label: String) {
    MIXED("mixed", "Mixed (TCP System + UDP gVisor)"),
    SYSTEM("system", "System (Max Speed)"),
    GVISOR("gvisor", "gVisor (Strict Isolation)"),
}

@Serializable
enum class MtProtoSecretType {
    STANDARD,
    PADDED_DD,
    FAKE_TLS_EE,
}
