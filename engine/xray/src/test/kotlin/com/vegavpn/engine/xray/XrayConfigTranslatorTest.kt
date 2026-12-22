package com.vegavpn.engine.xray

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class XrayConfigTranslatorTest {
    @Test
    fun preservesXhttpExtraXmuxMlkemAndSocksAuth() {
        val extra = URLEncoder.encode(
            """{"mode":"packet-up","scMaxEachPostBytes":1000000,"scMinPostsIntervalMs":30,"xPaddingBytes":"100-1000","noGRPCHeader":true,"xmux":{"maxConcurrency":"16-32"}}""",
            "UTF-8",
        )
        val uri = "vless://11111111-1111-1111-1111-111111111111@example.com:443?type=xhttp&security=reality&sni=cdn.example.com&fp=chrome&pbk=PUB&sid=ab&spx=%2F&encryption=mlkem768x25519plus.native.0rtt&path=%2Fxhttp&extra=$extra#X"
        val out = XrayConfigTranslator.buildLocalSocksConfig(
            rawConfig = uri,
            localSocksPort = 10808,
            socksUsername = "v_user",
            socksPassword = "v_secret_password",
            tlsFragmentEnabled = false,
        )
        assertTrue(out.contains("\"auth\":\"password\""))
        assertTrue(out.contains("\"udp\":true"))
        assertTrue(out.contains("v_user"))
        assertTrue(out.contains("mlkem768x25519plus.native.0rtt"))
        assertTrue(out.contains("scMaxEachPostBytes"))
        assertTrue(out.contains("xmux"))
        assertTrue(out.contains("\"tcpNoDelay\":true"))
        assertTrue(out.contains("\"tcpKeepAliveInterval\":30"))
        assertTrue(out.contains("\"tcpKeepAliveIdle\":60"))
        assertFalse(out.contains("fragment-out"))
    }

    @Test
    fun preservesMkcpAndOptionalTlsFragment() {
        val uri = "vless://11111111-1111-1111-1111-111111111111@example.com:443?type=kcp&security=tls&sni=example.com&alpn=h2,http/1.1&seed=myseed&headerType=srtp#Kcp"
        val out = XrayConfigTranslator.buildLocalSocksConfig(
            rawConfig = uri,
            localSocksPort = 10809,
            tlsFragmentEnabled = true,
        )
        assertTrue(out.contains("\"kcpSettings\""))
        assertTrue(out.contains("\"seed\":\"myseed\""))
        assertTrue(out.contains("\"type\":\"srtp\""))
        assertTrue(out.contains("\"alpn\":[\"h2\",\"http/1.1\"]"))
        assertTrue(out.contains("\"dialerProxy\":\"fragment-out\""))
    }

    @Test
    fun muxSafetyGuardsRejectUnsafeTransports() {
        assertFalse(XrayConfigTranslator.isMuxSafe("tcp", "xtls-rprx-vision"))
        assertFalse(XrayConfigTranslator.isMuxSafe("xhttp", null))
        assertFalse(XrayConfigTranslator.isMuxSafe("grpc", null))
        assertTrue(XrayConfigTranslator.isMuxSafe("ws", null))
    }
}
