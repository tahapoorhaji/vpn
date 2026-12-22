package com.vegavpn.engine.singbox

import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.TransportType
import com.vegavpn.core.model.TunStackMode
import com.vegavpn.core.model.UserSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingBoxConfigTranslatorTest {
    @Test
    fun modernV114SchemaHasZeroDeprecatedFields() {
        val uri = "vless://11111111-1111-1111-1111-111111111111@example.com:443?security=reality&sni=cdn.example.com&fp=chrome&pbk=PUBKEY&sid=abcd&flow=xtls-rprx-vision#Node"
        val json = SingBoxConfigTranslator.translateUriToConfig(
            rawConfig = uri,
            protocol = ProtocolType.VLESS,
            settings = UserSettings(tunStack = TunStackMode.MIXED, fakeIpEnabled = true, tlsFragmentEnabled = false),
        )
        assertFalse("independent_cache is deprecated in 1.14", json.contains("independent_cache"))
        assertFalse("store_rdrc is deprecated in 1.14", json.contains("store_rdrc"))
        assertFalse("legacy inbound sniff removed in 1.14", json.contains("\"sniff\":true"))
        assertFalse("legacy dns-out outbound removed in 1.14", json.contains("dns-out"))
        assertTrue(json.contains("\"cache_file\""))
        assertTrue(json.contains("\"store_dns\":true"))
        assertTrue(json.contains("\"store_fakeip\":true"))
        assertTrue(json.contains("\"action\":\"sniff\""))
        assertTrue(json.contains("\"action\":\"hijack-dns\""))
        assertTrue(json.contains("\"action\":\"resolve\""))
        assertTrue(json.contains("\"domain_resolver\":\"local-dns\""))
        assertTrue(json.contains("\"stack\":\"mixed\""))
        assertTrue(json.contains("\"mtu\":9000"))
        assertFalse("tls fragment must be OFF by default", json.contains("\"fragment\":true"))
    }

    @Test
    fun hysteria2UsesAdaptiveBbrWhenBandwidthAbsent() {
        val uri = "hy2://pass@example.com:8443?sni=example.com&obfs=salamander&obfs-password=secret&alpn=h3#Hy2"
        val json = SingBoxConfigTranslator.translateUriToConfig(uri, ProtocolType.HYSTERIA2, UserSettings())
        assertFalse("Must not hardcode up_mbps", json.contains("up_mbps"))
        assertFalse("Must not hardcode down_mbps", json.contains("down_mbps"))
        assertTrue(json.contains("\"obfs\""))
        assertTrue(json.contains("salamander"))
    }

    @Test
    fun hysteria2PreservesExplicitBandwidthAndHopInterval() {
        val uri = "hy2://pass@example.com:8443?sni=example.com&up_mbps=50&down_mbps=200&hop_interval=30s#Hy2Brutal"
        val json = SingBoxConfigTranslator.translateUriToConfig(uri, ProtocolType.HYSTERIA2, UserSettings())
        assertTrue(json.contains("\"up_mbps\":50"))
        assertTrue(json.contains("\"down_mbps\":200"))
        assertTrue(json.contains("\"hop_interval\":\"30s\""))
    }

    @Test
    fun muxSafetyBlocksVisionGrpcH2XhttpQuic() {
        assertFalse(SingBoxConfigTranslator.isMuxSafe(ProtocolType.VLESS, TransportType.TCP, "xtls-rprx-vision"))
        assertFalse(SingBoxConfigTranslator.isMuxSafe(ProtocolType.VLESS, TransportType.GRPC, null))
        assertFalse(SingBoxConfigTranslator.isMuxSafe(ProtocolType.VLESS, TransportType.XHTTP, null))
        assertFalse(SingBoxConfigTranslator.isMuxSafe(ProtocolType.HYSTERIA2, TransportType.QUIC, null))
        assertTrue(SingBoxConfigTranslator.isMuxSafe(ProtocolType.VMESS, TransportType.WS, null))
    }
}
