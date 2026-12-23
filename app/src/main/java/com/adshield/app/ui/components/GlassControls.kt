package com.adshield.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.adshield.app.ui.liquid.colorGlow
import com.adshield.app.ui.liquid.drawGooeyCapsule
import com.adshield.app.ui.liquid.jelly
import com.adshield.app.ui.liquid.rememberGooeyPosition
import com.adshield.app.ui.theme.LocalGlassPalette
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Liquid switch: the thumb is a drop that stretches while it crosses and floods the track. */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val (head, tail) = rememberGooeyPosition(if (checked) 1 else 0)
    val track by animateColorAsState(
        targetValue = if (checked) palette.activeGreen else palette.subtleText.copy(alpha = 0.34f),
        animationSpec = tween(320),
        label = "switchTrack"
    )
    val glow by animateColorAsState(
        targetValue = palette.activeGreen.copy(alpha = if (checked) 0.48f else 0f),
        animationSpec = tween(320),
        label = "switchGlow"
    )
    Box(
        modifier = modifier
            .size(width = 58.dp, height = 33.dp)
            .jelly(interaction)
            .colorGlow(glow, CircleShape, radius = 8.dp, offsetY = 1.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(track.copy(alpha = track.alpha * 0.75f), track)))
            .border(1.dp, Brush.verticalGradient(listOf(palette.rimLow, palette.rimHigh)), CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Switch
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
            .drawBehind {
                val pad = 3.dp.toPx()
                val thumb = size.height - pad * 2f
                val travel = size.width - pad * 2f - thumb
                val left = pad + travel * min(head.value, tail.value)
                val right = pad + travel * max(head.value, tail.value) + thumb
                val squeeze = (((right - left) / thumb) - 1f).coerceIn(0f, 1f) * thumb * 0.20f
                val height = thumb - squeeze
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(left, (size.height - height) / 2f),
                    size = Size(right - left, height),
                    cornerRadius = CornerRadius(height / 2f, height / 2f)
                )
            }
    )
}

/** Glass segmented control whose selection flows between options like a drop. */
@Composable
fun GlassSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val haptic = LocalHapticFeedback.current
    val bubbleShape = RoundedCornerShape(20.dp)

    GlassSurface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Box(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
            val (head, tail) = rememberGooeyPosition(selectedIndex.coerceIn(0, options.size - 1))
            val liquid = palette.accentGlow
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .drawBehind { drawGooeyCapsule(head.value, tail.value, options.size, liquid) }
            ) {
                options.forEachIndexed { index, label ->
                    val tint by animateColorAsState(
                        targetValue = if (index == selectedIndex) Color.White else palette.subtleText,
                        animationSpec = tween(250),
                        label = "segmentTint"
                    )
                    Box(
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
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = tint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Staggered "rise out of the water" entrance. Use index to cascade items. */
@Composable
fun Modifier.liquidEnter(index: Int): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 70L)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessLow)
        )
    }
    // The rise is a real placement offset (not a layer transform) so refraction stays aligned.
    return this
        .offset { IntOffset(0, ((1f - progress.value) * 56f).roundToInt()) }
        .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
}
