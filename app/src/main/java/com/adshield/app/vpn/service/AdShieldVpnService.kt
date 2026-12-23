package com.adshield.app.vpn.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.adshield.app.AdShieldApp
import com.adshield.app.MainActivity
import com.adshield.app.R
import com.adshield.app.filtering.engine.DnsFilterEngine
import com.adshield.app.network.connectivity.NetworkMonitor
import com.adshield.app.network.doh.MultiProtocolUpstreamClient
import com.adshield.app.network.upstream.DnsProviders
import com.adshield.app.notifications.AdShieldNotifications
import com.adshield.app.settings.UserSettings
import com.adshield.app.vpn.routing.AppRoutingMode
import com.adshield.app.vpn.routing.ProtectionState
import com.adshield.app.vpn.routing.VpnEngineMode
import com.adshield.app.vpn.routing.VpnRuntimeState
import com.adshield.app.vpn.tunnel.DnsOnlyPacketLoop
import com.adshield.app.vpn.tunnel.LocalSocks5Server
import hev.htproxy.TProxyService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicReference

/**
 * Core Android VpnService for AdShield.
 *
 * Supports two real, connectivity-preserving filtering modes:
 * 1. Full-Device Tunnel Mode (default when native libhev-socks5-tunnel.so loads):
 *    Uses heiher/hev-socks5-tunnel (MIT, lwIP) to forward ALL IPv4/IPv6 TCP & UDP
 *    traffic through a hardened loopback SOCKS5 server that intercepts port 53 DNS
 *    locally (including hardcoded DNS servers) and forwards everything else with
 *    VpnService.protect().
 * 2. Lightweight DNS-Route Mode:
 *    Routes only virtual DNS IPs (10.111.222.2/32 & fd00:111:222::2/128) into TUN
 *    and handles IPv4/IPv6 UDP DNS directly in Kotlin.
 */
class AdShieldVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var socks5Server: LocalSocks5Server? = null
    private var dnsOnlyLoop: DnsOnlyPacketLoop? = null
    private var statsJob: Job? = null
    private var networkMonitor: NetworkMonitor? = null
    private var configFile: File? = null
    private val upstreamRef = AtomicReference<MultiProtocolUpstreamClient?>(null)

    @Volatile
    private var currentSettings: UserSettings = UserSettings()

    @Volatile
    private var isPaused: Boolean = false

    override fun onCreate() {
        super.onCreate()
        networkMonitor = NetworkMonitor(this) { snapshot ->
            _runtimeState.value = _runtimeState.value.copy(networkType = snapshot.type)
            // Update underlying network binding cleanly on Wi-Fi <-> Mobile transitions.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && vpnInterface != null) {
                runCatching {
                    val net = snapshot.network
                    setUnderlyingNetworks(if (net != null) arrayOf(net) else null)
                }
            }
            // Clear stale DNS entries on network change so roaming/captive portals work cleanly.
            appContainer().dnsCache.clear()
        }.also { it.start() }

        _runtimeState.value = _runtimeState.value.copy(
            nativeEngineAvailable = TProxyService.isNativeLoaded()
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn(reason = null)
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                pauseVpn()
                return START_STICKY
            }
            ACTION_RESUME -> {
                resumeVpn()
                return START_STICKY
            }
            ACTION_RELOAD -> {
                serviceScope.launch {
                    val settings = appContainer().settingsRepository.settings.first()
                    val modeChanged = settings.engineMode != currentSettings.engineMode ||
                        settings.enableIpv6 != currentSettings.enableIpv6 ||
                        settings.appRoutingMode != currentSettings.appRoutingMode ||
                        settings.selectedAppPackages != currentSettings.selectedAppPackages
                    currentSettings = settings
                    rebuildUpstream(settings)
                    if (_runtimeState.value.protectionState == ProtectionState.ACTIVE) {
                        if (modeChanged) {
                            restartTunnel(settings)
                        } else {
                            startForegroundWithState(ProtectionState.ACTIVE)
                        }
                    }
                }
                return START_STICKY
            }
            else -> {
                startForegroundWithState(ProtectionState.CONNECTING)
                serviceScope.launch {
                    startVpnInternal()
                }
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        // Triggered when the user revokes VPN consent or another VPN app takes over.
        stopVpn(reason = "VPN permission was revoked or another VPN became active.")
        super.onRevoke()
    }

    override fun onDestroy() {
        teardownTunnel()
        networkMonitor?.stop()
        networkMonitor = null
        upstreamRef.getAndSet(null)?.close()
        serviceScope.cancel()
        if (_runtimeState.value.protectionState == ProtectionState.CONNECTING ||
            _runtimeState.value.protectionState == ProtectionState.ACTIVE ||
            _runtimeState.value.protectionState == ProtectionState.PAUSED
        ) {
            _runtimeState.value = _runtimeState.value.copy(
                protectionState = ProtectionState.INACTIVE,
                sessionStartedAtMs = 0L
            )
        }
        super.onDestroy()
    }

    private suspend fun startVpnInternal() {
        if (prepare(this) != null) {
            stopVpn(reason = "VPN permission is required. Please tap the power button to grant consent.")
            return
        }

        _runtimeState.value = _runtimeState.value.copy(
            protectionState = ProtectionState.CONNECTING,
            errorMessage = null
        )
        isPaused = false

        val container = appContainer()
        // Ensure local rules are loaded before accepting traffic.
        container.filterRepository.ensureLoaded()
        val settings = container.settingsRepository.settings.first()
        currentSettings = settings
        rebuildUpstream(settings)

        restartTunnel(settings)

        // First-run boost: automatically download enabled official blocklists if not cached yet,
        // so Chrome and app blocking jumps from baseline starter rules to 100k+ rules immediately.
        serviceScope.launch {
            container.filterRepository.downloadMissingEnabledLists()
        }
    }

    private fun restartTunnel(settings: UserSettings) {
        teardownTunnel()

        val desiredMode = if (settings.engineMode == VpnEngineMode.FULL_TUNNEL && TProxyService.isNativeLoaded()) {
            VpnEngineMode.FULL_TUNNEL
        } else {
            VpnEngineMode.DNS_ONLY
        }

        val dnsEngine = DnsFilterEngine(
            matcher = containerMatcher(),
            cache = appContainer().dnsCache,
            upstreamProvider = {
                upstreamRef.get() ?: buildUpstream(settings).also { upstreamRef.set(it) }
            },
            statsSink = appContainer().statsRepository.dnsStatsSink,
            blockModeProvider = { currentSettings.blockResponseMode },
            failModeProvider = { currentSettings.failMode }
        )

        val builder = Builder()
            .setSession("NERA")
            .setConfigureIntent(openAppPendingIntent())
            .setBlocking(desiredMode == VpnEngineMode.DNS_ONLY)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        // Apply per-app VPN routing (respecting mutual exclusion of allowed/disallowed lists).
        applyAppRouting(builder, settings)

        val useIpv6 = settings.enableIpv6 && (networkMonitor?.state?.value?.hasIpv6 == true)

        val established = try {
            if (desiredMode == VpnEngineMode.FULL_TUNNEL) {
                builder.setMtu(TUN_MTU)
                    .addAddress(FULL_TUN_IPV4, 30)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer(FULL_TUN_DNS_IPV4)
                if (useIpv6) {
                    builder.addAddress(FULL_TUN_IPV6, 126)
                        .addRoute("::", 0)
                        .addDnsServer(FULL_TUN_DNS_IPV6)
                }
            } else {
                builder.setMtu(1500)
                    .addAddress(DNS_TUN_IPV4, 32)
                    .addRoute(DNS_TUN_DNS_IPV4, 32)
                    .addDnsServer(DNS_TUN_DNS_IPV4)
                if (useIpv6) {
                    builder.addAddress(DNS_TUN_IPV6, 128)
                        .addRoute(DNS_TUN_DNS_IPV6, 128)
                        .addDnsServer(DNS_TUN_DNS_IPV6)
                }
            }

            networkMonitor?.state?.value?.network?.let { activeNet ->
                builder.setUnderlyingNetworks(arrayOf(activeNet))
            }

            builder.establish()
        } catch (e: Exception) {
            stopVpn(reason = "Failed to establish local VPN interface: ${e.message ?: "unknown error"}")
            return
        }

        if (established == null) {
            stopVpn(reason = "Android declined to establish the VPN interface. Another VPN may be active.")
            return
        }

        vpnInterface = established

        val startedOk = if (desiredMode == VpnEngineMode.FULL_TUNNEL) {
            startFullTunnel(established, dnsEngine)
        } else {
            startDnsOnlyTunnel(established, dnsEngine)
        }

        if (!startedOk) {
            // Safe fallback to lightweight DNS-only mode if native engine failed to start
            if (desiredMode == VpnEngineMode.FULL_TUNNEL) {
                teardownTunnel()
                restartTunnel(settings.copy(engineMode = VpnEngineMode.DNS_ONLY))
            } else {
                stopVpn(reason = "Filtering engine failed to start.")
            }
            return
        }

        val now = System.currentTimeMillis()
        _runtimeState.value = _runtimeState.value.copy(
            protectionState = ProtectionState.ACTIVE,
            activeMode = desiredMode,
            sessionStartedAtMs = now,
            errorMessage = null,
            networkType = networkMonitor?.state?.value?.type ?: _runtimeState.value.networkType
        )
        startForegroundWithState(ProtectionState.ACTIVE)
        startStatsPolling(desiredMode)
    }

    private fun startFullTunnel(pfd: ParcelFileDescriptor, dnsEngine: DnsFilterEngine): Boolean {
        val socks = LocalSocks5Server(
            dnsEngine = dnsEngine,
            protectSocket = { socket -> protect(socket) },
            protectDatagram = { socket -> protect(socket) },
            blockDotPort853Provider = { currentSettings.blockDotPort853 },
            blockQuicUdp443Provider = { currentSettings.blockQuicUdp443 }
        )
        val socksPort = try {
            socks.start()
        } catch (_: Exception) {
            return false
        }
        socks5Server = socks

        val cfgFile = File(filesDir, "adshield-tunnel.yml")
        val yaml = buildString {
            appendLine("tunnel:")
            appendLine("  name: tun0")
            appendLine("  mtu: $TUN_MTU")
            appendLine("  multi-queue: false")
            appendLine("  ipv4: $FULL_TUN_IPV4")
            if (networkMonitor?.state?.value?.hasIpv6 == true && currentSettings.enableIpv6) {
                appendLine("  ipv6: '$FULL_TUN_IPV6'")
            }
            appendLine("  icmp: 'reply'")
            appendLine("socks5:")
            appendLine("  port: $socksPort")
            appendLine("  address: 127.0.0.1")
            appendLine("  udp: 'udp'")
            appendLine("  username: '${socks.username}'")
            appendLine("  password: '${socks.password}'")
            appendLine("misc:")
            appendLine("  max-session-count: 1024")
            appendLine("  connect-timeout: 10000")
            appendLine("  tcp-read-write-timeout: 180000")
            appendLine("  udp-read-write-timeout: 60000")
            appendLine("  log-level: warn")
        }
        try {
            cfgFile.writeText(yaml)
            // Restrict config file permissions to app owner only (contains ephemeral SOCKS5 credentials).
            cfgFile.setReadable(false, false)
            cfgFile.setReadable(true, true)
            cfgFile.setWritable(false, false)
            cfgFile.setWritable(true, true)
            configFile = cfgFile
        } catch (_: Exception) {
            socks.stop()
            socks5Server = null
            return false
        }

        val ok = runCatching {
            TProxyService.TProxyStartService(cfgFile.absolutePath, pfd.fd)
        }.getOrDefault(false)

        if (!ok) {
            socks.stop()
            socks5Server = null
            runCatching { cfgFile.delete() }
            configFile = null
        }
        return ok
    }

    private fun startDnsOnlyTunnel(pfd: ParcelFileDescriptor, dnsEngine: DnsFilterEngine): Boolean {
        return try {
            val loop = DnsOnlyPacketLoop(
                dnsEngine = dnsEngine,
                inputStream = FileInputStream(pfd.fileDescriptor),
                outputStream = FileOutputStream(pfd.fileDescriptor)
            )
            loop.start()
            dnsOnlyLoop = loop
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun pauseVpn() {
        isPaused = true
        teardownTunnel()
        _runtimeState.value = _runtimeState.value.copy(
            protectionState = ProtectionState.PAUSED,
            errorMessage = null
        )
        startForegroundWithState(ProtectionState.PAUSED)
    }

    private fun resumeVpn() {
        if (!isPaused && _runtimeState.value.protectionState == ProtectionState.ACTIVE) return
        startForegroundWithState(ProtectionState.CONNECTING)
        serviceScope.launch {
            startVpnInternal()
        }
    }

    private fun stopVpn(reason: String?) {
        isPaused = false
        teardownTunnel()
        val nextState = if (reason != null) ProtectionState.ERROR else ProtectionState.INACTIVE
        _runtimeState.value = _runtimeState.value.copy(
            protectionState = nextState,
            sessionStartedAtMs = 0L,
            errorMessage = reason,
            txBytes = 0L,
            rxBytes = 0L
        )
        if (reason != null) {
            AdShieldNotifications.notifyError(this, reason)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun teardownTunnel() {
        statsJob?.cancel()
        statsJob = null

        dnsOnlyLoop?.stop()
        dnsOnlyLoop = null

        if (TProxyService.isNativeLoaded() && runCatching { TProxyService.TProxyIsRunning() }.getOrDefault(false)) {
            runCatching { TProxyService.TProxyStopService() }
        }

        socks5Server?.stop()
        socks5Server = null

        configFile?.let { file ->
            runCatching { file.delete() }
        }
        configFile = null

        vpnInterface?.let { pfd ->
            runCatching { pfd.close() }
        }
        vpnInterface = null
    }

    private fun applyAppRouting(builder: Builder, settings: UserSettings) {
        val selected = settings.selectedAppPackages.filter { it != packageName }
        when (settings.appRoutingMode) {
            AppRoutingMode.ALL_APPS -> {
                runCatching { builder.addDisallowedApplication(packageName) }
            }
            AppRoutingMode.EXCLUDE_SELECTED -> {
                runCatching { builder.addDisallowedApplication(packageName) }
                for (pkg in selected) {
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            AppRoutingMode.INCLUDE_SELECTED -> {
                // AdShield is intentionally omitted from allowed list so it never loops.
                if (selected.isEmpty()) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                } else {
                    for (pkg in selected) {
                        runCatching { builder.addAllowedApplication(pkg) }
                    }
                }
            }
        }
    }

    private fun startStatsPolling(mode: VpnEngineMode) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            while (isActive && _runtimeState.value.protectionState == ProtectionState.ACTIVE) {
                if (mode == VpnEngineMode.FULL_TUNNEL && TProxyService.isNativeLoaded()) {
                    // Fail-safe watchdog: if the native tunnel exits unexpectedly, fall back
                    // to DNS-Only mode so the device never stays trapped without internet.
                    if (!runCatching { TProxyService.TProxyIsRunning() }.getOrDefault(false)) {
                        val fallbackSettings = currentSettings.copy(engineMode = VpnEngineMode.DNS_ONLY)
                        restartTunnel(fallbackSettings)
                        return@launch
                    }
                    val arr = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
                    if (arr != null && arr.size >= 4) {
                        _runtimeState.value = _runtimeState.value.copy(
                            txBytes = arr[1],
                            rxBytes = arr[3]
                        )
                    }
                } else {
                    dnsOnlyLoop?.let { loop ->
                        _runtimeState.value = _runtimeState.value.copy(
                            txBytes = loop.txBytes.get(),
                            rxBytes = loop.rxBytes.get()
                        )
                    }
                }
                val stats = appContainer().statsRepository.liveStats.value
                AdShieldNotifications.updateVpnNotification(
                    context = this@AdShieldVpnService,
                    state = ProtectionState.ACTIVE,
                    blockedTotal = stats.totalBlocked,
                    modeLabel = if (mode == VpnEngineMode.FULL_TUNNEL) "Strong Protection" else "Battery Saver",
                    quietMode = currentSettings.backgroundMode
                )
                delay(2_000L)
            }
        }
    }

    private fun startForegroundWithState(state: ProtectionState) {
        val stats = appContainer().statsRepository.liveStats.value
        val notification = AdShieldNotifications.buildVpnNotification(
            context = this,
            state = state,
            blockedTotal = stats.totalBlocked,
            modeLabel = if (_runtimeState.value.activeMode == VpnEngineMode.FULL_TUNNEL) "Strong Protection" else "Battery Saver",
            quietMode = currentSettings.backgroundMode
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                AdShieldNotifications.VPN_NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(AdShieldNotifications.VPN_NOTIFICATION_ID, notification)
        }
    }

    private fun buildUpstream(settings: UserSettings): MultiProtocolUpstreamClient {
        val provider = DnsProviders.byId(settings.dnsProviderId, settings.customDohUrl)
        return MultiProtocolUpstreamClient(
            provider = provider,
            protocol = settings.dnsProtocol,
            socketProtector = { socket -> protect(socket) },
            datagramProtector = { socket -> protect(socket) },
            systemDnsServersProvider = { networkMonitor?.currentSystemDns().orEmpty() },
            statusSink = MultiProtocolUpstreamClient.mutableStatusFlow()
        )
    }

    private fun rebuildUpstream(settings: UserSettings) {
        val next = buildUpstream(settings)
        val prev = upstreamRef.getAndSet(next)
        prev?.close()
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun appContainer() = (application as AdShieldApp).container
    private fun containerMatcher() = appContainer().filterMatcher

    companion object {
        const val ACTION_START = "com.adshield.app.vpn.START"
        const val ACTION_STOP = "com.adshield.app.vpn.STOP"
        const val ACTION_PAUSE = "com.adshield.app.vpn.PAUSE"
        const val ACTION_RESUME = "com.adshield.app.vpn.RESUME"
        const val ACTION_RELOAD = "com.adshield.app.vpn.RELOAD"

        private const val TUN_MTU = 1500
        private const val FULL_TUN_IPV4 = "198.18.0.1"
        private const val FULL_TUN_DNS_IPV4 = "198.18.0.2"
        private const val FULL_TUN_IPV6 = "fc00::1"
        private const val FULL_TUN_DNS_IPV6 = "fc00::2"

        private const val DNS_TUN_IPV4 = "10.111.222.1"
        private const val DNS_TUN_DNS_IPV4 = "10.111.222.2"
        private const val DNS_TUN_IPV6 = "fd00:111:222::1"
        private const val DNS_TUN_DNS_IPV6 = "fd00:111:222::2"

        private val _runtimeState = MutableStateFlow(VpnRuntimeState())
        val runtimeState: StateFlow<VpnRuntimeState> = _runtimeState.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, AdShieldVpnService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AdShieldVpnService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun pause(context: Context) {
            val intent = Intent(context, AdShieldVpnService::class.java).setAction(ACTION_PAUSE)
            context.startService(intent)
        }

        fun resume(context: Context) {
            val intent = Intent(context, AdShieldVpnService::class.java).setAction(ACTION_RESUME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun reload(context: Context) {
            if (_runtimeState.value.protectionState == ProtectionState.ACTIVE) {
                val intent = Intent(context, AdShieldVpnService::class.java).setAction(ACTION_RELOAD)
                context.startService(intent)
            }
        }
    }
}
