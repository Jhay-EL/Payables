@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Brightness3
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.SmartButton
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.R
import com.app.payables.theme.*
import com.app.payables.util.AppIconManager
import com.app.payables.util.AppIconOption

enum class AppThemeChoice { Light, Dark, System }

@Composable
fun AppearanceScreen(
    onBack: () -> Unit = {},
    selectedTheme: AppThemeChoice = AppThemeChoice.System,
    onSelectTheme: (AppThemeChoice) -> Unit = {},
    useDynamicColor: Boolean = true,
    onToggleDynamicColor: (Boolean) -> Unit = {},
    colorPaletteMode: AppColorPaletteMode = if (useDynamicColor) {
        AppColorPaletteMode.System
    } else {
        AppColorPaletteMode.Default
    },
    onSelectColorPaletteMode: (AppColorPaletteMode) -> Unit = { mode ->
        onToggleDynamicColor(mode == AppColorPaletteMode.System)
    },
    customPaletteColor: Color = CustomColorPreset.Cobalt.seedColor,
    onSelectCustomPalettePreset: (CustomColorPreset) -> Unit = {},
    onOpenCustomPaletteColorPicker: () -> Unit = {},
    useGradientBackground: Boolean = false,
    onToggleGradientBackground: (Boolean) -> Unit = {},
    selectedGradientPreset: AppGradientPreset = AppGradientPreset.Adaptive,
    onSelectGradientPreset: (AppGradientPreset) -> Unit = {},
    frostedGlassConfig: FrostedGlassConfig = FrostedGlassConfig(enabled = false),
    onUpdateFrostedGlassConfig: (FrostedGlassConfig) -> Unit = { (_) -> },
) {
    val (spacing) = LocalAppDimensions.current
    val dynamicColorSupported = isDynamicColorSupported()
    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.appear_title),
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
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
                text = stringResource(R.string.appear_title),
                titleTransitionState = titleTransitionState,
            )

            // Description
            Text(
                text = stringResource(R.string.appear_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.section),
            )

            SectionHeader(text = stringResource(R.string.appear_section_theme))

            val useDarkTheme = when (selectedTheme) {
                AppThemeChoice.Light -> false
                AppThemeChoice.Dark -> true
                AppThemeChoice.System -> LocalIsDarkTheme.current
            }
            val iconBackgroundColor = optionBadgeBackgroundColor(MaterialTheme.colorScheme, useDarkTheme)

            ThemeOptionCard(
                title = stringResource(R.string.appear_theme_light_title),
                subtitle = stringResource(R.string.appear_theme_light_subtitle),
                icon = { Icon(Icons.Filled.LightMode, null, tint = MaterialTheme.colorScheme.primary) },
                selected = selectedTheme == AppThemeChoice.Light,
                onSelect = { onSelectTheme(AppThemeChoice.Light) },
                iconBackgroundColor = iconBackgroundColor,
                isFirst = true,
                isLast = false,
            )
            ThemeOptionCard(
                title = stringResource(R.string.appear_theme_dark_title),
                subtitle = stringResource(R.string.appear_theme_dark_subtitle),
                icon = { Icon(Icons.Filled.Brightness3, null, tint = MaterialTheme.colorScheme.tertiary) },
                selected = selectedTheme == AppThemeChoice.Dark,
                onSelect = { onSelectTheme(AppThemeChoice.Dark) },
                iconBackgroundColor = iconBackgroundColor,
                isFirst = false,
                isLast = false,
            )
            ThemeOptionCard(
                title = stringResource(R.string.appear_theme_system_title),
                subtitle = stringResource(R.string.appear_theme_system_subtitle),
                icon = { Icon(Icons.Filled.SettingsBrightness, null, tint = MaterialTheme.colorScheme.secondary) },
                selected = selectedTheme == AppThemeChoice.System,
                onSelect = { onSelectTheme(AppThemeChoice.System) },
                iconBackgroundColor = iconBackgroundColor,
                isFirst = false,
                isLast = true,
            )

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(text = stringResource(R.string.appear_section_background))

            GradientBackgroundCard(
                checked = useGradientBackground,
                selectedPreset = selectedGradientPreset,
                useDarkTheme = useDarkTheme,
                iconBackgroundColor = iconBackgroundColor,
                onCheckedChange = onToggleGradientBackground,
                onSelectPreset = onSelectGradientPreset,
            )

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(text = stringResource(R.string.appear_section_color_palette))

            val effectivePaletteMode = if (
                (colorPaletteMode == AppColorPaletteMode.System) && !dynamicColorSupported
            ) {
                AppColorPaletteMode.Default
            } else {
                colorPaletteMode
            }
            ColorPaletteCard(
                supported = dynamicColorSupported,
                mode = effectivePaletteMode,
                customColor = customPaletteColor,
                iconBackgroundColor = iconBackgroundColor,
                onSelectMode = { mode ->
                    if ((mode == AppColorPaletteMode.System) && !dynamicColorSupported) return@ColorPaletteCard
                    onSelectColorPaletteMode(mode)
                },
                onSelectPreset = onSelectCustomPalettePreset,
                onOpenCustomPicker = onOpenCustomPaletteColorPicker,
            )

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(text = stringResource(R.string.appear_section_frosted_glass))

            FrostedGlassDesignSection(
                config = frostedGlassConfig,
                selectedPreset = selectedGradientPreset,
                useGradientBackground = useGradientBackground,
                useDarkTheme = useDarkTheme,
                iconBackgroundColor = iconBackgroundColor,
                onUpdateConfig = onUpdateFrostedGlassConfig,
            )

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(text = stringResource(R.string.appear_section_app_icon))

            val context = LocalContext.current
            val resources = LocalResources.current
            var selectedAppIcon by remember {
                mutableStateOf(
                    runCatching { AppIconManager.getActiveIcon(context) }.getOrDefault(AppIconOption.Default),
                )
            }
            AppIconPickerCard(
                selectedIcon = selectedAppIcon,
                iconBackgroundColor = iconBackgroundColor,
            ) { option ->
                if (option == selectedAppIcon) return@AppIconPickerCard
                val applied = AppIconManager.applyIcon(context, option)
                if (applied) {
                    selectedAppIcon = option
                    Toast.makeText(
                        context,
                        resources.getString(R.string.appear_app_icon_updated, option.displayName),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.appear_app_icon_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

@Composable
private fun AppIconPickerCard(
    selectedIcon: AppIconOption,
    iconBackgroundColor: Color,
    onSelectIcon: (AppIconOption) -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val colorScheme = MaterialTheme.colorScheme
    val rows = remember { AppIconOption.entries.chunked(4) }

    AppGroupedStaticCard(
        isFirst = true,
        isLast = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconBadge(backgroundColor = iconBackgroundColor) {
                    Icon(
                        imageVector = Icons.Filled.Apps,
                        contentDescription = null,
                        tint = colorScheme.primary,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.appear_launcher_icon_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.appear_active_format, selectedIcon.displayName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        rowItems.forEach { option ->
                            val isSelected = option == selectedIcon
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectIcon(option) }
                                    .padding(vertical = 6.dp, horizontal = 2.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.BottomEnd,
                                    modifier = Modifier.size(60.dp),
                                ) {
                                    Image(
                                        painter = painterResource(id = option.previewRes),
                                        contentDescription = stringResource(R.string.appear_app_icon_cd, option.displayName),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(16.dp))
                                            .border(
                                                width = if (isSelected) 2.5.dp else 1.dp,
                                                color = if (isSelected) {
                                                    colorScheme.primary
                                                } else {
                                                    colorScheme.outlineVariant.copy(alpha = 0.6f)
                                                },
                                                shape = RoundedCornerShape(16.dp),
                                            ),
                                    )
                                    if (isSelected) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(colorScheme.primary)
                                                .border(1.5.dp, colorScheme.surface, CircleShape),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = stringResource(R.string.appear_selected_cd),
                                                tint = colorScheme.onPrimary,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = option.displayName,
                                    style = if (isSelected) {
                                        MaterialTheme.typography.labelSmallEmphasized
                                    } else {
                                        MaterialTheme.typography.labelSmall
                                    },
                                    color = if (isSelected) colorScheme.primary else colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.appear_launcher_refresh_note),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    AppSectionHeader(text = text)
}

@Composable
private fun ColorPaletteCard(
    supported: Boolean,
    mode: AppColorPaletteMode,
    customColor: Color,
    iconBackgroundColor: Color,
    onSelectMode: (AppColorPaletteMode) -> Unit,
    onSelectPreset: (CustomColorPreset) -> Unit,
    onOpenCustomPicker: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val colorScheme = MaterialTheme.colorScheme
    val primarySwatch by animateColorAsState(colorScheme.primary, label = "swatchPrimary")
    val secondarySwatch by animateColorAsState(colorScheme.secondary, label = "swatchSecondary")
    val tertiarySwatch by animateColorAsState(colorScheme.tertiary, label = "swatchTertiary")
    val containerSwatch by animateColorAsState(colorScheme.primaryContainer, label = "swatchContainer")

    val customColorArgb = (customColor.toArgb().toLong() and 0xFFFFFFFFL)
    val matchingPreset = remember(customColorArgb) {
        CustomColorPreset.matchingArgbOrNull(customColorArgb)
    }
    val customHexLabel = remember(customColorArgb) {
        String.format("#%06X", (customColorArgb and 0x00FFFFFFL).toInt())
    }
    val activeLabel = when (mode) {
        AppColorPaletteMode.System -> if (supported) {
            stringResource(R.string.appear_palette_active_material_you)
        } else {
            stringResource(R.string.appear_palette_active_default)
        }
        AppColorPaletteMode.Default -> stringResource(R.string.appear_palette_active_default)
        AppColorPaletteMode.Custom -> stringResource(
            R.string.appear_active_format,
            matchingPreset?.displayName ?: customHexLabel,
        )
    }
    val subtitle = when (mode) {
        AppColorPaletteMode.System -> if (supported) {
            stringResource(R.string.appear_palette_subtitle_system)
        } else {
            stringResource(R.string.appear_palette_subtitle_system_unsupported)
        }
        AppColorPaletteMode.Default -> stringResource(R.string.appear_palette_subtitle_default)
        AppColorPaletteMode.Custom -> stringResource(R.string.appear_palette_subtitle_custom)
    }

    AppGroupedStaticCard(
        isFirst = true,
        isLast = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconBadge(backgroundColor = iconBackgroundColor) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = null,
                        tint = colorScheme.primary,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp, end = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.appear_palette_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            AppConnectedButtonGroup(
                options = AppColorPaletteMode.entries,
                selectedOption = mode,
                onOptionSelected = onSelectMode,
                label = { it.displayName },
                showCheckmarkOnSelected = true,
                optionEnabled = { option -> (option != AppColorPaletteMode.System) || supported },
                modifier = Modifier.testTag("color_palette_mode_group"),
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(primarySwatch, secondarySwatch, tertiarySwatch, containerSwatch).forEach { swatch ->
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = 1.dp,
                                    color = colorScheme.outline.copy(alpha = 0.35f),
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = mode == AppColorPaletteMode.Custom,
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.appear_seed_color_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CustomColorPreset.entries.forEach { preset ->
                            val isSelected = matchingPreset == preset
                            CustomSeedSwatchTile(
                                preset = preset,
                                selected = isSelected,
                                onSelect = { onSelectPreset(preset) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
                            .clickable(onClick = onOpenCustomPicker)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("custom_palette_picker_button"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(customColor)
                                .border(
                                    width = 1.5.dp,
                                    color = colorScheme.outline.copy(alpha = 0.45f),
                                    shape = CircleShape,
                                ),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.appear_custom_color_picker_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.appear_custom_color_picker_subtitle, customHexLabel),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Colorize,
                            contentDescription = stringResource(R.string.appear_custom_color_picker_cd),
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomSeedSwatchTile(
    preset: CustomColorPreset,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(vertical = 4.dp)
            .testTag("custom_seed_preset_${preset.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(preset.seedColor)
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) colorScheme.onSurface else colorScheme.outline.copy(alpha = 0.35f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = contrastColorsFor(preset.seedColor).primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = preset.displayName,
            style = if (selected) {
                MaterialTheme.typography.labelSmallEmphasized
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GradientBackgroundCard(
    checked: Boolean,
    selectedPreset: AppGradientPreset,
    useDarkTheme: Boolean,
    iconBackgroundColor: Color,
    onCheckedChange: (Boolean) -> Unit,
    onSelectPreset: (AppGradientPreset) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val previewPalette = remember(colorScheme, useDarkTheme, selectedPreset) {
        resolveAppGradientPalette(
            colorScheme = colorScheme,
            isDarkTheme = useDarkTheme,
            preset = selectedPreset,
        ).forSwatchPreview(useDarkTheme)
    }

    AppearanceToggleCard(
        title = stringResource(R.string.appear_gradient_title),
        subtitle = stringResource(R.string.appear_gradient_subtitle),
        activeLabel = if (checked) {
            stringResource(R.string.appear_active_format, selectedPreset.activeLabel)
        } else {
            stringResource(R.string.appear_gradient_active_solid)
        },
        icon = {
            Icon(
                imageVector = Icons.Filled.Gradient,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
            )
        },
        iconBackgroundColor = iconBackgroundColor,
        checked = checked,
        onCheckedChange = onCheckedChange,
        switchTestTag = "gradient_background_switch",
        expandedContent = {
            AnimatedVisibility(
                visible = checked,
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            ) {
                GradientPresetGrid(
                    selectedPreset = selectedPreset,
                    useDarkTheme = useDarkTheme,
                    onSelectPreset = onSelectPreset,
                )
            }
        },
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 18.dp)
                .clip(CircleShape)
                .animatedAppGradientBackground(
                    enabled = checked,
                    palette = previewPalette,
                    label = "gradientPreviewIntensity",
                )
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    shape = CircleShape,
                ),
        )
    }
}

private data class FrostedGlassRoleToggle(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val iconTint: Color,
    val checked: Boolean,
    val testTag: String,
    val onToggle: (Boolean) -> Unit,
)

@Composable
private fun FrostedGlassDesignSection(
    config: FrostedGlassConfig,
    selectedPreset: AppGradientPreset,
    useGradientBackground: Boolean,
    useDarkTheme: Boolean,
    iconBackgroundColor: Color,
    onUpdateConfig: (FrostedGlassConfig) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val previewPalette = remember(colorScheme, useDarkTheme, selectedPreset) {
        resolveAppGradientPalette(
            colorScheme = colorScheme,
            isDarkTheme = useDarkTheme,
            preset = selectedPreset,
        ).forSwatchPreview(useDarkTheme)
    }
    val (topTint, bottomTint, _, topBorder, bottomBorder) = remember(colorScheme, useDarkTheme, previewPalette, useGradientBackground) {
        resolveFrostedGlassPalette(
            colorScheme = colorScheme,
            isDarkTheme = useDarkTheme,
            backdropPalette = if (useGradientBackground) previewPalette else null,
        )
    }

    val activeLabel = when {
        !config.enabled -> stringResource(R.string.appear_frosted_active_solid)
        config.enabledRoleCount == 5 -> stringResource(R.string.appear_frosted_active_all)
        else -> stringResource(R.string.appear_frosted_active_partial, config.enabledRoleCount, 5)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        AppearanceToggleCard(
            title = stringResource(R.string.appear_section_frosted_glass),
            subtitle = stringResource(R.string.appear_frosted_subtitle),
            activeLabel = activeLabel,
            icon = {
                Icon(
                    imageVector = Icons.Filled.BlurOn,
                    contentDescription = null,
                    tint = colorScheme.secondary,
                )
            },
            iconBackgroundColor = iconBackgroundColor,
            checked = config.enabled,
            onCheckedChange = { enabled ->
                val next = if (enabled && (config.enabledRoleCount == 0)) {
                    FrostedGlassConfig(enabled = true)
                } else {
                    config.copy(enabled = enabled)
                }
                onUpdateConfig(next)
            },
            isFirst = true,
            isLast = !config.enabled,
            switchTestTag = "frosted_glass_design_switch",
        ) {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 18.dp)
                    .clip(CircleShape)
                    .then(
                        if (config.enabled) {
                            Modifier
                                .animatedAppGradientBackground(
                                    enabled = useGradientBackground,
                                    palette = previewPalette,
                                    label = "frostedGlassPreviewBackdrop",
                                )
                                .background(
                                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                        listOf(topTint, bottomTint),
                                    ),
                                )
                                .border(
                                    width = 1.dp,
                                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                        listOf(topBorder, bottomBorder),
                                    ),
                                    shape = CircleShape,
                                )
                        } else {
                            Modifier
                                .background(colorScheme.surfaceContainer)
                                .border(
                                    width = 1.dp,
                                    color = colorScheme.outline.copy(alpha = 0.35f),
                                    shape = CircleShape,
                                )
                        },
                    ),
            )
        }

        AnimatedVisibility(
            visible = config.enabled,
            enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
        ) {
            val roleItems = listOf(
                FrostedGlassRoleToggle(
                    title = stringResource(R.string.appear_frosted_role_cards_title),
                    subtitle = stringResource(R.string.appear_frosted_role_cards_subtitle),
                    icon = Icons.Filled.ViewAgenda,
                    iconTint = colorScheme.primary,
                    checked = config.cards,
                    testTag = "frosted_glass_cards_switch",
                ) { onUpdateConfig(config.copy(cards = it)) },
                FrostedGlassRoleToggle(
                    title = stringResource(R.string.appear_frosted_role_card_icons_title),
                    subtitle = stringResource(R.string.appear_frosted_role_card_icons_subtitle),
                    icon = Icons.Filled.Category,
                    iconTint = colorScheme.tertiary,
                    checked = config.cardIcons,
                    testTag = "frosted_glass_card_icons_switch",
                ) { onUpdateConfig(config.copy(cardIcons = it)) },
                FrostedGlassRoleToggle(
                    title = stringResource(R.string.appear_frosted_role_buttons_title),
                    subtitle = stringResource(R.string.appear_frosted_role_buttons_subtitle),
                    icon = Icons.Filled.SmartButton,
                    iconTint = colorScheme.secondary,
                    checked = config.buttons,
                    testTag = "frosted_glass_buttons_switch",
                ) { onUpdateConfig(config.copy(buttons = it)) },
                FrostedGlassRoleToggle(
                    title = stringResource(R.string.appear_frosted_role_menus_title),
                    subtitle = stringResource(R.string.appear_frosted_role_menus_subtitle),
                    icon = Icons.Filled.MoreVert,
                    iconTint = colorScheme.tertiary,
                    checked = config.menus,
                    testTag = "frosted_glass_menus_switch",
                ) { onUpdateConfig(config.copy(menus = it)) },
                FrostedGlassRoleToggle(
                    title = stringResource(R.string.appear_frosted_role_sheets_title),
                    subtitle = stringResource(R.string.appear_frosted_role_sheets_subtitle),
                    icon = Icons.Filled.Layers,
                    iconTint = colorScheme.primary,
                    checked = config.sheetsAndDialogs,
                    testTag = "frosted_glass_sheets_switch",
                ) { onUpdateConfig(config.copy(sheetsAndDialogs = it)) },
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                roleItems.forEachIndexed { index, item ->
                    val isLastItem = index == roleItems.lastIndex
                    AppSegmentedListItem(
                        onClick = { item.onToggle(!item.checked) },
                        isFirst = false,
                        isLast = isLastItem,
                        leadingContent = {
                            AppIconBadge(backgroundColor = iconBackgroundColor) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = item.iconTint,
                                )
                            }
                        },
                        supportingContent = {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        trailingContent = {
                            AppSwitch(
                                checked = item.checked,
                                onCheckedChange = item.onToggle,
                                modifier = Modifier.testTag(item.testTag),
                            )
                        },
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GradientPresetGrid(
    selectedPreset: AppGradientPreset,
    useDarkTheme: Boolean,
    onSelectPreset: (AppGradientPreset) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val presetRows = remember { AppGradientPreset.entries.chunked(3) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
        Spacer(modifier = Modifier.height(14.dp))

        presetRows.forEachIndexed { rowIndex, rowPresets ->
            if (rowIndex > 0) {
                Spacer(modifier = Modifier.height(10.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowPresets.forEach { preset ->
                    val swatchPalette = remember(colorScheme, useDarkTheme, preset) {
                        resolveAppGradientPalette(
                            colorScheme = colorScheme,
                            isDarkTheme = useDarkTheme,
                            preset = preset,
                        ).forSwatchPreview(useDarkTheme)
                    }
                    GradientPresetSwatchTile(
                        preset = preset,
                        palette = swatchPalette,
                        selected = preset == selectedPreset,
                        onSelect = { onSelectPreset(preset) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun GradientPresetSwatchTile(
    preset: AppGradientPreset,
    palette: AppGradientPalette,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val swatchShape = RoundedCornerShape(14.dp)
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "presetBorder_${preset.storageKey}",
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(vertical = 2.dp)
            .testTag("gradient_preset_${preset.storageKey.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(swatchShape)
                .appGradientBackground(palette)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = borderColor,
                    shape = swatchShape,
                ),
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = preset.displayName,
            style = if (selected) {
                MaterialTheme.typography.labelMediumEmphasized
            } else {
                MaterialTheme.typography.labelMedium
            },
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AppearanceToggleCard(
    title: String,
    subtitle: String,
    activeLabel: String,
    icon: @Composable () -> Unit,
    iconBackgroundColor: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    isFirst: Boolean = true,
    isLast: Boolean = true,
    switchTestTag: String? = null,
    expandedContent: (@Composable ColumnScope.() -> Unit)? = null,
    previewContent: @Composable () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val interaction = remember { MutableInteractionSource() }
    val cardAlpha = if (enabled) 1f else 0.5f

    AppGroupedCard(
        onClick = { if (enabled) onCheckedChange(!checked) },
        isFirst = isFirst,
        isLast = isLast,
        enabled = enabled,
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
        interactionSource = interaction,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconBadge(backgroundColor = iconBackgroundColor) { icon() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp, end = 12.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                AppSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                    modifier = if (switchTestTag != null) {
                        Modifier.testTag(switchTestTag)
                    } else {
                        Modifier
                    },
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                previewContent()
            }

            expandedContent?.invoke(this)
        }
    }
}

@Composable
private fun ThemeOptionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    selected: Boolean,
    onSelect: () -> Unit,
    iconBackgroundColor: Color,
    isFirst: Boolean,
    isLast: Boolean,
) {
    AppSegmentedListItem(
        selected = selected,
        onClick = onSelect,
        isFirst = isFirst,
        isLast = isLast,
        leadingContent = {
            AppIconBadge(backgroundColor = iconBackgroundColor) { icon() }
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        trailingContent = {
            RadioButton(selected = selected, onClick = null)
        },
    ) {
        Text(
            text = title,
            style = if (selected) {
                MaterialTheme.typography.titleMediumEmphasized
            } else {
                MaterialTheme.typography.titleMedium
            },
        )
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
fun AppearanceScreenPreview() {
    AppTheme {
        AppearanceScreen()
    }
}

@Preview(showBackground = true, heightDp = 1500, name = "Light - App Default")
@Composable
fun AppearanceScreenLightDefaultPreview() {
    AppTheme(darkTheme = false, useDynamicColor = false) {
        AppearanceScreen(
            selectedTheme = AppThemeChoice.Light,
            useDynamicColor = false,
        )
    }
}

@Preview(showBackground = true, heightDp = 1500, name = "Dark - App Default")
@Composable
fun AppearanceScreenDarkDefaultPreview() {
    AppTheme(darkTheme = true, useDynamicColor = false) {
        AppearanceScreen(
            selectedTheme = AppThemeChoice.Dark,
            useDynamicColor = false,
        )
    }
}



