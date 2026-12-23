package com.adshield.app.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adshield.app.ui.components.AdShieldTopBar
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.components.SectionHeader
import com.adshield.app.ui.theme.LocalGlassPalette

@Composable
fun GuideScreen(
    onBack: () -> Unit,
    onOpenNotificationSettings: () -> Unit
) {
    val palette = LocalGlassPalette.current

    Column(modifier = Modifier.fillMaxSize()) {
        AdShieldTopBar(title = "Modes & Setup Guide", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionHeader("Which Mode Should I Pick?")
            SectionCard(contentPadding = 18) {
                GuideRow(
                    icon = Icons.Rounded.Shield,
                    tint = palette.accent,
                    title = "Standard Mode (Recommended)",
                    body = "Best protection for Chrome, games, shopping apps, and news. Catches ads even when an app ignores your phone's default settings."
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = palette.divider)
                GuideRow(
                    icon = Icons.Rounded.BatterySaver,
                    tint = palette.activeGreen,
                    title = "Battery Saver Mode",
                    body = "Uses much less battery because videos, music, and downloads go straight to the internet while NERA still checks website names for ads. Great for long days and streaming."
                )
            }

            SectionHeader("Hide Notification (Background Mode)")
            SectionCard(contentPadding = 18) {
                GuideRow(
                    icon = Icons.Rounded.NotificationsOff,
                    tint = palette.accentSoft,
                    title = "Run quietly with nothing in your way",
                    body = "1. Turn on Background Mode on the Home screen.\n2. Tap the button below and switch off \"Quiet Background Status\" in Android settings.\n\nNERA keeps protecting your phone quietly in the background. Android itself always keeps a tiny key icon in the status bar while a VPN is on."
                )
                Spacer(modifier = Modifier.height(10.dp))
                TextButton(
                    onClick = onOpenNotificationSettings,
                    colors = ButtonDefaults.textButtonColors(contentColor = palette.accent)
                ) {
                    Text("Open notification toggle")
                }
            }

            SectionHeader("Best Results in Chrome")
            SectionCard(contentPadding = 18) {
                GuideRow(
                    icon = Icons.Rounded.Public,
                    tint = palette.accent,
                    title = "Stop Chrome from bypassing NERA",
                    body = "1. Open Chrome → Settings → Privacy and security → Use secure DNS.\n2. Choose \"With your current service provider\" or turn it off so Chrome uses NERA.\n3. In Android Settings → Network & internet → Private DNS, keep it on Automatic or Off.\n4. In NERA → Filters, turn on \"Extra App & Browser Ads\" for stronger banner and popup blocking."
                )
            }

            SectionHeader("Honest Note on YouTube & Spotify")
            SectionCard(contentPadding = 18) {
                Text(
                    text = "NERA blocks third-party ad networks, popups, banners, and trackers used across Chrome, games, news, shopping apps, YouTube, and Spotify — without slowing down playback or breaking logins.\n\nHowever, ads built directly into the same video or audio stream (such as YouTube video ads, Spotify audio ads, and Instagram/Facebook sponsored posts) cannot be removed safely at the network level without inspecting encrypted traffic or modifying those apps.\n\nFor those, you can switch on Ad Skipper on the Home screen (skips or mutes YouTube ads, mutes Spotify ads) or watch in Ad-free Web. Both are best-effort.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}

@Composable
private fun GuideRow(
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    title: String,
    body: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
