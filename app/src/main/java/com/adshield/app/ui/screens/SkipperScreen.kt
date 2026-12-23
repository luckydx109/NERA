package com.adshield.app.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.adshield.app.skipper.SkipperAccess
import com.adshield.app.ui.components.AdShieldTopBar
import com.adshield.app.ui.components.GlassIconTile
import com.adshield.app.ui.components.GlassSurface
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.components.StatusPill
import com.adshield.app.ui.theme.LocalGlassPalette

private enum class Helper(val title: String, val disclosure: String) {
    YOUTUBE(
        title = "Allow the YouTube ad skipper?",
        disclosure = "NERA uses Android's Accessibility Service to look at the screen of the YouTube and " +
            "YouTube Music apps only, so it can press Skip and turn the sound off while an ad plays.\n\n" +
            "Nothing on your screen is saved or sent anywhere. You can switch it off at any time."
    ),
    MUSIC(
        title = "Allow the Spotify ad mute?",
        disclosure = "Android only shares what is playing with apps that have Notification access. NERA " +
            "looks at Spotify's player only, to mute adverts.\n\nIt does not read your notifications and " +
            "sends nothing anywhere. You can switch it off at any time."
    )
}

@Composable
fun SkipperScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalGlassPalette.current

    var youtubeOn by remember { mutableStateOf(SkipperAccess.isYouTubeSkipperOn(context)) }
    var musicOn by remember { mutableStateOf(SkipperAccess.isMusicMuterOn(context)) }
    var asking by remember { mutableStateOf<Helper?>(null) }

    // The switches live in Android settings, so look again each time the user comes back.
    LifecycleResumeEffect(Unit) {
        youtubeOn = SkipperAccess.isYouTubeSkipperOn(context)
        musicOn = SkipperAccess.isMusicMuterOn(context)
        onPauseOrDispose { }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AdShieldTopBar(title = "Ad Skipper", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HelperCard(
                icon = Icons.Rounded.SkipNext,
                tint = palette.accentGlow,
                title = "YouTube",
                body = "Presses Skip for you and mutes the ad.",
                on = youtubeOn,
                onAction = {
                    if (youtubeOn) SkipperAccess.openAccessibilitySettings(context) else asking = Helper.YOUTUBE
                }
            )
            HelperCard(
                icon = Icons.Rounded.MusicOff,
                tint = palette.activeGreen,
                title = "Spotify",
                body = "Mutes the phone while an ad plays.",
                on = musicOn,
                onAction = {
                    if (musicOn) SkipperAccess.openNotificationAccess(context) else asking = Helper.MUSIC
                }
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !(youtubeOn && musicOn)) {
                SectionCard {
                    CardHeading(Icons.Rounded.LockOpen, palette.blobB, "Switch greyed out?")
                    Spacer(modifier = Modifier.height(10.dp))
                    BodyText(
                        "Android locks these for apps installed from a file. Open App info, tap ⋮ at the " +
                            "top, choose \"Allow restricted settings\", then try again."
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    PillButton("Open App info", palette.blobB) { SkipperAccess.openAppInfo(context) }
                }
            }

            SectionCard {
                BodyText("Best-effort helper; ads may briefly appear before skipping or muting.")
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }

    asking?.let { helper ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(helper.title) },
            text = { Text(helper.disclosure) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = null
                        when (helper) {
                            Helper.YOUTUBE -> SkipperAccess.openAccessibilitySettings(context)
                            Helper.MUSIC -> SkipperAccess.openNotificationAccess(context)
                        }
                    }
                ) { Text("I agree") }
            },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Not now") } }
        )
    }
}

@Composable
private fun HelperCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    body: String,
    on: Boolean,
    onAction: () -> Unit
) {
    val palette = LocalGlassPalette.current
    SectionCard {
        CardHeading(icon, tint, title)
        Spacer(modifier = Modifier.height(10.dp))
        BodyText(body)
        Spacer(modifier = Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(
                text = if (on) "On" else "Off",
                color = if (on) palette.activeGreen else palette.subtleText,
                pulse = on
            )
            Spacer(modifier = Modifier.weight(1f))
            PillButton(if (on) "Manage" else "Turn on", tint, onAction)
        }
    }
}

@Composable
private fun CardHeading(icon: ImageVector, tint: Color, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlassIconTile(icon = icon, tint = tint)
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun BodyText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun PillButton(label: String, tint: Color, onClick: () -> Unit) {
    GlassSurface(shape = RoundedCornerShape(999.dp), tint = tint, onClick = onClick) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )
    }
}
