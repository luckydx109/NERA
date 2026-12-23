package com.adshield.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adshield.app.filtering.engine.FailMode
import com.adshield.app.settings.ThemeMode
import com.adshield.app.settings.UserSettings
import com.adshield.app.ui.components.GlassSegmented
import com.adshield.app.ui.components.GlassSwitch
import com.adshield.app.ui.components.NavigationRow
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.components.SectionHeader
import com.adshield.app.ui.components.liquidEnter
import com.adshield.app.ui.liquid.LocalBottomBarPadding
import com.adshield.app.ui.theme.LocalGlassPalette
import com.adshield.app.vpn.routing.VpnEngineMode

@Composable
fun SettingsScreen(
    settings: UserSettings,
    nativeEngineAvailable: Boolean,
    cacheEntryCount: Int,
    onOpenDnsSettings: () -> Unit,
    onOpenCustomRules: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onSetEngineMode: (VpnEngineMode) -> Unit,
    onSetFailMode: (FailMode) -> Unit,
    onSetBackgroundMode: (Boolean) -> Unit,
    onSetBlockQuic: (Boolean) -> Unit,
    onSetIpv6: (Boolean) -> Unit,
    onSetAutoStart: (Boolean) -> Unit,
    onSetAutoUpdate: (Boolean) -> Unit,
    onClearCache: () -> Unit
) {
    val palette = LocalGlassPalette.current
    var confirmStrictMode by remember { mutableStateOf(false) }

    val themeModes = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
    val standardActive = settings.engineMode == VpnEngineMode.FULL_TUNNEL && nativeEngineAvailable

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassSegmented(
                options = listOf("Auto", "Light", "Dark"),
                selectedIndex = themeModes.indexOf(settings.themeMode).coerceAtLeast(0),
                onSelect = { onSetTheme(themeModes[it]) },
                modifier = Modifier.liquidEnter(0)
            )

            SectionHeader("Protection")
            Column(
                modifier = Modifier.liquidEnter(1),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassSegmented(
                    options = listOf("Standard", "Battery Saver"),
                    selectedIndex = if (standardActive) 0 else 1,
                    onSelect = { index ->
                        if (index == 0) {
                            if (nativeEngineAvailable) onSetEngineMode(VpnEngineMode.FULL_TUNNEL)
                        } else {
                            onSetEngineMode(VpnEngineMode.DNS_ONLY)
                        }
                    }
                )
                GlassSegmented(
                    options = listOf("Stay online", "Strict"),
                    selectedIndex = if (settings.failMode == FailMode.FAIL_OPEN) 0 else 1,
                    onSelect = { index ->
                        if (index == 0) {
                            onSetFailMode(FailMode.FAIL_OPEN)
                        } else if (settings.failMode != FailMode.FAIL_CLOSED) {
                            confirmStrictMode = true
                        }
                    }
                )
            }

            SectionHeader("Everyday")
            SectionCard(modifier = Modifier.liquidEnter(2), contentPadding = 0) {
                ToggleRow("Quiet mode", settings.backgroundMode, onSetBackgroundMode)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp), color = palette.divider)
                ToggleRow("Auto-update lists", settings.autoUpdateFilters, onSetAutoUpdate)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp), color = palette.divider)
                ToggleRow("Start after reboot", settings.autoStartOnBoot, onSetAutoStart)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp), color = palette.divider)
                ToggleRow("IPv6", settings.enableIpv6, onSetIpv6)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp), color = palette.divider)
                ToggleRow("Chrome fallback (QUIC)", settings.blockQuicUdp443, onSetBlockQuic)
            }

            SectionHeader("More")
            SectionCard(modifier = Modifier.liquidEnter(3), contentPadding = 0) {
                NavigationRow(
                    icon = Icons.Rounded.Dns,
                    title = "DNS server",
                    accent = palette.activeGreen,
                    onClick = onOpenDnsSettings
                )
                HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = palette.divider)
                NavigationRow(
                    icon = Icons.AutoMirrored.Rounded.Rule,
                    title = "My rules",
                    accent = palette.accentSoft,
                    onClick = onOpenCustomRules
                )
                HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = palette.divider)
                NavigationRow(
                    icon = Icons.Rounded.NotificationsOff,
                    title = "Hide notification",
                    accent = palette.accent,
                    onClick = onOpenNotificationSettings
                )
                HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = palette.divider)
                NavigationRow(
                    icon = Icons.Rounded.Cached,
                    title = "Clear DNS cache",
                    trailingText = "$cacheEntryCount",
                    accent = palette.subtleText,
                    onClick = onClearCache
                )
                HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = palette.divider)
                NavigationRow(
                    icon = Icons.AutoMirrored.Rounded.HelpOutline,
                    title = "Guide",
                    accent = palette.accent,
                    onClick = onOpenGuide
                )
                HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = palette.divider)
                NavigationRow(
                    icon = Icons.Rounded.PrivacyTip,
                    title = "Privacy & limits",
                    accent = palette.activeGreen,
                    onClick = onOpenPrivacy
                )
                HorizontalDivider(modifier = Modifier.padding(start = 68.dp), color = palette.divider)
                NavigationRow(
                    icon = Icons.Rounded.Info,
                    title = "About",
                    accent = palette.subtleText,
                    onClick = onOpenAbout
                )
            }

            Spacer(modifier = Modifier.height(12.dp + LocalBottomBarPadding.current))
        }
    }

    if (confirmStrictMode) {
        AlertDialog(
            onDismissRequest = { confirmStrictMode = false },
            title = { Text("Turn on Strict?") },
            text = {
                Text("If the DNS server can't be reached, websites stop loading until you switch back to Stay online.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmStrictMode = false
                        onSetFailMode(FailMode.FAIL_CLOSED)
                    }
                ) { Text("Turn on", color = palette.warning) }
            },
            dismissButton = {
                TextButton(onClick = { confirmStrictMode = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(12.dp))
        GlassSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
