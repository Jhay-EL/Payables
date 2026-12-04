@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.theme.*
import com.app.payables.util.AppNotificationManager
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun NotificationScreen(
    onBack: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    var showTimePicker by remember { mutableStateOf(value = false) }
    var showPermissionSettingsDialog by remember { mutableStateOf(value = false) }
    var pendingEnableAfterSettings by remember { mutableStateOf(value = false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settingsManager = remember { SettingsManager(context) }
    val notificationManager = remember { AppNotificationManager(context) }
    val app = context.applicationContext as? PayablesApplication
    var is24Hour by remember { mutableStateOf(DateFormat.is24HourFormat(context)) }

    fun computeEffectivePushEnabled(
        hasPerm: Boolean,
        systemEnabled: Boolean,
        channelEnabled: Boolean,
    ): Boolean {
        return settingsManager.isPushNotificationsEnabled() && hasPerm && systemEnabled && channelEnabled
    }

    var hasPostPermission by remember { mutableStateOf(notificationManager.hasNotificationPermission()) }
    var areSystemNotificationsEnabled by remember { mutableStateOf(notificationManager.areSystemNotificationsEnabled()) }
    var isChannelEnabled by remember { mutableStateOf(notificationManager.isNotificationChannelEnabled()) }
    var canScheduleExactAlarms by remember { mutableStateOf(notificationManager.canScheduleExactAlarms()) }
    var pushEnabled by remember {
        mutableStateOf(
            computeEffectivePushEnabled(
                hasPerm = hasPostPermission,
                systemEnabled = areSystemNotificationsEnabled,
                channelEnabled = isChannelEnabled,
            ),
        )
    }
    var showOnLockscreen by remember { mutableStateOf(settingsManager.getShowOnLockscreen()) }

    val (initialHour, initialMinute) = settingsManager.getNotificationTime()
    var selectedTime by remember {
        mutableStateOf(formatNotificationTime(initialHour, initialMinute, is24Hour))
    }
    var reminderPreference by remember { mutableIntStateOf(settingsManager.getReminderPreference()) }

    fun enableNotificationsAndReschedule() {
        pushEnabled = true
        settingsManager.setPushNotificationsEnabled(enabled = true)
        notificationManager.createNotificationChannel()
        app?.applicationScope?.launch(Dispatchers.IO) {
            app.payableRepository.rescheduleAllAlarms()
        }
    }

    fun disableNotificationsAndCancel() {
        pushEnabled = false
        settingsManager.setPushNotificationsEnabled(enabled = false)
        app?.applicationScope?.launch(Dispatchers.IO) {
            app.payableRepository.cancelAllAlarms()
        }
    }

    // Refresh OS permission, channel, and exact-alarm status whenever returning from System Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val wasPushEnabled = pushEnabled
                hasPostPermission = notificationManager.hasNotificationPermission()
                areSystemNotificationsEnabled = notificationManager.areSystemNotificationsEnabled()
                isChannelEnabled = notificationManager.isNotificationChannelEnabled()
                canScheduleExactAlarms = notificationManager.canScheduleExactAlarms()
                is24Hour = DateFormat.is24HourFormat(context)

                val systemReady = hasPostPermission && areSystemNotificationsEnabled && isChannelEnabled
                if (systemReady && (pendingEnableAfterSettings || (!wasPushEnabled && settingsManager.isPushNotificationsEnabled()))) {
                    pendingEnableAfterSettings = false
                    enableNotificationsAndReschedule()
                } else {
                    pendingEnableAfterSettings = false
                    pushEnabled = computeEffectivePushEnabled(
                        hasPerm = hasPostPermission,
                        systemEnabled = areSystemNotificationsEnabled,
                        channelEnabled = isChannelEnabled,
                    )
                }

                val (currentHour, currentMinute) = settingsManager.getNotificationTime()
                selectedTime = formatNotificationTime(currentHour, currentMinute, is24Hour)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        hasPostPermission = isGranted
        areSystemNotificationsEnabled = notificationManager.areSystemNotificationsEnabled()
        isChannelEnabled = notificationManager.isNotificationChannelEnabled()

        if (isGranted && areSystemNotificationsEnabled && isChannelEnabled) {
            enableNotificationsAndReschedule()
        } else {
            disableNotificationsAndCancel()
            val activity = context as? Activity
            val permanentlyDenied = !isGranted &&
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) &&
                (activity != null) &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                )
            if (permanentlyDenied || (isGranted && (!areSystemNotificationsEnabled || !isChannelEnabled))) {
                showPermissionSettingsDialog = true
            }
        }
    }

    fun handlePushToggle(enable: Boolean) {
        if (!enable) {
            disableNotificationsAndCancel()
            return
        }

        hasPostPermission = notificationManager.hasNotificationPermission()
        areSystemNotificationsEnabled = notificationManager.areSystemNotificationsEnabled()
        isChannelEnabled = notificationManager.isNotificationChannelEnabled()

        if (!hasPostPermission) {
            notificationManager.requestNotificationPermission(permissionLauncher)
        } else if (!areSystemNotificationsEnabled || !isChannelEnabled) {
            showPermissionSettingsDialog = true
        } else {
            enableNotificationsAndReschedule()
        }
    }

    if (showPermissionSettingsDialog) {
        AppAlertDialog(
            onDismissRequest = { showPermissionSettingsDialog = false },
            title = { Text("Enable Notifications in Settings") },
            text = {
                Text(
                    if (!isChannelEnabled && hasPostPermission && areSystemNotificationsEnabled) {
                        "The Payable Reminders notification channel is muted in your device settings. Enable it to receive payment reminders."
                    } else {
                        "Notifications are disabled in system settings. Open app notification settings to allow payment reminders."
                    },
                )
            },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        showPermissionSettingsDialog = false
                        pendingEnableAfterSettings = true
                        if (!isChannelEnabled && hasPostPermission && areSystemNotificationsEnabled) {
                            openNotificationChannelSettings(context)
                        } else {
                            openAppNotificationSettings(context)
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { showPermissionSettingsDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showTimePicker) {
        val (savedHour, savedMinute) = settingsManager.getNotificationTime()
        val timePickerState = rememberTimePickerState(
            initialHour = savedHour,
            initialMinute = savedMinute,
            is24Hour = is24Hour,
        )
        TimePickerDialog(
            onCancel = { showTimePicker = false },
            onConfirm = {
                val newHour = timePickerState.hour
                val newMinute = timePickerState.minute
                settingsManager.setNotificationTime(newHour, newMinute)
                selectedTime = formatNotificationTime(newHour, newMinute, is24Hour)
                showTimePicker = false

                // Reschedule alarms using applicationScope so immediate back navigation won't cancel work
                app?.applicationScope?.launch(Dispatchers.IO) {
                    app.payableRepository.rescheduleAllAlarms()
                }
            },
            timePickerState = timePickerState,
        )
    }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()
    val frostedDialogsEnabled = rememberFrostedSheetsAndDialogsEnabled()
    val backgroundBlurRadius by animateDpAsState(
        targetValue = if (showTimePicker && frostedDialogsEnabled) 20.dp else 0.dp,
        animationSpec = tween(durationMillis = 180),
        label = "notificationTimePickerBackgroundBlur",
    )

    AppTopBarScaffold(
        modifier = if (backgroundBlurRadius > 0.dp) {
            Modifier.blur(backgroundBlurRadius, BlurredEdgeTreatment.Rectangle)
        } else {
            Modifier
        },
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "Notifications",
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
                text = "Notifications",
                titleTransitionState = titleTransitionState,
            )

            // Description
            Text(
                text = "Enable push notifications to receive reminders for all active payables before they're due.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.section),
            )

            // Surface system-level permission / channel / exact-alarm issues with quick recovery
            if (settingsManager.isPushNotificationsEnabled() && (!areSystemNotificationsEnabled || !isChannelEnabled)) {
                SystemNotificationWarningCard(
                    title = if (!isChannelEnabled && areSystemNotificationsEnabled) {
                        "Reminder channel is muted"
                    } else {
                        "System notifications are disabled"
                    },
                    message = "Android is currently blocking reminders for Payables. Open system settings to re-enable them.",
                    actionLabel = "Open Settings",
                ) {
                    pendingEnableAfterSettings = true
                    if (!isChannelEnabled && areSystemNotificationsEnabled) {
                        openNotificationChannelSettings(context)
                    } else {
                        openAppNotificationSettings(context)
                    }
                }
                Spacer(modifier = Modifier.height(spacing.md))
            } else if (pushEnabled && !canScheduleExactAlarms) {
                SystemNotificationWarningCard(
                    title = "Exact alarms not permitted",
                    message = "Reminders will still be delivered, but battery optimizations may delay exact timing.",
                    actionLabel = "Allow Exact Alarms",
                ) {
                    openExactAlarmSettings(context)
                }
                Spacer(modifier = Modifier.height(spacing.md))
            }

            SectionHeader("Push notifications")
            NotificationSettingsGroup(
                pushEnabled = pushEnabled,
                showOnLockscreen = showOnLockscreen,
                onTogglePush = ::handlePushToggle,
            ) { enabled ->
                showOnLockscreen = enabled
                settingsManager.setShowOnLockscreen(enabled)
            }

            // Lockscreen note
            Text(
                text = "Note: Make sure \"Sensitive notifications\" is enabled in your device's lockscreen settings for notifications to appear when locked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = spacing.sm, start = spacing.xs, end = spacing.xs),
            )

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader("Alerts")
            AlertTimeCard(
                selectedTime = selectedTime,
                enabled = pushEnabled,
            ) { if (pushEnabled) showTimePicker = true }
            ReminderPreferenceCard(
                selectedDays = reminderPreference,
                enabled = pushEnabled,
            ) { days ->
                reminderPreference = days
                settingsManager.setReminderPreference(days)

                app?.applicationScope?.launch(Dispatchers.IO) {
                    app.payableRepository.rescheduleAllAlarms()
                }
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

private fun formatNotificationTime(hour: Int, minute: Int, is24Hour: Boolean): String {
    return if (is24Hour) {
        String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
    } else {
        val amPm = if (hour < 12) "AM" else "PM"
        val displayHour = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        String.format(Locale.US, "%d:%02d %s", displayHour, minute, amPm)
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        openAppDetailsSettings(context)
    }
}

private fun openNotificationChannelSettings(context: Context) {
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        putExtra(Settings.EXTRA_CHANNEL_ID, AppNotificationManager.CHANNEL_ID)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        openAppNotificationSettings(context)
    }
}

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = "package:${context.packageName}".toUri()
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            openAppDetailsSettings(context)
        }
    }
}

internal fun openAppDetailsSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    context.startActivity(intent)
}

@Composable
internal fun SystemNotificationWarningCard(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current

    AppGroupedStaticCard(
        isFirst = true,
        isLast = true,
        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = WARNING_CONTAINER_ALPHA),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(modifier = Modifier.width(spacing.sm))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = spacing.xs),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.xs),
                horizontalArrangement = Arrangement.End,
            ) {
                AppTextButton(
                    onClick = onAction,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(actionLabel)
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
private fun NotificationSettingsGroup(
    pushEnabled: Boolean,
    showOnLockscreen: Boolean,
    onTogglePush: (Boolean) -> Unit,
    onToggleLockscreen: (Boolean) -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val pushInteraction = remember { MutableInteractionSource() }
    val lockscreenInteraction = remember { MutableInteractionSource() }

    // Top card - Push Notifications
    AppGroupedCard(
        onClick = { onTogglePush(!pushEnabled) },
        isFirst = true,
        isLast = false,
        interactionSource = pushInteraction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(text = "Push Notifications", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = "Payment Reminders will be sent as system notifications.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            AppSwitch(
                checked = pushEnabled,
                onCheckedChange = onTogglePush,
            )
        }
    }

    // Bottom card - Show on lockscreen (disabled when push notifications are off)
    val lockscreenCardAlpha = if (pushEnabled) 1f else 0.5f

    AppGroupedCard(
        onClick = { if (pushEnabled) onToggleLockscreen(!showOnLockscreen) },
        isFirst = false,
        isLast = true,
        enabled = pushEnabled,
        modifier = Modifier.graphicsLayer { alpha = lockscreenCardAlpha },
        interactionSource = lockscreenInteraction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(
                    Icons.Filled.LockOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = "Show on lockscreen",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (pushEnabled) "Display notifications on your lockscreen"
                    else "Enable push notifications first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            AppSwitch(
                checked = showOnLockscreen,
                onCheckedChange = { if (pushEnabled) onToggleLockscreen(it) },
                enabled = pushEnabled,
            )
        }
    }
}

@Composable
private fun AlertTimeCard(
    selectedTime: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val interaction = remember { MutableInteractionSource() }
    val cardAlpha = if (enabled) 1f else 0.5f

    AppGroupedCard(
        onClick = onClick,
        isFirst = true,
        isLast = false,
        enabled = enabled,
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(Icons.Filled.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(text = "Time", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = if (enabled) "Set time for reminders" else "Enable push notifications first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = selectedTime,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = spacing.sm),
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Set time",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ReminderPreferenceCard(
    selectedDays: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val options = mapOf(
        "On due date" to 0,
        "1 day before" to 1,
        "2 days before" to 2,
        "3 days before" to 3,
        "1 week before" to 7,
    )
    var expanded by remember { mutableStateOf(value = false) }
    LaunchedEffect(enabled) {
        if (!enabled) expanded = false
    }
    val selectedText = options.entries.find { (_, value) -> value == selectedDays }?.key ?: "On due date"

    val (spacing) = LocalAppDimensions.current
    val interaction = remember { MutableInteractionSource() }
    val cardAlpha = if (enabled) 1f else 0.5f

    AppGroupedCard(
        onClick = { if (enabled) expanded = true },
        isFirst = false,
        isLast = true,
        enabled = enabled,
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(text = "Remind me", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = if (enabled) "Set when you receive reminders" else "Enable push notifications first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = spacing.sm),
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Set reminder preference",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AppDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    shape = MaterialTheme.shapes.large,
                ) {
                    options.forEach { (text, days) ->
                        DropdownMenuItem(
                            text = { Text(text) },
                            trailingIcon = if (days == selectedDays) {
                                { Icon(Icons.Filled.Check, contentDescription = null) }
                            } else {
                                null
                            },
                            onClick = {
                                onSelect(days)
                                expanded = false
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimePickerDialog(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    timePickerState: TimePickerState,
) {
    AppTimePickerDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                text = "Select Time",
                style = MaterialTheme.typography.labelLargeEmphasized,
            )
        },
        confirmButton = {
            AppTextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
            ) { Text("OK") }
        },
        dismissButton = {
            AppTextButton(
                onClick = onCancel,
                shapes = ButtonDefaults.shapes(),
            ) { Text("Cancel") }
        },
    ) {
        TimePicker(state = timePickerState)
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
fun NotificationScreenPreview() {
    AppTheme {
        NotificationScreen()
    }
}
