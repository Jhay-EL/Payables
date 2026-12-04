@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.tooling.preview.Preview
import com.app.payables.theme.*
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import coil.compose.AsyncImage
import android.net.Uri

@Composable
fun CustomColorScreen(
    onBack: () -> Unit = {},
    onPick: (Color) -> Unit = {},
    brandColors: List<Color> = emptyList(),
    initialColor: Color = brandPrimary,
    previewTitle: String = "New Payable",
    previewSubtitle: String = "No description",
    previewAmount: String = "$ 0.00",
    previewBadge: String = "Due Today",
    previewIcon: Uri? = null,
    showPreview: Boolean = true,
) {
    val (spacing) = LocalAppDimensions.current

    // Initialize HSV state from initialColor
    val initialHsv = remember(initialColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(initialColor.toArgb(), hsv)
        hsv
    }
    
    var hue by remember(initialColor) { mutableFloatStateOf(initialHsv[0]) } // 0..360
    var sat by remember(initialColor) { mutableFloatStateOf(initialHsv[1]) }  // 0..1
    var value by remember(initialColor) { mutableFloatStateOf(initialHsv[2]) } // 0..1
    var hex by remember(initialColor) { mutableStateOf(TextFieldValue(colorToHexNoAlpha(initialColor))) }

    val color = remember(hue, sat, value) { Color.hsv(hue, sat, value) }

    // Keep hex field in sync when HSV changes via wheel/slider
    LaunchedEffect(hue, sat, value) {
        val text = colorToHexNoAlpha(Color.hsv(hue, sat, value))
        if (hex.text != text) {
            hex = TextFieldValue(text, selection = TextRange(text.length))
        }
    }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "Custom Color",
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
                actions = {
                    AppTextButton(
                        onClick = onBack,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text("Save")
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .padding(horizontal = spacing.md)
                .verticalScroll(
                    state = scrollState,
                    flingBehavior = titleFlingBehavior,
                ),
        ) {
            AppHeroTitle(
                text = "Custom Color",
                titleTransitionState = titleTransitionState,
            )

            Spacer(Modifier.height(24.dp))

            if (showPreview) {
                Text(
                    text = "Payable Card Preview",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(16.dp))

                // Preview HeaderCard
                HeaderCard(
                    title = previewTitle,
                    amountLabel = previewAmount,
                    subtitle = previewSubtitle,
                    badge = previewBadge,
                    customIcon = previewIcon,
                    backgroundColor = color,
                )
                
                Spacer(Modifier.height(48.dp))
            }

            // Color wheel (Hue/Saturation) + brightness
            HSVWheel(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .aspectRatio(1f)
                    .align(Alignment.CenterHorizontally),
                hue = hue,
                saturation = sat,
            ) { h, s ->
                hue = h
                sat = s
                onPick(Color.hsv(h, s, value))
            }

            Spacer(Modifier.height(32.dp))
            Text("Brightness", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            val brightnessSliderState = rememberSliderState(value = value)
            LaunchedEffect(value) {
                if (brightnessSliderState.value != value) {
                    brightnessSliderState.value = value
                }
            }
            Slider(
                state = brightnessSliderState,
                onValueChange = { newValue ->
                    brightnessSliderState.value = newValue
                    value = newValue
                    onPick(Color.hsv(hue, sat, newValue))
                },
            )

            Spacer(Modifier.height(24.dp))

            // Hex input with live color swatch
            Text("Hex code", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(color, MaterialTheme.shapes.small)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), MaterialTheme.shapes.small),
                )
                OutlinedTextField(
                    value = hex,
                    onValueChange = { new ->
                        hex = new
                        parseHex(new.text)?.let { c ->
                            val hsv = FloatArray(3)
                            android.graphics.Color.colorToHSV(c.toArgb(), hsv)
                            hue = hsv[0]
                            sat = hsv[1]
                            value = hsv[2]
                            onPick(c)
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("#RRGGBB or #AARRGGBB") },
                )
            }

            Spacer(Modifier.height(24.dp))

            // Brand Colors section (if available) - at bottom
            if (brandColors.isNotEmpty()) {
                Text(
                    text = "Brand Colors",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(brandColors) { brandColor ->
                        ColorSwatch(
                            color = brandColor,
                            isSelected = color == brandColor,
                        ) {
                            val hsv = FloatArray(3)
                            android.graphics.Color.colorToHSV(brandColor.toArgb(), hsv)
                            hue = hsv[0]
                            sat = hsv[1]
                            value = hsv[2]
                            onPick(brandColor)
                        }
                    }
                }
                Spacer(Modifier.height(spacing.section))
            }

            // Preset Colors section - at bottom
            Text(
                text = "Preset Colors",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            val presetColors = DefaultColorPickerPresets
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(presetColors) { presetColor ->
                    ColorSwatch(
                        color = presetColor,
                        isSelected = color == presetColor,
                    ) {
                        val hsv = FloatArray(3)
                        android.graphics.Color.colorToHSV(presetColor.toArgb(), hsv)
                        hue = hsv[0]
                        sat = hsv[1]
                        value = hsv[2]
                        onPick(presetColor)
                    }
                }
            }

            Spacer(Modifier.height(spacing.section))

            // Ensure content scrolls cleanly to edge
            Spacer(Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

@Composable
private fun HSVWheel(
    modifier: Modifier,
    hue: Float,
    saturation: Float,
    onChange: (Float, Float) -> Unit,
) {
    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = min(size.width, size.height) / 2f
                    val (h, s) = pointToHS(p, center, radius)
                    onChange(h, s)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = min(size.width, size.height) / 2f
                    val (h, s) = pointToHS(change.position, center, radius)
                    onChange(h, s)
                }
            },
    ) {
        val radius = min(size.width, size.height) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        // Hue sweep
        drawCircle(
            brush = Brush.sweepGradient(
                0f to Color.hsv(0f, 1f, 1f),
                (1f / 6f) to Color.hsv(60f, 1f, 1f),
                (2f / 6f) to Color.hsv(120f, 1f, 1f),
                (3f / 6f) to Color.hsv(180f, 1f, 1f),
                (4f / 6f) to Color.hsv(240f, 1f, 1f),
                (5f / 6f) to Color.hsv(300f, 1f, 1f),
                1f to Color.hsv(360f, 1f, 1f),
            ),
            radius = radius,
            center = center,
        )
        // Desaturate towards center (white overlay)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, Color.Transparent),
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
            blendMode = BlendMode.SrcOver,
        )
        // Thumb
        val thumb = hsToPoint(hue, saturation, center, radius)
        drawCircle(color = Color.White, radius = 25f, center = thumb)
        drawCircle(color = Color.Black, radius = 25f, center = thumb, style = Stroke(width = 2f))
    }
}

private fun pointToHS(p: Offset, center: Offset, radius: Float): Pair<Float, Float> {
    val dx = p.x - center.x
    val dy = p.y - center.y
    val dist = min(hypot(dx, dy), radius)
    val sat = (dist / radius).coerceIn(0f, 1f)
    var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    if (angle < 0) angle += 360f
    return angle to sat
}

private fun hsToPoint(h: Float, s: Float, center: Offset, radius: Float): Offset {
    val rad = Math.toRadians(h.toDouble()).toFloat()
    val r = s * radius
    return Offset(
        x = center.x + (r * kotlin.math.cos(rad)),
        y = center.y + (r * kotlin.math.sin(rad)),
    )
}

private fun colorToHexNoAlpha(color: Color): String {
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    return "#%02X%02X%02X".format(r, g, b)
}

@Composable
private fun ColorSwatch(
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    }
    
    Surface(
        modifier = Modifier
            .size(40.dp)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = color,
        border = BorderStroke(width = if (isSelected) 3.dp else 1.dp, color = borderColor),
    ) {
        // Empty content - just the colored surface
    }
}

private fun parseHex(text: String): Color? {
    val t = text.trim().removePrefix("#")
    return try {
        val v = when (t.length) {
            6 -> 0xFF000000 or t.toLong(16)
            8 -> t.toLong(16)
            else -> return null
        }
        Color(v.toInt())
    } catch (_: Throwable) {
        null
    }
}

@Preview(showBackground = true, heightDp = 1150)
@Composable
private fun CustomColorPreview() {
    AppTheme {
        CustomColorScreen()
    }
}

@Composable
private fun HeaderCard(
    title: String,
    amountLabel: String,
    subtitle: String,
    badge: String,
    customIcon: Uri? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
) {
    // Calculate if the background is bright or dark to determine text color
    val (textColor, secondaryTextColor) = contrastColorsFor(backgroundColor)
    val (spacing, _, iconSizes, cardDimensions) = LocalAppDimensions.current
    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val cardShape = RoundedCornerShape(LocalDashboardTheme.current.groupTopCornerRadius)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (useFrostedGlass) {
                    Modifier.frostedGlassCard(
                        shape = cardShape,
                        customTintColor = backgroundColor,
                    )
                } else {
                    Modifier
                },
            ),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (useFrostedGlass) Color.Transparent else backgroundColor,
        ),
        elevation = if (useFrostedGlass) {
            zeroCardElevation()
        } else {
            CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
        },
    ) {
        Column(modifier = Modifier.padding(spacing.card)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Icon aligned to center of content
                if (customIcon != null) {
                    var imageModel by remember(customIcon) { mutableStateOf<Any?>(customIcon) }
                    // Custom icon - maintains natural aspect ratio, no square constraint
                    AsyncImage(
                        model = imageModel,
                        contentDescription = "Brand Logo",
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        onError = { (_) ->
                            val currentModel = imageModel.toString()
                            if (currentModel.contains("/symbol")) {
                                imageModel = currentModel.replace("/symbol", "/icon")
                            } else if (currentModel.contains("/icon")) {
                                imageModel = currentModel.replace("/icon", "/logo")
                            }
                        },
                        modifier = Modifier
                            .height(iconSizes.heroBadgeContainer)
                            .widthIn(min = 40.dp, max = 120.dp)
                            .wrapContentWidth(),
                    )
                } else {
                    // Default icon with background container
                    AppIconBadge(
                        backgroundColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                        size = iconSizes.heroBadgeContainer,
                    ) {
                        Icon(Icons.Filled.Dashboard, contentDescription = null)
                    }
                }

                // Main content column with title, subtitle, and badge
                Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
                    // Title and subtitle in a column
                    Text(title, style = MaterialTheme.typography.titleLargeEmphasized, color = textColor)

                    Spacer(Modifier.height(4.dp))

                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = secondaryTextColor)

                    Spacer(Modifier.height(12.dp))

                    // Badge row
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Event, contentDescription = null, tint = secondaryTextColor)
                        Spacer(Modifier.width(8.dp))
                        Text(badge, style = MaterialTheme.typography.bodyMedium, color = secondaryTextColor)
                    }
                }

                // Amount label on the right
                Box(
                    modifier = Modifier
                        .background(textColor.copy(alpha = 0.16f), MaterialTheme.shapes.medium)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) { Text(amountLabel, style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(), color = textColor) }
            }
        }
    }
}


