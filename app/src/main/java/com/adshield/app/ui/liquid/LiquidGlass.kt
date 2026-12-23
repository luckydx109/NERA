package com.adshield.app.ui.liquid

import android.content.Context
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.adshield.app.ui.theme.GlassPalette
import com.adshield.app.ui.theme.LocalGlassPalette
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Water clock (seconds) shared by every liquid element. Only ever read while drawing. */
val LocalLiquidClock = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

/** The painted water backdrop that glass surfaces look through. Null means no refraction. */
val LocalLiquidBackdrop = staticCompositionLocalOf<GraphicsLayer?> { null }

/** Bottom padding reserved for the floating navigation bar so scrollable content clears it cleanly. */
val LocalBottomBarPadding = staticCompositionLocalOf<Dp> { 0.dp }

/**
 * Ticks up to 60 times a second. Stands still in Android battery saver and when the user has
 * turned animations off, so the water never costs power the user asked to keep.
 */
@Composable
private fun rememberLiquidClock(): State<Float> {
    val context = LocalContext.current
    val time = remember { mutableFloatStateOf(7.4f) }
    LaunchedEffect(Unit) {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        var last = withFrameNanos { it }
        var sinceCheck = 0f
        var saving = power?.isPowerSaveMode == true
        while (isActive) {
            val still = saving || coroutineContext[MotionDurationScale]?.scaleFactor == 0f
            if (still) {
                delay(2_000L)
                saving = power?.isPowerSaveMode == true
                last = withFrameNanos { it }
                continue
            }
            val now = withFrameNanos { it }
            val step = (now - last) / 1_000_000_000f
            if (step >= 0.0155f) {
                last = now
                time.floatValue += step.coerceAtMost(0.1f)
                sinceCheck += step
                if (sinceCheck > 2f) {
                    sinceCheck = 0f
                    saving = power?.isPowerSaveMode == true
                }
            }
        }
    }
    return time
}

/** Root of the liquid look: paints the moving water and lets every surface above refract it. */
@Composable
fun LiquidBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalGlassPalette.current
    val clock = rememberLiquidClock()
    val water = rememberGraphicsLayer()
    val layer = rememberGraphicsLayer()
    val painter = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) BackdropPainter() else null
    }

    Box(modifier = modifier.fillMaxSize()) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val time = clock.value
                    if (size.width < 1f || size.height < 1f) return@drawBehind
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && painter != null) {
                        // Rendered at a quarter of the screen and scaled up: the shapes are meant
                        // to be soft, so this looks smoother and costs a sixteenth as much.
                        val small = IntSize(
                            (size.width / WATER_DOWNSCALE).roundToInt().coerceAtLeast(1),
                            (size.height / WATER_DOWNSCALE).roundToInt().coerceAtLeast(1)
                        )
                        water.compositingStrategy = CompositingStrategy.Offscreen
                        val soften = WATER_BLUR.toPx() / WATER_DOWNSCALE
                        water.renderEffect = BlurEffect(soften, soften)
                        water.record(size = small) { painter.paint(this, time, palette) }
                        val scaleX = size.width / small.width
                        val scaleY = size.height / small.height
                        layer.record {
                            scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero) {
                                drawLayer(water)
                            }
                        }
                        drawLayer(layer)
                    } else {
                        drawFallbackWater(time, palette)
                    }
                }
        )
        CompositionLocalProvider(
            LocalLiquidClock provides clock,
            LocalLiquidBackdrop provides if (painter != null) layer else null
        ) {
            content()
        }
    }
}

private const val WATER_DOWNSCALE = 4f
private val WATER_BLUR = 16.dp

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class BackdropPainter {
    private val shader = RuntimeShader(LiquidShaders.BACKGROUND)
    private val brush = ShaderBrush(shader)
    private val drops = FloatArray(BACKGROUND_DROP_COUNT * 4)

    fun paint(scope: DrawScope, time: Float, palette: GlassPalette) = with(scope) {
        fillBackgroundDrops(time, size.height / size.width, drops)
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("dark", if (palette.isDark) 1f else 0f)
        shader.setColorUniform("bgTop", palette.bgTop.toArgb())
        shader.setColorUniform("bgBottom", palette.bgBottom.toArgb())
        shader.setColorUniform("dropA", palette.blobA.toArgb())
        shader.setColorUniform("dropB", palette.blobB.toArgb())
        shader.setColorUniform("dropC", palette.blobC.toArgb())
        shader.setFloatUniform("drops", drops)
        drawRect(brush)
    }
}

/** Android 12 and older: the same soft drifting shapes, drawn with gradients instead of a shader. */
private fun DrawScope.drawFallbackWater(time: Float, palette: GlassPalette) {
    drawRect(brush = Brush.verticalGradient(listOf(palette.bgTop, palette.bgMid, palette.bgBottom)))
    val w = size.width
    val h = size.height
    fun glow(color: Color, center: Offset) {
        val radius = w * 0.95f
        drawCircle(
            brush = Brush.radialGradient(
                listOf(color.copy(alpha = if (palette.isDark) 0.40f else 0.70f), Color.Transparent),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
    }
    glow(palette.blobA, Offset(w * (0.10f + 0.18f * sin(time * 0.13f)), h * 0.10f))
    glow(palette.blobB, Offset(w * 0.96f, h * 0.46f + w * 0.16f * sin(time * 0.11f)))
    glow(palette.blobC, Offset(w * (0.18f + 0.15f * cos(time * 0.09f)), h * 0.88f))

    val shapes = FloatArray(BACKGROUND_DROP_COUNT * 4)
    fillBackgroundDrops(time, h / w, shapes)
    for (i in 0 until BACKGROUND_DROP_COUNT) {
        val color = when (shapes[i * 4 + 3].toInt()) {
            0 -> palette.blobA
            1 -> palette.blobB
            else -> palette.blobC
        }
        val at = Offset(shapes[i * 4] * w, shapes[i * 4 + 1] * w)
        val radius = shapes[i * 4 + 2] * w * 1.7f
        drawCircle(
            brush = Brush.radialGradient(
                0f to color.copy(alpha = 0.62f),
                0.55f to color.copy(alpha = 0.40f),
                1f to Color.Transparent,
                center = at,
                radius = radius
            ),
            radius = radius,
            center = at
        )
    }
}

/** A ripple started by a finger; [progress] runs from 0 to 1 and rests at 1. */
class LiquidTouch {
    var position by mutableStateOf(Offset.Zero)
    val progress = Animatable(1f)
}

@Composable
fun rememberLiquidTouch(interaction: InteractionSource): LiquidTouch {
    val touch = remember { LiquidTouch() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { event ->
            if (event is PressInteraction.Press) {
                touch.position = event.pressPosition
                launch {
                    touch.progress.snapTo(0f)
                    touch.progress.animateTo(1f, tween(850, easing = LinearOutSlowInEasing))
                }
            }
        }
    }
    return touch
}

/** Jelly press: squashes under the finger, then wobbles back past its resting shape. */
@Composable
fun Modifier.jelly(interaction: InteractionSource, strength: Float = 1f): Modifier {
    val squish = remember { Animatable(0f) }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> launch { squish.animateTo(1f, spring(0.55f, 700f)) }
                is PressInteraction.Release -> launch {
                    // Finish the squash even on a very quick tap, so the wobble is always visible.
                    squish.animateTo(1f, tween(70))
                    squish.animateTo(0f, spring(dampingRatio = 0.22f, stiffness = 360f))
                }
                is PressInteraction.Cancel -> launch { squish.animateTo(0f, spring(0.5f, 400f)) }
            }
        }
    }
    return this.graphicsLayer {
        val amount = squish.value * strength
        scaleX = 1f + 0.060f * amount
        scaleY = 1f - 0.095f * amount
    }
}

private fun DrawScope.cornerRadiusOf(shape: Shape): Float =
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
        else -> 0f
    }

/** Soft coloured light spilling out around a surface. */
fun Modifier.colorGlow(color: Color, shape: Shape, radius: Dp = 14.dp, offsetY: Dp = 2.dp): Modifier =
    drawWithCache {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.TRANSPARENT
        paint.setShadowLayer(
            radius.toPx(), 0f, offsetY.toPx(),
            color.copy(alpha = color.alpha.coerceAtMost(0.95f)).toArgb()
        )
        onDrawBehind {
            val corner = cornerRadiusOf(shape)
            drawIntoCanvas {
                it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, corner, corner, paint)
            }
        }
    }

/**
 * Fills a surface with what is behind it, bent through a liquid lens (Android 13+).
 * Older phones get a translucent gradient.
 */
@Composable
fun Modifier.liquidLens(shape: Shape, frost: Color, glow: Color, touch: LiquidTouch): Modifier {
    val palette = LocalGlassPalette.current
    val backdrop = LocalLiquidBackdrop.current
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backdrop != null) {
        refract(backdrop, shape, frost, glow, touch)
    } else {
        background(Brush.verticalGradient(listOf(palette.glassTop, palette.glassBottom)))
            .background(frost.copy(alpha = frost.alpha * 0.4f))
    }
}

private class SurfaceSpot {
    var coordinates: LayoutCoordinates? = null

    fun origin(fallback: Offset): Offset =
        coordinates?.takeIf { it.isAttached }?.positionInRoot() ?: fallback
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LensProgram {
    private val shader = RuntimeShader(LiquidShaders.LENS)

    fun effect(
        scope: DrawScope,
        corner: Float,
        time: Float,
        touch: Offset,
        ripple: Float,
        dark: Boolean,
        frost: Color,
        glow: Color
    ): androidx.compose.ui.graphics.RenderEffect = with(scope) {
        // Small controls bend less, or their whole face would be one big edge.
        val scale = (size.minDimension / 64.dp.toPx()).coerceIn(0.45f, 1f)
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", corner)
        shader.setFloatUniform("bezel", 22.dp.toPx() * scale)
        shader.setFloatUniform("refraction", 26.dp.toPx() * scale)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("touch", touch.x, touch.y)
        shader.setFloatUniform("ripple", ripple)
        shader.setFloatUniform("density", density)
        shader.setFloatUniform("dark", if (dark) 1f else 0f)
        shader.setColorUniform("tint", frost.toArgb())
        shader.setColorUniform("glow", glow.copy(alpha = 1f).toArgb())
        val blur = 4.dp.toPx() * scale
        val soften = android.graphics.RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        val bend = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
        android.graphics.RenderEffect.createChainEffect(bend, soften).asComposeRenderEffect()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Modifier.refract(
    backdrop: GraphicsLayer,
    shape: Shape,
    frost: Color,
    glow: Color,
    touch: LiquidTouch
): Modifier {
    val palette = LocalGlassPalette.current
    val clock = LocalLiquidClock.current
    val layer = rememberGraphicsLayer()
    val program = remember { LensProgram() }
    val spot = remember { SurfaceSpot() }
    var placedAt by remember { mutableStateOf(Offset.Zero) }

    return this
        .onGloballyPositioned {
            spot.coordinates = it
            placedAt = it.positionInRoot()
        }
        .drawBehind {
            val time = clock.value
            val origin = spot.origin(placedAt)
            if (size.width < 1f || size.height < 1f) return@drawBehind
            layer.renderEffect = program.effect(
                this, cornerRadiusOf(shape), time, touch.position, touch.progress.value,
                palette.isDark, frost, glow
            )
            layer.record { translate(-origin.x, -origin.y) { drawLayer(backdrop) } }
            drawLayer(layer)
        }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class OrbProgram {
    private val shader = RuntimeShader(LiquidShaders.ORB)

    fun effect(
        scope: DrawScope,
        time: Float,
        live: Float,
        dark: Boolean,
        accent: Color
    ): androidx.compose.ui.graphics.RenderEffect = with(scope) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("live", live)
        shader.setFloatUniform("dark", if (dark) 1f else 0f)
        shader.setColorUniform("accent", accent.toArgb())
        android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}

/** The liquid-glass circle behind the power symbol. [live] 0 = resting, 1 = protecting. */
@Composable
fun LiquidOrb(accent: Color, live: Float, modifier: Modifier = Modifier) {
    val palette = LocalGlassPalette.current
    val backdrop = LocalLiquidBackdrop.current
    val clock = LocalLiquidClock.current

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backdrop != null) {
        val layer = rememberGraphicsLayer()
        val program = remember { OrbProgram() }
        val spot = remember { SurfaceSpot() }
        var placedAt by remember { mutableStateOf(Offset.Zero) }
        Spacer(
            modifier = modifier
                .onGloballyPositioned {
                    spot.coordinates = it
                    placedAt = it.positionInRoot()
                }
                .drawBehind {
                    val time = clock.value
                    val origin = spot.origin(placedAt)
                    if (size.width < 1f || size.height < 1f) return@drawBehind
                    layer.renderEffect = program.effect(this, time, live, palette.isDark, accent)
                    layer.record { translate(-origin.x, -origin.y) { drawLayer(backdrop) } }
                    drawLayer(layer)
                }
        )
    } else {
        Spacer(
            modifier = modifier.drawBehind {
                val breathe = 0.90f + 0.10f * sin(clock.value * 1.4f)
                val s = size.minDimension
                val radius = s * 0.32f
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.copy(alpha = (0.35f * live + 0.10f) * breathe), Color.Transparent),
                        center = center,
                        radius = s * 0.5f
                    ),
                    radius = s * 0.5f
                )
                drawCircle(
                    brush = Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = 0.34f + 0.46f * live),
                            accent.copy(alpha = 0.20f + 0.30f * live),
                            accent.copy(alpha = 0.40f + 0.48f * live)
                        ),
                        startY = center.y - radius,
                        endY = center.y + radius
                    ),
                    radius = radius
                )
                drawCircle(color = Color.White.copy(alpha = 0.38f), radius = radius, style = Stroke(1.4.dp.toPx()))
            }
        )
    }
}

/**
 * Two springs chasing the same target at different speeds. The gap between them is what makes a
 * selection bubble stretch like a drop while it travels, then snap round again.
 */
@Composable
fun rememberGooeyPosition(index: Int): Pair<State<Float>, State<Float>> {
    val head = animateFloatAsState(
        targetValue = index.toFloat(),
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 480f),
        label = "gooHead"
    )
    val tail = animateFloatAsState(
        targetValue = index.toFloat(),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 140f),
        label = "gooTail"
    )
    return head to tail
}

/** The glossy liquid pill used for selections in segmented controls and the navigation bar. */
fun DrawScope.drawGooeyCapsule(head: Float, tail: Float, count: Int, color: Color, alpha: Float = 1f) {
    if (count <= 0 || alpha <= 0.01f) return
    val slot = size.width / count
    val left = min(head, tail) * slot
    val width = (max(head, tail) + 1f) * slot - left
    val stretch = (width / slot - 1f).coerceIn(0f, 1f)
    val height = size.height * (1f - 0.20f * stretch)
    drawLiquidCapsule(Offset(left, (size.height - height) / 2f), Size(width, height), color, alpha)
}

fun DrawScope.drawLiquidCapsule(topLeft: Offset, area: Size, color: Color, alpha: Float = 1f) {
    if (area.width <= 0f || area.height <= 0f) return
    val corner = CornerRadius(area.height / 2f, area.height / 2f)
    drawIntoCanvas {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = android.graphics.Color.TRANSPARENT
        paint.setShadowLayer(9.dp.toPx(), 0f, 2.dp.toPx(), color.copy(alpha = 0.42f * alpha).toArgb())
        it.nativeCanvas.drawRoundRect(
            topLeft.x, topLeft.y, topLeft.x + area.width, topLeft.y + area.height,
            corner.x, corner.y, paint
        )
    }
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to color.copy(alpha = 0.92f),
            0.55f to color.copy(alpha = 0.58f),
            1f to color.copy(alpha = 0.86f),
            startY = topLeft.y,
            endY = topLeft.y + area.height
        ),
        topLeft = topLeft,
        size = area,
        cornerRadius = corner,
        alpha = alpha
    )
    drawRoundRect(
        brush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.42f)),
            startY = topLeft.y,
            endY = topLeft.y + area.height
        ),
        topLeft = topLeft,
        size = area,
        cornerRadius = corner,
        style = Stroke(width = 1.1.dp.toPx()),
        alpha = alpha
    )
}
