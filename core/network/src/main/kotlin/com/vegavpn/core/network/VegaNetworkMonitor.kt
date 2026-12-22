package com.vegavpn.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.runtime.Immutable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
data class NetworkSnapshot(
    val isAvailable: Boolean = false,
    val isMetered: Boolean = false,
    val transportLabel: String = "None",
    val activeNetworkHandle: Long? = null,
    val hasValidatedInternet: Boolean = false,
)

/**
 * Modern, OEM-safe ConnectivityMonitor avoiding deprecated `allNetworks` calls.
 * Wraps every Android ConnectivityManager call safely against SecurityException /
 * TooManyRequestsException on Android 11–16 devices.
 */
@Singleton
class VegaNetworkMonitor @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var lastNonVpnNetwork: Network? = null

    private val _snapshot = MutableStateFlow(readCurrent())
    val snapshot: StateFlow<NetworkSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            lastNonVpnNetwork = network
            _snapshot.value = readCurrent()
        }

        override fun onLost(network: Network) {
            if (lastNonVpnNetwork == network) {
                lastNonVpnNetwork = null
            }
            _snapshot.value = readCurrent()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                lastNonVpnNetwork = network
            }
            _snapshot.value = readCurrent()
        }
    }

    fun start() {
        if (registered) return
        val cm = connectivityManager ?: return
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm.registerNetworkCallback(req, callback)
            registered = true
            _snapshot.value = readCurrent()
        }
    }

    fun stop() {
        if (!registered) return
        val cm = connectivityManager ?: return
        runCatching {
            cm.unregisterNetworkCallback(callback)
        }
        registered = false
    }

    fun findNonVpnUnderlyingNetworks(): Array<Network> {
        val cm = connectivityManager ?: return emptyArray()
        return runCatching {
            val candidates = mutableListOf<Network>()
            cm.activeNetwork?.let { net ->
                val caps = cm.getNetworkCapabilities(net)
                if (caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                ) {
                    candidates.add(net)
                }
            }
            lastNonVpnNetwork?.let { net ->
                if (net !in candidates) {
                    val caps = cm.getNetworkCapabilities(net)
                    if (caps != null &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    ) {
                        candidates.add(net)
                    }
                }
            }
            candidates.toTypedArray()
        }.getOrDefault(emptyArray())
    }

    fun readCurrent(): NetworkSnapshot {
        val cm = connectivityManager ?: return NetworkSnapshot()
        return runCatching {
            val networks = findNonVpnUnderlyingNetworks()
            val chosen = networks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            } ?: networks.firstOrNull() ?: cm.activeNetwork?.takeIf { net ->
                cm.getNetworkCapabilities(net)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            } ?: return@runCatching NetworkSnapshot()

            val caps = cm.getNetworkCapabilities(chosen) ?: return@runCatching NetworkSnapshot()
            val transport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                else -> "Other"
            }
            NetworkSnapshot(
                isAvailable = true,
                isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                transportLabel = transport,
                activeNetworkHandle = runCatching { chosen.networkHandle }.getOrNull(),
                hasValidatedInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            )
        }.getOrDefault(NetworkSnapshot())
    }
}
