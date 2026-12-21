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

@Singleton
class VegaNetworkMonitor @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _snapshot = MutableStateFlow(readCurrent())
    val snapshot: StateFlow<NetworkSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _snapshot.value = readCurrent()
        }

        override fun onLost(network: Network) {
            _snapshot.value = readCurrent()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            _snapshot.value = readCurrent()
        }
    }

    fun start() {
        if (registered) return
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            connectivityManager.registerNetworkCallback(req, callback)
            registered = true
            _snapshot.value = readCurrent()
        }
    }

    fun stop() {
        if (!registered) return
        runCatching {
            connectivityManager.unregisterNetworkCallback(callback)
        }
        registered = false
    }

    fun findNonVpnUnderlyingNetworks(): Array<Network> {
        return runCatching {
            connectivityManager.allNetworks.filter { net ->
                val caps = connectivityManager.getNetworkCapabilities(net) ?: return@filter false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            }.toTypedArray()
        }.getOrDefault(emptyArray())
    }

    fun readCurrent(): NetworkSnapshot {
        val networks = findNonVpnUnderlyingNetworks()
        val chosen = networks.firstOrNull { net ->
            val caps = connectivityManager.getNetworkCapabilities(net)
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        } ?: networks.firstOrNull() ?: return NetworkSnapshot()

        val caps = connectivityManager.getNetworkCapabilities(chosen) ?: return NetworkSnapshot()
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            else -> "Other"
        }
        return NetworkSnapshot(
            isAvailable = true,
            isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            transportLabel = transport,
            activeNetworkHandle = chosen.networkHandle,
            hasValidatedInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        )
    }
}
