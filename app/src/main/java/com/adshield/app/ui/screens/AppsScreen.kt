package com.adshield.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adshield.app.settings.UserSettings
import com.adshield.app.ui.components.AdShieldTopBar
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.liquid.LocalBottomBarPadding
import com.adshield.app.ui.theme.LocalGlassPalette
import com.adshield.app.utils.InstalledAppInfo
import com.adshield.app.utils.InstalledAppsProvider
import com.adshield.app.vpn.routing.AppRoutingMode

@Composable
fun AppsScreen(
    settings: UserSettings,
    onSetMode: (AppRoutingMode) -> Unit,
    onToggleApp: (String) -> Unit,
    onReset: () -> Unit
) {
    val glass = LocalGlassPalette.current
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = InstalledAppsProvider.loadLaunchableApps(context)
        loading = false
    }

    val filtered = remember(apps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) apps
        else apps.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AdShieldTopBar(
            title = "Apps",
            actions = {
                if (settings.appRoutingMode != AppRoutingMode.ALL_APPS || settings.selectedAppPackages.isNotEmpty()) {
                    IconButton(onClick = onReset) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset app routing", tint = glass.subtleText)
                    }
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    AppRoutingMode.ALL_APPS to "All",
                    AppRoutingMode.EXCLUDE_SELECTED to "Exclude",
                    AppRoutingMode.INCLUDE_SELECTED to "Only"
                )
                modes.forEachIndexed { idx, (mode, label) ->
                    SegmentedButton(
                        selected = settings.appRoutingMode == mode,
                        onClick = { onSetMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                    ) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (settings.appRoutingMode != AppRoutingMode.ALL_APPS) {
                Text(
                    text = when (settings.appRoutingMode) {
                        AppRoutingMode.EXCLUDE_SELECTED -> "${settings.selectedAppPackages.size} apps skipped"
                        AppRoutingMode.INCLUDE_SELECTED -> "${settings.selectedAppPackages.size} apps protected"
                        AppRoutingMode.ALL_APPS -> ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (settings.appRoutingMode != AppRoutingMode.ALL_APPS) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search installed apps") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = glass.cardFill,
                        unfocusedContainerColor = glass.cardFill,
                        focusedBorderColor = glass.accent,
                        unfocusedBorderColor = glass.cardBorder
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 2.5.dp)
            }
        } else if (settings.appRoutingMode == AppRoutingMode.ALL_APPS) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                SectionCard {
                    Text("System-wide protection", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Pick \"Exclude\" to skip apps like banking or payment apps, or \"Only\" to protect just a few apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            SectionCard(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .weight(1f),
                contentPadding = 0
            ) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(filtered, key = { _, app -> app.packageName }) { idx, app ->
                        val checked = app.packageName in settings.selectedAppPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleApp(app.packageName) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconImage(app.icon)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleApp(app.packageName) }
                            )
                        }
                        if (idx < filtered.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 66.dp),
                                color = glass.divider
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp + LocalBottomBarPadding.current))
        }
    }
}

@Composable
private fun AppIconImage(drawable: Drawable?) {
    val bitmap = remember(drawable) { drawable?.toBitmapSafe(96) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Icon(
            Icons.Rounded.Apps,
            contentDescription = null,
            modifier = Modifier.size(38.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun Drawable.toBitmapSafe(sizePx: Int): Bitmap? = runCatching {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    bmp
}.getOrNull()
