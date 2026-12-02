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
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationScreen(
    onBack: () -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val titleState = rememberCollapsingTitleState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    var showTimePicker by remember { mutableStateOf(false) }
    var showPermissionSettingsDialog by remember { mutableStateOf(false) }
    var pendingEnableAfterSettings by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settingsManager = remember { SettingsManager(context) }
    val notificationManager = remember { AppNotificationManager(context) }
    val app = context.applicationContext as? PayablesApplication
    var is24Hour by remember { mutableStateOf(DateFormat.is24HourFormat(context)) }

    fun computeEffectivePushEnabled(
        hasPerm: Boolean,
        systemEnabled: Boolean,
        channelEnabled: Boolean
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
                channelEnabled = isChannelEnabled
            )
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
        settingsManager.setPushNotificationsEnabled(true)
        notificationManager.createNotificationChannel()
        app?.applicationScope?.launch(Dispatchers.IO) {
            app.payableRepository.rescheduleAllAlarms()
        }
    }

    fun disableNotificationsAndCancel() {
        pushEnabled = false
        settingsManager.setPushNotificationsEnabled(false)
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
                        channelEnabled = isChannelEnabled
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
        contract = ActivityResultContracts.RequestPermission()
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
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    android.Manifest.permission.POST_NOTIFICATIONS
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
        AlertDialog(
            onDismissRequest = { showPermissionSettingsDialog = false },
            title = { Text("Enable Notifications in Settings") },
            text = {
                Text(
                    if (!isChannelEnabled && hasPostPermission && areSystemNotificationsEnabled) {
                        "The Payable Reminders notification channel is muted in your device settings. Enable it to receive payment reminders."
                    } else {
                        "Notifications are disabled in system settings. Open app notification settings to allow payment reminders."
                    }
                )
            },
            confirmButton = {
                TextButton(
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
                TextButton(
                    onClick = { showPermissionSettingsDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showTimePicker) {
        val (savedHour, savedMinute) = settingsManager.getNotificationTime()
        val timePickerState = rememberTimePickerState(
            initialHour = savedHour,
            initialMinute = savedMinute,
            is24Hour = is24Hour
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
            timePickerState = timePickerState
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AppCollapsingTopBar(
                title = "Notifications",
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
                text = "Notifications",
                state = titleState,
            )

            // Description
            Text(
                text = "Enable push notifications to receive reminders for all active payables before they're due.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = dims.spacing.section)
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
                    onAction = {
                        pendingEnableAfterSettings = true
                        if (!isChannelEnabled && areSystemNotificationsEnabled) {
                            openNotificationChannelSettings(context)
                        } else {
                            openAppNotificationSettings(context)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(dims.spacing.md))
            } else if (pushEnabled && !canScheduleExactAlarms) {
                SystemNotificationWarningCard(
                    title = "Exact alarms not permitted",
                    message = "Reminders will still be delivered, but battery optimizations may delay exact timing.",
                    actionLabel = "Allow Exact Alarms",
                    onAction = { openExactAlarmSettings(context) }
                )
                Spacer(modifier = Modifier.height(dims.spacing.md))
            }

            SectionHeader("Push notifications")
            NotificationSettingsGroup(
                pushEnabled = pushEnabled,
                showOnLockscreen = showOnLockscreen,
                onTogglePush = ::handlePushToggle,
                onToggleLockscreen = { enabled ->
                    showOnLockscreen = enabled
                    settingsManager.setShowOnLockscreen(enabled)
                }
            )

            // Lockscreen note
            Text(
                text = "Note: Make sure \"Sensitive notifications\" is enabled in your device's lockscreen settings for notifications to appear when locked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = dims.spacing.sm, start = dims.spacing.xs, end = dims.spacing.xs)
            )

            Spacer(modifier = Modifier.height(dims.spacing.section))

            SectionHeader("Alerts")
            AlertTimeCard(
                selectedTime = selectedTime,
                enabled = pushEnabled,
                onClick = { if (pushEnabled) showTimePicker = true }
            )
            ReminderPreferenceCard(
                selectedDays = reminderPreference,
                enabled = pushEnabled,
                onSelect = { days ->
                    reminderPreference = days
                    settingsManager.setReminderPreference(days)

                    app?.applicationScope?.launch(Dispatchers.IO) {
                        app.payableRepository.rescheduleAllAlarms()
                    }
                }
            )

            Spacer(modifier = Modifier.height(bottomInset + dims.spacing.navBarContentBottomMargin))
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
            data = Uri.parse("package:${context.packageName}")
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            openAppDetailsSettings(context)
        }
    }
}

private fun openAppDetailsSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    context.startActivity(intent)
}

@Composable
private fun SystemNotificationWarningCard(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val dims = LocalAppDimensions.current

    AppGroupedStaticCard(
        isFirst = true,
        isLast = true,
        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = WARNING_CONTAINER_ALPHA),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dims.spacing.card)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.width(dims.spacing.sm))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = dims.spacing.xs)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = dims.spacing.xs),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationSettingsGroup(
    pushEnabled: Boolean,
    showOnLockscreen: Boolean,
    onTogglePush: (Boolean) -> Unit,
    onToggleLockscreen: (Boolean) -> Unit
) {
    val dims = LocalAppDimensions.current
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
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
            ) {
                Text(text = "Push Notifications", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = "Payment Reminders will be sent as system notifications.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AppSwitch(
                checked = pushEnabled,
                onCheckedChange = onTogglePush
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
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(
                    Icons.Filled.LockOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
            ) {
                Text(
                    text = "Show on lockscreen",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (pushEnabled) "Display notifications on your lockscreen"
                    else "Enable push notifications first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AppSwitch(
                checked = showOnLockscreen,
                onCheckedChange = { if (pushEnabled) onToggleLockscreen(it) },
                enabled = pushEnabled
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlertTimeCard(
    selectedTime: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val dims = LocalAppDimensions.current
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
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(Icons.Filled.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
            ) {
                Text(text = "Time", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = if (enabled) "Set time for reminders" else "Enable push notifications first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = selectedTime,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = dims.spacing.sm)
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Set time",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderPreferenceCard(
    selectedDays: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit
) {
    val options = mapOf(
        "On due date" to 0,
        "1 day before" to 1,
        "2 days before" to 2,
        "3 days before" to 3,
        "1 week before" to 7
    )
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) expanded = false
    }
    val selectedText = options.entries.find { it.value == selectedDays }?.key ?: "On due date"

    val dims = LocalAppDimensions.current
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
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
            ) {
                Text(text = "Remind me", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    text = if (enabled) "Set when you receive reminders" else "Enable push notifications first",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = dims.spacing.sm)
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Set reminder preference",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    shape = MaterialTheme.shapes.large,
                    containerColor = LocalDashboardTheme.current.menuContainerColor,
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
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    timePickerState: TimePickerState
) {
    androidx.compose.material3.TimePickerDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                text = "Select Time",
                style = MaterialTheme.typography.labelLargeEmphasized,
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
            ) { Text("OK") }
        },
        dismissButton = {
            TextButton(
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
