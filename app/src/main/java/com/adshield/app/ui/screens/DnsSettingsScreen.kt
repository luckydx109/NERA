package com.adshield.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.adshield.app.filtering.dns.BlockResponseMode
import com.adshield.app.network.doh.ResolverHealth
import com.adshield.app.network.doh.ResolverStatus
import com.adshield.app.network.upstream.DnsProtocol
import com.adshield.app.network.upstream.DnsProviders
import com.adshield.app.settings.UserSettings
import com.adshield.app.ui.components.AdShieldTopBar
import com.adshield.app.ui.components.GlassSwitch
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.components.SectionHeader
import com.adshield.app.ui.components.StatusPill
import com.adshield.app.ui.theme.LocalGlassPalette

@Composable
fun DnsSettingsScreen(
    settings: UserSettings,
    resolverStatus: ResolverStatus,
    probeResult: String?,
    isProbing: Boolean,
    onBack: () -> Unit,
    onSelectProvider: (String) -> Unit,
    onSelectProtocol: (DnsProtocol) -> Unit,
    onSaveCustomDoh: (String) -> Boolean,
    onSelectBlockMode: (BlockResponseMode) -> Unit,
    onToggleBlockDot853: (Boolean) -> Unit,
    onTestResolver: () -> Unit
) {
    val palette = LocalGlassPalette.current
    var showCustomDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        AdShieldTopBar(title = "Privacy Server", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val healthColor = when (resolverStatus.health) {
                ResolverHealth.HEALTHY -> palette.activeGreen
                ResolverHealth.DEGRADED -> palette.warning
                ResolverHealth.ERROR -> palette.destructive
                ResolverHealth.IDLE -> palette.subtleText
            }
            val healthLabel = when (resolverStatus.health) {
                ResolverHealth.HEALTHY -> "Working well"
                ResolverHealth.DEGRADED -> "Slow or retrying"
                ResolverHealth.ERROR -> "Not responding"
                ResolverHealth.IDLE -> "Ready to test"
            }

            SectionCard(contentPadding = 16) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        StatusPill(text = healthLabel, color = healthColor)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (resolverStatus.lastLatencyMs > 0)
                                "Response speed: ${resolverStatus.lastLatencyMs} ms"
                            else
                                "Tap Check to test your selected server",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!probeResult.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = probeResult,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.activeGreen
                            )
                        }
                    }
                    TextButton(onClick = onTestResolver, enabled = !isProbing) {
                        if (isProbing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Check")
                        }
                    }
                }
            }

            SectionHeader("Connection Privacy")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val labels = mapOf(
                    DnsProtocol.DOH to "Private",
                    DnsProtocol.DOT to "Secure TLS",
                    DnsProtocol.UDP to "Basic"
                )
                DnsProtocol.entries.forEachIndexed { idx, proto ->
                    SegmentedButton(
                        selected = settings.dnsProtocol == proto,
                        onClick = { onSelectProtocol(proto) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = DnsProtocol.entries.size)
                    ) {
                        Text(labels[proto] ?: proto.name, maxLines = 1)
                    }
                }
            }
            Text(
                text = when (settings.dnsProtocol) {
                    DnsProtocol.DOH -> "Recommended: keeps website lookups hidden from your Wi-Fi or mobile provider."
                    DnsProtocol.DOT -> "Encrypted lookup method that works well on most networks."
                    DnsProtocol.UDP -> "Unencrypted basic mode. Choose Private unless a network blocks encrypted lookups."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (settings.dnsProtocol == DnsProtocol.UDP) palette.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            SectionHeader("Choose Server")
            SectionCard(contentPadding = 0) {
                DnsProviders.ALL.forEach { provider ->
                    val selected = settings.dnsProviderId == provider.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectProvider(provider.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = { onSelectProvider(provider.id) })
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                provider.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                provider.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(start = 56.dp), color = palette.divider)
                }

                val customSelected = settings.dnsProviderId == DnsProviders.CUSTOM_PROVIDER_ID
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCustomDialog = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = customSelected, onClick = { showCustomDialog = true })
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Your own server link",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            text = settings.customDohUrl.ifBlank { "Tap to add a private HTTPS lookup address" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            SectionHeader("How Blocked Ads Behave")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = settings.blockResponseMode == BlockResponseMode.ZERO_IP,
                    onClick = { onSelectBlockMode(BlockResponseMode.ZERO_IP) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                ) { Text("Silent Block", maxLines = 1) }
                SegmentedButton(
                    selected = settings.blockResponseMode == BlockResponseMode.NXDOMAIN,
                    onClick = { onSelectBlockMode(BlockResponseMode.NXDOMAIN) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                ) { Text("Not Found", maxLines = 1) }
            }
            SectionCard(contentPadding = 16) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Stop apps from skipping NERA",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            "Turn this off if your phone's Private DNS setting stops websites from loading.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    GlassSwitch(checked = settings.blockDotPort853, onCheckedChange = onToggleBlockDot853)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showCustomDialog) {
        var urlInput by remember { mutableStateOf(settings.customDohUrl.ifBlank { "https://" }) }
        var urlError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text("Add private server link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it; urlError = null },
                        label = { Text("https://example.com/dns-query") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Kept locked safely on your phone.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (urlError != null) {
                        Text(urlError!!, style = MaterialTheme.typography.bodySmall, color = palette.destructive)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (onSaveCustomDoh(urlInput)) showCustomDialog = false
                        else urlError = "Please enter a valid public https:// link."
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) { Text("Cancel") }
            }
        )
    }
}
