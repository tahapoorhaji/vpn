package com.vegavpn.engine.xray

import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigTranslatorTest {
    @Test
    fun buildsXhttpLocalSocksConfig() {
        val uri = "vless://550e8400-e29b-41d4-a716-446655440000@edge.example.com:443?type=xhttp&security=reality&sni=example.com&pbk=PK&sid=12&path=%2Fapi&mode=packet-up#X1"
        val json = XrayConfigTranslator.buildLocalSocksConfig(uri, 10888)
        assertTrue(json.contains("\"port\":10888"))
        assertTrue(json.contains("\"network\":\"xhttp\""))
        assertTrue(json.contains("\"security\":\"reality\""))
        assertTrue(json.contains("\"path\":\"/api\""))
    }
}
