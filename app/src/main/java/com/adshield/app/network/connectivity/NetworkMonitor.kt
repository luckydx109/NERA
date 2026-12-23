package com.adshield.app.network.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.InetAddress

enum class NetworkType {
    NONE,
    WIFI,
    CELLULAR,
    ETHERNET,
    OTHER
}

data class NetworkSnapshot(
    val network: Network? = null,
    val type: NetworkType = NetworkType.NONE,
    val systemDnsServers: List<InetAddress> = emptyList(),
    val hasIpv6: Boolean = false
)

/**
 * Tracks underlying non-VPN network transitions (Wi-Fi <-> Mobile Data)
 * and extracts system DNS servers for custom DoH bootstrap and Fail-Open fallback.
 */
class NetworkMonitor(
    context: Context,
    private val onNetworkChanged: ((NetworkSnapshot) -> Unit)? = null
) {
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val _state = MutableStateFlow(NetworkSnapshot())
    val state: StateFlow<NetworkSnapshot> = _state.asStateFlow()

    @Volatile
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateFromNetwork(network)
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            updateFromNetwork(network, linkProperties)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            updateFromNetwork(network, caps = networkCapabilities)
        }

        override fun onLost(network: Network) {
            if (_state.value.network == network) {
                val next = NetworkSnapshot(type = NetworkType.NONE)
                _state.value = next
                onNetworkChanged?.invoke(next)
            }
        }
    }

    fun start() {
        if (registered) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching {
            cm.registerNetworkCallback(request, callback)
            registered = true
            cm.activeNetwork?.let { active ->
                val caps = cm.getNetworkCapabilities(active)
                if (caps != null && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    updateFromNetwork(active, caps = caps)
                }
            }
        }
    }

    fun stop() {
        if (!registered) return
        runCatching { cm.unregisterNetworkCallback(callback) }
        registered = false
    }

    fun currentSystemDns(): List<InetAddress> = _state.value.systemDnsServers

    private fun updateFromNetwork(
        network: Network,
        knownProps: LinkProperties? = null,
        caps: NetworkCapabilities? = null
    ) {
        val networkCaps = caps ?: runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
        if (networkCaps != null && networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            return
        }
        val props = knownProps ?: runCatching { cm.getLinkProperties(network) }.getOrNull()
        val type = when {
            networkCaps == null -> NetworkType.OTHER
            networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
            networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.CELLULAR
            networkCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
            else -> NetworkType.OTHER
        }
        val dnsList = props?.dnsServers?.filter { !it.isLoopbackAddress }.orEmpty()
        val hasIpv6 = props?.linkAddresses?.any {
            it.address is java.net.Inet6Address && !it.address.isLinkLocalAddress
        } ?: false

        val snapshot = NetworkSnapshot(
            network = network,
            type = type,
            systemDnsServers = dnsList,
            hasIpv6 = hasIpv6
        )
        val prev = _state.value
        _state.value = snapshot
        if (prev.network != snapshot.network || prev.type != snapshot.type) {
            onNetworkChanged?.invoke(snapshot)
        }
    }
}
