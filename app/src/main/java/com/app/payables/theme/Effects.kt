package com.app.payables.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.LinearGradient as AndroidLinearGradient
import android.graphics.Matrix
import android.graphics.Paint as AndroidPaint
import android.graphics.RadialGradient as AndroidRadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader as AndroidShader
import android.os.Build
import android.view.View
import android.view.ViewParent
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.VectorConverter
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.graphics.createBitmap
import com.app.payables.util.isColorBright
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Applies M3 Expressive spring press feedback driven by [MaterialTheme.motionScheme]'s
 * `fastSpatialSpec()` to cards sharing [interactionSource].
 */
@Composable
fun Modifier.pressableCard(
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    pressedScale: Float = 0.985f,
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "cardScale",
    )

    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private val FrostedGroupedCardCornerSpec = spring<Dp>(
    dampingRatio = 0.92f,
    stiffness = Spring.StiffnessMedium,
)

@Stable
internal class LazyAnimState<T, V : AnimationVector>(
    initialValue: T,
    private val converter: TwoWayConverter<T, V>,
) : State<T>, RememberObserver {
    private val currentState = mutableStateOf(initialValue)
    private var lastTarget: T = initialValue
    private var animatable: Animatable<T, V>? = null
    private var activeJob: Job? = null

    override val value: T
        get() = currentState.value

    fun updateTarget(
        target: T,
        animationSpec: AnimationSpec<T>,
        scope: kotlinx.coroutines.CoroutineScope,
    ) {
        if (target == lastTarget) return
        lastTarget = target
        activeJob?.cancel()
        val anim = animatable ?: Animatable(currentState.value, converter).also { animatable = it }
        activeJob = scope.launch {
            if (anim.value != currentState.value) {
                anim.snapTo(currentState.value)
            }
            anim.animateTo(targetValue = target, animationSpec = animationSpec) {
                currentState.value = value
            }
        }
    }

    override fun onRemembered() {}

    override fun onForgotten() {
        activeJob?.cancel()
        activeJob = null
    }

    override fun onAbandoned() {
        activeJob?.cancel()
        activeJob = null
    }
}

/**
 * Animates toward [targetValue] only when [targetValue] changes after initial composition.
 * Avoids spawning `Animatable`, `Channel`, and `LaunchedEffect` coroutines for static or
 * newly bound `LazyColumn` items during scroll.
 */
@Composable
internal fun rememberLazyAnimatedDp(
    targetValue: Dp,
    animationSpec: AnimationSpec<Dp>,
): State<Dp> {
    val scope = rememberCoroutineScope()
    val state = remember { LazyAnimState(targetValue, Dp.VectorConverter) }
    SideEffect {
        state.updateTarget(targetValue, animationSpec, scope)
    }
    return state
}

@Composable
internal fun rememberLazyAnimatedFloat(
    targetValue: Float,
    animationSpec: AnimationSpec<Float>,
): State<Float> {
    val scope = rememberCoroutineScope()
    val state = remember { LazyAnimState(targetValue, Float.VectorConverter) }
    SideEffect {
        state.updateTarget(targetValue, animationSpec, scope)
    }
    return state
}

@Composable
internal fun rememberLazyAnimatedColor(
    targetValue: Color,
    animationSpec: AnimationSpec<Color>,
): State<Color> {
    val scope = rememberCoroutineScope()
    val state = remember(targetValue.colorSpace) {
        LazyAnimState(targetValue, Color.VectorConverter(targetValue.colorSpace))
    }
    SideEffect {
        state.updateTarget(targetValue, animationSpec, scope)
    }
    return state
}

/**
 * Animates the corner radii of a grouped card using [MaterialTheme.motionScheme]'s
 * `fastSpatialSpec()`, morphing corners when pressed or selected without spawning idle
 * animation coroutines for stationary rows.
 */
@Composable
fun rememberExpressiveGroupedCardShape(
    isFirst: Boolean,
    isLast: Boolean,
    isPressed: Boolean,
    isSelected: Boolean = false,
    isDragging: Boolean = false,
    topOuterRadius: Dp = LocalDashboardTheme.current.groupTopCornerRadius,
    bottomOuterRadius: Dp = LocalDashboardTheme.current.groupBottomCornerRadius,
    innerRadius: Dp = LocalDashboardTheme.current.groupInnerCornerRadius,
    pressedRadius: Dp = LocalAppDimensions.current.radii.groupPressed,
    selectedRadius: Dp = LocalAppDimensions.current.radii.lg,
): RoundedCornerShape {
    val targetTop = when {
        isDragging -> topOuterRadius
        isPressed -> pressedRadius
        isSelected -> selectedRadius
        isFirst -> topOuterRadius
        else -> innerRadius
    }
    val targetBottom = when {
        isDragging -> bottomOuterRadius
        isPressed -> pressedRadius
        isSelected -> selectedRadius
        isLast -> bottomOuterRadius
        else -> innerRadius
    }

    val topRadius by rememberLazyAnimatedDp(
        targetValue = targetTop,
        animationSpec = FrostedGroupedCardCornerSpec,
    )
    val bottomRadius by rememberLazyAnimatedDp(
        targetValue = targetBottom,
        animationSpec = FrostedGroupedCardCornerSpec,
    )
    val safeTop = topRadius.coerceAtLeast(0.dp)
    val safeBottom = bottomRadius.coerceAtLeast(0.dp)

    return remember(safeTop, safeBottom) {
        RoundedCornerShape(
            topStart = safeTop,
            topEnd = safeTop,
            bottomStart = safeBottom,
            bottomEnd = safeBottom,
        )
    }
}

private data class RadialGlowSpec(
    val color: Color,
    val center: Offset,
    val radius: Float,
)

private const val BACKDROP_MESH_AGSL = """
    layout(color) uniform half4 uBase;
    layout(color) uniform half4 uTopStartColor;
    layout(color) uniform half4 uUpperEndColor;
    layout(color) uniform half4 uBottomEndColor;
    uniform float2 uTopStartCenter;
    uniform float uTopStartRadius;
    uniform float2 uUpperEndCenter;
    uniform float uUpperEndRadius;
    uniform float2 uBottomEndCenter;
    uniform float uBottomEndRadius;

    float4 toPremul(half4 c) {
        return float4(float3(c.rgb) * float(c.a), float(c.a));
    }

    float4 evalRadialGlow(float2 fragCoord, half4 glow, float2 center, float radius) {
        float d = clamp(distance(fragCoord, center) / max(radius, 1.0), 0.0, 1.0);
        float u = 1.0 - d;
        float ss = u * u * (3.0 - 2.0 * u);
        float w = mix(ss, u * u, 0.45);
        return toPremul(glow) * w;
    }

    half4 main(float2 fragCoord) {
        float4 acc = toPremul(uBase);
        float4 g1 = evalRadialGlow(fragCoord, uTopStartColor, uTopStartCenter, uTopStartRadius);
        acc = g1 + acc * (1.0 - g1.a);
        float4 g2 = evalRadialGlow(fragCoord, uUpperEndColor, uUpperEndCenter, uUpperEndRadius);
        acc = g2 + acc * (1.0 - g2.a);
        float4 g3 = evalRadialGlow(fragCoord, uBottomEndColor, uBottomEndCenter, uBottomEndRadius);
        acc = g3 + acc * (1.0 - g3.a);

        float ign1 = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715))));
        float ign2 = fract(52.9829189 * fract(dot(fragCoord + float2(17.0, 31.0), float2(0.06711056, 0.00583715))));
        float dither = (ign1 + ign2 - 1.0) / 255.0;
        acc.rgb = clamp(acc.rgb + dither * acc.a, 0.0, acc.a);
        return half4(acc);
    }
"""

private fun Color.toPlatformColor(): android.graphics.Color {
    val srgb = if (colorSpace == ColorSpaces.Srgb) this else convert(ColorSpaces.Srgb)
    return android.graphics.Color.valueOf(srgb.red, srgb.green, srgb.blue, srgb.alpha)
}

private fun Color.toSrgbArgb(): Int {
    val srgb = if (colorSpace == ColorSpaces.Srgb) this else convert(ColorSpaces.Srgb)
    return srgb.toArgb()
}

internal fun hasVisibleBackdropGlow(palette: AppGradientPalette): Boolean =
    (palette.topStartGlow.alpha > 0.001f) ||
        (palette.upperEndGlow.alpha > 0.001f) ||
        (palette.bottomEndGlow.alpha > 0.001f)

private fun createGlowSpecs(
    palette: AppGradientPalette,
    meshSize: Size,
    layoutDirection: LayoutDirection,
): List<RadialGlowSpec> {
    val maxDim = maxOf(meshSize.width, meshSize.height)
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val topStartX = meshSize.width * if (isRtl) 0.86f else 0.14f
    val upperEndX = meshSize.width * if (isRtl) 0.08f else 0.92f
    val bottomEndX = meshSize.width * if (isRtl) 0.24f else 0.76f
    return listOf(
        RadialGlowSpec(
            color = palette.topStartGlow,
            center = Offset(topStartX, meshSize.height * 0.06f),
            radius = maxDim * 0.85f,
        ),
        RadialGlowSpec(
            color = palette.upperEndGlow,
            center = Offset(upperEndX, meshSize.height * 0.24f),
            radius = maxDim * 0.72f,
        ),
        RadialGlowSpec(
            color = palette.bottomEndGlow,
            center = Offset(bottomEndX, meshSize.height * 0.96f),
            radius = maxDim * 0.68f,
        ),
    )
}

private fun createFrameworkRadialGradient(spec: RadialGlowSpec): AndroidRadialGradient =
    AndroidRadialGradient(
        spec.center.x,
        spec.center.y,
        spec.radius.coerceAtLeast(1f),
        intArrayOf(
            spec.color.toSrgbArgb(),
            spec.color.copy(alpha = spec.color.alpha * 0.56f).toSrgbArgb(),
            spec.color.copy(alpha = spec.color.alpha * 0.18f).toSrgbArgb(),
            android.graphics.Color.TRANSPARENT,
        ),
        floatArrayOf(0.0f, 0.35f, 0.68f, 1.0f),
        AndroidShader.TileMode.CLAMP,
    )

/**
 * Renders the app-wide Material 3 atmospheric radial mesh backdrop using [palette].
 * Uses a single-pass 32-bit float AGSL mesh shader with sub-LSB Interleaved Gradient Noise
 * dithering on Android 13+ hardware canvases (and dithered framework radial gradients on older
 * APIs / software canvases) to eliminate Mach banding without extra offscreen passes.
 */
fun Modifier.appGradientBackground(
    palette: AppGradientPalette,
): Modifier = this.drawWithCache {
    val maxDim = maxOf(size.width, size.height)
    if ((maxDim <= 0f) || !hasVisibleBackdropGlow(palette)) {
        return@drawWithCache onDrawBehind {
            drawRect(color = palette.base)
        }
    }

    val specs = createGlowSpecs(palette, size, layoutDirection)
    val baseArgb = palette.base.toSrgbArgb()
    val fallbackShaders = specs.map(::createFrameworkRadialGradient)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { isDither = true }
    val runtimeShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        RuntimeShader(BACKDROP_MESH_AGSL).apply {
            setColorUniform("uBase", palette.base.toPlatformColor())
            setColorUniform("uTopStartColor", specs[0].color.toPlatformColor())
            setFloatUniform("uTopStartCenter", specs[0].center.x, specs[0].center.y)
            setFloatUniform("uTopStartRadius", specs[0].radius)
            setColorUniform("uUpperEndColor", specs[1].color.toPlatformColor())
            setFloatUniform("uUpperEndCenter", specs[1].center.x, specs[1].center.y)
            setFloatUniform("uUpperEndRadius", specs[1].radius)
            setColorUniform("uBottomEndColor", specs[2].color.toPlatformColor())
            setFloatUniform("uBottomEndCenter", specs[2].center.x, specs[2].center.y)
            setFloatUniform("uBottomEndRadius", specs[2].radius)
        }
    } else {
        null
    }

    onDrawBehind {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) && native.isHardwareAccelerated) {
                paint.shader = runtimeShader
                native.drawRect(0f, 0f, size.width, size.height, paint)
            } else {
                paint.shader = null
                paint.color = baseArgb
                native.drawRect(0f, 0f, size.width, size.height, paint)
                for (i in fallbackShaders.indices) {
                    paint.shader = fallbackShaders[i]
                    native.drawRect(0f, 0f, size.width, size.height, paint)
                }
            }
        }
    }
}

/**
 * Animates and remembers the effective [AppGradientPalette], scaling glows smoothly to zero
 * when [enabled] is `false`.
 */
@Composable
fun rememberAnimatedBackdropPalette(
    enabled: Boolean,
    palette: AppGradientPalette,
    label: String = "backdropGlowIntensity",
): AppGradientPalette {
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val colorSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val glowIntensity by animateFloatAsState(
        targetValue = if (enabled) 1f else 0f,
        animationSpec = effectsSpec,
        label = label,
    )
    val animatedBase by animateColorAsState(
        targetValue = palette.base,
        animationSpec = colorSpec,
        label = "${label}Base",
    )
    val animatedTopStart by animateColorAsState(
        targetValue = palette.topStartGlow,
        animationSpec = colorSpec,
        label = "${label}TopStart",
    )
    val animatedUpperEnd by animateColorAsState(
        targetValue = palette.upperEndGlow,
        animationSpec = colorSpec,
        label = "${label}UpperEnd",
    )
    val animatedBottomEnd by animateColorAsState(
        targetValue = palette.bottomEndGlow,
        animationSpec = colorSpec,
        label = "${label}BottomEnd",
    )
    if (glowIntensity <= 0.001f) {
        return remember(animatedBase) {
            AppGradientPalette(
                base = animatedBase,
                topStartGlow = Color.Transparent,
                upperEndGlow = Color.Transparent,
                bottomEndGlow = Color.Transparent,
            )
        }
    }
    val animatedPalette = remember(animatedBase, animatedTopStart, animatedUpperEnd, animatedBottomEnd) {
        AppGradientPalette(
            base = animatedBase,
            topStartGlow = animatedTopStart,
            upperEndGlow = animatedUpperEnd,
            bottomEndGlow = animatedBottomEnd,
        )
    }
    return remember(animatedPalette, glowIntensity) {
        if (glowIntensity >= 0.999f) animatedPalette else animatedPalette.withGlowIntensity(glowIntensity)
    }
}

private class BackdropMeshLayerCache {
    var width: Int = -1
    var height: Int = -1
    var layoutDirection: LayoutDirection? = null
    var palette: AppGradientPalette? = null

    fun matches(
        targetWidth: Int,
        targetHeight: Int,
        direction: LayoutDirection,
        targetPalette: AppGradientPalette,
    ): Boolean =
        (width == targetWidth) &&
            (height == targetHeight) &&
            (layoutDirection == direction) &&
            (palette == targetPalette)

    fun update(
        targetWidth: Int,
        targetHeight: Int,
        direction: LayoutDirection,
        targetPalette: AppGradientPalette,
    ) {
        width = targetWidth
        height = targetHeight
        layoutDirection = direction
        palette = targetPalette
    }
}

/**
 * Draws the dithered radial mesh backdrop via [appGradientBackground] and caches it into an
 * offscreen [GraphicsLayer] keyed by size, layout direction, and [palette], so scroll frames
 * composite a cached texture instead of re-evaluating [BACKDROP_MESH_AGSL] per pixel.
 */
@Composable
fun Modifier.cachedAppGradientBackgroundOrSolid(
    palette: AppGradientPalette,
): Modifier {
    if (!hasVisibleBackdropGlow(palette)) {
        return this.background(palette.base)
    }
    if (LocalInspectionMode.current) {
        return this.appGradientBackground(palette)
    }
    val meshLayer = rememberGraphicsLayer()
    val layerCache = remember { BackdropMeshLayerCache() }
    val paint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { isDither = true } }

    return this.drawWithCache {
        val maxDim = maxOf(size.width, size.height)
        if (maxDim <= 0f) {
            return@drawWithCache onDrawBehind {
                drawRect(color = palette.base)
            }
        }

        val specs = createGlowSpecs(palette, size, layoutDirection)
        val baseArgb = palette.base.toSrgbArgb()
        val fallbackShaders = specs.map(::createFrameworkRadialGradient)
        val runtimeShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(BACKDROP_MESH_AGSL).apply {
                setColorUniform("uBase", palette.base.toPlatformColor())
                setColorUniform("uTopStartColor", specs[0].color.toPlatformColor())
                setFloatUniform("uTopStartCenter", specs[0].center.x, specs[0].center.y)
                setFloatUniform("uTopStartRadius", specs[0].radius)
                setColorUniform("uUpperEndColor", specs[1].color.toPlatformColor())
                setFloatUniform("uUpperEndCenter", specs[1].center.x, specs[1].center.y)
                setFloatUniform("uUpperEndRadius", specs[1].radius)
                setColorUniform("uBottomEndColor", specs[2].color.toPlatformColor())
                setFloatUniform("uBottomEndCenter", specs[2].center.x, specs[2].center.y)
                setFloatUniform("uBottomEndRadius", specs[2].radius)
            }
        } else {
            null
        }
        val targetW = ceil(size.width).toInt().coerceAtLeast(1)
        val targetH = ceil(size.height).toInt().coerceAtLeast(1)

        onDrawBehind {
            if (!layerCache.matches(targetW, targetH, layoutDirection, palette)) {
                meshLayer.compositingStrategy = CompositingStrategy.Offscreen
                meshLayer.record(size = IntSize(targetW, targetH)) {
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) && native.isHardwareAccelerated) {
                            paint.shader = runtimeShader
                            native.drawRect(0f, 0f, size.width, size.height, paint)
                        } else {
                            paint.shader = null
                            paint.color = baseArgb
                            native.drawRect(0f, 0f, size.width, size.height, paint)
                            for (i in fallbackShaders.indices) {
                                paint.shader = fallbackShaders[i]
                                native.drawRect(0f, 0f, size.width, size.height, paint)
                            }
                        }
                    }
                }
                layerCache.update(targetW, targetH, layoutDirection, palette)
            }
            drawLayer(meshLayer)
        }
    }
}

/**
 * Animates between [palette]'s adaptive radial mesh gradient when [enabled] is `true` and a solid
 * [AppGradientPalette.base] fill when [enabled] is `false`, skipping gradient shader work once
 * settled off.
 */
@Composable
fun Modifier.animatedAppGradientBackground(
    enabled: Boolean,
    palette: AppGradientPalette,
    label: String = "backdropGlowIntensity",
): Modifier {
    val effectivePalette = rememberAnimatedBackdropPalette(
        enabled = enabled,
        palette = palette,
        label = label,
    )
    return this.cachedAppGradientBackgroundOrSolid(effectivePalette)
}

/**
 * Reports the current window Y position of the composable on every global positioning pass.
 * Drives scroll-position-aware [AppHeroTitle] and [AppCollapsingTopBar] fade transitions.
 */
fun Modifier.windowYReporter(onPositionChanged: (Int) -> Unit): Modifier =
    this.onGloballyPositioned { coordinates ->
        onPositionChanged(coordinates.positionInWindow().y.toInt())
    }

/**
 * Maps the content fade progress to the top app bar title alpha so that the bar title appears
 * only after [appearAfterFraction] of the content title has faded.
 */
fun computeTopBarAlphaFromContentFade(
    contentFadeProgress: Float,
    appearAfterFraction: Float = 0.9f,
): Float {
    val start = appearAfterFraction.coerceIn(0f, 0.9999f)
    val t = (contentFadeProgress - start) / (1f - start)
    return t.coerceIn(0f, 1f)
}

/**
 * Applies a subtle "fade up" transform: slight downward translation in dp and scale reduction
 * driven by a `0..1` [progress] value.
 */
@Composable
fun Modifier.fadeUpTransform(
    progress: Float,
    maxTranslationY: Dp = 12.dp,
    maxScaleReduction: Float = 0.02f,
): Modifier {
    val density = LocalDensity.current
    val maxTranslationPx = with(density) { maxTranslationY.toPx() }
    val clampedProgress = progress.coerceIn(0f, 1f)
    return this.graphicsLayer {
        translationY = maxTranslationPx * clampedProgress
        val scale = 1f - (maxScaleReduction * clampedProgress)
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Scroll-coupled Material 3 motion metrics linking the Dashboard's large hero title with its
 * pinned TopAppBar title label.
 */
@Immutable
data class DashboardTitleTransitionState(
    val collapseProgress: Float,
    val heroAlpha: Float,
    val heroScale: Float,
    val heroTranslationYDp: Float,
    val topBarAlpha: Float,
    val topBarScale: Float,
    val topBarTranslationYDp: Float,
)

/**
 * Computes Material 3 emphasized-easing scroll interpolation between the Dashboard hero title and
 * the TopAppBar title from normalized [collapseProgress] (`0f` at rest to `1f` collapsed).
 */
fun computeDashboardTitleTransition(collapseProgress: Float): DashboardTitleTransitionState {
    val p = collapseProgress.coerceIn(0f, 1f)
    val heroEased = FastOutSlowInEasing.transform(p)
    // Sequential two-phase fade-through so Hero "Payables" and TopAppBar "Payables" are never
    // visible simultaneously (eliminating the UI doubling effect during scrolling).
    val heroFadeT = (p / 0.44f).coerceIn(0f, 1f)
    val heroAlpha = (1f - FastOutSlowInEasing.transform(heroFadeT)).coerceIn(0f, 1f)
    val heroScale = 1f - (0.36f * heroEased)
    val heroTranslationYDp = 24f * heroEased

    val barT = ((p - 0.50f) / 0.45f).coerceIn(0f, 1f)
    val barEased = FastOutSlowInEasing.transform(barT)
    val topBarAlpha = barEased.coerceIn(0f, 1f)
    val topBarScale = 1f + (0.08f * (1f - barEased))
    val topBarTranslationYDp = 12f * (1f - barEased)

    return DashboardTitleTransitionState(
        collapseProgress = p,
        heroAlpha = heroAlpha,
        heroScale = heroScale,
        heroTranslationYDp = heroTranslationYDp,
        topBarAlpha = topBarAlpha,
        topBarScale = topBarScale,
        topBarTranslationYDp = topBarTranslationYDp,
    )
}

internal fun resolveEffectiveTitleCollapseRangePx(
    maxScrollPx: Int,
    collapseRangePx: Int,
    minSnapRangePx: Int,
): Int {
    if (collapseRangePx <= 0) return 0
    if (maxScrollPx == Int.MAX_VALUE) return collapseRangePx
    if (maxScrollPx < minSnapRangePx) return 0
    return maxScrollPx.coerceAtMost(collapseRangePx)
}

/**
 * Resolves the magnetic scroll offset (`0` for expanded Hero title or [collapseRangePx] for
 * collapsed TopAppBar title) when scroll settles inside the transition zone, or `null` when
 * already snapped or beyond the threshold.
 */
fun computeDashboardTitleSnapTarget(
    offsetPx: Int,
    collapseRangePx: Int,
    lastScrollDelta: Int,
    canScrollForward: Boolean,
    velocityPx: Float = 0f,
): Int? {
    if ((collapseRangePx <= 0) || (offsetPx <= 0) || (offsetPx >= collapseRangePx)) {
        return null
    }
    val progress = offsetPx.toFloat() / collapseRangePx.toFloat()
    val desiredTarget = when {
        velocityPx > 120f -> if (progress >= 0.12f) collapseRangePx else 0
        velocityPx < -120f -> if (progress <= 0.88f) 0 else collapseRangePx
        lastScrollDelta > 0 -> if (progress >= 0.22f) collapseRangePx else 0
        lastScrollDelta < 0 -> if (progress <= 0.78f) 0 else collapseRangePx
        else -> if (progress >= 0.45f) collapseRangePx else 0
    }
    if ((desiredTarget > offsetPx) && !canScrollForward) {
        return 0
    }
    return desiredTarget
}

private suspend fun ScrollScope.animateSnapDelta(
    deltaPx: Float,
    initialVelocity: Float,
): Float {
    if (abs(deltaPx) < 0.5f) return 0f
    var lastValue = 0f
    var unconsumedVelocity = initialVelocity
    AnimationState(
        initialValue = 0f,
        initialVelocity = initialVelocity,
    ).animateTo(
        targetValue = deltaPx,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
    ) {
        val step = value - lastValue
        val consumed = scrollBy(step)
        lastValue = value
        if (abs(step - consumed) > 0.5f) {
            unconsumedVelocity = 0f
            cancelAnimation()
        } else {
            unconsumedVelocity = velocity
        }
    }
    return unconsumedVelocity
}

@Composable
private fun rememberTitleSnapFlingBehaviorInternal(
    scrollableState: ScrollableState,
    collapseRangePx: Int,
    enabled: Boolean,
    readEffectiveRangePx: () -> Int,
    readInRangeOffset: (effectiveRangePx: Int) -> Int?,
): FlingBehavior {
    val defaultFling = ScrollableDefaults.flingBehavior()

    return remember(defaultFling, scrollableState, collapseRangePx, enabled) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val startRange = readEffectiveRangePx()
                val startOffset = readInRangeOffset(startRange)

                // Gentle drag releases or small upward/downward flicks inside the header transition
                // snap directly with spring physics to eliminate intermediate stops.
                if (enabled &&
                    (startRange > 0) &&
                    (startOffset != null) &&
                    (startOffset in (1 until startRange)) &&
                    (abs(initialVelocity) <= 750f)
                ) {
                    val target = computeDashboardTitleSnapTarget(
                        offsetPx = startOffset,
                        collapseRangePx = startRange,
                        lastScrollDelta = if (initialVelocity >= 0f) 1 else -1,
                        canScrollForward = scrollableState.canScrollForward,
                        velocityPx = initialVelocity,
                    )
                    if ((target != null) && (target != startOffset)) {
                        return animateSnapDelta(
                            deltaPx = (target - startOffset).toFloat(),
                            initialVelocity = initialVelocity,
                        )
                    }
                    return 0f
                }

                val remaining = with(defaultFling) { performFling(initialVelocity) }
                if (!enabled) return remaining

                val endRange = readEffectiveRangePx()
                val endOffset = readInRangeOffset(endRange)
                if ((endRange > 0) && (endOffset != null) && (endOffset in (1 until endRange))) {
                    val snapTarget = computeDashboardTitleSnapTarget(
                        offsetPx = endOffset,
                        collapseRangePx = endRange,
                        lastScrollDelta = if (initialVelocity < 0f) -1 else 1,
                        canScrollForward = scrollableState.canScrollForward,
                    )
                    if ((snapTarget != null) && (snapTarget != endOffset)) {
                        animateSnapDelta(
                            deltaPx = (snapTarget - endOffset).toFloat(),
                            initialVelocity = 0f,
                        )
                    }
                }
                return remaining
            }
        }
    }
}

@Composable
private fun RunTitleSnapMagnetEffect(
    scrollableState: ScrollableState,
    collapseRangePx: Int,
    enabled: Boolean,
    readEffectiveRangePx: () -> Int,
    readNormalizedOffset: (effectiveRangePx: Int) -> Int,
    readSnapshotKey: () -> Any,
) {
    LaunchedEffect(scrollableState, collapseRangePx, enabled) {
        if (!enabled) return@LaunchedEffect
        var wasInProgress = false
        var prevOffset = readNormalizedOffset(readEffectiveRangePx())
        var lastScrollDelta = 0

        snapshotFlow(readSnapshotKey)
            .distinctUntilChanged()
            .collect {
                val effectiveRange = readEffectiveRangePx()
                val currentNormalizedOffset = readNormalizedOffset(effectiveRange)
                val delta = currentNormalizedOffset - prevOffset
                if (delta != 0) {
                    lastScrollDelta = delta
                    prevOffset = currentNormalizedOffset
                }

                if (scrollableState.isScrollInProgress) {
                    wasInProgress = true
                    return@collect
                }

                if (wasInProgress) {
                    wasInProgress = false
                    // Allow FlingBehavior a brief settle window before applying an idle snap, and
                    // guard against re-entering while animateScrollBy drives the scrollable.
                    delay(48.milliseconds)
                    val settledRange = readEffectiveRangePx()
                    val settledOffset = readNormalizedOffset(settledRange)
                    if (!scrollableState.isScrollInProgress &&
                        (settledRange > 0) &&
                        (settledOffset in (1 until settledRange))
                    ) {
                        val target = computeDashboardTitleSnapTarget(
                            offsetPx = settledOffset,
                            collapseRangePx = settledRange,
                            lastScrollDelta = lastScrollDelta,
                            canScrollForward = scrollableState.canScrollForward,
                        )
                        if ((target != null) && (abs(target - settledOffset) > 1)) {
                            scrollableState.animateScrollBy(
                                value = (target - settledOffset).toFloat(),
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            )
                            prevOffset = readNormalizedOffset(readEffectiveRangePx())
                            lastScrollDelta = 0
                        }
                    }
                }
            }
    }
}

/**
 * [FlingBehavior] that cleanly snaps scroll between expanded Hero title (`0`) and collapsed
 * TopAppBar title ([collapseDistanceDp]) whenever a drag or gentle fling settles inside the
 * transition range, while allowing fast flings past [collapseDistanceDp] to coast naturally.
 */
@Composable
fun rememberTitleFlingBehavior(
    lazyListState: LazyListState,
    collapseDistanceDp: Dp = 72.dp,
    enabled: Boolean = true,
): FlingBehavior {
    val collapseRangePx = with(LocalDensity.current) { collapseDistanceDp.toPx().roundToInt() }
        .coerceAtLeast(1)
    return rememberTitleSnapFlingBehaviorInternal(
        scrollableState = lazyListState,
        collapseRangePx = collapseRangePx,
        enabled = enabled,
        readEffectiveRangePx = { collapseRangePx },
    ) { effectiveRange ->
        if (lazyListState.firstVisibleItemIndex == 0) {
            lazyListState.firstVisibleItemScrollOffset.takeIf { it < effectiveRange }
        } else {
            null
        }
    }
}

/**
 * [FlingBehavior] that cleanly snaps a [ScrollState] column between expanded Hero title (`0`) and
 * collapsed TopAppBar title ([collapseDistanceDp]) whenever a drag or gentle fling settles inside
 * the transition range.
 */
@Composable
fun rememberTitleFlingBehavior(
    scrollState: ScrollState,
    collapseDistanceDp: Dp = 72.dp,
    enabled: Boolean = true,
): FlingBehavior {
    val density = LocalDensity.current
    val collapseRangePx = with(density) { collapseDistanceDp.toPx().roundToInt() }.coerceAtLeast(1)
    val minSnapRangePx = with(density) { 24.dp.toPx().roundToInt() }.coerceAtLeast(1)
    return rememberTitleSnapFlingBehaviorInternal(
        scrollableState = scrollState,
        collapseRangePx = collapseRangePx,
        enabled = enabled,
        readEffectiveRangePx = {
            resolveEffectiveTitleCollapseRangePx(
                maxScrollPx = scrollState.maxValue,
                collapseRangePx = collapseRangePx,
                minSnapRangePx = minSnapRangePx,
            )
        },
    ) { effectiveRange ->
        scrollState.value.takeIf { it < effectiveRange }
    }
}

/**
 * Safety-net idle snap observing [lazyListState] across `[0, collapseDistanceDp]` so even zero-fling
 * stops or accessibility scroll adjustments never leave a collapsing title half-transitioned.
 */
@Composable
@Suppress("ComposableNaming")
fun rememberTitleMagnetEffect(
    lazyListState: LazyListState,
    collapseDistanceDp: Dp = 72.dp,
    enabled: Boolean = true,
) {
    val collapseRangePx = with(LocalDensity.current) { collapseDistanceDp.toPx().roundToInt() }
        .coerceAtLeast(1)
    RunTitleSnapMagnetEffect(
        scrollableState = lazyListState,
        collapseRangePx = collapseRangePx,
        enabled = enabled,
        readEffectiveRangePx = { collapseRangePx },
        readNormalizedOffset = { effectiveRange ->
            if (lazyListState.firstVisibleItemIndex == 0) {
                lazyListState.firstVisibleItemScrollOffset.coerceAtMost(effectiveRange)
            } else {
                effectiveRange
            }
        },
    ) {
        Triple(
            lazyListState.isScrollInProgress,
            lazyListState.firstVisibleItemIndex,
            lazyListState.firstVisibleItemScrollOffset,
        )
    }
}

/**
 * Safety-net idle snap observing [scrollState] across `[0, collapseDistanceDp]` so even zero-fling
 * stops never leave a collapsing hero title clipped or half-transitioned against the TopAppBar.
 */
@Composable
@Suppress("ComposableNaming")
fun rememberTitleMagnetEffect(
    scrollState: ScrollState,
    collapseDistanceDp: Dp = 72.dp,
    enabled: Boolean = true,
) {
    val density = LocalDensity.current
    val collapseRangePx = with(density) { collapseDistanceDp.toPx().roundToInt() }.coerceAtLeast(1)
    val minSnapRangePx = with(density) { 24.dp.toPx().roundToInt() }.coerceAtLeast(1)
    RunTitleSnapMagnetEffect(
        scrollableState = scrollState,
        collapseRangePx = collapseRangePx,
        enabled = enabled,
        readEffectiveRangePx = {
            resolveEffectiveTitleCollapseRangePx(
                maxScrollPx = scrollState.maxValue,
                collapseRangePx = collapseRangePx,
                minSnapRangePx = minSnapRangePx,
            )
        },
        readNormalizedOffset = { effectiveRange ->
            if (effectiveRange <= 0) 0 else scrollState.value.coerceAtMost(effectiveRange)
        },
    ) {
        Triple(
            scrollState.isScrollInProgress,
            scrollState.value,
            scrollState.maxValue,
        )
    }
}

/**
 * Derives continuous [DashboardTitleTransitionState] from [lazyListState] over [collapseDistanceDp]
 * inside a [State] backed by `derivedStateOf`, so callers reading inside `graphicsLayer` avoid
 * recomposing on scroll frames.
 */
@Composable
fun rememberTitleTransitionState(
    lazyListState: LazyListState,
    collapseDistanceDp: Dp = 72.dp,
): State<DashboardTitleTransitionState> {
    val collapseRangePx = with(LocalDensity.current) { collapseDistanceDp.toPx() }.coerceAtLeast(1f)
    return remember(lazyListState, collapseRangePx) {
        derivedStateOf {
            val collapseProgress = if (lazyListState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (lazyListState.firstVisibleItemScrollOffset / collapseRangePx).coerceIn(0f, 1f)
            }
            computeDashboardTitleTransition(collapseProgress)
        }
    }
}

/**
 * Derives continuous [DashboardTitleTransitionState] from [scrollState] over [collapseDistanceDp]
 * inside a [State] backed by `derivedStateOf`, avoiding recomposition on scroll frames.
 */
@Composable
fun rememberTitleTransitionState(
    scrollState: ScrollState,
    collapseDistanceDp: Dp = 72.dp,
): State<DashboardTitleTransitionState> {
    val density = LocalDensity.current
    val collapseRangePx = with(density) { collapseDistanceDp.toPx().roundToInt() }.coerceAtLeast(1)
    val minSnapRangePx = with(density) { 24.dp.toPx().roundToInt() }.coerceAtLeast(1)
    return remember(scrollState, collapseRangePx, minSnapRangePx) {
        derivedStateOf {
            val effectiveRangePx = resolveEffectiveTitleCollapseRangePx(
                maxScrollPx = scrollState.maxValue,
                collapseRangePx = collapseRangePx,
                minSnapRangePx = minSnapRangePx,
            ).takeIf { it > 0 } ?: collapseRangePx
            val collapseProgress = (scrollState.value / effectiveRangePx.toFloat()).coerceIn(0f, 1f)
            computeDashboardTitleTransition(collapseProgress)
        }
    }
}

/**
 * [FlingBehavior] that cleanly snaps the Dashboard scroll between expanded Hero title (`0`) and
 * collapsed TopAppBar title ([collapseDistanceDp]) whenever a drag or gentle fling settles inside
 * the transition range, while allowing fast flings past [collapseDistanceDp] to coast naturally.
 */
@Composable
fun rememberDashboardTitleFlingBehavior(
    lazyListState: LazyListState,
    collapseDistanceDp: Dp = 72.dp,
    enabled: Boolean = true,
): FlingBehavior = rememberTitleFlingBehavior(
    lazyListState = lazyListState,
    collapseDistanceDp = collapseDistanceDp,
    enabled = enabled,
)

/**
 * Safety-net idle snap observing [lazyListState] across `[0, collapseDistanceDp]` so even zero-fling
 * stops or accessibility scroll adjustments never leave the Dashboard title half-transitioned.
 */
@Composable
@Suppress("ComposableNaming")
fun rememberDashboardTitleMagnetEffect(
    lazyListState: LazyListState,
    collapseDistanceDp: Dp = 72.dp,
    enabled: Boolean = true,
) = rememberTitleMagnetEffect(
    lazyListState = lazyListState,
    collapseDistanceDp = collapseDistanceDp,
    enabled = enabled,
)

/**
 * Derives continuous [DashboardTitleTransitionState] from [lazyListState] over [collapseDistanceDp]
 * inside a [State] backed by `derivedStateOf`, so callers that read it inside `graphicsLayer`
 * avoid recomposing on scroll frames.
 */
@Composable
fun rememberDashboardTitleTransitionState(
    lazyListState: LazyListState,
    collapseDistanceDp: Dp = 72.dp,
): State<DashboardTitleTransitionState> = rememberTitleTransitionState(
    lazyListState = lazyListState,
    collapseDistanceDp = collapseDistanceDp,
)

/**
 * Applies the Material 3 fluid morph transform in the graphics layer only, reading
 * [transitionState] without triggering recomposition on scroll.
 */
fun Modifier.dashboardHeroTitleMotion(
    transitionState: State<DashboardTitleTransitionState>,
    pivotX: Float = 0f,
): Modifier = this.graphicsLayer {
    val (_, heroAlpha, heroScale, heroTranslationYDp) = transitionState.value
    transformOrigin = TransformOrigin(pivotX, 0.5f)
    alpha = heroAlpha
    scaleX = heroScale
    scaleY = heroScale
    translationY = heroTranslationYDp * density
}

/**
 * Applies the Material 3 fluid shared-axis entrance transform in the graphics layer only, reading
 * [transitionState] without triggering recomposition on scroll.
 */
fun Modifier.dashboardTopBarTitleMotion(
    transitionState: State<DashboardTitleTransitionState>,
    forceVisible: Boolean = false,
): Modifier = this.graphicsLayer {
    transformOrigin = TransformOrigin(0f, 0.5f)
    if (forceVisible) {
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
        translationY = 0f
    } else {
        val (_, _, _, _, topBarAlpha, topBarScale, topBarTranslationYDp) = transitionState.value
        alpha = topBarAlpha
        scaleX = topBarScale
        scaleY = topBarScale
        translationY = topBarTranslationYDp * density
    }
}

/**
 * Downsampled, strongly Gaussian-blurred snapshot of [AppBackdropSurface] aligned to screen space.
 */
@Immutable
data class BlurredBackdropSnapshot(
    val bitmap: Bitmap,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val originOnScreen: Offset,
)

/**
 * Holds the active [AppGradientPalette] and recorded screen layer from [AppBackdropSurface] so
 * frosted glass cards, menus, dialogs, and sheets react cleanly and render real backdrop blur.
 */
@Stable
class AcrylicBackdropState internal constructor() {
    internal var currentPalette: AppGradientPalette? by mutableStateOf(null)
    internal var backdropLayer: GraphicsLayer? = null
    internal var scaledCaptureLayer: GraphicsLayer? = null
    internal var scaledCaptureWidth: Int = 0
    internal var scaledCaptureHeight: Int = 0
    internal var scaledSourceWidth: Int = 0
    internal var scaledSourceHeight: Int = 0
    internal var captureOriginOnScreen: Offset = Offset.Zero
    internal var surfaceOriginOnScreen: Offset = Offset.Zero
    internal var surfaceSize: IntSize = IntSize.Zero
    internal var needsBackdropRecord: Boolean by mutableStateOf(value = false)
    internal var recordedSequence: Int = 0

    internal fun armCapture(): Int {
        val target = recordedSequence + 1
        if (!needsBackdropRecord) {
            needsBackdropRecord = true
        }
        return target
    }

    /**
     * Requests a one-shot 8x GPU-downsampled capture from [AppBackdropSurface] and returns a
     * smoothly blurred snapshot for floating glass overlays such as popup menus or fallback sheets.
     * Normal scroll frames skip backdrop layer recording completely.
     */
    internal suspend fun captureBlurredBackdrop(
        blurRadiusPx: Float,
        requestedSeq: Int = recordedSequence + 1,
    ): BlurredBackdropSnapshot? {
        val scaledLayer = scaledCaptureLayer ?: backdropLayer ?: return null
        if ((surfaceSize.width < 2) || (surfaceSize.height < 2)) return null
        if (recordedSequence < requestedSeq) {
            needsBackdropRecord = true
            try {
                var frames = 0
                while ((recordedSequence < requestedSeq) && (frames < 3)) {
                    withFrameNanos { }
                    frames++
                }
            } finally {
                needsBackdropRecord = false
            }
        } else {
            needsBackdropRecord = false
        }
        val useScaled = (scaledCaptureLayer != null) && (scaledCaptureWidth >= 2) && (scaledCaptureHeight >= 2)
        val width = if (useScaled) scaledSourceWidth else surfaceSize.width
        val height = if (useScaled) scaledSourceHeight else surfaceSize.height
        if ((width < 2) || (height < 2) || (recordedSequence < requestedSeq)) return null
        val origin = if (useScaled) captureOriginOnScreen else surfaceOriginOnScreen
        val captured = try {
            scaledLayer.toImageBitmap().asAndroidBitmap()
        } catch (_: Throwable) {
            return null
        }
        return withContext(Dispatchers.Default) {
            try {
                val blurred = if (useScaled) {
                    blurBitmapSeparablePreScaled(captured, blurRadiusPx, width)
                } else {
                    blurBitmapSeparable(captured, blurRadiusPx)
                }
                BlurredBackdropSnapshot(
                    bitmap = blurred,
                    sourceWidth = width,
                    sourceHeight = height,
                    originOnScreen = origin,
                )
            } catch (_: Throwable) {
                null
            }
        }
    }
}

private fun blurBitmapSeparablePreScaled(
    source: Bitmap,
    blurRadiusPx: Float,
    fullWidthPx: Int,
): Bitmap {
    val softSource = if (source.config == Bitmap.Config.HARDWARE) {
        source.copy(Bitmap.Config.ARGB_8888, false)
    } else {
        source
    }
    val work = if (softSource.config != Bitmap.Config.ARGB_8888) {
        val copy = softSource.copy(Bitmap.Config.ARGB_8888, true)
        if (softSource !== source) softSource.recycle()
        copy
    } else {
        softSource
    }
    val targetW = work.width.coerceAtLeast(1)
    val targetH = work.height.coerceAtLeast(1)
    val scaleRatio = (fullWidthPx.toFloat() / targetW.toFloat()).coerceAtLeast(1f)
    val radius = (blurRadiusPx / scaleRatio).roundToInt().coerceIn(3, 32)
    return applySeparableBoxBlurAndDither(work, targetW, targetH, radius, recycleInput = work !== source)
}

private fun blurBitmapSeparable(source: Bitmap, blurRadiusPx: Float): Bitmap {
    val softSource = if (source.config == Bitmap.Config.HARDWARE) {
        source.copy(Bitmap.Config.ARGB_8888, false)
    } else {
        source
    }
    val downsample = 8
    val targetW = (softSource.width / downsample).coerceAtLeast(24).coerceAtMost(softSource.width)
    val targetH = (softSource.height / downsample).coerceAtLeast(24).coerceAtMost(softSource.height)
    val scaled = Bitmap.createScaledBitmap(softSource, targetW, targetH, true)
    if (softSource !== source) {
        softSource.recycle()
    }
    val work = if (scaled.config != Bitmap.Config.ARGB_8888) {
        val copy = scaled.copy(Bitmap.Config.ARGB_8888, true)
        scaled.recycle()
        copy
    } else {
        scaled
    }
    val scaleRatio = source.width.toFloat() / targetW.toFloat()
    val radius = (blurRadiusPx / scaleRatio).roundToInt().coerceIn(3, 32)
    return applySeparableBoxBlurAndDither(work, targetW, targetH, radius, recycleInput = true)
}

private fun applySeparableBoxBlurAndDither(
    work: Bitmap,
    targetW: Int,
    targetH: Int,
    radius: Int,
    recycleInput: Boolean,
): Bitmap {
    val count = targetW * targetH
    val pixels = IntArray(count)
    work.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
    val rSrc = FloatArray(count)
    val gSrc = FloatArray(count)
    val bSrc = FloatArray(count)
    val rTmp = FloatArray(count)
    val gTmp = FloatArray(count)
    val bTmp = FloatArray(count)
    for (i in 0 until count) {
        val px = pixels[i]
        rSrc[i] = ((px ushr 16) and 0xFF).toFloat()
        gSrc[i] = ((px ushr 8) and 0xFF).toFloat()
        bSrc[i] = (px and 0xFF).toFloat()
    }
    repeat(3) {
        boxBlurHorizontalFloat(rSrc, gSrc, bSrc, rTmp, gTmp, bTmp, targetW, targetH, radius)
        boxBlurVerticalFloat(rTmp, gTmp, bTmp, rSrc, gSrc, bSrc, targetW, targetH, radius)
    }
    for (y in 0 until targetH) {
        val rowOffset = y * targetW
        for (x in 0 until targetW) {
            val idx = rowOffset + x
            val dither = ((ignNoise(x, y) + ignNoise(x + 17, y + 31)) - 1f) * 1.25f
            val r = (rSrc[idx] + dither).roundToInt().coerceIn(0, 255)
            val g = (gSrc[idx] + dither).roundToInt().coerceIn(0, 255)
            val b = (bSrc[idx] + dither).roundToInt().coerceIn(0, 255)
            pixels[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    val out = if (work.isMutable) {
        work
    } else {
        createBitmap(targetW, targetH).also {
            if (recycleInput) work.recycle()
        }
    }
    out.setPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
    return out
}

private fun ignNoise(x: Int, y: Int): Float {
    val dot = (x * 0.06711056f) + (y * 0.00583715f)
    val f1 = dot - kotlin.math.floor(dot)
    val p = 52.982918f * f1
    return p - kotlin.math.floor(p)
}

private fun boxBlurHorizontalFloat(
    rSrc: FloatArray,
    gSrc: FloatArray,
    bSrc: FloatArray,
    rDst: FloatArray,
    gDst: FloatArray,
    bDst: FloatArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    val invDiv = 1f / ((radius * 2) + 1).toFloat()
    for (y in 0 until height) {
        val rowOffset = y * width
        var sumR = 0f
        var sumG = 0f
        var sumB = 0f
        for (i in -radius..radius) {
            val idx = rowOffset + i.coerceIn(0, width - 1)
            sumR += rSrc[idx]
            sumG += gSrc[idx]
            sumB += bSrc[idx]
        }
        for (x in 0 until width) {
            val dstIdx = rowOffset + x
            rDst[dstIdx] = sumR * invDiv
            gDst[dstIdx] = sumG * invDiv
            bDst[dstIdx] = sumB * invDiv
            val addIdx = rowOffset + (x + radius + 1).coerceIn(0, width - 1)
            val subIdx = rowOffset + (x - radius).coerceIn(0, width - 1)
            sumR += rSrc[addIdx] - rSrc[subIdx]
            sumG += gSrc[addIdx] - gSrc[subIdx]
            sumB += bSrc[addIdx] - bSrc[subIdx]
        }
    }
}

private fun boxBlurVerticalFloat(
    rSrc: FloatArray,
    gSrc: FloatArray,
    bSrc: FloatArray,
    rDst: FloatArray,
    gDst: FloatArray,
    bDst: FloatArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    val invDiv = 1f / ((radius * 2) + 1).toFloat()
    for (x in 0 until width) {
        var sumR = 0f
        var sumG = 0f
        var sumB = 0f
        for (i in -radius..radius) {
            val idx = (i.coerceIn(0, height - 1) * width) + x
            sumR += rSrc[idx]
            sumG += gSrc[idx]
            sumB += bSrc[idx]
        }
        for (y in 0 until height) {
            val dstIdx = (y * width) + x
            rDst[dstIdx] = sumR * invDiv
            gDst[dstIdx] = sumG * invDiv
            bDst[dstIdx] = sumB * invDiv
            val addIdx = ((y + radius + 1).coerceIn(0, height - 1) * width) + x
            val subIdx = ((y - radius).coerceIn(0, height - 1) * width) + x
            sumR += rSrc[addIdx] - rSrc[subIdx]
            sumG += gSrc[addIdx] - gSrc[subIdx]
            sumB += bSrc[addIdx] - bSrc[subIdx]
        }
    }
}

/** Provides the active [AcrylicBackdropState] from [AppBackdropSurface] to descendants. */
val LocalAcrylicBackdrop = staticCompositionLocalOf<AcrylicBackdropState?> { null }

/**
 * Scopes frosted-glass acrylic styling to cards across the app.
 */
val LocalUseFrostedGlassCards = staticCompositionLocalOf { false }

/**
 * Fine-grained configuration controlling Frosted Glass Design across app surface roles.
 * [enabled] acts as the master switch; individual surface toggles apply only while [enabled] is `true`.
 */
@Immutable
data class FrostedGlassConfig(
    val enabled: Boolean = true,
    val cards: Boolean = true,
    val buttons: Boolean = true,
    val menus: Boolean = true,
    val sheetsAndDialogs: Boolean = true,
    val cardIcons: Boolean = true,
) {
    val cardsEffective: Boolean get() = enabled && cards
    val buttonsEffective: Boolean get() = enabled && buttons
    val menusEffective: Boolean get() = enabled && menus
    val sheetsAndDialogsEffective: Boolean get() = enabled && sheetsAndDialogs
    val cardIconsEffective: Boolean get() = enabled && cardIcons

    val enabledRoleCount: Int
        get() = listOf(cards, cardIcons, buttons, menus, sheetsAndDialogs).count { it }

    companion object {
        val Disabled = FrostedGlassConfig(
            enabled = false,
            cards = false,
            buttons = false,
            menus = false,
            sheetsAndDialogs = false,
            cardIcons = false,
        )
    }
}

/**
 * Provides fine-grained [FrostedGlassConfig] across the composition tree. When `null`, role
 * readers fall back to [LocalUseFrostedGlassCards] for backward compatibility.
 */
val LocalFrostedGlassConfig = staticCompositionLocalOf<FrostedGlassConfig?> { null }

@Composable
@ReadOnlyComposable
fun rememberFrostedCardsEnabled(): Boolean =
    LocalFrostedGlassConfig.current?.cardsEffective ?: LocalUseFrostedGlassCards.current

@Composable
@ReadOnlyComposable
fun rememberFrostedButtonsEnabled(): Boolean =
    LocalFrostedGlassConfig.current?.buttonsEffective ?: LocalUseFrostedGlassCards.current

@Composable
@ReadOnlyComposable
fun rememberFrostedMenusEnabled(): Boolean =
    LocalFrostedGlassConfig.current?.menusEffective ?: LocalUseFrostedGlassCards.current

@Composable
@ReadOnlyComposable
fun rememberFrostedSheetsAndDialogsEnabled(): Boolean =
    LocalFrostedGlassConfig.current?.sheetsAndDialogsEffective ?: LocalUseFrostedGlassCards.current

@Composable
@ReadOnlyComposable
fun rememberFrostedCardIconsEnabled(): Boolean =
    LocalFrostedGlassConfig.current?.cardIconsEffective ?: LocalUseFrostedGlassCards.current

/** True inside frosted sheets and dialogs so inner cards maintain crisp separation without double bleed. */
val LocalInFrostedOverlay = staticCompositionLocalOf { false }

/**
 * Creates and remembers an [AcrylicBackdropState] tracking the active backdrop palette.
 */
@Composable
fun rememberAcrylicBackdropState(): AcrylicBackdropState =
    remember { AcrylicBackdropState() }

/**
 * Calibrated translucent tint and specular border stops for a frosted glass acrylic card.
 */
@Immutable
data class FrostedGlassPalette(
    val topTint: Color,
    val bottomTint: Color,
    val sheenTop: Color,
    val topBorder: Color,
    val bottomBorder: Color,
)

/** Surface categories styled by [resolveFrostedGlassPalette] and frosted acrylic modifiers. */
enum class FrostedGlassRole {
    Card,
    Menu,
    Dialog,
    Sheet,
    Button,
    IconBadge,
}

private data class FrostedOverlaySpec(
    val lightTopAlpha: Float,
    val lightBottomAlpha: Float,
    val lightGlowWeightTop: Float,
    val lightGlowWeightBottom: Float,
    val lightSheenAlpha: Float,
    val darkTopAlpha: Float,
    val darkBottomAlpha: Float,
    val darkGlowWeightTop: Float,
    val darkGlowWeightBottom: Float,
    val darkSheenAlpha: Float,
)

private val FrostedOverlaySpecs: Map<FrostedGlassRole, FrostedOverlaySpec> = mapOf(
    FrostedGlassRole.Menu to FrostedOverlaySpec(
        lightTopAlpha = 0.74f,
        lightBottomAlpha = 0.64f,
        lightGlowWeightTop = 0.24f,
        lightGlowWeightBottom = 0.26f,
        lightSheenAlpha = 0.24f,
        darkTopAlpha = 0.74f,
        darkBottomAlpha = 0.64f,
        darkGlowWeightTop = 0.22f,
        darkGlowWeightBottom = 0.20f,
        darkSheenAlpha = 0.12f,
    ),
    FrostedGlassRole.Dialog to FrostedOverlaySpec(
        lightTopAlpha = 0.78f,
        lightBottomAlpha = 0.70f,
        lightGlowWeightTop = 0.24f,
        lightGlowWeightBottom = 0.26f,
        lightSheenAlpha = 0.22f,
        darkTopAlpha = 0.80f,
        darkBottomAlpha = 0.72f,
        darkGlowWeightTop = 0.22f,
        darkGlowWeightBottom = 0.20f,
        darkSheenAlpha = 0.11f,
    ),
    FrostedGlassRole.Sheet to FrostedOverlaySpec(
        lightTopAlpha = 0.70f,
        lightBottomAlpha = 0.60f,
        lightGlowWeightTop = 0.24f,
        lightGlowWeightBottom = 0.26f,
        lightSheenAlpha = 0.22f,
        darkTopAlpha = 0.72f,
        darkBottomAlpha = 0.62f,
        darkGlowWeightTop = 0.22f,
        darkGlowWeightBottom = 0.20f,
        darkSheenAlpha = 0.10f,
    ),
)

private fun resolveFrostedOverlayPalette(
    role: FrostedGlassRole,
    spec: FrostedOverlaySpec,
    colorScheme: ColorScheme,
    isDarkTheme: Boolean,
    topGlowOpaque: Color,
    upperGlowOpaque: Color,
    blurredBehind: Boolean,
): FrostedGlassPalette {
    val useOpaqueFallback = !blurredBehind
    val lightTopAlpha = if (useOpaqueFallback) 0.95f else spec.lightTopAlpha
    val lightBottomAlpha = if (useOpaqueFallback) 0.92f else spec.lightBottomAlpha
    val darkTopAlpha = if (useOpaqueFallback) 0.95f else spec.darkTopAlpha
    val darkBottomAlpha = if (useOpaqueFallback) 0.92f else spec.darkBottomAlpha

    return if (!isDarkTheme) {
        FrostedGlassPalette(
            topTint = lerp(colorScheme.surfaceContainerLowest, topGlowOpaque, spec.lightGlowWeightTop)
                .copy(alpha = lightTopAlpha),
            bottomTint = lerp(colorScheme.surfaceContainerLow, upperGlowOpaque, spec.lightGlowWeightBottom)
                .copy(alpha = lightBottomAlpha),
            sheenTop = Color.White.copy(alpha = spec.lightSheenAlpha),
            topBorder = Color.White.copy(alpha = 0.94f),
            bottomBorder = if (role == FrostedGlassRole.Sheet) {
                Color.Transparent
            } else {
                lerp(colorScheme.outlineVariant, upperGlowOpaque, 0.30f).copy(alpha = 0.48f)
            },
        )
    } else {
        FrostedGlassPalette(
            topTint = lerp(colorScheme.surfaceContainer, topGlowOpaque, spec.darkGlowWeightTop * 0.85f)
                .copy(alpha = darkTopAlpha),
            bottomTint = lerp(colorScheme.surfaceContainerLow, upperGlowOpaque, spec.darkGlowWeightBottom * 0.85f)
                .copy(alpha = darkBottomAlpha),
            sheenTop = Color.White.copy(alpha = spec.darkSheenAlpha),
            topBorder = lerp(Color.White, topGlowOpaque, 0.22f).copy(alpha = 0.28f),
            bottomBorder = if (role == FrostedGlassRole.Sheet) {
                Color.Transparent
            } else {
                Color.White.copy(alpha = 0.08f)
            },
        )
    }
}

private fun resolveFrostedButtonPalette(
    colorScheme: ColorScheme,
    isDarkTheme: Boolean,
    topGlowOpaque: Color,
    upperGlowOpaque: Color,
    customTintColor: Color?,
    emphasized: Boolean,
    subtle: Boolean,
    enabled: Boolean,
): FrostedGlassPalette {
    val alphaScale = if (enabled) 1f else 0.44f
    if (customTintColor != null) {
        val opaqueTint = customTintColor.copy(alpha = 1f)
        val isBright = isColorBright(opaqueTint)
        val topAlpha = (if (subtle) 0.56f else 0.88f) * alphaScale
        val bottomAlpha = (if (subtle) 0.42f else 0.78f) * alphaScale
        return FrostedGlassPalette(
            topTint = lerp(opaqueTint, Color.White, if (isBright) 0.14f else 0.10f).copy(alpha = topAlpha),
            bottomTint = opaqueTint.copy(alpha = bottomAlpha),
            sheenTop = Color.White.copy(alpha = (if (isBright) 0.24f else 0.22f) * alphaScale),
            topBorder = Color.White.copy(alpha = (if (isBright) 0.86f else 0.54f) * alphaScale),
            bottomBorder = lerp(opaqueTint, colorScheme.outlineVariant, 0.40f)
                .copy(alpha = (if (isBright) 0.36f else 0.28f) * alphaScale),
        )
    }
    val lightTopAlpha = when {
        subtle -> 0.48f
        emphasized -> 0.70f
        else -> 0.58f
    } * alphaScale
    val lightBottomAlpha = when {
        subtle -> 0.32f
        emphasized -> 0.54f
        else -> 0.44f
    } * alphaScale
    val darkTopAlpha = when {
        subtle -> 0.54f
        emphasized -> 0.72f
        else -> 0.62f
    } * alphaScale
    val darkBottomAlpha = when {
        subtle -> 0.38f
        emphasized -> 0.56f
        else -> 0.46f
    } * alphaScale

    return if (!isDarkTheme) {
        FrostedGlassPalette(
            topTint = lerp(Color.White, topGlowOpaque, if (emphasized) 0.34f else 0.26f)
                .copy(alpha = lightTopAlpha),
            bottomTint = lerp(Color.White, upperGlowOpaque, if (emphasized) 0.40f else 0.32f)
                .copy(alpha = lightBottomAlpha),
            sheenTop = Color.White.copy(alpha = (if (emphasized) 0.24f else 0.20f) * alphaScale),
            topBorder = Color.White.copy(alpha = (if (emphasized) 0.96f else 0.88f) * alphaScale),
            bottomBorder = colorScheme.outlineVariant.copy(alpha = (if (emphasized) 0.40f else 0.32f) * alphaScale),
        )
    } else {
        FrostedGlassPalette(
            topTint = lerp(
                if (emphasized) colorScheme.surfaceContainerHighest else colorScheme.surfaceContainerHigh,
                topGlowOpaque,
                if (emphasized) 0.28f else 0.22f,
            ).copy(alpha = darkTopAlpha),
            bottomTint = lerp(
                if (emphasized) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainer,
                upperGlowOpaque,
                0.20f,
            ).copy(alpha = darkBottomAlpha),
            sheenTop = Color.White.copy(alpha = 0.11f * alphaScale),
            topBorder = lerp(Color.White, topGlowOpaque, 0.24f)
                .copy(alpha = (if (emphasized) 0.32f else 0.24f) * alphaScale),
            bottomBorder = Color.White.copy(alpha = 0.07f * alphaScale),
        )
    }
}

private fun resolveFrostedIconBadgePalette(
    colorScheme: ColorScheme,
    isDarkTheme: Boolean,
    topGlowOpaque: Color,
    upperGlowOpaque: Color,
    customTintColor: Color?,
): FrostedGlassPalette {
    if (customTintColor != null) {
        val tintAlpha = customTintColor.alpha.coerceIn(0f, 1f)
        val opaqueTint = customTintColor.copy(alpha = 1f)
        if (tintAlpha < 0.5f) {
            return if (!isDarkTheme) {
                FrostedGlassPalette(
                    topTint = lerp(Color.White, opaqueTint, 0.30f)
                        .copy(alpha = (0.42f + tintAlpha * 0.5f).coerceAtMost(0.58f)),
                    bottomTint = lerp(Color.White, opaqueTint, 0.20f)
                        .copy(alpha = (0.24f + tintAlpha * 0.4f).coerceAtMost(0.42f)),
                    sheenTop = Color.White.copy(alpha = 0.34f),
                    topBorder = lerp(Color.White, opaqueTint, 0.28f).copy(alpha = 0.84f),
                    bottomBorder = opaqueTint.copy(alpha = 0.28f),
                )
            } else {
                FrostedGlassPalette(
                    topTint = lerp(colorScheme.surfaceContainerHigh, opaqueTint, 0.38f)
                        .copy(alpha = (0.48f + tintAlpha * 0.45f).coerceAtMost(0.66f)),
                    bottomTint = lerp(colorScheme.surfaceContainer, opaqueTint, 0.26f)
                        .copy(alpha = (0.30f + tintAlpha * 0.35f).coerceAtMost(0.48f)),
                    sheenTop = Color.White.copy(alpha = 0.16f),
                    topBorder = lerp(Color.White, opaqueTint, 0.42f).copy(alpha = 0.42f),
                    bottomBorder = opaqueTint.copy(alpha = 0.16f),
                )
            }
        }
        val isBright = isColorBright(opaqueTint)
        return FrostedGlassPalette(
            topTint = lerp(opaqueTint, Color.White, if (isDarkTheme) 0.10f else 0.22f)
                .copy(alpha = if (isDarkTheme) 0.72f else 0.68f),
            bottomTint = lerp(opaqueTint, colorScheme.surfaceContainerLow, 0.12f)
                .copy(alpha = if (isDarkTheme) 0.54f else 0.48f),
            sheenTop = Color.White.copy(alpha = if (isBright) 0.30f else 0.18f),
            topBorder = if (isBright) {
                Color.White.copy(alpha = 0.90f)
            } else {
                lerp(Color.White, opaqueTint, 0.30f).copy(alpha = 0.36f)
            },
            bottomBorder = if (isBright) {
                colorScheme.outlineVariant.copy(alpha = 0.38f)
            } else {
                Color.White.copy(alpha = 0.10f)
            },
        )
    }

    return resolveFrostedButtonPalette(
        colorScheme = colorScheme,
        isDarkTheme = isDarkTheme,
        topGlowOpaque = topGlowOpaque,
        upperGlowOpaque = upperGlowOpaque,
        customTintColor = null,
        emphasized = false,
        subtle = true,
        enabled = true,
    )
}

/**
 * Resolves light or dark [FrostedGlassPalette] colors for cards, menus, dialogs, sheets, buttons,
 * and icon badges, adapting the glass tint to [backdropPalette] and optional [customTintColor].
 */
fun resolveFrostedGlassPalette(
    colorScheme: ColorScheme,
    isDarkTheme: Boolean,
    emphasized: Boolean = false,
    isDragging: Boolean = false,
    backdropPalette: AppGradientPalette? = null,
    isMenu: Boolean = false,
    customTintColor: Color? = null,
    role: FrostedGlassRole = if (isMenu) FrostedGlassRole.Menu else FrostedGlassRole.Card,
    subtle: Boolean = false,
    enabled: Boolean = true,
    blurredBehind: Boolean = role != FrostedGlassRole.Menu,
    inOverlay: Boolean = false,
): FrostedGlassPalette {
    val hasGlow = (backdropPalette != null) && hasVisibleBackdropGlow(backdropPalette)
    val topGlowOpaque = if (hasGlow) backdropPalette.topStartGlow.copy(alpha = 1f) else colorScheme.primaryContainer
    val upperGlowOpaque = if (hasGlow) backdropPalette.upperEndGlow.copy(alpha = 1f) else colorScheme.tertiaryContainer

    if (role == FrostedGlassRole.IconBadge) {
        return resolveFrostedIconBadgePalette(
            colorScheme = colorScheme,
            isDarkTheme = isDarkTheme,
            topGlowOpaque = topGlowOpaque,
            upperGlowOpaque = upperGlowOpaque,
            customTintColor = customTintColor,
        )
    }

    if (role == FrostedGlassRole.Button) {
        return resolveFrostedButtonPalette(
            colorScheme = colorScheme,
            isDarkTheme = isDarkTheme,
            topGlowOpaque = topGlowOpaque,
            upperGlowOpaque = upperGlowOpaque,
            customTintColor = customTintColor,
            emphasized = emphasized,
            subtle = subtle,
            enabled = enabled,
        )
    }

    if (customTintColor != null) {
        val opaqueCustom = customTintColor.copy(alpha = 1f)
        val isBright = isColorBright(opaqueCustom)
        val topAlpha = if (customTintColor.alpha >= 0.99f) 0.86f else (0.50f + (customTintColor.alpha * 0.25f)).coerceAtMost(0.76f)
        val bottomAlpha = if (customTintColor.alpha >= 0.99f) 0.76f else (0.36f + (customTintColor.alpha * 0.20f)).coerceAtMost(0.64f)
        return FrostedGlassPalette(
            topTint = opaqueCustom.copy(alpha = topAlpha),
            bottomTint = opaqueCustom.copy(alpha = bottomAlpha),
            sheenTop = Color.White.copy(alpha = if (isBright) 0.22f else 0.12f),
            topBorder = if (isBright) Color.White.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.26f),
            bottomBorder = if (isBright) colorScheme.outlineVariant.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.08f),
        )
    }

    FrostedOverlaySpecs[role]?.let { spec ->
        return resolveFrostedOverlayPalette(
            role = role,
            spec = spec,
            colorScheme = colorScheme,
            isDarkTheme = isDarkTheme,
            topGlowOpaque = topGlowOpaque,
            upperGlowOpaque = upperGlowOpaque,
            blurredBehind = blurredBehind,
        )
    }

    if (inOverlay && !isDragging) {
        return if (!isDarkTheme) {
            FrostedGlassPalette(
                topTint = lerp(colorScheme.surfaceContainerLowest, topGlowOpaque, 0.16f).copy(alpha = 0.82f),
                bottomTint = lerp(colorScheme.surfaceContainerLow, upperGlowOpaque, 0.18f).copy(alpha = 0.70f),
                sheenTop = Color.White.copy(alpha = 0.20f),
                topBorder = Color.White.copy(alpha = 0.94f),
                bottomBorder = colorScheme.outlineVariant.copy(alpha = 0.40f),
            )
        } else {
            FrostedGlassPalette(
                topTint = lerp(colorScheme.surfaceContainerHighest, topGlowOpaque, 0.18f).copy(alpha = 0.76f),
                bottomTint = lerp(colorScheme.surfaceContainerHigh, upperGlowOpaque, 0.14f).copy(alpha = 0.64f),
                sheenTop = Color.White.copy(alpha = 0.09f),
                topBorder = lerp(Color.White, topGlowOpaque, 0.20f).copy(alpha = 0.26f),
                bottomBorder = Color.White.copy(alpha = 0.07f),
            )
        }
    }

    return when {
        isDragging && !isDarkTheme -> FrostedGlassPalette(
            topTint = lerp(colorScheme.surfaceContainerLowest, topGlowOpaque, 0.18f).copy(alpha = 0.96f),
            bottomTint = lerp(colorScheme.surfaceContainerLow, upperGlowOpaque, 0.20f).copy(alpha = 0.94f),
            sheenTop = Color.White.copy(alpha = 0.24f),
            topBorder = Color.White.copy(alpha = 0.98f),
            bottomBorder = colorScheme.primary.copy(alpha = 0.30f),
        )
        isDragging && isDarkTheme -> FrostedGlassPalette(
            topTint = lerp(colorScheme.surfaceContainerHighest, topGlowOpaque, 0.18f).copy(alpha = 0.96f),
            bottomTint = lerp(colorScheme.surfaceContainerHigh, upperGlowOpaque, 0.16f).copy(alpha = 0.94f),
            sheenTop = Color.White.copy(alpha = 0.10f),
            topBorder = colorScheme.primary.copy(alpha = 0.45f),
            bottomBorder = Color.White.copy(alpha = 0.12f),
        )
        !hasGlow && emphasized && !isDarkTheme -> FrostedGlassPalette(
            topTint = colorScheme.surfaceContainerLowest.copy(alpha = 0.82f),
            bottomTint = colorScheme.surfaceContainerLow.copy(alpha = 0.68f),
            sheenTop = Color.White.copy(alpha = 0.20f),
            topBorder = Color.White.copy(alpha = 0.94f),
            bottomBorder = colorScheme.outlineVariant.copy(alpha = 0.44f),
        )
        !hasGlow && emphasized && isDarkTheme -> FrostedGlassPalette(
            topTint = colorScheme.surfaceContainerHighest.copy(alpha = 0.68f),
            bottomTint = colorScheme.surfaceContainerHigh.copy(alpha = 0.54f),
            sheenTop = Color.White.copy(alpha = 0.09f),
            topBorder = Color.White.copy(alpha = 0.26f),
            bottomBorder = Color.White.copy(alpha = 0.07f),
        )
        !hasGlow && !isDarkTheme -> FrostedGlassPalette(
            topTint = colorScheme.surfaceContainerLowest.copy(alpha = 0.78f),
            bottomTint = colorScheme.surfaceContainerLow.copy(alpha = 0.64f),
            sheenTop = Color.White.copy(alpha = 0.16f),
            topBorder = Color.White.copy(alpha = 0.92f),
            bottomBorder = colorScheme.outlineVariant.copy(alpha = 0.42f),
        )
        !hasGlow -> FrostedGlassPalette(
            topTint = colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
            bottomTint = colorScheme.surfaceContainer.copy(alpha = 0.54f),
            sheenTop = Color.White.copy(alpha = 0.07f),
            topBorder = Color.White.copy(alpha = 0.22f),
            bottomBorder = Color.White.copy(alpha = 0.05f),
        )
        emphasized && !isDarkTheme -> FrostedGlassPalette(
            topTint = lerp(Color.White, topGlowOpaque, 0.28f).copy(alpha = 0.66f),
            bottomTint = lerp(Color.White, upperGlowOpaque, 0.36f).copy(alpha = 0.50f),
            sheenTop = Color.White.copy(alpha = 0.18f),
            topBorder = Color.White.copy(alpha = 0.94f),
            bottomBorder = lerp(colorScheme.outlineVariant, upperGlowOpaque, 0.35f).copy(alpha = 0.42f),
        )
        emphasized && isDarkTheme -> FrostedGlassPalette(
            topTint = lerp(colorScheme.surfaceContainerHighest, topGlowOpaque, 0.26f).copy(alpha = 0.64f),
            bottomTint = lerp(colorScheme.surfaceContainerHigh, upperGlowOpaque, 0.22f).copy(alpha = 0.48f),
            sheenTop = Color.White.copy(alpha = 0.09f),
            topBorder = lerp(Color.White, topGlowOpaque, 0.25f).copy(alpha = 0.28f),
            bottomBorder = Color.White.copy(alpha = 0.07f),
        )
        !isDarkTheme -> FrostedGlassPalette(
            topTint = lerp(Color.White, topGlowOpaque, 0.30f).copy(alpha = 0.58f),
            bottomTint = lerp(Color.White, upperGlowOpaque, 0.38f).copy(alpha = 0.42f),
            sheenTop = Color.White.copy(alpha = 0.14f),
            topBorder = Color.White.copy(alpha = 0.94f),
            bottomBorder = lerp(colorScheme.outlineVariant, upperGlowOpaque, 0.35f).copy(alpha = 0.40f),
        )
        else -> FrostedGlassPalette(
            topTint = lerp(colorScheme.surfaceContainerHigh, topGlowOpaque, 0.24f).copy(alpha = 0.56f),
            bottomTint = lerp(colorScheme.surfaceContainer, upperGlowOpaque, 0.20f).copy(alpha = 0.40f),
            sheenTop = Color.White.copy(alpha = 0.07f),
            topBorder = lerp(Color.White, topGlowOpaque, 0.22f).copy(alpha = 0.24f),
            bottomBorder = Color.White.copy(alpha = 0.06f),
        )
    }
}

private const val FROSTED_GLASS_BACKDROP_AGSL = """
    uniform shader uBackdrop;
    layout(color) uniform half4 uTopTint;
    layout(color) uniform half4 uBottomTint;
    layout(color) uniform half4 uSheenTop;
    uniform float2 uResolution;
    uniform float2 uBackdropOffset;
    uniform float2 uBackdropScale;
    uniform float uDitherScale;

    float4 toPremul(half4 c) {
        return float4(float3(c.rgb) * float(c.a), float(c.a));
    }

    half4 main(float2 fragCoord) {
        float2 sampleCoord = (fragCoord + uBackdropOffset) * uBackdropScale;
        float4 backdrop = float4(uBackdrop.eval(sampleCoord));

        float v = clamp(fragCoord.y / max(uResolution.y, 1.0), 0.0, 1.0);
        float4 tintPremul = mix(toPremul(uTopTint), toPremul(uBottomTint), v);

        float sheenT = clamp(1.0 - (v / 0.38), 0.0, 1.0);
        sheenT = sheenT * sheenT * (3.0 - 2.0 * sheenT);
        float4 sheenPremul = toPremul(uSheenTop) * sheenT;

        float4 glass = sheenPremul + tintPremul * (1.0 - sheenPremul.a);
        float4 outColor = glass + backdrop * (1.0 - glass.a);
        outColor.a = 1.0;

        float ign1 = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715))));
        float ign2 = fract(52.9829189 * fract(dot(fragCoord + float2(17.0, 31.0), float2(0.06711056, 0.00583715))));
        float dither = (ign1 + ign2 - 1.0) * (uDitherScale / 255.0);
        outColor.rgb = clamp(outColor.rgb + dither, 0.0, 1.0);
        return half4(outColor);
    }
"""

internal val FrostedGradientStops = floatArrayOf(0.0f, 0.06f, 0.12f, 0.19f, 0.27f, 0.38f, 1.0f)
private val FrostedSheetBorderStops = floatArrayOf(0.0f, 0.20f, 0.42f)
private val FrostedDefaultBorderStops = floatArrayOf(0.0f, 1.0f)

internal fun buildFrostedFallbackColors(
    topTint: Color,
    bottomTint: Color,
    sheenTop: Color,
): IntArray = IntArray(FrostedGradientStops.size) { index ->
    val t = FrostedGradientStops[index]
    val tint = lerp(topTint, bottomTint, t)
    val sheenWeight = if (t < 0.38f) {
        val u = 1f - (t / 0.38f)
        (u * u) * (3f - (2f * u))
    } else {
        0f
    }
    val sheen = sheenTop.copy(alpha = sheenTop.alpha * sheenWeight)
    sheen.compositeOver(tint).toSrgbArgb()
}

internal fun lerpFrostedGlassPalette(
    start: FrostedGlassPalette,
    stop: FrostedGlassPalette,
    fraction: Float,
): FrostedGlassPalette = FrostedGlassPalette(
    topTint = lerp(start.topTint, stop.topTint, fraction),
    bottomTint = lerp(start.bottomTint, stop.bottomTint, fraction),
    sheenTop = lerp(start.sheenTop, stop.sheenTop, fraction),
    topBorder = lerp(start.topBorder, stop.topBorder, fraction),
    bottomBorder = lerp(start.bottomBorder, stop.bottomBorder, fraction),
)

@Stable
private class LazyFrostedPaletteState(
    initialPalette: FrostedGlassPalette,
) : State<FrostedGlassPalette>, RememberObserver {
    private val currentState = mutableStateOf(initialPalette)
    private var lastTarget: FrostedGlassPalette = initialPalette
    private var animatable: Animatable<Float, *>? = null
    private var activeJob: Job? = null

    override val value: FrostedGlassPalette
        get() = currentState.value

    fun updateTarget(
        target: FrostedGlassPalette,
        spec: AnimationSpec<Float>,
        scope: kotlinx.coroutines.CoroutineScope,
        snapImmediately: Boolean = false,
    ) {
        if ((target == lastTarget) && (currentState.value == target)) return
        lastTarget = target
        activeJob?.cancel()
        if (snapImmediately) {
            currentState.value = target
            return
        }
        val startPalette = currentState.value
        val anim = animatable ?: Animatable(0f).also { animatable = it }
        activeJob = scope.launch {
            anim.snapTo(0f)
            anim.animateTo(targetValue = 1f, animationSpec = spec) {
                currentState.value = lerpFrostedGlassPalette(startPalette, target, value)
            }
        }
    }

    override fun onRemembered() {}

    override fun onForgotten() {
        activeJob?.cancel()
        activeJob = null
    }

    override fun onAbandoned() {
        activeJob?.cancel()
        activeJob = null
    }
}

private class FrostedDrawCache {
    var width: Float = -1f
    var height: Float = -1f
    var palette: FrostedGlassPalette? = null
    var role: FrostedGlassRole? = null
    var drawBorder: Boolean = false
    var borderWidthPx: Float = 0f
    var shape: Shape? = null
    var layoutDirection: LayoutDirection? = null
    var blurredSnapshot: BlurredBackdropSnapshot? = null
    var fillShader: AndroidLinearGradient? = null
    var borderShader: AndroidLinearGradient? = null
    var outline: Outline? = null
    var borderAndroidPath: android.graphics.Path? = null
    var isUniformRoundRect: Boolean = false
    var uniformRectLeft: Float = 0f
    var uniformRectTop: Float = 0f
    var uniformRectRight: Float = 0f
    var uniformRectBottom: Float = 0f
    var uniformRadiusX: Float = 0f
    var uniformRadiusY: Float = 0f

    fun ensureUpdated(
        w: Float,
        h: Float,
        resolvedPalette: FrostedGlassPalette,
        targetRole: FrostedGlassRole,
        shouldDrawBorder: Boolean,
        targetBorderWidthPx: Float,
        targetShape: Shape,
        direction: LayoutDirection,
        density: androidx.compose.ui.unit.Density,
        snapshot: BlurredBackdropSnapshot?,
    ) {
        val sizeChanged = (width != w) || (height != h)
        val paletteChanged = palette != resolvedPalette
        val borderConfigChanged =
            (role != targetRole) ||
                (drawBorder != shouldDrawBorder) ||
                (borderWidthPx != targetBorderWidthPx)
        val geometryChanged =
            sizeChanged ||
                (shape != targetShape) ||
                (layoutDirection != direction) ||
                borderConfigChanged

        if (sizeChanged || paletteChanged || (blurredSnapshot !== snapshot) ||
            ((snapshot == null) && (fillShader == null))
        ) {
            fillShader = if ((snapshot == null) || (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)) {
                AndroidLinearGradient(
                    0f,
                    0f,
                    0f,
                    h,
                    buildFrostedFallbackColors(
                        topTint = resolvedPalette.topTint,
                        bottomTint = resolvedPalette.bottomTint,
                        sheenTop = resolvedPalette.sheenTop,
                    ),
                    FrostedGradientStops,
                    AndroidShader.TileMode.CLAMP,
                )
            } else {
                null
            }
        }

        if (shouldDrawBorder && (sizeChanged || paletteChanged || borderConfigChanged || (borderShader == null))) {
            borderShader = if (targetRole == FrostedGlassRole.Sheet) {
                val topArgb = resolvedPalette.topBorder.toSrgbArgb()
                val midArgb = resolvedPalette.topBorder
                    .copy(alpha = resolvedPalette.topBorder.alpha * 0.25f)
                    .toSrgbArgb()
                val transparentArgb = resolvedPalette.topBorder.copy(alpha = 0f).toSrgbArgb()
                AndroidLinearGradient(
                    0f,
                    0f,
                    0f,
                    h,
                    intArrayOf(topArgb, midArgb, transparentArgb),
                    FrostedSheetBorderStops,
                    AndroidShader.TileMode.CLAMP,
                )
            } else {
                AndroidLinearGradient(
                    0f,
                    0f,
                    0f,
                    h,
                    intArrayOf(
                        resolvedPalette.topBorder.toSrgbArgb(),
                        resolvedPalette.bottomBorder.toSrgbArgb(),
                    ),
                    FrostedDefaultBorderStops,
                    AndroidShader.TileMode.CLAMP,
                )
            }
        } else if (!shouldDrawBorder) {
            borderShader = null
        }

        if (geometryChanged && shouldDrawBorder) {
            val computed = targetShape.createOutline(Size(w, h), direction, density)
            outline = computed
            val effectiveStroke = targetBorderWidthPx.coerceAtMost(minOf(w, h) * 0.5f)
            val halfStroke = effectiveStroke * 0.5f
            isUniformRoundRect = false
            borderAndroidPath = null
            when (computed) {
                is Outline.Rounded -> {
                    val (
                        left,
                        top,
                        right,
                        bottom,
                        topLeftCornerRadius,
                        topRightCornerRadius,
                        bottomRightCornerRadius,
                        bottomLeftCornerRadius,
                    ) = computed.roundRect
                    if ((topLeftCornerRadius.x == topRightCornerRadius.x) &&
                        (topLeftCornerRadius.y == topRightCornerRadius.y) &&
                        (bottomLeftCornerRadius.x == bottomRightCornerRadius.x) &&
                        (bottomLeftCornerRadius.y == bottomRightCornerRadius.y) &&
                        (topLeftCornerRadius.x == bottomLeftCornerRadius.x) &&
                        (topLeftCornerRadius.y == bottomLeftCornerRadius.y)
                    ) {
                        isUniformRoundRect = true
                        uniformRectLeft = left + halfStroke
                        uniformRectTop = top + halfStroke
                        uniformRectRight = right - halfStroke
                        uniformRectBottom = bottom - halfStroke
                        uniformRadiusX = (topLeftCornerRadius.x - halfStroke).coerceAtLeast(0f)
                        uniformRadiusY = (topLeftCornerRadius.y - halfStroke).coerceAtLeast(0f)
                    } else {
                        val radii = floatArrayOf(
                            (topLeftCornerRadius.x - halfStroke).coerceAtLeast(0f),
                            (topLeftCornerRadius.y - halfStroke).coerceAtLeast(0f),
                            (topRightCornerRadius.x - halfStroke).coerceAtLeast(0f),
                            (topRightCornerRadius.y - halfStroke).coerceAtLeast(0f),
                            (bottomRightCornerRadius.x - halfStroke).coerceAtLeast(0f),
                            (bottomRightCornerRadius.y - halfStroke).coerceAtLeast(0f),
                            (bottomLeftCornerRadius.x - halfStroke).coerceAtLeast(0f),
                            (bottomLeftCornerRadius.y - halfStroke).coerceAtLeast(0f),
                        )
                        borderAndroidPath = android.graphics.Path().apply {
                            addRoundRect(
                                left + halfStroke,
                                top + halfStroke,
                                right - halfStroke,
                                bottom - halfStroke,
                                radii,
                                android.graphics.Path.Direction.CW,
                            )
                        }
                    }
                }
                is Outline.Generic -> {
                    borderAndroidPath = computed.path.asAndroidPath()
                }
                is Outline.Rectangle -> Unit
            }
        } else if (!shouldDrawBorder) {
            outline = null
            borderAndroidPath = null
            isUniformRoundRect = false
        }

        width = w
        height = h
        palette = resolvedPalette
        role = targetRole
        drawBorder = shouldDrawBorder
        borderWidthPx = targetBorderWidthPx
        shape = targetShape
        layoutDirection = direction
        blurredSnapshot = snapshot
    }
}

/**
 * Applies a high-precision frosted glass acrylic surface to a card or container: renders a
 * hardware-dithered multi-stop translucent glass gradient, top specular sheen, and catchlight
 * rim clipped to [shape], caching gradient shaders and outline geometry across scroll frames
 * while reserving live backdrop AGSL sampling for floating menus and fallback sheets.
 */
@Composable
fun Modifier.frostedGlassCard(
    shape: Shape,
    emphasized: Boolean = false,
    isDragging: Boolean = false,
    isMenu: Boolean = false,
    customTintColor: Color? = null,
    drawBorder: Boolean = true,
    @Suppress("UNUSED_PARAMETER") blurBackdrop: Boolean = true,
    borderWidth: Dp = 1.dp,
    role: FrostedGlassRole = if (isMenu) FrostedGlassRole.Menu else FrostedGlassRole.Card,
    subtle: Boolean = false,
    enabled: Boolean = true,
    blurredBehind: Boolean = role != FrostedGlassRole.Menu,
    blurredSnapshot: BlurredBackdropSnapshot? = null,
    overlayOriginProvider: (() -> Offset)? = null,
): Modifier {
    val backdropState = LocalAcrylicBackdrop.current
    val backdropPalette = backdropState?.currentPalette
    val isDarkTheme = LocalIsDarkTheme.current
    val inOverlay = LocalInFrostedOverlay.current
    val colorScheme = MaterialTheme.colorScheme
    val isInInspectionMode = LocalInspectionMode.current
    val targetPalette = remember(
        colorScheme,
        isDarkTheme,
        emphasized,
        isDragging,
        backdropPalette,
        isMenu,
        customTintColor,
        role,
        subtle,
        enabled,
        blurredBehind,
        inOverlay,
    ) {
        resolveFrostedGlassPalette(
            colorScheme = colorScheme,
            isDarkTheme = isDarkTheme,
            emphasized = emphasized,
            isDragging = isDragging,
            backdropPalette = backdropPalette,
            isMenu = isMenu,
            customTintColor = customTintColor,
            role = role,
            subtle = subtle,
            enabled = enabled,
            blurredBehind = blurredBehind,
            inOverlay = inOverlay,
        )
    }

    val paletteScope = rememberCoroutineScope()
    val paletteSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val paletteState = remember { LazyFrostedPaletteState(targetPalette) }
    val snapOverlayRef = remember { arrayOfNulls<BlurredBackdropSnapshot?>(1) }
    val prevBlurredBehindRef = remember { booleanArrayOf(blurredBehind) }
    SideEffect {
        val isOverlay = (role == FrostedGlassRole.Menu) ||
            (role == FrostedGlassRole.Sheet) ||
            (role == FrostedGlassRole.Dialog)
        val snapNow = isOverlay && (
            ((blurredSnapshot != null) && (snapOverlayRef[0] == null)) ||
                (blurredBehind && !prevBlurredBehindRef[0])
        )
        snapOverlayRef[0] = blurredSnapshot
        prevBlurredBehindRef[0] = blurredBehind
        paletteState.updateTarget(targetPalette, paletteSpec, paletteScope, snapImmediately = snapNow)
    }

    val blurredShader = remember(blurredSnapshot) {
        blurredSnapshot?.let { (bitmap) ->
            BitmapShader(
                bitmap,
                AndroidShader.TileMode.CLAMP,
                AndroidShader.TileMode.CLAMP,
            )
        }
    }
    val backdropRuntimeShader = remember(blurredSnapshot != null) {
        if ((blurredSnapshot != null) && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)) {
            RuntimeShader(FROSTED_GLASS_BACKDROP_AGSL)
        } else {
            null
        }
    }
    val drawCache = remember { FrostedDrawCache() }
    val glassPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { isDither = true } }
    val borderPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            isDither = true
            style = AndroidPaint.Style.STROKE
        }
    }
    val blurredPaint = remember(blurredSnapshot != null) {
        if (blurredSnapshot != null) {
            AndroidPaint(
                AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG or AndroidPaint.DITHER_FLAG,
            )
        } else {
            null
        }
    }
    val blurMatrix = remember(blurredSnapshot != null) {
        if (blurredSnapshot != null) Matrix() else null
    }
    val ditherScale = when (role) {
        FrostedGlassRole.Menu, FrostedGlassRole.Sheet, FrostedGlassRole.Dialog -> 1.75f
        else -> 1.0f
    }

    return this
        .clip(shape)
        .drawWithCache {
            val borderWidthPx = if (drawBorder) borderWidth.toPx().coerceAtLeast(0f) else 0f
            val shouldDrawBorder = drawBorder && (borderWidthPx > 0f) && (size.width > 0f) && (size.height > 0f)
            onDrawWithContent {
                val w = size.width
                val h = size.height
                if ((w > 0f) && (h > 0f)) {
                    val currentPalette = paletteState.value
                    drawCache.ensureUpdated(
                        w = w,
                        h = h,
                        resolvedPalette = currentPalette,
                        targetRole = role,
                        shouldDrawBorder = shouldDrawBorder,
                        targetBorderWidthPx = borderWidthPx,
                        targetShape = shape,
                        direction = layoutDirection,
                        density = this,
                        snapshot = blurredSnapshot,
                    )

                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        val canUseAgslBackdrop = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
                            !isInInspectionMode &&
                            native.isHardwareAccelerated &&
                            (blurredSnapshot != null) &&
                            (blurredShader != null) &&
                            (backdropRuntimeShader != null)

                        if (canUseAgslBackdrop) {
                            val overlayOrigin = overlayOriginProvider?.invoke() ?: blurredSnapshot.originOnScreen
                            val offsetX = overlayOrigin.x - blurredSnapshot.originOnScreen.x
                            val offsetY = overlayOrigin.y - blurredSnapshot.originOnScreen.y
                            val sampleScaleX = blurredSnapshot.bitmap.width.toFloat() /
                                blurredSnapshot.sourceWidth.coerceAtLeast(1)
                            val sampleScaleY = blurredSnapshot.bitmap.height.toFloat() /
                                blurredSnapshot.sourceHeight.coerceAtLeast(1)
                            backdropRuntimeShader.setInputShader("uBackdrop", blurredShader)
                            backdropRuntimeShader.setFloatUniform("uResolution", w, h)
                            backdropRuntimeShader.setFloatUniform("uBackdropOffset", offsetX, offsetY)
                            backdropRuntimeShader.setFloatUniform("uBackdropScale", sampleScaleX, sampleScaleY)
                            backdropRuntimeShader.setFloatUniform("uDitherScale", ditherScale)
                            backdropRuntimeShader.setColorUniform("uTopTint", currentPalette.topTint.toPlatformColor())
                            backdropRuntimeShader.setColorUniform("uBottomTint", currentPalette.bottomTint.toPlatformColor())
                            backdropRuntimeShader.setColorUniform("uSheenTop", currentPalette.sheenTop.toPlatformColor())
                            glassPaint.shader = backdropRuntimeShader
                        } else {
                            if ((blurredSnapshot != null) && (blurredShader != null) && (blurredPaint != null) && (blurMatrix != null)) {
                                val overlayOrigin = overlayOriginProvider?.invoke() ?: blurredSnapshot.originOnScreen
                                val offsetX = overlayOrigin.x - blurredSnapshot.originOnScreen.x
                                val offsetY = overlayOrigin.y - blurredSnapshot.originOnScreen.y
                                val scaleX = blurredSnapshot.sourceWidth.toFloat() / blurredSnapshot.bitmap.width.coerceAtLeast(1)
                                val scaleY = blurredSnapshot.sourceHeight.toFloat() / blurredSnapshot.bitmap.height.coerceAtLeast(1)
                                blurMatrix.reset()
                                blurMatrix.setScale(scaleX, scaleY)
                                blurMatrix.postTranslate(-offsetX, -offsetY)
                                blurredShader.setLocalMatrix(blurMatrix)
                                blurredPaint.shader = blurredShader
                                native.drawRect(0f, 0f, w, h, blurredPaint)
                            }
                            glassPaint.shader = drawCache.fillShader
                        }
                        native.drawRect(0f, 0f, w, h, glassPaint)
                    }
                }

                drawContent()

                val borderShader = drawCache.borderShader
                if (shouldDrawBorder && (borderShader != null) && (w > 0f) && (h > 0f)) {
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        val effectiveStroke = borderWidthPx.coerceAtMost(minOf(w, h) * 0.5f)
                        val halfStroke = effectiveStroke * 0.5f
                        borderPaint.shader = borderShader
                        when (val outline = drawCache.outline) {
                            is Outline.Rectangle -> {
                                borderPaint.strokeWidth = effectiveStroke
                                native.drawRect(
                                    outline.rect.left + halfStroke,
                                    outline.rect.top + halfStroke,
                                    outline.rect.right - halfStroke,
                                    outline.rect.bottom - halfStroke,
                                    borderPaint,
                                )
                            }
                            is Outline.Rounded -> {
                                borderPaint.strokeWidth = effectiveStroke
                                if (drawCache.isUniformRoundRect) {
                                    native.drawRoundRect(
                                        drawCache.uniformRectLeft,
                                        drawCache.uniformRectTop,
                                        drawCache.uniformRectRight,
                                        drawCache.uniformRectBottom,
                                        drawCache.uniformRadiusX,
                                        drawCache.uniformRadiusY,
                                        borderPaint,
                                    )
                                } else {
                                    drawCache.borderAndroidPath?.let { path ->
                                        native.drawPath(path, borderPaint)
                                    }
                                }
                            }
                            is Outline.Generic -> {
                                borderPaint.strokeWidth = effectiveStroke * 2f
                                drawCache.borderAndroidPath?.let { path ->
                                    native.drawPath(path, borderPaint)
                                }
                            }
                            null -> Unit
                        }
                    }
                }
            }
        }
}

/**
 * Returns the animated specular border [Brush] for frosted glass menus so `DropdownMenu` and
 * `ExposedDropdownMenu` draw a crisp catchlight rim directly on their outer popup `Surface`.
 */
@Composable
fun rememberFrostedMenuBorderBrush(): Brush {
    val backdropPalette = LocalAcrylicBackdrop.current?.currentPalette
    val isDarkTheme = LocalIsDarkTheme.current
    val colorScheme = MaterialTheme.colorScheme
    val (_, _, _, topBorderColor, bottomBorderColor) = remember(colorScheme, isDarkTheme, backdropPalette) {
        resolveFrostedGlassPalette(
            colorScheme = colorScheme,
            isDarkTheme = isDarkTheme,
            backdropPalette = backdropPalette,
            isMenu = true,
        )
    }
    val colorSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val topBorder by rememberLazyAnimatedColor(topBorderColor, colorSpec)
    val bottomBorder by rememberLazyAnimatedColor(bottomBorderColor, colorSpec)
    return remember(topBorder, bottomBorder) {
        Brush.verticalGradient(listOf(topBorder, bottomBorder))
    }
}

/**
 * Applies the translucent frosted glass acrylic background and top sheen inside `DropdownMenu` and
 * `ExposedDropdownMenu` containers clipped to [shape].
 */
@Composable
fun Modifier.frostedGlassMenu(
    shape: Shape,
    blurredSnapshot: BlurredBackdropSnapshot? = null,
    overlayOriginProvider: (() -> Offset)? = null,
): Modifier =
    this.frostedGlassCard(
        shape = shape,
        role = FrostedGlassRole.Menu,
        drawBorder = false,
        blurBackdrop = false,
        blurredBehind = blurredSnapshot != null,
        blurredSnapshot = blurredSnapshot,
        overlayOriginProvider = overlayOriginProvider,
    )

/**
 * Observes whether Android 12+ cross-window GPU blur is currently enabled on this device so
 * dialogs and sheets can smoothly adapt opacity when hardware blur is unavailable.
 */
@Composable
fun rememberCrossWindowBlurEnabled(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val view = LocalView.current
    val windowManager = remember(view) {
        view.context.getSystemService(WindowManager::class.java)
    }
    var enabled by remember(windowManager) {
        mutableStateOf(windowManager?.isCrossWindowBlurEnabled == true)
    }
    DisposableEffect(windowManager) {
        if (windowManager == null) {
            onDispose {}
        } else {
            val listener = Consumer<Boolean> { isEnabled -> enabled = isEnabled }
            windowManager.addCrossWindowBlurEnabledListener(view.context.mainExecutor, listener)
            onDispose {
                windowManager.removeCrossWindowBlurEnabledListener(listener)
            }
        }
    }
    return enabled
}

private tailrec fun findDialogWindow(parent: Any?): Window? = when (parent) {
    is DialogWindowProvider -> parent.window
    is View -> findDialogWindow(parent.parent)
    is ViewParent -> findDialogWindow(parent.parent)
    else -> null
}

/**
 * Applies hardware `FLAG_BLUR_BEHIND` blur on the hosting [DialogWindowProvider] window when called
 * inside a Material 3 dialog or modal bottom sheet, returning `true` while active.
 */
@Composable
fun rememberApplyDialogWindowBlur(
    enabled: Boolean,
    blurRadius: Dp = 48.dp,
): Boolean {
    val crossWindowBlurEnabled = rememberCrossWindowBlurEnabled()
    if (!enabled || !crossWindowBlurEnabled || (Build.VERSION.SDK_INT < Build.VERSION_CODES.S)) {
        return false
    }
    val view = LocalView.current
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.roundToPx() }.coerceAtLeast(0)
    val window = remember(view) {
        findDialogWindow(view)
    }
    // Apply FLAG_BLUR_BEHIND before first draw traversal rather than waiting for post-commit
    // DisposableEffect so sheets and dialogs never appear unblurred on their opening frame.
    remember(window, blurPx) {
        if ((window != null) && (blurPx > 0)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply {
                blurBehindRadius = blurPx
            }
        }
        true
    }
    DisposableEffect(window, blurPx) {
        if ((window == null) || (blurPx <= 0)) {
            onDispose {}
        } else {
            if (((window.attributes.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND) == 0) ||
                (window.attributes.blurBehindRadius != blurPx)
            ) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply {
                    blurBehindRadius = blurPx
                }
            }
            onDispose {
                window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply {
                    blurBehindRadius = 0
                }
            }
        }
    }
    return window != null
}

/**
 * Applies the frosted glass acrylic background, top sheen, and catchlight rim to Material 3
 * dialog containers clipped to [shape], sampling [blurredSnapshot] when provided so underlying UI
 * remains strongly blurred without sharp bleed-through.
 */
@Composable
fun Modifier.frostedGlassDialog(
    shape: Shape,
    blurredBehind: Boolean = true,
    blurredSnapshot: BlurredBackdropSnapshot? = null,
    overlayOriginProvider: (() -> Offset)? = null,
): Modifier =
    this.frostedGlassCard(
        shape = shape,
        role = FrostedGlassRole.Dialog,
        blurBackdrop = false,
        blurredBehind = blurredBehind || (blurredSnapshot != null),
        blurredSnapshot = blurredSnapshot,
        overlayOriginProvider = overlayOriginProvider,
    )

/**
 * Applies the frosted glass acrylic background, top sheen, and top catchlight rim to Material 3
 * modal bottom sheets clipped to [shape].
 */
@Composable
fun Modifier.frostedGlassSheet(
    shape: Shape,
    blurredBehind: Boolean = true,
    blurredSnapshot: BlurredBackdropSnapshot? = null,
    overlayOriginProvider: (() -> Offset)? = null,
): Modifier =
    this.frostedGlassCard(
        shape = shape,
        role = FrostedGlassRole.Sheet,
        blurBackdrop = false,
        blurredBehind = blurredBehind || (blurredSnapshot != null),
        blurredSnapshot = blurredSnapshot,
        overlayOriginProvider = overlayOriginProvider,
    )

/**
 * Applies a frosted glass acrylic pill/circle background and specular border to interactive buttons
 * clipped to [shape].
 */
@Composable
fun Modifier.frostedGlassButton(
    shape: Shape,
    tintColor: Color? = null,
    emphasized: Boolean = false,
    subtle: Boolean = false,
    enabled: Boolean = true,
    borderWidth: Dp = 1.dp,
): Modifier =
    this.frostedGlassCard(
        shape = shape,
        emphasized = emphasized,
        customTintColor = tintColor,
        role = FrostedGlassRole.Button,
        subtle = subtle,
        enabled = enabled,
        borderWidth = borderWidth,
        blurBackdrop = false,
    )

/**
 * Applies a frosted glass acrylic container tint, top specular sheen, and catchlight border
 * to card icon badges clipped to [shape].
 */
@Composable
fun Modifier.frostedGlassIconBadge(
    shape: Shape,
    tintColor: Color? = null,
    borderWidth: Dp = 1.dp,
): Modifier =
    this.frostedGlassCard(
        shape = shape,
        customTintColor = tintColor,
        role = FrostedGlassRole.IconBadge,
        borderWidth = borderWidth,
        blurBackdrop = false,
    )
