@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness3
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
    onToggleDynamicColor: (Boolean) -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val titleState = rememberCollapsingTitleState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val dynamicColorSupported = isDynamicColorSupported()

    // Selection is controlled by caller

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AppCollapsingTopBar(
                title = "Appearance",
                topBarAlpha = titleState.topBarAlpha,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
            )
        }
    ) { paddingValues ->
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = dims.spacing.md)
        ) {
            AppHeroTitle(
                text = "Appearance",
                state = titleState,
            )

            // Description
            Text(
                text = "Choose how the app looks, including theme mode and Android system colors.",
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

            Spacer(modifier = Modifier.height(bottomInset + dims.spacing.navBarContentBottomMargin))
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
    val dims = LocalAppDimensions.current
    val interaction = remember { MutableInteractionSource() }
    val cardAlpha = if (supported) 1f else 0.5f

    val primarySwatch by animateColorAsState(MaterialTheme.colorScheme.primary, label = "swatchPrimary")
    val secondarySwatch by animateColorAsState(MaterialTheme.colorScheme.secondary, label = "swatchSecondary")
    val tertiarySwatch by animateColorAsState(MaterialTheme.colorScheme.tertiary, label = "swatchTertiary")
    val containerSwatch by animateColorAsState(MaterialTheme.colorScheme.primaryContainer, label = "swatchContainer")

    AppGroupedCard(
        onClick = { if (supported) onCheckedChange(!checked) },
        isFirst = true,
        isLast = true,
        enabled = supported,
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
                AppIconBadge(backgroundColor = iconBackgroundColor) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp, end = 12.dp)
                ) {
                    Text(
                        text = "System Color Palette",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (supported) {
                            "Use the Material color palette configured in Android settings"
                        } else {
                            "Requires Android 12 or higher"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                AppSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = supported
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (checked) "Active: Android Material You" else "Active: Payables Default",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    shape = CircleShape
                                )
                        )
                    }
                }
            }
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



