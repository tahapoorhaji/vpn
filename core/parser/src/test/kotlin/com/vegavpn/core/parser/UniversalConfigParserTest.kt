package com.vegavpn.core.parser

import com.vegavpn.core.model.EngineId
import com.vegavpn.core.model.ProtocolType
import com.vegavpn.core.model.TransportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UniversalConfigParserTest {
    @Test
    fun routesXhttpVlessToXrayAndStandardVlessToSingBox() {
        val xhttp = "vless://550e8400-e29b-41d4-a716-446655440000@edge.example.com:443?type=xhttp&security=reality&sni=example.com#XHTTPNode"
        val ws = "vless://550e8400-e29b-41d4-a716-446655440000@ws.example.com:443?type=ws&security=tls&sni=ws.example.com#WSNode"
        val (cands, report) = UniversalConfigParser.parseBatch("$xhttp\n$ws\nnot-a-valid-uri")
        assertEquals(2, cands.size)
        assertEquals(1, report.failedCount)
        assertEquals(EngineId.XRAY, cands[0].profile.engineId)
        assertEquals(TransportType.XHTTP, cands[0].profile.transport)
        assertEquals(EngineId.SING_BOX, cands[1].profile.engineId)
    }

    @Test
    fun distinguishesStockWireGuardFromAmneziaWgAndFlagsJmax() {
        val stockWg = """
            [Interface]
            PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
            Address = 10.0.0.2/32
            MTU = 1420
            [Peer]
            PublicKey = BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=
            Endpoint = 1.2.3.4:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val awg = """
            [Interface]
            PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
            Address = 10.0.0.2/32
            MTU = 1280
            Jc = 4
            Jmin = 40
            Jmax = 1300
            S1 = 15
            H1 = 123456
            [Peer]
            PublicKey = BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=
            Endpoint = 5.6.7.8:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val wgRes = UniversalConfigParser.parseWireGuardOrAwg(stockWg, "home.conf", null).getOrThrow()
        assertEquals(EngineId.WIREGUARD, wgRes.profile.engineId)
        assertTrue(wgRes.profile.warnings.isEmpty())

        val awgRes = UniversalConfigParser.parseWireGuardOrAwg(awg, "obf.conf", null).getOrThrow()
        assertEquals(EngineId.AMNEZIAWG, awgRes.profile.engineId)
        assertTrue(awgRes.profile.warnings.any { it.contains("Jmax") })
    }

    @Test
    fun openVpnLosslessAndWarnsDeprecated() {
        val ovpn = """
            client
            dev tun
            proto udp
            remote vpn.example.org 1194
            comp-lzo
            cipher BF-CBC
            auth-user-pass
            <ca>
            -----BEGIN CERTIFICATE-----
            TEST
            -----END CERTIFICATE-----
            </ca>
            <tls-crypt-v2>
            KEY
            </tls-crypt-v2>
        """.trimIndent()
        val cand = UniversalConfigParser.parseOpenVpn(ovpn, "corp.ovpn", null).getOrThrow()
        assertEquals(EngineId.OPENVPN3, cand.profile.engineId)
        assertEquals(ProtocolType.OPENVPN, cand.profile.protocol)
        assertTrue(cand.rawConfig.contains("comp-lzo"))
        assertTrue(cand.rawConfig.contains("<tls-crypt-v2>"))
        assertEquals(2, cand.profile.warnings.size)
        assertTrue(cand.profile.isMissingCredentials)
    }

    @Test
    fun base64BundleAndMtProtoSeparation() {
        val inner = listOf(
            "trojan://pass123@t.example.com:443?sni=t.example.com#T1",
            "tg://proxy?server=1.1.1.1&port=443&secret=0123456789abcdef0123456789abcdef",
        ).joinToString("\n")
        val b64 = Base64.getEncoder().encodeToString(inner.toByteArray())
        val (cands, _) = UniversalConfigParser.parseBatch(b64)
        assertEquals(2, cands.size)
        assertEquals(EngineId.SING_BOX, cands[0].profile.engineId)
        assertEquals(EngineId.MTPROTO, cands[1].profile.engineId)
        assertFalse(cands[1].profile.isDeviceWideVpn)
    }

    @Test
    fun safeZipExtractorBlocksZipSlip() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("../../etc/passwd.ovpn"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
        }
        val res = SafeZipExtractor.extractConfigEntries(ByteArrayInputStream(baos.toByteArray()))
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is SecurityException)
    }

    @Test
    fun safeZipExtractorAllowsValidFilesAndParsesSubQuota() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("configs/eu.conf"))
            zos.write("[Interface]\nPrivateKey = A=\n[Peer]\nEndpoint = 1.1.1.1:51820".toByteArray())
            zos.closeEntry()
        }
        val res = SafeZipExtractor.extractConfigEntries(ByteArrayInputStream(baos.toByteArray())).getOrThrow()
        assertEquals(1, res.entries.size)
        assertEquals("configs/eu.conf", res.entries[0].safeRelativePath)

        val quota = ImportAndSubscriptionManager.parseSubscriptionUserInfo("upload=100; download=200; total=1000; expire=1999999999")
        assertEquals(100L, quota.uploadBytes)
        assertEquals(200L, quota.downloadBytes)
        assertEquals(1000L, quota.totalBytes)
        assertEquals(1999999999L, quota.expireEpochSec)
    }

    @Test
    fun parsesClashYamlViaSnakeYamlEngineKmp() {
        val yaml = """
            proxies:
              - name: "DE-VLESS"
                type: vless
                server: de.example.com
                port: 443
                tls: true
                network: ws
                servername: de.example.com
        """.trimIndent()
        val (cands, report) = UniversalConfigParser.parseBatch(yaml, "clash.yml")
        assertEquals(1, cands.size)
        assertEquals(0, report.failedCount)
        assertEquals("DE-VLESS", cands[0].profile.name)
        assertEquals(EngineId.SING_BOX, cands[0].profile.engineId)
    }
}
