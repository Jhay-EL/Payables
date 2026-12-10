@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Pattern
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.theme.AppAlertDialog
import com.app.payables.theme.AppCollapsingTopBar
import com.app.payables.theme.AppHeroTitle
import com.app.payables.theme.AppIconBadge
import com.app.payables.theme.AppSectionHeader
import com.app.payables.theme.AppSegmentedListItem
import com.app.payables.theme.AppSwitch
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.AppTheme
import com.app.payables.theme.AppTopBarScaffold
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.theme.appBarScreenBottomPadding
import com.app.payables.theme.rememberPinnedTopBarScrollBehavior
import com.app.payables.theme.rememberTitleFlingBehavior
import com.app.payables.theme.rememberTitleMagnetEffect
import com.app.payables.theme.rememberTitleTransitionState
import com.app.payables.ui.security.SecuritySetupSheet
import com.app.payables.util.AppLockMethod
import com.app.payables.util.AppLockTimeout
import com.app.payables.util.BiometricAuthHelper
import com.app.payables.util.BiometricAvailability
import com.app.payables.util.SettingsManager
import com.app.payables.util.SystemSettingsNavigator
import com.app.payables.util.findFragmentActivity
import kotlinx.coroutines.launch

@Composable
fun SecurityScreen(
    onBack: () -> Unit = {},
    onHideInRecentsChanged: (Boolean) -> Unit = {},
    onSecurityStateChanged: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val isPreview = LocalInspectionMode.current
    val app = if (isPreview) null else context.applicationContext as? PayablesApplication
    val settingsManager = remember(app, context, isPreview) {
        if (isPreview) null else (app?.settingsManager ?: SettingsManager(context))
    }
    val sessionManager = app?.appLockSessionManager
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeMethod by remember {
        mutableStateOf(settingsManager?.getAppLockMethod() ?: AppLockMethod.None)
    }
    var biometricQuickUnlock by remember {
        mutableStateOf(settingsManager?.isBiometricQuickUnlockEnabled() ?: false)
    }
    var lockTimeout by remember {
        mutableStateOf(settingsManager?.getAppLockTimeout() ?: AppLockTimeout.Immediate)
    }
    var hideInRecents by remember {
        mutableStateOf(settingsManager?.isHideInRecentsEnabled() ?: false)
    }

    var setupMethod by remember { mutableStateOf<AppLockMethod?>(null) }
    var showBiometricEnrollDialog by remember { mutableStateOf(false) }

    var primaryBiometricAvailability by remember {
        mutableStateOf(
            if (isPreview) BiometricAvailability.Available
            else BiometricAuthHelper.checkAvailability(context, allowDeviceCredential = true),
        )
    }
    var quickBiometricAvailability by remember {
        mutableStateOf(
            if (isPreview) BiometricAvailability.Available
            else BiometricAuthHelper.checkAvailability(context, allowDeviceCredential = false),
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, isPreview) {
        if (isPreview) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                primaryBiometricAvailability = BiometricAuthHelper.checkAvailability(
                    context = context,
                    allowDeviceCredential = true,
                )
                quickBiometricAvailability = BiometricAuthHelper.checkAvailability(
                    context = context,
                    allowDeviceCredential = false,
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun showMessage(text: String) {
        coroutineScope.launch {
            snackbarHostState.showSnackbar(text)
        }
    }

    fun enablePrimaryBiometrics() {
        if (primaryBiometricAvailability != BiometricAvailability.Available) {
            showBiometricEnrollDialog = true
            return
        }
        val activity = context.findFragmentActivity()
        if (activity == null) {
            showMessage(resources.getString(R.string.security_biometric_unavailable_subtitle))
            return
        }
        BiometricAuthHelper.authenticate(
            activity = activity,
            title = resources.getString(R.string.security_biometric_confirm_enable_title),
            subtitle = resources.getString(R.string.security_biometric_confirm_enable_subtitle),
            negativeButtonText = null,
            allowDeviceCredential = true,
            onSuccess = {
                settingsManager?.clearSecurityLock()
                settingsManager?.setAppLockMethod(AppLockMethod.Biometrics)
                activeMethod = AppLockMethod.Biometrics
                biometricQuickUnlock = false
                sessionManager?.onSecuritySettingUpdated(isLockEnabled = true)
                onSecurityStateChanged()
                showMessage(resources.getString(R.string.security_lock_enabled_snackbar))
            },
            onFallbackOrCancel = { },
            onError = { err ->
                if (err.isNotBlank()) showMessage(err)
            },
        )
    }

    fun toggleBiometricQuickUnlock(enable: Boolean) {
        if (!enable) {
            settingsManager?.setBiometricQuickUnlockEnabled(false)
            biometricQuickUnlock = false
            onSecurityStateChanged()
            return
        }
        if (quickBiometricAvailability != BiometricAvailability.Available) {
            showBiometricEnrollDialog = true
            return
        }
        val activity = context.findFragmentActivity()
        if (activity == null) {
            showMessage(resources.getString(R.string.security_biometric_unavailable_subtitle))
            return
        }
        BiometricAuthHelper.authenticate(
            activity = activity,
            title = resources.getString(R.string.security_biometric_confirm_enable_title),
            subtitle = resources.getString(R.string.security_biometric_quick_confirm_subtitle),
            negativeButtonText = resources.getString(R.string.common_cancel),
            allowDeviceCredential = false,
            onSuccess = {
                settingsManager?.setBiometricQuickUnlockEnabled(true)
                biometricQuickUnlock = true
                onSecurityStateChanged()
            },
            onFallbackOrCancel = { },
            onError = { err ->
                if (err.isNotBlank()) showMessage(err)
            },
        )
    }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.settings_security_title),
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
                text = stringResource(R.string.settings_security_title),
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = stringResource(R.string.security_screen_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.section),
            )

            // App Lock Method
            AppSectionHeader(text = stringResource(R.string.security_section_lock_method))

            SecurityMethodCard(
                title = stringResource(R.string.security_method_off_title),
                subtitle = stringResource(R.string.security_method_off_subtitle),
                icon = Icons.Filled.LockOpen,
                selected = activeMethod == AppLockMethod.None,
                isFirst = true,
                isLast = false,
                onClick = {
                    if (activeMethod != AppLockMethod.None) {
                        settingsManager?.clearSecurityLock()
                        activeMethod = AppLockMethod.None
                        biometricQuickUnlock = false
                        sessionManager?.onSecuritySettingUpdated(isLockEnabled = false)
                        onSecurityStateChanged()
                        showMessage(resources.getString(R.string.security_lock_disabled_snackbar))
                    }
                },
            )

            val biometricSubtitle = when (primaryBiometricAvailability) {
                BiometricAvailability.Available -> stringResource(R.string.security_method_biometrics_subtitle)
                BiometricAvailability.NoneEnrolled -> stringResource(R.string.security_biometric_not_enrolled_subtitle)
                BiometricAvailability.Unavailable -> stringResource(R.string.security_biometric_unavailable_subtitle)
            }
            SecurityMethodCard(
                title = stringResource(R.string.security_method_biometrics_title),
                subtitle = biometricSubtitle,
                icon = Icons.Filled.Fingerprint,
                selected = activeMethod == AppLockMethod.Biometrics,
                isFirst = false,
                isLast = false,
                onClick = {
                    if (activeMethod != AppLockMethod.Biometrics) {
                        enablePrimaryBiometrics()
                    }
                },
            )

            SecurityMethodCard(
                title = stringResource(R.string.security_method_pin_title),
                subtitle = if (activeMethod == AppLockMethod.Pin) {
                    stringResource(R.string.security_method_active_tap_to_change)
                } else {
                    stringResource(R.string.security_method_pin_subtitle)
                },
                icon = Icons.Filled.Pin,
                selected = activeMethod == AppLockMethod.Pin,
                isFirst = false,
                isLast = false,
                onClick = { setupMethod = AppLockMethod.Pin },
            )

            SecurityMethodCard(
                title = stringResource(R.string.security_method_password_title),
                subtitle = if (activeMethod == AppLockMethod.Password) {
                    stringResource(R.string.security_method_active_tap_to_change)
                } else {
                    stringResource(R.string.security_method_password_subtitle)
                },
                icon = Icons.Filled.Password,
                selected = activeMethod == AppLockMethod.Password,
                isFirst = false,
                isLast = false,
                onClick = { setupMethod = AppLockMethod.Password },
            )

            SecurityMethodCard(
                title = stringResource(R.string.security_method_pattern_title),
                subtitle = if (activeMethod == AppLockMethod.Pattern) {
                    stringResource(R.string.security_method_active_tap_to_change)
                } else {
                    stringResource(R.string.security_method_pattern_subtitle)
                },
                icon = Icons.Filled.Pattern,
                selected = activeMethod == AppLockMethod.Pattern,
                isFirst = false,
                isLast = true,
                onClick = { setupMethod = AppLockMethod.Pattern },
            )

            // Biometric Quick-Unlock when a custom credential is active
            AnimatedVisibility(visible = activeMethod.isCustomCredential) {
                Column {
                    Spacer(modifier = Modifier.height(spacing.section))
                    AppSectionHeader(text = stringResource(R.string.security_section_biometric_unlock))

                    val quickSubtitle = when (quickBiometricAvailability) {
                        BiometricAvailability.Available -> stringResource(R.string.security_biometric_quick_subtitle)
                        BiometricAvailability.NoneEnrolled -> stringResource(R.string.security_biometric_not_enrolled_subtitle)
                        BiometricAvailability.Unavailable -> stringResource(R.string.security_biometric_unavailable_subtitle)
                    }
                    val quickAvailable = quickBiometricAvailability == BiometricAvailability.Available

                    AppSegmentedListItem(
                        onClick = { toggleBiometricQuickUnlock(!biometricQuickUnlock) },
                        isFirst = true,
                        isLast = true,
                        leadingContent = {
                            AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                                Icon(
                                    imageVector = Icons.Filled.Fingerprint,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        },
                        trailingContent = {
                            AppSwitch(
                                checked = biometricQuickUnlock && quickAvailable,
                                onCheckedChange = { checked -> toggleBiometricQuickUnlock(checked) },
                            )
                        },
                        supportingContent = {
                            Text(
                                text = quickSubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.security_biometric_quick_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Auto-Lock Timeout
            AnimatedVisibility(visible = activeMethod != AppLockMethod.None) {
                Column {
                    Spacer(modifier = Modifier.height(spacing.section))
                    AppSectionHeader(text = stringResource(R.string.security_section_auto_lock))

                    val timeoutOptions = AppLockTimeout.entries
                    timeoutOptions.forEachIndexed { index, option ->
                        val titleRes = when (option) {
                            AppLockTimeout.Immediate -> R.string.security_timeout_immediate
                            AppLockTimeout.ThirtySeconds -> R.string.security_timeout_30s
                            AppLockTimeout.OneMinute -> R.string.security_timeout_1m
                            AppLockTimeout.FiveMinutes -> R.string.security_timeout_5m
                        }
                        val subtitleRes = when (option) {
                            AppLockTimeout.Immediate -> R.string.security_timeout_immediate_desc
                            AppLockTimeout.ThirtySeconds -> R.string.security_timeout_30s_desc
                            AppLockTimeout.OneMinute -> R.string.security_timeout_1m_desc
                            AppLockTimeout.FiveMinutes -> R.string.security_timeout_5m_desc
                        }
                        val isSelected = lockTimeout == option
                        AppSegmentedListItem(
                            onClick = {
                                lockTimeout = option
                                settingsManager?.setAppLockTimeout(option)
                            },
                            isFirst = index == 0,
                            isLast = index == timeoutOptions.lastIndex,
                            selected = isSelected,
                            leadingContent = {
                                AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                                    Icon(
                                        imageVector = Icons.Filled.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            },
                            trailingContent = {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = stringResource(R.string.common_selected),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                            supportingContent = {
                                Text(
                                    text = stringResource(subtitleRes),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(titleRes),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // Screen Privacy (FLAG_SECURE)
            AppSectionHeader(text = stringResource(R.string.security_section_privacy))
            AppSegmentedListItem(
                onClick = {
                    val updated = !hideInRecents
                    hideInRecents = updated
                    settingsManager?.setHideInRecentsEnabled(updated)
                    onHideInRecentsChanged(updated)
                },
                isFirst = true,
                isLast = true,
                leadingContent = {
                    AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                        Icon(
                            imageVector = Icons.Filled.VisibilityOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                },
                trailingContent = {
                    AppSwitch(
                        checked = hideInRecents,
                        onCheckedChange = { updated ->
                            hideInRecents = updated
                            settingsManager?.setHideInRecentsEnabled(updated)
                            onHideInRecentsChanged(updated)
                        },
                    )
                },
                supportingContent = {
                    Text(
                        text = stringResource(R.string.security_hide_recents_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
            ) {
                Text(
                    text = stringResource(R.string.security_hide_recents_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }

    val pendingSetupMethod = setupMethod
    if (pendingSetupMethod != null) {
        SecuritySetupSheet(
            method = pendingSetupMethod,
            onDismiss = { setupMethod = null },
            onCredentialConfirmed = { rawCredential ->
                settingsManager?.saveSecurityCredential(pendingSetupMethod, rawCredential)
                activeMethod = pendingSetupMethod
                sessionManager?.onSecuritySettingUpdated(isLockEnabled = true)
                onSecurityStateChanged()
                setupMethod = null
                showMessage(resources.getString(R.string.security_lock_enabled_snackbar))
            },
        )
    }

    if (showBiometricEnrollDialog) {
        AppAlertDialog(
            onDismissRequest = { showBiometricEnrollDialog = false },
            title = { Text(stringResource(R.string.security_biometric_enroll_dialog_title)) },
            text = { Text(stringResource(R.string.security_biometric_enroll_dialog_message)) },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        showBiometricEnrollDialog = false
                        SystemSettingsNavigator.openSecuritySettings(context)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.common_open_settings))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { showBiometricEnrollDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun SecurityMethodCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    AppSegmentedListItem(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        selected = selected,
        leadingContent = {
            AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        },
        trailingContent = {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.common_selected),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
        supportingContent = {
            Text(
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

@Preview(showBackground = true, heightDp = 1200)
@Composable
private fun SecurityScreenPreview() {
    AppTheme {
        SecurityScreen()
    }
}
