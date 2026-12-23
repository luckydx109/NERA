package com.adshield.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adshield.app.R
import com.adshield.app.filters.updater.ProtectionLevel
import com.adshield.app.settings.UserSettings
import com.adshield.app.statistics.LiveAggregateStats
import com.adshield.app.ui.components.AnimatedCountText
import com.adshield.app.ui.components.AnimatedNumberText
import com.adshield.app.ui.components.GlassIconTile
import com.adshield.app.ui.components.GlassSegmented
import com.adshield.app.ui.components.GlassSurface
import com.adshield.app.ui.components.StatusPill
import com.adshield.app.ui.components.liquidEnter
import com.adshield.app.ui.liquid.LiquidOrb
import com.adshield.app.ui.liquid.LocalBottomBarPadding
import com.adshield.app.ui.liquid.jelly
import com.adshield.app.ui.theme.LocalGlassPalette
import com.adshield.app.utils.FormatUtils
import com.adshield.app.vpn.routing.ProtectionState
import com.adshield.app.vpn.routing.VpnEngineMode
import com.adshield.app.vpn.routing.VpnRuntimeState

@Composable
fun HomeScreen(
    vpnState: VpnRuntimeState,
    stats: LiveAggregateStats,
    settings: UserSettings,
    protectionLevel: ProtectionLevel,
    isUpdatingFilters: Boolean,
    onToggleProtection: () -> Unit,
    onToggleBatterySaver: (Boolean) -> Unit,
    onRunInBackground: () -> Unit,
    onSetProtectionLevel: (ProtectionLevel) -> Unit,
    onOpenApps: () -> Unit,
    onOpenLists: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenDns: () -> Unit,
    onOpenSkipper: () -> Unit,
    onOpenBrowser: () -> Unit
) {
    val palette = LocalGlassPalette.current
    val state = vpnState.protectionState
    val isBatterySaver = settings.engineMode == VpnEngineMode.DNS_ONLY

    val title = when (state) {
        ProtectionState.ACTIVE -> "On"
        ProtectionState.PAUSED -> "Paused"
        ProtectionState.CONNECTING -> "Starting"
        ProtectionState.ERROR -> "Retry"
        ProtectionState.INACTIVE -> "Off"
    }
    val subtitle = when (state) {
        ProtectionState.ACTIVE -> when {
            isUpdatingFilters -> "Updating filters"
            isBatterySaver -> "Battery Saver is on"
            else -> "Blocking ads system-wide"
        }
        ProtectionState.PAUSED -> "Tap to resume"
        ProtectionState.CONNECTING -> "Getting ready"
        ProtectionState.ERROR -> vpnState.errorMessage?.takeIf { it.isNotBlank() } ?: "Tap to try again"
        ProtectionState.INACTIVE -> "Tap to start blocking"
    }
    val pillText = when (state) {
        ProtectionState.ACTIVE -> "Active"
        ProtectionState.PAUSED -> "Paused"
        ProtectionState.CONNECTING -> "Starting"
        ProtectionState.ERROR -> "Issue"
        ProtectionState.INACTIVE -> "Off"
    }
    val pillColor = when (state) {
        ProtectionState.ACTIVE -> palette.activeGreen
        ProtectionState.PAUSED -> palette.warning
        ProtectionState.CONNECTING -> palette.accentGlow
        ProtectionState.ERROR -> palette.destructive
        ProtectionState.INACTIVE -> palette.subtleText
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().liquidEnter(0),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.nera_logo),
                    contentDescription = "NERA",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .border(
                            1.dp,
                            Brush.verticalGradient(listOf(palette.rimHigh, palette.rimLow)),
                            RoundedCornerShape(15.dp)
                        )
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "NERA",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            StatusPill(text = pillText, color = pillColor, pulse = state == ProtectionState.ACTIVE)
        }

        Spacer(modifier = Modifier.height(4.dp))

        LiquidPowerButton(
            state = state,
            onClick = onToggleProtection,
            modifier = Modifier.liquidEnter(1)
        )

        Spacer(modifier = Modifier.height(2.dp))

        AnimatedContent(
            targetState = title,
            transitionSpec = {
                (fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 2 }) togetherWith
                    (fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 2 })
            },
            label = "homeTitle"
        ) { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.displaySmall.glowing(pillColor, palette.isDark),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        AnimatedContent(
            targetState = subtitle,
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(180)) },
            label = "homeSubtitle"
        ) { text ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Live stats: Blocked / Checked / Rate
        GlassSurface(
            modifier = Modifier.fillMaxWidth().liquidEnter(2),
            shape = RoundedCornerShape(32.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatColumn(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Shield,
                    tint = palette.accent,
                    label = "Blocked"
                ) {
                    AnimatedCountText(
                        value = stats.totalBlocked,
                        format = { FormatUtils.formatCount(it) },
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold).glowing(palette.accent, palette.isDark),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(44.dp)
                        .background(palette.divider)
                )
                StatColumn(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Search,
                    tint = Color(0xFF6B58C9),
                    label = "Checked"
                ) {
                    AnimatedCountText(
                        value = stats.totalRequests,
                        format = { FormatUtils.formatCount(it) },
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold).glowing(Color(0xFF7C66FF), palette.isDark),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(44.dp)
                        .background(palette.divider)
                )
                StatColumn(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.BarChart,
                    tint = palette.activeGreen,
                    label = "Rate"
                ) {
                    AnimatedNumberText(
                        value = stats.blockedPercentage,
                        format = { FormatUtils.formatPercent(it) },
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold).glowing(palette.activeGreen, palette.isDark),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Shield level: one simple choice instead of many list switches
        GlassSegmented(
            options = listOf("Light", "Strong", "Max"),
            selectedIndex = protectionLevel.ordinal,
            onSelect = { onSetProtectionLevel(ProtectionLevel.entries[it]) },
            modifier = Modifier.liquidEnter(3)
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth().liquidEnter(4),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ToggleChip(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.BatterySaver,
                label = "Battery Saver",
                active = isBatterySaver,
                onClick = { onToggleBatterySaver(!isBatterySaver) }
            )
            ToggleChip(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.NotificationsOff,
                label = "Quiet Mode",
                active = settings.backgroundMode,
                onClick = onRunInBackground
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth().liquidEnter(5),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ToggleChip(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.SkipNext,
                label = "Ad Skipper",
                active = false,
                onClick = onOpenSkipper
            )
            ToggleChip(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Public,
                label = "Ad-free Web",
                active = false,
                onClick = onOpenBrowser
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Quick Actions",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth().liquidEnter(6),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickTile(Modifier.weight(1f), Icons.Rounded.Apps, "Apps", Color(0xFF4F7BF0), onOpenApps)
            QuickTile(Modifier.weight(1f), Icons.Rounded.FilterList, "Lists", palette.activeGreen, onOpenLists)
            QuickTile(Modifier.weight(1f), Icons.AutoMirrored.Rounded.Rule, "Rules", Color(0xFF8A5CE0), onOpenRules)
            QuickTile(Modifier.weight(1f), Icons.Rounded.Dns, "DNS", palette.accentSoft, onOpenDns)
        }

        Spacer(modifier = Modifier.height(12.dp + LocalBottomBarPadding.current))
    }
}

@Composable
private fun StatColumn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    label: String,
    modifier: Modifier = Modifier,
    value: @Composable () -> Unit
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        value()
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ToggleChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val tint by animateColorAsState(
        targetValue = if (active) palette.accent else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(300),
        label = "chipTint"
    )
    GlassSurface(
        modifier = modifier.height(58.dp),
        shape = RoundedCornerShape(30.dp),
        tint = if (active) palette.accentGlow else null,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickTile(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = modifier.height(86.dp),
        shape = RoundedCornerShape(26.dp),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            GlassIconTile(icon = icon, tint = tint, size = 40)
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

/**
 * The hero control: one softly wobbling circle of liquid glass. The colour behind shows through
 * it bent, and it squashes like jelly under your finger.
 */
@Composable
private fun LiquidPowerButton(
    state: ProtectionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val haptic = LocalHapticFeedback.current
    val isOn = state == ProtectionState.ACTIVE
    val isBusy = state == ProtectionState.CONNECTING

    val interaction = remember { MutableInteractionSource() }
    val accent by animateColorAsState(
        targetValue = when (state) {
            ProtectionState.ACTIVE, ProtectionState.CONNECTING -> palette.accentGlow
            ProtectionState.PAUSED -> palette.warning
            ProtectionState.ERROR -> palette.destructive
            ProtectionState.INACTIVE -> palette.blobB
        },
        animationSpec = tween(500),
        label = "powerAccent"
    )
    val live by animateFloatAsState(
        targetValue = if (isOn || isBusy) 1f else 0.20f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessVeryLow),
        label = "powerLive"
    )
    val restingIcon = if (palette.isDark) Color.White else lerp(palette.blobB, Color.Black, 0.45f)
    val iconColor = lerp(restingIcon, Color.White, live.coerceIn(0f, 1f))

    val transition = rememberInfiniteTransition(label = "powerLoop")
    val spin: State<Float> = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )

    Box(
        modifier = modifier
            .size(236.dp)
            .jelly(interaction, strength = 1.25f),
        contentAlignment = Alignment.Center
    ) {
        LiquidOrb(accent = accent, live = live.coerceIn(0f, 1f), modifier = Modifier.fillMaxSize())

        if (isBusy) {
            Canvas(modifier = Modifier.size(172.dp)) {
                drawArc(
                    color = Color.White.copy(alpha = 0.90f),
                    startAngle = spin.value,
                    sweepAngle = 100f,
                    useCenter = false,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Box(
            modifier = Modifier
                .size(146.dp)
                .clip(CircleShape)
                .clickable(interactionSource = interaction, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            // A soft offset copy underneath lifts the symbol off the water.
            Icon(
                imageVector = Icons.Rounded.PowerSettingsNew,
                contentDescription = null,
                tint = Color.Black.copy(alpha = 0.22f),
                modifier = Modifier.size(66.dp).offset(y = 3.dp)
            )
            Icon(
                imageVector = Icons.Rounded.PowerSettingsNew,
                contentDescription = "Toggle protection",
                tint = iconColor,
                modifier = Modifier.size(66.dp)
            )
        }
    }
}

/** A coloured halo behind important numbers and headings (dark theme only, to stay readable). */
private fun TextStyle.glowing(color: Color, dark: Boolean): TextStyle =
    if (dark) copy(shadow = Shadow(color = color.copy(alpha = 0.55f), offset = Offset.Zero, blurRadius = 20f)) else this
