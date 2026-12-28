@file:Suppress("AssignedValueIsNeverRead", "unused")

package com.app.payables.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.theme.*
import com.app.payables.util.AppLanguageManager
import com.app.payables.util.AppLockMethod
import com.app.payables.util.BrandLogoProvider
import com.app.payables.util.SettingsManager

@Composable
fun SettingsScreen(
    onBack: () -> Unit = {},
    selectedItemKey: String? = null,
    securityRefreshNonce: Int = 0,
    onOpenNotifications: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenSecurity: () -> Unit = {},
    onOpenCurrency: () -> Unit = {},
    onOpenLanguage: () -> Unit = {},
    onOpenWidget: () -> Unit = {},
    onOpenAiEngine: () -> Unit = {},
    onOpenEmailScanner: () -> Unit = {},
    onOpenAgentApi: () -> Unit = {},
    onOpenBrandLogos: () -> Unit = {},
    onOpenAppApi: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenRestore: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val currentLanguageLabel = AppLanguageManager.getDisplayLabelForCurrentSelection(context)
    var brandLogoRefreshNonce by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                brandLogoRefreshNonce++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val brandLogoProvider = remember(context, isPreview, selectedItemKey, brandLogoRefreshNonce) {
        if (isPreview) {
            BrandLogoProvider.THE_SVG
        } else {
            val sm = (context.applicationContext as? PayablesApplication)?.settingsManager
                ?: SettingsManager(context)
            sm.getBrandLogoProvider()
        }
    }
    val brandLogosSubtitle = when (brandLogoProvider) {
        BrandLogoProvider.THE_SVG -> stringResource(R.string.settings_brand_logos_subtitle_thesvg)
        BrandLogoProvider.BRANDFETCH -> stringResource(R.string.settings_brand_logos_subtitle_brandfetch)
    }
    val securitySubtitle = remember(context, isPreview, securityRefreshNonce) {
        if (isPreview) {
            null
        } else {
            val sm = (context.applicationContext as? PayablesApplication)?.settingsManager
                ?: SettingsManager(context)
            val method = sm.getAppLockMethod()
            val quickBiometrics = method.isCustomCredential && sm.isBiometricQuickUnlockEnabled()
            Triple(method, quickBiometrics, Unit)
        }
    }
    val resolvedSecuritySubtitle = when (securitySubtitle?.first) {
        null, AppLockMethod.None -> stringResource(R.string.settings_security_subtitle)
        AppLockMethod.Biometrics -> stringResource(R.string.settings_security_subtitle_biometrics)
        AppLockMethod.Pin -> if (securitySubtitle.second) {
            stringResource(R.string.settings_security_subtitle_pin_biometrics)
        } else {
            stringResource(R.string.settings_security_subtitle_pin)
        }
        AppLockMethod.Password -> if (securitySubtitle.second) {
            stringResource(R.string.settings_security_subtitle_password_biometrics)
        } else {
            stringResource(R.string.settings_security_subtitle_password)
        }
        AppLockMethod.Pattern -> if (securitySubtitle.second) {
            stringResource(R.string.settings_security_subtitle_pattern_biometrics)
        } else {
            stringResource(R.string.settings_security_subtitle_pattern)
        }
    }
    val listState = rememberLazyListState()
    val titleTransitionState = rememberTitleTransitionState(lazyListState = listState)
    rememberTitleMagnetEffect(lazyListState = listState)
    val titleFlingBehavior = rememberTitleFlingBehavior(lazyListState = listState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.settings_title),
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        val contentPadding = PaddingValues(
            start = spacing.md,
            end = spacing.md,
            top = spacing.default,
            bottom = appBarScreenBottomPadding(),
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            contentPadding = contentPadding,
            state = listState,
            flingBehavior = titleFlingBehavior,
        ) {
            // General section
            item {
                AppHeroTitle(
                    text = stringResource(R.string.settings_title),
                    titleTransitionState = titleTransitionState,
                )

                SectionHeader(text = stringResource(R.string.settings_section_general))
                SettingsItemStack {
                    SettingsCard(
                        title = stringResource(R.string.settings_notifications_title),
                        subtitle = stringResource(R.string.settings_notifications_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Notifications) },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        selected = selectedItemKey == "Notifications",
                        onClick = onOpenNotifications,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_appearance_title),
                        subtitle = stringResource(R.string.settings_appearance_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Palette) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "Appearance",
                        onClick = onOpenAppearance,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_security_title),
                        subtitle = resolvedSecuritySubtitle,
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Lock) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "Security",
                        onClick = onOpenSecurity,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_currency_title),
                        subtitle = stringResource(R.string.settings_currency_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.AttachMoney) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "Currency",
                        onClick = onOpenCurrency,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_language_title),
                        subtitle = currentLanguageLabel,
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Language) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "Language",
                        onClick = onOpenLanguage,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_widget_title),
                        subtitle = stringResource(R.string.settings_widget_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.GridView) },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        selected = selectedItemKey == "Widget",
                        onClick = onOpenWidget,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(spacing.section)) }

            // Data Management section
            item {
                SectionHeader(text = stringResource(R.string.settings_section_data_management))
                SettingsItemStack {
                    SettingsCard(
                        title = stringResource(R.string.settings_backup_title),
                        subtitle = stringResource(R.string.settings_backup_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.CloudUpload) },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        selected = selectedItemKey == "Backup",
                        onClick = onOpenBackup,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_restore_title),
                        subtitle = stringResource(R.string.settings_restore_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Restore) },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        selected = selectedItemKey == "Restore",
                        onClick = onOpenRestore,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(spacing.section)) }

            // AI & Integrations section
            item {
                SectionHeader(text = stringResource(R.string.settings_section_ai_integrations))
                SettingsItemStack {
                    SettingsCard(
                        title = stringResource(R.string.settings_ai_engine_title),
                        subtitle = stringResource(R.string.settings_ai_engine_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Memory) },
                        trailing = {},
                        isFirst = true,
                        isLast = false,
                        selected = selectedItemKey == "AiEngine",
                        onClick = onOpenAiEngine,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_email_scanner_title),
                        subtitle = stringResource(R.string.settings_email_scanner_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.AutoAwesome) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "EmailScanner",
                        onClick = onOpenEmailScanner,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_agent_api_title),
                        subtitle = stringResource(R.string.settings_agent_api_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Api) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "AgentApi",
                        onClick = onOpenAgentApi,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_brand_logos_title),
                        subtitle = brandLogosSubtitle,
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Apps) },
                        trailing = {},
                        isFirst = false,
                        isLast = false,
                        selected = selectedItemKey == "BrandLogos",
                        onClick = onOpenBrandLogos,
                    )
                    SettingsCard(
                        title = stringResource(R.string.settings_app_api_title),
                        subtitle = stringResource(R.string.settings_app_api_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.VpnKey) },
                        trailing = {},
                        isFirst = false,
                        isLast = true,
                        selected = selectedItemKey == "AppApi",
                        onClick = onOpenAppApi,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(spacing.section)) }

            // Support & Info
            item {
                SectionHeader(text = stringResource(R.string.settings_section_support_info))
                SettingsItemStack {
                    SettingsCard(
                        title = stringResource(R.string.settings_about_title),
                        subtitle = stringResource(R.string.settings_about_subtitle),
                        leading = { SettingsLeadingBadge(icon = Icons.Filled.Info) },
                        trailing = {},
                        isFirst = true,
                        isLast = true,
                        selected = selectedItemKey == "About",
                        onClick = onOpenAbout,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    AppSectionHeader(text = text)
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    AppSegmentedListItem(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        selected = selected,
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = {
            AppHoldMarqueeText(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SettingsLeadingBadge(
    icon: ImageVector,
) {
    AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun SettingsItemStack(content: @Composable ColumnScope.() -> Unit) {
    Column { content() }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
fun SettingsScreenPreview() {
    AppTheme {
        SettingsScreen()
    }
}
