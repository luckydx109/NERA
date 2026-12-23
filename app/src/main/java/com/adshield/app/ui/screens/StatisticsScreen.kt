package com.adshield.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.adshield.app.database.entities.DailyStatsEntity
import com.adshield.app.statistics.LiveAggregateStats
import com.adshield.app.ui.components.AnimatedCountText
import com.adshield.app.ui.components.AnimatedNumberText
import com.adshield.app.ui.components.GlassSegmented
import com.adshield.app.ui.components.GlassSurface
import com.adshield.app.ui.components.SectionCard
import com.adshield.app.ui.components.liquidEnter
import com.adshield.app.ui.liquid.LocalBottomBarPadding
import com.adshield.app.ui.theme.LocalGlassPalette
import com.adshield.app.utils.FormatUtils
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun StatisticsScreen(
    todayStats: LiveAggregateStats,
    weeklyRows: List<DailyStatsEntity>,
    onResetStats: () -> Unit
) {
    val palette = LocalGlassPalette.current
    var range by remember { mutableIntStateOf(0) } // 0 = today, 1 = 7 days
    var confirmReset by remember { mutableStateOf(false) }

    // Last 7 calendar days. Today always comes from the live counters so nothing lags behind.
    val today = LocalDate.now()
    val dayFormatter = remember { DateTimeFormatter.ofPattern("EEE") }
    val keyFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    val week: List<DayPoint> = (6 downTo 0).map { back ->
        val date = today.minusDays(back.toLong())
        val label = dayFormatter.format(date)
        if (back == 0) {
            DayPoint(label, todayStats)
        } else {
            val row = weeklyRows.firstOrNull { it.dateKey == keyFormatter.format(date) }
            DayPoint(
                label,
                LiveAggregateStats(
                    adsBlocked = row?.adsBlocked ?: 0L,
                    trackersBlocked = row?.trackersBlocked ?: 0L,
                    malwareBlocked = row?.malwareBlocked ?: 0L,
                    customBlocked = row?.customBlocked ?: 0L,
                    allowedRequests = row?.allowedRequests ?: 0L,
                    cacheHits = row?.cacheHits ?: 0L,
                    upstreamErrors = row?.upstreamErrors ?: 0L
                )
            )
        }
    }

    val shown = if (range == 0) {
        todayStats
    } else {
        LiveAggregateStats(
            adsBlocked = week.sumOf { it.stats.adsBlocked },
            trackersBlocked = week.sumOf { it.stats.trackersBlocked },
            malwareBlocked = week.sumOf { it.stats.malwareBlocked },
            customBlocked = week.sumOf { it.stats.customBlocked },
            allowedRequests = week.sumOf { it.stats.allowedRequests },
            cacheHits = week.sumOf { it.stats.cacheHits },
            upstreamErrors = week.sumOf { it.stats.upstreamErrors }
        )
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Stats",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            GlassSurface(
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                onClick = { confirmReset = true }
            ) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Reset statistics",
                    tint = palette.subtleText,
                    modifier = Modifier.align(Alignment.Center).size(22.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GlassSegmented(
                options = listOf("Today", "7 Days"),
                selectedIndex = range,
                onSelect = { range = it },
                modifier = Modifier.liquidEnter(0)
            )

            // Hero number
            SectionCard(modifier = Modifier.liquidEnter(1), contentPadding = 22) {
                Text(
                    text = "Blocked",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                AnimatedCountText(
                    value = shown.totalBlocked,
                    format = { FormatUtils.formatCount(it) },
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedNumberText(
                        value = shown.blockedPercentage,
                        format = { FormatUtils.formatPercent(it) },
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.activeGreen
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "of ${FormatUtils.formatCount(shown.totalRequests)} checked",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Category breakdown
            val maxCategory = maxOf(
                1L,
                shown.adsBlocked,
                shown.trackersBlocked,
                shown.malwareBlocked,
                shown.customBlocked
            )
            SectionCard(modifier = Modifier.liquidEnter(2), contentPadding = 20) {
                CategoryBar("Ads", shown.adsBlocked, maxCategory, palette.accentSoft)
                Spacer(modifier = Modifier.height(16.dp))
                CategoryBar("Trackers", shown.trackersBlocked, maxCategory, Color(0xFF6B58C9))
                Spacer(modifier = Modifier.height(16.dp))
                CategoryBar("Scams", shown.malwareBlocked, maxCategory, palette.warning)
                if (shown.customBlocked > 0L) {
                    Spacer(modifier = Modifier.height(16.dp))
                    CategoryBar("Yours", shown.customBlocked, maxCategory, palette.activeGreen)
                }
            }

            // Week wave chart
            SectionCard(modifier = Modifier.liquidEnter(3), contentPadding = 20) {
                Text(
                    text = "This week",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(14.dp))
                WaveChart(
                    values = week.map { it.stats.totalBlocked.toFloat() },
                    lineColor = palette.accentGlow,
                    modifier = Modifier.fillMaxWidth().height(150.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    week.forEachIndexed { index, day ->
                        Text(
                            text = day.label,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (index == week.lastIndex) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (index == week.lastIndex) palette.accent else palette.subtleText,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp + LocalBottomBarPadding.current))
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset stats?") },
            text = { Text("All counters go back to zero.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetStats()
                }) { Text("Reset", color = palette.destructive) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("Cancel") }
            }
        )
    }
}

private data class DayPoint(val label: String, val stats: LiveAggregateStats)

@Composable
private fun CategoryBar(label: String, value: Long, max: Long, color: Color) {
    val palette = LocalGlassPalette.current
    val fraction by animateFloatAsState(
        targetValue = (value.toFloat() / max.toFloat()).coerceIn(0f, 1f),
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "categoryFraction"
    )
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            AnimatedCountText(
                value = value,
                format = { FormatUtils.formatCount(it) },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
                .background(palette.divider)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color)))
            )
        }
    }
}

/** Smooth, water-like line chart that fills in from left to right the first time it appears. */
@Composable
private fun WaveChart(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlassPalette.current
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(1300, easing = FastOutSlowInEasing))
    }

    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val maxValue = maxOf(1f, values.max())
        val topPad = 14.dp.toPx()
        val bottomPad = 6.dp.toPx()
        val usableH = size.height - topPad - bottomPad
        val stepX = size.width / values.size
        val points = values.mapIndexed { i, v ->
            Offset(stepX * (i + 0.5f), topPad + usableH * (1f - v / maxValue))
        }

        // Soft horizontal guide lines
        for (i in 0..2) {
            val y = topPad + usableH * (i / 2f)
            drawLine(
                color = palette.divider,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val cur = points[i]
                val midX = (prev.x + cur.x) / 2f
                cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
            }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(points.last().x, size.height)
            lineTo(points.first().x, size.height)
            close()
        }

        clipRect(left = 0f, top = 0f, right = size.width * reveal.value, bottom = size.height) {
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.38f), Color.Transparent),
                    startY = topPad,
                    endY = size.height
                )
            )
            drawPath(
                path = line,
                color = lineColor,
                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Highlight today's point
        val last = points.last()
        if (reveal.value > 0.95f) {
            drawCircle(color = lineColor.copy(alpha = 0.25f), radius = 12.dp.toPx(), center = last)
            drawCircle(color = Color.White, radius = 6.dp.toPx(), center = last)
            drawCircle(color = lineColor, radius = 4.dp.toPx(), center = last)
        }
    }
}
