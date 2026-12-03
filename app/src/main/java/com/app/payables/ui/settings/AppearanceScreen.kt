@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness3
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.theme.*

enum class AppThemeChoice { Light, Dark, System }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    onBack: () -> Unit = {},
    selectedTheme: AppThemeChoice = AppThemeChoice.System,
    onSelectTheme: (AppThemeChoice) -> Unit = {},
    useDynamicColor: Boolean = true,
    onToggleDynamicColor: (Boolean) -> Unit = {},
    useGradientBackground: Boolean = true,
    onToggleGradientBackground: (Boolean) -> Unit = {},
    selectedGradientPreset: AppGradientPreset = AppGradientPreset.Adaptive,
    onSelectGradientPreset: (AppGradientPreset) -> Unit = {},
) {
    val dims = LocalAppDimensions.current
    val dynamicColorSupported = isDynamicColorSupported()
    val scrollState = rememberScrollState()
    val titleState = rememberCollapsingTitleState()
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "Appearance",
                topBarAlpha = titleState.topBarAlpha,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .padding(horizontal = dims.spacing.md)
                .verticalScroll(scrollState)
        ) {
            AppHeroTitle(
                text = "Appearance",
                state = titleState,
            )

            // Description
            Text(
                text = "Choose how the app looks, including theme mode, background gradient, and Android system colors.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = dims.spacing.section)
            )

            SectionHeader(text = "Theme")

            val useDarkTheme = when (selectedTheme) {
                AppThemeChoice.Light -> false
                AppThemeChoice.Dark -> true
                AppThemeChoice.System -> LocalIsDarkTheme.current
            }
            val iconBackgroundColor = optionBadgeBackgroundColor(MaterialTheme.colorScheme, useDarkTheme)

            ThemeOptionCard(
                title = "Light Mode",
                subtitle = "Use a light appearance",
                icon = { Icon(Icons.Filled.LightMode, null, tint = MaterialTheme.colorScheme.primary) },
                selected = selectedTheme == AppThemeChoice.Light,
                onSelect = { onSelectTheme(AppThemeChoice.Light) },
                iconBackgroundColor = iconBackgroundColor,
                isFirst = true,
                isLast = false
            )
            ThemeOptionCard(
                title = "Dark Mode",
                subtitle = "Use a dark appearance",
                icon = { Icon(Icons.Filled.Brightness3, null, tint = MaterialTheme.colorScheme.tertiary) },
                selected = selectedTheme == AppThemeChoice.Dark,
                onSelect = { onSelectTheme(AppThemeChoice.Dark) },
                iconBackgroundColor = iconBackgroundColor,
                isFirst = false,
                isLast = false
            )
            ThemeOptionCard(
                title = "System",
                subtitle = "Match your device setting",
                icon = { Icon(Icons.Filled.SettingsBrightness, null, tint = MaterialTheme.colorScheme.secondary) },
                selected = selectedTheme == AppThemeChoice.System,
                onSelect = { onSelectTheme(AppThemeChoice.System) },
                iconBackgroundColor = iconBackgroundColor,
                isFirst = false,
                isLast = true
            )

            Spacer(modifier = Modifier.height(dims.spacing.section))

            SectionHeader(text = "Color Palette")

            DynamicColorCard(
                supported = dynamicColorSupported,
                checked = dynamicColorSupported && useDynamicColor,
                iconBackgroundColor = iconBackgroundColor,
                onCheckedChange = { enabled ->
                    if (dynamicColorSupported) {
                        onToggleDynamicColor(enabled)
                    }
                }
            )

            Spacer(modifier = Modifier.height(dims.spacing.section))

            SectionHeader(text = "Background")

            GradientBackgroundCard(
                checked = useGradientBackground,
                selectedPreset = selectedGradientPreset,
                useDarkTheme = useDarkTheme,
                iconBackgroundColor = iconBackgroundColor,
                onCheckedChange = onToggleGradientBackground,
                onSelectPreset = onSelectGradientPreset,
            )

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    AppSectionHeader(text = text)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DynamicColorCard(
    supported: Boolean,
    checked: Boolean,
    iconBackgroundColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    val primarySwatch by animateColorAsState(MaterialTheme.colorScheme.primary, label = "swatchPrimary")
    val secondarySwatch by animateColorAsState(MaterialTheme.colorScheme.secondary, label = "swatchSecondary")
    val tertiarySwatch by animateColorAsState(MaterialTheme.colorScheme.tertiary, label = "swatchTertiary")
    val containerSwatch by animateColorAsState(MaterialTheme.colorScheme.primaryContainer, label = "swatchContainer")

    AppearanceToggleCard(
        title = "System Color Palette",
        subtitle = if (supported) {
            "Use the Material color palette configured in Android settings"
        } else {
            "Requires Android 12 or higher"
        },
        activeLabel = if (checked) "Active: Android Material You" else "Active: Payables Default",
        icon = {
            Icon(
                imageVector = Icons.Filled.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        iconBackgroundColor = iconBackgroundColor,
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = supported,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(primarySwatch, secondarySwatch, tertiarySwatch, containerSwatch).forEach { swatch ->
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(swatch)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            shape = CircleShape
                        )
                )
            }
        }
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
        title = "Gradient Background",
        subtitle = "Show an atmospheric radial gradient behind screens",
        activeLabel = if (checked) "Active: ${selectedPreset.activeLabel}" else "Active: Solid Surface",
        icon = {
            Icon(
                imageVector = Icons.Filled.Gradient,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary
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
                    shape = CircleShape
                )
        )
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
            .selectableGroup()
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
                )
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
    switchTestTag: String? = null,
    expandedContent: (@Composable ColumnScope.() -> Unit)? = null,
    previewContent: @Composable () -> Unit,
) {
    val dims = LocalAppDimensions.current
    val interaction = remember { MutableInteractionSource() }
    val cardAlpha = if (enabled) 1f else 0.5f

    AppGroupedCard(
        onClick = { if (enabled) onCheckedChange(!checked) },
        isFirst = true,
        isLast = true,
        enabled = enabled,
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
        interactionSource = interaction,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dims.spacing.card)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconBadge(backgroundColor = iconBackgroundColor) { icon() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp, end = 12.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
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
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
    isLast: Boolean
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
            useDynamicColor = false
        )
    }
}

@Preview(showBackground = true, heightDp = 1500, name = "Dark - App Default")
@Composable
fun AppearanceScreenDarkDefaultPreview() {
    AppTheme(darkTheme = true, useDynamicColor = false) {
        AppearanceScreen(
            selectedTheme = AppThemeChoice.Dark,
            useDynamicColor = false
        )
    }
}



