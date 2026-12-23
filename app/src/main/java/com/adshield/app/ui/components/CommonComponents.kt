package com.adshield.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adshield.app.ui.liquid.LiquidBackdrop
import com.adshield.app.ui.liquid.colorGlow
import com.adshield.app.ui.liquid.drawGooeyCapsule
import com.adshield.app.ui.liquid.jelly
import com.adshield.app.ui.liquid.liquidLens
import com.adshield.app.ui.liquid.rememberGooeyPosition
import com.adshield.app.ui.liquid.rememberLiquidTouch
import com.adshield.app.ui.theme.LocalGlassPalette
import kotlin.math.roundToLong

/** The living water behind every screen. See [LiquidBackdrop]. */
@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    LiquidBackdrop(modifier = modifier, content = content)
}

/**
 * Core liquid-glass surface: refracts the water behind it, ripples where it is touched,
 * squashes like jelly when pressed and spills a coloured glow around its rim.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    tint: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlassPalette.current
    val interaction = remember { MutableInteractionSource() }
    val touch = rememberLiquidTouch(interaction)
    val glow = tint ?: palette.blobB
    val frost = tint?.copy(alpha = 0.24f) ?: palette.frost
    val glowAlpha = when {
        tint != null -> 0.48f
        palette.isDark -> 0.24f
        else -> 0.20f
    }
    val shadowTint = if (palette.isDark) Color.Black.copy(alpha = 0.60f) else Color(0xFF5B4B9A).copy(alpha = 0.34f)
    val rim = Brush.linearGradient(
        listOf(palette.rimHigh, palette.rimLow, glow.copy(alpha = 0.70f))
    )

    var surface = modifier
        .jelly(interaction, strength = if (onClick != null) 1f else 0f)
        .colorGlow(glow.copy(alpha = glowAlpha), shape)
        .shadow(
            elevation = 12.dp,
            shape = shape,
            clip = false,
            ambientColor = shadowTint,
            spotColor = shadowTint
        )
        .clip(shape)
        .liquidLens(shape, frost, glow, touch)
    surface = surface.border(width = 1.dp, brush = rim, shape = shape)
    if (onClick != null) {
        surface = surface.clickable(interactionSource = interaction, indication = null, onClick = onClick)
    }
    Box(modifier = surface, content = content)
}

/** An icon in a clean, glossy circle of tinted glass with a coloured glow. */
@Composable
fun GlassIconTile(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Int = 38
) {
    val palette = LocalGlassPalette.current
    Box(
        modifier = modifier
            .size(size.dp)
            .colorGlow(tint.copy(alpha = 0.36f), CircleShape, radius = 9.dp)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(tint.copy(alpha = 0.40f), tint.copy(alpha = 0.20f), tint.copy(alpha = 0.34f))
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.65f), Color.White.copy(alpha = 0.08f), tint.copy(alpha = 0.60f))
                ),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (palette.isDark) Color.White else lerp(tint, Color.Black, 0.45f),
            modifier = Modifier.size((size * 0.52f).dp)
        )
    }
}

/** Standard glass card used across the app. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    contentPadding: Int = 18,
    onClick: (() -> Unit)? = null,
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        tint = borderColor,
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(contentPadding.dp), content = content)
    }
}

@Composable
fun NavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    accent: Color = LocalGlassPalette.current.accent,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassIconTile(icon = icon, tint = accent, size = 38)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdShieldTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    GlassSurface(modifier = Modifier.size(38.dp), shape = CircleShape) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(20.dp)
                        )
                    }
                }
            }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
            actionIconContentColor = MaterialTheme.colorScheme.onBackground
        )
    )
}

/** Glass status pill with a softly pulsing dot. */
@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    pulse: Boolean = true
) {
    val transition = rememberInfiniteTransition(label = "pillPulse")
    val dotAlpha: State<Float> = transition.animateFloat(
        initialValue = 1f,
        targetValue = if (pulse) 0.35f else 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dotAlpha"
    )
    val animatedColor by animateColorAsState(color, tween(450), label = "pillColor")
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(999.dp), tint = animatedColor) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .graphicsLayer { alpha = dotAlpha.value }
                    .colorGlow(animatedColor.copy(alpha = 0.58f), CircleShape, radius = 6.dp, offsetY = 0.dp)
                    .clip(CircleShape)
                    .background(animatedColor)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp)
    )
}

/** Number that glides to its new value instead of jumping. */
@Composable
fun AnimatedNumberText(
    value: Float,
    format: (Float) -> String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    val animated by animateFloatAsState(
        targetValue = value,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "animatedNumber"
    )
    Text(text = format(animated), style = style, color = color, modifier = modifier, maxLines = 1)
}

@Composable
fun AnimatedCountText(
    value: Long,
    format: (Long) -> String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    AnimatedNumberText(
        value = value.toFloat(),
        format = { format(it.roundToLong()) },
        style = style,
        color = color,
        modifier = modifier
    )
}

data class GlassNavItem(val label: String, val icon: ImageVector)

/**
 * Floating liquid-glass navigation bar. The selection bubble slides between items with a
 * slightly bouncy spring, like a drop of water travelling across the glass.
 * Pass selectedIndex = -1 when the current screen is not one of the tabs.
 */
@Composable
fun GlassNavBar(
    items: List<GlassNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val haptic = LocalHapticFeedback.current
    val barShape = RoundedCornerShape(34.dp)
    val bubbleShape = RoundedCornerShape(28.dp)

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        shape = barShape
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(6.dp)) {
            val (head, tail) = rememberGooeyPosition(selectedIndex.coerceAtLeast(0))
            val bubbleVisible by animateFloatAsState(
                targetValue = if (selectedIndex >= 0) 1f else 0f,
                animationSpec = tween(260),
                label = "navBubbleVisible"
            )
            val liquid = palette.accentGlow

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .drawBehind {
                        drawGooeyCapsule(head.value, tail.value, items.size, liquid, bubbleVisible)
                    }
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val tint by animateColorAsState(
                        targetValue = if (selected) Color.White else palette.subtleText,
                        animationSpec = tween(280),
                        label = "navTint"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.18f else 1f,
                        animationSpec = spring(dampingRatio = 0.30f, stiffness = Spring.StiffnessMedium),
                        label = "navIconScale"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(bubbleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(index)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(24.dp).scale(iconScale)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 11.5.sp
                            ),
                            color = tint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
