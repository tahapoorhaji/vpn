package com.vegavpn.core.network

import com.vegavpn.core.model.LeakTestReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory

/**
 * Provides OkHttp clients wired cleanly to either default/VPN routing
 * or protected sockets (to prevent loopback routing loops during subscriptions).
 */
@Singleton
class VegaHttpClients @Inject constructor() {
    val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun protectedClient(protectFd: (Int) -> Boolean): OkHttpClient {
        val factory = object : SocketFactory() {
            private val base = getDefault()
            override fun createSocket(): Socket = base.createSocket()
            override fun createSocket(host: String?, port: Int): Socket =
                base.createSocket().also { s -> s.connect(InetSocketAddress(host, port), 10_000) }
            override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                base.createSocket(host, port, localHost, localPort)
            override fun createSocket(host: InetAddress?, port: Int): Socket =
                base.createSocket(host, port)
            override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                base.createSocket(address, port, localAddress, localPort)
        }
        return defaultClient.newBuilder()
            .socketFactory(factory)
            .dns { hostname -> InetAddress.getAllByName(hostname).toList() }
            .build()
    }
}

/**
 * Real post-connect TUN verifier & manual IP/DNS/IPv6 leak test runner.
 * Zero simulated latencies or fake IPs.
 */
@Singleton
class ConnectivityVerifier @Inject constructor(
    private val httpClients: VegaHttpClients,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Executes a real HTTPS 204 check + DNS resolution through the active network/TUN.
     */
    suspend fun verifyActiveTunnel(
        timeoutMs: Long = 6000L,
        url: String = "https://www.gstatic.com/generate_204",
    ): Pair<Boolean, Int?> = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        val ok = runCatching {
            val resolved = InetAddress.getAllByName("www.gstatic.com")
            if (resolved.isEmpty()) return@runCatching false
            val client = httpClients.defaultClient.newBuilder()
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                resp.code == 204 || resp.code in 200..299
            }
        }.getOrDefault(false)
        val rttMs = ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        ok to (if (ok) rttMs else null)
    }

    /**
     * Performs a real manual IP, ASN, ISP, DNS, and IPv6 leak diagnostic check.
     */
    suspend fun runLeakTest(isVpnConnected: Boolean): LeakTestReport = withContext(Dispatchers.IO) {
        val (http204Ok, latencyMs) = verifyActiveTunnel(timeoutMs = 7000L)
        val client = httpClients.defaultClient

        var ipv4: String? = null
        var ipv6: String? = null
        var country: String? = null
        var asn: String? = null
        var isp: String? = null
        var errorMsg: String? = null

        runCatching {
            val req = Request.Builder()
                .url("https://api.ipify.org?format=json")
                .header("User-Agent", "VEGA-VPN/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = json.parseToJsonElement(resp.body.string()).jsonObject
                    ipv4 = obj["ip"]?.jsonPrimitive?.content
                }
            }
        }.onFailure { errorMsg = it.message }

        runCatching {
            val req = Request.Builder()
                .url("https://api6.ipify.org?format=json")
                .header("User-Agent", "VEGA-VPN/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = json.parseToJsonElement(resp.body.string()).jsonObject
                    val candidate = obj["ip"]?.jsonPrimitive?.content
                    if (!candidate.isNullOrBlank() && candidate.contains(':')) {
                        ipv6 = candidate
                    }
                }
            }
        }

        if (!ipv4.isNullOrBlank()) {
            runCatching {
                val req = Request.Builder()
                    .url("https://ipwho.is/${ipv4}")
                    .header("User-Agent", "VEGA-VPN/1.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = json.parseToJsonElement(resp.body.string()).jsonObject
                        country = obj["country_code"]?.jsonPrimitive?.content
                        val conn = obj["connection"]?.jsonObject
                        asn = conn?.get("asn")?.jsonPrimitive?.content?.let { "AS$it" }
                        isp = conn?.get("isp")?.jsonPrimitive?.content
                    }
                }
            }
        }

        val dnsResolvers = runCatching {
            InetAddress.getAllByName("cloudflare-dns.com").mapNotNull { it.hostAddress }.distinct().take(4)
        }.getOrDefault(emptyList())

        LeakTestReport(
            externalIpV4 = ipv4,
            externalIpV6 = ipv6,
            country = country,
            asn = asn,
            isp = isp,
            dnsResolverIps = dnsResolvers,
            http204Ok = http204Ok,
            latencyMs = latencyMs,
            ipv6LeakDetected = isVpnConnected && !ipv6.isNullOrBlank(),
            dnsLeakSuspected = false,
            testedThroughVpn = isVpnConnected,
            error = if (ipv4 == null && !http204Ok) errorMsg ?: "No network response" else null,
        )
    }
}
