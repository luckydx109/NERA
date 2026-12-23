package com.adshield.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adshield.app.ui.components.AdShieldTopBar
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.components.SectionHeader

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        AdShieldTopBar(title = "Privacy & Limits", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionHeader("What Stays on Your Phone")
            SectionCard {
                BulletItem("Every ad-blocking decision happens right on your phone.")
                BulletItem("No account, sign-up, subscription, or hidden fees.")
                BulletItem("No tracking, analytics, or ads inside NERA.")
                BulletItem("NERA never saves the websites or apps you visit.")
                BulletItem("Only simple daily totals (like how many ads were blocked) are kept.")
                BulletItem("Cloud backups are turned off so your settings stay private.")
            }

            SectionHeader("What Uses the Internet")
            SectionCard {
                BulletItem("Website name lookups go to the privacy server you pick so pages can load. In Private mode, your Wi-Fi or mobile provider cannot read them.")
                BulletItem("Blocklist updates download directly from public ad-block sources over a secure connection without sending anything about you.")
                BulletItem("Your normal videos, chats, and shopping go straight to the apps you use — never through any NERA server.")
            }

            SectionHeader("What NERA Never Does")
            SectionCard {
                BulletItem("Never reads your passwords, messages, or secure web pages.")
                BulletItem("Never installs security certificates or requires root access.")
                BulletItem("Never sends your browsing activity to anyone.")
            }

            SectionHeader("Honest Limits")
            SectionCard {
                Text(
                    "No safe, privacy-respecting ad blocker can remove every single ad everywhere. Here is what to expect:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                BulletItem("Works great for banners, popups, redirects, and tracking across Chrome, games, news, and shopping apps.")
                BulletItem("Ads that come from the exact same video or audio stream as the app itself (like YouTube video ads, Spotify audio ads, and Instagram/Facebook feed ads) cannot be blocked safely without reading private encrypted traffic.")
                BulletItem("Ad Skipper is off until you turn it on. It then reads the screen of the YouTube apps only, or the Spotify player only. Nothing it sees is stored or sent.")
                BulletItem("If Chrome's own \"Use secure DNS\" option is on, it may skip NERA — check Modes & App Guide for the 10-second fix.")
                BulletItem("Some phones stop background apps aggressively to save battery. Allowing NERA to run unrestricted helps it stay active longer.")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BulletItem(text: String) {
    Text(
        text = "•  $text",
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Normal),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(vertical = 3.5.dp)
    )
}
