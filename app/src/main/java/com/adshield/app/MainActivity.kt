package com.adshield.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.adshield.app.browser.ShieldBrowserActivity
import com.adshield.app.filters.updater.ProtectionLevel
import com.adshield.app.network.doh.MultiProtocolUpstreamClient
import com.adshield.app.network.upstream.DnsProviders
import com.adshield.app.notifications.AdShieldNotifications
import com.adshield.app.settings.UserSettings
import com.adshield.app.ui.components.GlassBackground
import com.adshield.app.ui.components.GlassNavBar
import com.adshield.app.ui.components.GlassNavItem
import com.adshield.app.ui.liquid.LocalBottomBarPadding
import com.adshield.app.ui.screens.AboutScreen
import com.adshield.app.ui.screens.AppsScreen
import com.adshield.app.ui.screens.CustomRulesScreen
import com.adshield.app.ui.screens.DnsSettingsScreen
import com.adshield.app.ui.screens.FiltersScreen
import com.adshield.app.ui.screens.GuideScreen
import com.adshield.app.ui.screens.HomeScreen
import com.adshield.app.ui.screens.PrivacyScreen
import com.adshield.app.ui.screens.SettingsScreen
import com.adshield.app.ui.screens.SkipperScreen
import com.adshield.app.ui.screens.StatisticsScreen
import com.adshield.app.ui.theme.AdShieldTheme
import com.adshield.app.ui.theme.LocalGlassPalette
import com.adshield.app.vpn.routing.ProtectionState
import com.adshield.app.vpn.routing.VpnEngineMode
import com.adshield.app.vpn.service.AdShieldVpnService
import com.adshield.app.workers.FilterUpdateWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    private val vpnConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            requestNotificationPermissionIfNeeded()
            AdShieldVpnService.start(this)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Protection still runs cleanly regardless */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as AdShieldApp).container

        setContent {
            val settings by container.settingsRepository.settings.collectAsState(initial = UserSettings())
            AdShieldTheme(themeMode = settings.themeMode) {
                NeraRoot(
                    settings = settings,
                    onToggleVpn = { toggleVpn() },
                    onMinimizeApp = { moveTaskToBack(true) }
                )
            }
        }
    }

    private fun toggleVpn() {
        val current = AdShieldVpnService.runtimeState.value.protectionState
        when (current) {
            ProtectionState.ACTIVE, ProtectionState.CONNECTING -> AdShieldVpnService.stop(this)
            ProtectionState.PAUSED -> AdShieldVpnService.resume(this)
            ProtectionState.INACTIVE, ProtectionState.ERROR -> {
                val prepareIntent: Intent? = VpnService.prepare(this)
                if (prepareIntent != null) {
                    vpnConsentLauncher.launch(prepareIntent)
                } else {
                    requestNotificationPermissionIfNeeded()
                    AdShieldVpnService.start(this)
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

private enum class TopTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Rounded.Shield),
    STATS("stats", "Stats", Icons.Rounded.BarChart),
    LISTS("filters", "Lists", Icons.Rounded.FilterList),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings)
}

@Composable
private fun NeraRoot(
    settings: UserSettings,
    onToggleVpn: () -> Unit,
    onMinimizeApp: () -> Unit
) {
    val context = LocalContext.current
    val container = (context.applicationContext as AdShieldApp).container
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val isDark = LocalGlassPalette.current.isDark

    val vpnState by AdShieldVpnService.runtimeState.collectAsState()
    val liveStats by container.statsRepository.liveStats.collectAsState()
    // Remember the flow: a fresh Room flow on every recomposition made the weekly chart flicker.
    val today = LocalDate.now()
    val weeklyFlow = remember(today) { container.statsRepository.observeLastDays(7) }
    val weeklyStats by weeklyFlow.collectAsState(initial = emptyList())
    val filterLists by container.filterRepository.observeFilterLists().collectAsState(initial = emptyList())
    val customRules by container.filterRepository.observeCustomRules().collectAsState(initial = emptyList())
    val activeRuleCount by container.filterRepository.activeRuleCount.collectAsState()
    val isUpdating by container.filterRepository.isUpdating.collectAsState()
    val resolverStatus by MultiProtocolUpstreamClient.globalStatus.collectAsState()

    val protectionLevel = remember(filterLists) { ProtectionLevel.fromLists(filterLists) }

    // One-time upgrade to the stronger default shield (existing installs only had light lists on).
    LaunchedEffect(Unit) {
        if (!container.settingsRepository.protectionV2Applied.first()) {
            container.filterRepository.applyProtectionLevel(ProtectionLevel.STRONG)
            container.settingsRepository.markProtectionV2Applied()
        }
    }

    var lastUpdateMsg by remember { mutableStateOf<String?>(null) }
    var probeMsg by remember { mutableStateOf<String?>(null) }
    var isProbing by remember { mutableStateOf(false) }
    var showBackgroundDialog by remember { mutableStateOf(false) }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val topRoutes = remember { TopTab.entries.map { it.route }.toSet() + "apps" }
    val showBottomBar = currentDest?.route in topRoutes

    val goTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    GlassBackground {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottomBar) {
                    val selectedIndex = TopTab.entries.indexOfFirst { tab ->
                        currentDest?.hierarchy?.any { it.route == tab.route } == true
                    }
                    GlassNavBar(
                        items = TopTab.entries.map { GlassNavItem(it.label, it.icon) },
                        selectedIndex = selectedIndex,
                        onSelect = { index -> goTab(TopTab.entries[index].route) }
                    )
                }
            }
        ) { innerPadding ->
            val bottomBarPadding = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp
            CompositionLocalProvider(LocalBottomBarPadding provides bottomBarPadding) {
                NavHost(
                    navController = navController,
                    startDestination = TopTab.HOME.route,
                    modifier = Modifier.then(if (showBottomBar) Modifier else Modifier.navigationBarsPadding()),
                enterTransition = {
                    fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.95f, animationSpec = tween(420, easing = FastOutSlowInEasing))
                },
                exitTransition = {
                    fadeOut(tween(200)) +
                        scaleOut(targetScale = 1.03f, animationSpec = tween(300, easing = FastOutSlowInEasing))
                },
                popEnterTransition = {
                    fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 1.04f, animationSpec = tween(420, easing = FastOutSlowInEasing))
                },
                popExitTransition = {
                    fadeOut(tween(200)) +
                        scaleOut(targetScale = 0.96f, animationSpec = tween(300, easing = FastOutSlowInEasing))
                }
            ) {
                composable(TopTab.HOME.route) {
                    HomeScreen(
                        vpnState = vpnState,
                        stats = liveStats,
                        settings = settings,
                        protectionLevel = protectionLevel,
                        isUpdatingFilters = isUpdating,
                        onToggleProtection = onToggleVpn,
                        onToggleBatterySaver = { enableSaver ->
                            scope.launch {
                                val nextMode = if (enableSaver) VpnEngineMode.DNS_ONLY else VpnEngineMode.FULL_TUNNEL
                                container.settingsRepository.setEngineMode(nextMode)
                                AdShieldVpnService.reload(context)
                            }
                        },
                        onRunInBackground = { showBackgroundDialog = true },
                        onSetProtectionLevel = { level ->
                            scope.launch { container.filterRepository.applyProtectionLevel(level) }
                        },
                        onOpenApps = { navController.navigate("apps") { launchSingleTop = true } },
                        onOpenLists = { goTab(TopTab.LISTS.route) },
                        onOpenRules = { navController.navigate("rules") },
                        onOpenDns = { navController.navigate("dns") },
                        onOpenSkipper = { navController.navigate("skipper") { launchSingleTop = true } },
                        onOpenBrowser = { ShieldBrowserActivity.open(context, isDark) }
                    )
                }

                composable(TopTab.STATS.route) {
                    StatisticsScreen(
                        todayStats = liveStats,
                        weeklyRows = weeklyStats,
                        onResetStats = { scope.launch { container.statsRepository.resetAllStats() } }
                    )
                }

                composable("apps") {
                    AppsScreen(
                        settings = settings,
                        onSetMode = { mode ->
                            scope.launch {
                                container.settingsRepository.setAppRoutingMode(mode)
                                AdShieldVpnService.reload(context)
                            }
                        },
                        onToggleApp = { pkg ->
                            scope.launch {
                                container.settingsRepository.toggleAppSelection(pkg)
                                AdShieldVpnService.reload(context)
                            }
                        },
                        onReset = {
                            scope.launch {
                                container.settingsRepository.resetAppRouting()
                                AdShieldVpnService.reload(context)
                            }
                        }
                    )
                }

                composable(TopTab.LISTS.route) {
                    FiltersScreen(
                        filterLists = filterLists,
                        activeRuleCount = activeRuleCount,
                        isUpdating = isUpdating,
                        lastUpdateMessage = lastUpdateMsg,
                        onToggleList = { id, enabled ->
                            scope.launch { container.filterRepository.setFilterEnabled(id, enabled) }
                        },
                        onUpdateAll = {
                            scope.launch {
                                val summary = container.filterRepository.updateAllEnabledLists()
                                lastUpdateMsg = "Updated ${summary.updatedCount} list(s)" +
                                    if (summary.failedCount > 0) ", ${summary.failedCount} couldn't update." else "."
                            }
                        },
                        onUpdateSingle = { id ->
                            scope.launch {
                                val err = container.filterRepository.updateSingleList(id)
                                lastUpdateMsg = if (err == null) "List updated." else "Couldn't update: $err"
                            }
                        },
                        onAddCustom = { name, url, cat, onResult ->
                            scope.launch {
                                val res = container.filterRepository.addCustomFilter(name, url, cat)
                                res.onFailure { onResult(it.message ?: "Couldn't add list.") }
                                    .onSuccess {
                                        lastUpdateMsg = "Added ${it.name}"
                                        onResult(null)
                                    }
                            }
                        },
                        onRemoveCustom = { entity ->
                            scope.launch { container.filterRepository.removeCustomFilter(entity) }
                        },
                        onRestoreDefaults = {
                            scope.launch {
                                container.filterRepository.restoreDefaultLists()
                                lastUpdateMsg = "Default lists restored."
                            }
                        }
                    )
                }

                composable(TopTab.SETTINGS.route) {
                    SettingsScreen(
                        settings = settings,
                        nativeEngineAvailable = vpnState.nativeEngineAvailable,
                        cacheEntryCount = container.dnsCache.size(),
                        onOpenDnsSettings = { navController.navigate("dns") },
                        onOpenCustomRules = { navController.navigate("rules") },
                        onOpenGuide = { navController.navigate("guide") },
                        onOpenPrivacy = { navController.navigate("privacy") },
                        onOpenAbout = { navController.navigate("about") },
                        onOpenNotificationSettings = {
                            scope.launch {
                                container.settingsRepository.setBackgroundMode(true)
                                AdShieldVpnService.reload(context)
                            }
                            AdShieldNotifications.openHideNotificationSettings(context)
                        },
                        onSetTheme = { mode -> scope.launch { container.settingsRepository.setThemeMode(mode) } },
                        onSetEngineMode = { mode ->
                            scope.launch {
                                container.settingsRepository.setEngineMode(mode)
                                AdShieldVpnService.reload(context)
                            }
                        },
                        onSetFailMode = { mode -> scope.launch { container.settingsRepository.setFailMode(mode) } },
                        onSetBackgroundMode = { enabled ->
                            scope.launch {
                                container.settingsRepository.setBackgroundMode(enabled)
                                AdShieldVpnService.reload(context)
                            }
                        },
                        onSetBlockQuic = { enabled ->
                            scope.launch { container.settingsRepository.setBlockQuicUdp443(enabled) }
                        },
                        onSetIpv6 = { enabled ->
                            scope.launch {
                                container.settingsRepository.setEnableIpv6(enabled)
                                AdShieldVpnService.reload(context)
                            }
                        },
                        onSetAutoStart = { enabled ->
                            scope.launch { container.settingsRepository.setAutoStartOnBoot(enabled) }
                        },
                        onSetAutoUpdate = { enabled ->
                            scope.launch {
                                container.settingsRepository.setAutoUpdateFilters(enabled)
                                FilterUpdateWorker.schedule(context, enabled)
                            }
                        },
                        onClearCache = { container.dnsCache.clear() }
                    )
                }

                composable("guide") {
                    GuideScreen(
                        onBack = { navController.popBackStack() },
                        onOpenNotificationSettings = {
                            scope.launch {
                                container.settingsRepository.setBackgroundMode(true)
                                AdShieldVpnService.reload(context)
                            }
                            AdShieldNotifications.openHideNotificationSettings(context)
                        }
                    )
                }

                composable("dns") {
                    DnsSettingsScreen(
                        settings = settings,
                        resolverStatus = resolverStatus,
                        probeResult = probeMsg,
                        isProbing = isProbing,
                        onBack = { navController.popBackStack() },
                        onSelectProvider = { id ->
                            scope.launch {
                                container.settingsRepository.setDnsProvider(id)
                                container.dnsCache.clear()
                                AdShieldVpnService.reload(context)
                            }
                        },
                        onSelectProtocol = { proto ->
                            scope.launch {
                                container.settingsRepository.setDnsProtocol(proto)
                                container.dnsCache.clear()
                                AdShieldVpnService.reload(context)
                            }
                        },
                        onSaveCustomDoh = { url ->
                            if (DnsProviders.isValidCustomDohUrl(url)) {
                                scope.launch {
                                    container.settingsRepository.setCustomDohUrl(url)
                                    container.settingsRepository.setDnsProvider(DnsProviders.CUSTOM_PROVIDER_ID)
                                    container.dnsCache.clear()
                                    AdShieldVpnService.reload(context)
                                }
                                true
                            } else false
                        },
                        onSelectBlockMode = { mode ->
                            scope.launch { container.settingsRepository.setBlockResponseMode(mode) }
                        },
                        onToggleBlockDot853 = { enabled ->
                            scope.launch { container.settingsRepository.setBlockDotPort853(enabled) }
                        },
                        onTestResolver = {
                            scope.launch {
                                isProbing = true
                                probeMsg = null
                                val provider = DnsProviders.byId(settings.dnsProviderId, settings.customDohUrl)
                                val res = MultiProtocolUpstreamClient.testResolver(provider, settings.dnsProtocol)
                                probeMsg = res.fold(
                                    onSuccess = { ms -> "Connected to ${provider.name} in $ms ms." },
                                    onFailure = { "Couldn't reach ${provider.name}. Check your internet or try another server." }
                                )
                                isProbing = false
                            }
                        }
                    )
                }

                composable("rules") {
                    CustomRulesScreen(
                        rules = customRules,
                        onBack = { navController.popBackStack() },
                        onAddRule = { pattern, isAllow, note, onRes ->
                            scope.launch {
                                val r = container.filterRepository.addCustomRule(pattern, isAllow, note)
                                onRes(r.exceptionOrNull()?.message)
                            }
                        },
                        onToggleRule = { id, enabled ->
                            scope.launch { container.filterRepository.setCustomRuleEnabled(id, enabled) }
                        },
                        onDeleteRule = { entity ->
                            scope.launch { container.filterRepository.deleteCustomRule(entity) }
                        }
                    )
                }

                composable("skipper") {
                    SkipperScreen(onBack = { navController.popBackStack() })
                }

                composable("privacy") {
                    PrivacyScreen(onBack = { navController.popBackStack() })
                }

                composable("about") {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
                }
            }
        }
    }

    if (showBackgroundDialog) {
        AlertDialog(
            onDismissRequest = { showBackgroundDialog = false },
            title = { Text("Run quietly in background?") },
            text = {
                Text(
                    "NERA will switch to a silent, hidden-from-lockscreen status and minimize out of your way.\n\nTo hide the notification completely, tap \"Hide notification\" and turn off Quiet Background Status in Android settings."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBackgroundDialog = false
                        scope.launch {
                            container.settingsRepository.setBackgroundMode(true)
                            AdShieldVpnService.reload(context)
                        }
                        onMinimizeApp()
                    }
                ) { Text("Run quietly") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showBackgroundDialog = false
                        scope.launch {
                            container.settingsRepository.setBackgroundMode(true)
                            AdShieldVpnService.reload(context)
                        }
                        AdShieldNotifications.openHideNotificationSettings(context)
                    }
                ) { Text("Hide notification") }
            }
        )
    }
}
