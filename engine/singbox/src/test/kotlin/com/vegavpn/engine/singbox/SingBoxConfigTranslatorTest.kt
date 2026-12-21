package com.vegavpn.engine.singbox

import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.UserSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SingBoxConfigTranslatorTest {
    @Test
    fun translatesVlessRealityAndHysteria2() {
        val vless = "vless://550e8400-e29b-41d4-a716-446655440000@edge.example.com:443?security=reality&pbk=PUBKEY123&sid=ab12&sni=www.cloudflare.com&flow=xtls-rprx-vision#R1"
        val out = SingBoxConfigTranslator.translateUriToConfig(vless, ProtocolType.VLESS, UserSettings())
        val obj = Json.parseToJsonElement(out).jsonObject
        val proxy = obj["outbounds"]!!.jsonArray.first().jsonObject
        assertEquals("vless", proxy["type"]!!.jsonPrimitive.content)
        assertEquals("xtls-rprx-vision", proxy["flow"]!!.jsonPrimitive.content)
        assertTrue(proxy["tls"]!!.jsonObject["reality"]!!.jsonObject["enabled"]!!.jsonPrimitive.content.toBoolean())

        val hy2 = "hy2://pass@hy.example.com:443?sni=hy.example.com&obfs=salamander&obfs-password=opass#HY2"
        val hyOut = SingBoxConfigTranslator.translateUriToConfig(hy2, ProtocolType.HYSTERIA2, UserSettings())
        assertTrue(hyOut.contains("\"type\":\"hysteria2\""))
        assertTrue(hyOut.contains("\"salamander\""))
    }
}
