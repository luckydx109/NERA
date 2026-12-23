package com.adshield.app.vpn.routing

import com.adshield.app.network.connectivity.NetworkType

enum class ProtectionState {
    INACTIVE,
    CONNECTING,
    ACTIVE,
    PAUSED,
    ERROR
}

enum class VpnEngineMode(val label: String, val description: String) {
    FULL_TUNNEL(
        label = "Standard Mode",
        description = "Best ad blocking across Chrome, games, and apps that ignore normal phone settings."
    ),
    DNS_ONLY(
        label = "Battery Saver Mode",
        description = "Uses much less battery by checking only website names while video and downloads run directly."
    )
}

enum class AppRoutingMode(val label: String) {
    ALL_APPS("All apps"),
    EXCLUDE_SELECTED("Skip selected"),
    INCLUDE_SELECTED("Only selected")
}

data class VpnRuntimeState(
    val protectionState: ProtectionState = ProtectionState.INACTIVE,
    val activeMode: VpnEngineMode = VpnEngineMode.FULL_TUNNEL,
    val sessionStartedAtMs: Long = 0L,
    val networkType: NetworkType = NetworkType.NONE,
    val errorMessage: String? = null,
    val nativeEngineAvailable: Boolean = true,
    val txBytes: Long = 0L,
    val rxBytes: Long = 0L
)
