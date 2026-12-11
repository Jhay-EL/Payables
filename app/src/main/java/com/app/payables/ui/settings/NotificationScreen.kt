@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.NanoAvailability
import com.app.payables.theme.*
import com.app.payables.util.AppNotificationManager
import com.app.payables.util.CalendarSyncManager
import com.app.payables.util.CalendarSyncResult
import com.app.payables.util.SettingsManager
import com.app.payables.util.SystemSettingsNavigator
import com.app.payables.util.suppressNextAppLock
import com.app.payables.work.AiSummaryNotificationWorker
import com.app.payables.work.PriceIncreaseScanWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class ActiveTimePickerTarget {
    AdvanceReminder,
    DueDate,
}

@Composable
fun NotificationScreen(
    onBack: () -> Unit = {},
    onOpenAiEngine: (() -> Unit)? = null,
) {
    val (spacing) = LocalAppDimensions.current
    var activeTimePicker by remember { mutableStateOf<ActiveTimePickerTarget?>(value = null) }
    var showPermissionSettingsDialog by remember { mutableStateOf(value = false) }
    var pendingEnableAfterSettings by remember { mutableStateOf(value = false) }

    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settingsManager = remember { SettingsManager(context) }
    val notificationManager = remember { AppNotificationManager(context) }
    val app = context.applicationContext as? PayablesApplication
    val coroutineScope = rememberCoroutineScope()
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
    var notificationSoundMode by remember { mutableStateOf(settingsManager.getNotificationSoundMode()) }
    var notificationSoundName by remember { mutableStateOf(settingsManager.getNotificationSoundDisplayName()) }

    fun applyNotificationSoundSelection(previewUri: Uri?) {
        notificationSoundMode = settingsManager.getNotificationSoundMode()
        notificationSoundName = settingsManager.getNotificationSoundDisplayName()
        notificationManager.createNotificationChannel()
        isChannelEnabled = notificationManager.isNotificationChannelEnabled()
        notificationManager.playNotificationSoundPreview(previewUri)
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (pickedUri == null) {
                settingsManager.setNotificationSoundMode(SettingsManager.NOTIFICATION_SOUND_SILENT)
                applyNotificationSoundSelection(previewUri = null)
            } else {
                val resolvedTitle = runCatching {
                    RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context)
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: resources.getString(R.string.notif_set_custom_tone)
                settingsManager.setCustomNotificationSound(pickedUri.toString(), resolvedTitle)
                applyNotificationSoundSelection(previewUri = pickedUri)
            }
        }
    }

    val audioFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val imported = withContext(Dispatchers.IO) {
                    notificationManager.importCustomNotificationSound(uri)
                }
                if (imported != null) {
                    val (savedUri, title) = imported
                    settingsManager.setCustomNotificationSound(savedUri, title)
                    applyNotificationSoundSelection(previewUri = savedUri.toUri())
                }
            }
        }
    }

    fun launchSystemRingtonePicker() {
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, resources.getString(R.string.notif_set_choose_sound_picker_title))
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, notificationManager.resolveActiveNotificationSoundUri())
        }
        context.suppressNextAppLock()
        runCatching { ringtonePickerLauncher.launch(intent) }
    }

    var advanceReminderEnabled by remember { mutableStateOf(settingsManager.isAdvanceReminderEnabled()) }
    var advanceReminderDays by remember { mutableIntStateOf(settingsManager.getAdvanceReminderDays()) }
    val (initialAdvHour, initialAdvMinute) = settingsManager.getAdvanceReminderTime()
    var advanceSelectedTime by remember {
        mutableStateOf(formatNotificationTime(initialAdvHour, initialAdvMinute, is24Hour))
    }

    var dueDateNotificationEnabled by remember { mutableStateOf(settingsManager.isDueDateNotificationEnabled()) }
    val (initialDueHour, initialDueMinute) = settingsManager.getNotificationTime()
    var dueSelectedTime by remember {
        mutableStateOf(formatNotificationTime(initialDueHour, initialDueMinute, is24Hour))
    }
    var dueNotificationStyle by remember { mutableStateOf(settingsManager.getDueNotificationStyle()) }
    var dueShowAmount by remember { mutableStateOf(settingsManager.isDueNotificationShowAmount()) }
    var dueQuickActions by remember { mutableStateOf(settingsManager.isDueNotificationQuickActions()) }
    var weeklySummaryEnabled by remember { mutableStateOf(settingsManager.isAiWeeklySummaryEnabled()) }
    var monthlySummaryEnabled by remember { mutableStateOf(settingsManager.isAiMonthlySummaryEnabled()) }
    var priceIncreaseAlertsEnabled by remember { mutableStateOf(settingsManager.isPriceIncreaseNotificationsEnabled()) }
    var isOnDeviceAi by remember { mutableStateOf(settingsManager.isOnDeviceAiEnabled()) }
    var isLocalModelAi by remember { mutableStateOf(settingsManager.isLocalModelAiEnabled()) }
    var hasCloudApiKey by remember { mutableStateOf(settingsManager.hasGeminiApiKey()) }
    var localModelAvailable by remember { mutableStateOf(settingsManager.hasReadyLocalAiModel()) }
    var nanoAvailable by remember { mutableStateOf(value = false) }

    val isAiEnabled = when {
        isLocalModelAi -> localModelAvailable
        isOnDeviceAi -> nanoAvailable
        else -> hasCloudApiKey
    }

    fun rescheduleInBackground() {
        app?.applicationScope?.launch(Dispatchers.IO) {
            app.payableRepository.rescheduleAllAlarms()
        }
    }

    LaunchedEffect(isOnDeviceAi, app) {
        if (isOnDeviceAi) {
            nanoAvailable = app?.geminiNanoSubscriptionService?.checkAvailability() is NanoAvailability.Available
        }
    }

    fun enableNotificationsAndReschedule() {
        pushEnabled = true
        settingsManager.setPushNotificationsEnabled(enabled = true)
        notificationManager.createNotificationChannel()
        AiSummaryNotificationWorker.syncScheduling(context)
        PriceIncreaseScanWorker.syncScheduling(context)
        rescheduleInBackground()
    }

    fun disableNotificationsAndCancel() {
        pushEnabled = false
        settingsManager.setPushNotificationsEnabled(enabled = false)
        AiSummaryNotificationWorker.syncScheduling(context)
        PriceIncreaseScanWorker.syncScheduling(context)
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

                val (advHour, advMinute) = settingsManager.getAdvanceReminderTime()
                advanceSelectedTime = formatNotificationTime(advHour, advMinute, is24Hour)
                val (dueHour, dueMinute) = settingsManager.getNotificationTime()
                dueSelectedTime = formatNotificationTime(dueHour, dueMinute, is24Hour)
                isOnDeviceAi = settingsManager.isOnDeviceAiEnabled()
                isLocalModelAi = settingsManager.isLocalModelAiEnabled()
                hasCloudApiKey = settingsManager.hasGeminiApiKey()
                localModelAvailable = settingsManager.hasReadyLocalAiModel()
                if (isOnDeviceAi && (app != null)) {
                    coroutineScope.launch {
                        nanoAvailable = app.geminiNanoSubscriptionService.checkAvailability() is NanoAvailability.Available
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var calendarSyncEnabled by remember {
        mutableStateOf(
            settingsManager.isCalendarSyncEnabled() && CalendarSyncManager.hasCalendarPermissions(context),
        )
    }
    var isSyncingCalendar by remember { mutableStateOf(value = false) }
    var calendarSyncCount by remember { mutableIntStateOf(settingsManager.getCalendarSyncLastCount()) }
    var calendarSyncStatusMessage by remember { mutableStateOf<String?>(null) }

    fun runCalendarSyncNow() {
        isSyncingCalendar = true
        calendarSyncStatusMessage = null
        coroutineScope.launch {
            when (val result = CalendarSyncManager.syncIfEnabled(context)) {
                is CalendarSyncResult.Success -> {
                    calendarSyncCount = result.syncedCount
                    calendarSyncStatusMessage = resources.getString(
                        R.string.notif_set_calendar_synced_count,
                        result.syncedCount,
                    )
                }
                is CalendarSyncResult.MissingPermission -> {
                    calendarSyncEnabled = false
                    settingsManager.setCalendarSyncEnabled(false)
                    calendarSyncStatusMessage = resources.getString(R.string.notif_set_calendar_perm_denied)
                }
                is CalendarSyncResult.NoWritableCalendar -> {
                    calendarSyncEnabled = false
                    settingsManager.setCalendarSyncEnabled(false)
                    calendarSyncStatusMessage = resources.getString(R.string.notif_set_calendar_no_calendar)
                }
                is CalendarSyncResult.Error -> {
                    calendarSyncStatusMessage = result.message
                }
            }
            isSyncingCalendar = false
        }
    }

    fun enableCalendarSyncAndRun() {
        calendarSyncEnabled = true
        settingsManager.setCalendarSyncEnabled(true)
        runCalendarSyncNow()
    }

    fun disableCalendarSyncAndClear() {
        calendarSyncEnabled = false
        settingsManager.setCalendarSyncEnabled(false)
        isSyncingCalendar = true
        calendarSyncStatusMessage = null
        coroutineScope.launch {
            CalendarSyncManager.clearSyncedEvents(context)
            calendarSyncCount = 0
            calendarSyncStatusMessage = resources.getString(R.string.notif_set_calendar_cleared)
            isSyncingCalendar = false
        }
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = (grants[android.Manifest.permission.READ_CALENDAR] == true) &&
            (grants[android.Manifest.permission.WRITE_CALENDAR] == true)
        if (granted) {
            enableCalendarSyncAndRun()
        } else {
            calendarSyncEnabled = false
            settingsManager.setCalendarSyncEnabled(false)
            calendarSyncStatusMessage = resources.getString(R.string.notif_set_calendar_perm_denied)
        }
    }

    fun handleCalendarSyncToggle(enable: Boolean) {
        if (!enable) {
            disableCalendarSyncAndClear()
            return
        }
        if (CalendarSyncManager.hasCalendarPermissions(context)) {
            enableCalendarSyncAndRun()
        } else {
            context.suppressNextAppLock()
            calendarPermissionLauncher.launch(
                arrayOf(
                    android.Manifest.permission.READ_CALENDAR,
                    android.Manifest.permission.WRITE_CALENDAR,
                ),
            )
        }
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
            title = { Text(stringResource(R.string.notif_set_enable_in_settings_title)) },
            text = {
                Text(
                    if (!isChannelEnabled && hasPostPermission && areSystemNotificationsEnabled) {
                        stringResource(R.string.notif_set_channel_muted_dialog_msg)
                    } else {
                        stringResource(R.string.notif_set_system_disabled_dialog_msg)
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
                    Text(stringResource(R.string.notif_set_open_settings))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { showPermissionSettingsDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.notif_set_cancel))
                }
            },
        )
    }

    activeTimePicker?.let { pickerTarget ->
        val (savedHour, savedMinute) = when (pickerTarget) {
            ActiveTimePickerTarget.AdvanceReminder -> settingsManager.getAdvanceReminderTime()
            ActiveTimePickerTarget.DueDate -> settingsManager.getNotificationTime()
        }
        val timePickerState = rememberTimePickerState(
            initialHour = savedHour,
            initialMinute = savedMinute,
            is24Hour = is24Hour,
        )
        val dialogTitle = when (pickerTarget) {
            ActiveTimePickerTarget.AdvanceReminder -> stringResource(R.string.notif_set_advance_reminder_time_title)
            ActiveTimePickerTarget.DueDate -> stringResource(R.string.notif_set_due_date_time_title)
        }
        TimePickerDialog(
            title = dialogTitle,
            onCancel = { activeTimePicker = null },
            onConfirm = {
                val newHour = timePickerState.hour
                val newMinute = timePickerState.minute
                when (pickerTarget) {
                    ActiveTimePickerTarget.AdvanceReminder -> {
                        settingsManager.setAdvanceReminderTime(newHour, newMinute)
                        advanceSelectedTime = formatNotificationTime(newHour, newMinute, is24Hour)
                    }
                    ActiveTimePickerTarget.DueDate -> {
                        settingsManager.setNotificationTime(newHour, newMinute)
                        dueSelectedTime = formatNotificationTime(newHour, newMinute, is24Hour)
                    }
                }
                activeTimePicker = null
                rescheduleInBackground()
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
        targetValue = if ((activeTimePicker != null) && frostedDialogsEnabled) 20.dp else 0.dp,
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
                title = stringResource(R.string.notif_set_title),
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
                text = stringResource(R.string.notif_set_title),
                titleTransitionState = titleTransitionState,
            )

            // Description
            Text(
                text = stringResource(R.string.notif_set_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.section),
            )

            // Surface system-level permission / channel / exact-alarm issues with quick recovery
            if (settingsManager.isPushNotificationsEnabled() && (!areSystemNotificationsEnabled || !isChannelEnabled)) {
                SystemNotificationWarningCard(
                    title = if (!isChannelEnabled && areSystemNotificationsEnabled) {
                        stringResource(R.string.notif_set_warning_channel_muted_title)
                    } else {
                        stringResource(R.string.notif_set_warning_system_disabled_title)
                    },
                    message = stringResource(R.string.notif_set_warning_blocked_msg),
                    actionLabel = stringResource(R.string.notif_set_open_settings),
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
                    title = stringResource(R.string.notif_set_warning_exact_alarm_title),
                    message = stringResource(R.string.notif_set_warning_exact_alarm_msg),
                    actionLabel = stringResource(R.string.notif_set_allow_exact_alarms),
                ) {
                    openExactAlarmSettings(context)
                }
                Spacer(modifier = Modifier.height(spacing.md))
            }

            SectionHeader(stringResource(R.string.notif_set_section_push))
            NotificationSettingsGroup(
                pushEnabled = pushEnabled,
                showOnLockscreen = showOnLockscreen,
                selectedSoundMode = notificationSoundMode,
                selectedSoundName = notificationSoundName,
                onTogglePush = ::handlePushToggle,
                onToggleLockscreen = { enabled ->
                    showOnLockscreen = enabled
                    settingsManager.setShowOnLockscreen(enabled)
                },
                onSelectPayablesDefaultSound = {
                    settingsManager.setNotificationSoundMode(SettingsManager.NOTIFICATION_SOUND_APP_DEFAULT)
                    applyNotificationSoundSelection(previewUri = notificationManager.getDefaultPayablesSoundUri())
                },
                onSelectSystemDefaultSound = {
                    settingsManager.setNotificationSoundMode(SettingsManager.NOTIFICATION_SOUND_SYSTEM_DEFAULT)
                    applyNotificationSoundSelection(
                        previewUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    )
                },
                onSelectSilentSound = {
                    settingsManager.setNotificationSoundMode(SettingsManager.NOTIFICATION_SOUND_SILENT)
                    applyNotificationSoundSelection(previewUri = null)
                },
                onPickSystemRingtone = ::launchSystemRingtonePicker,
            ) {
                context.suppressNextAppLock()
                runCatching { audioFilePickerLauncher.launch(arrayOf("audio/*")) }
            }

            // Lockscreen note
            Text(
                text = stringResource(R.string.notif_set_lockscreen_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = spacing.sm, start = spacing.xs, end = spacing.xs),
            )

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(stringResource(R.string.notif_set_section_advance_reminder))
            AdvanceReminderOptionsGroup(
                pushEnabled = pushEnabled,
                advanceReminderEnabled = advanceReminderEnabled,
                selectedTime = advanceSelectedTime,
                selectedDays = advanceReminderDays,
                onToggleEnabled = { enabled ->
                    advanceReminderEnabled = enabled
                    settingsManager.setAdvanceReminderEnabled(enabled)
                    rescheduleInBackground()
                },
                onPickTime = {
                    if (pushEnabled && advanceReminderEnabled) {
                        activeTimePicker = ActiveTimePickerTarget.AdvanceReminder
                    }
                },
            ) { days ->
                advanceReminderDays = days
                settingsManager.setAdvanceReminderDays(days)
                rescheduleInBackground()
            }

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(stringResource(R.string.notif_set_section_due_date))
            DueDateNotificationOptionsGroup(
                pushEnabled = pushEnabled,
                dueDateEnabled = dueDateNotificationEnabled,
                selectedTime = dueSelectedTime,
                selectedStyle = dueNotificationStyle,
                showAmount = dueShowAmount,
                showQuickActions = dueQuickActions,
                onToggleEnabled = { enabled ->
                    dueDateNotificationEnabled = enabled
                    settingsManager.setDueDateNotificationEnabled(enabled)
                    rescheduleInBackground()
                },
                onPickTime = {
                    if (pushEnabled && dueDateNotificationEnabled) {
                        activeTimePicker = ActiveTimePickerTarget.DueDate
                    }
                },
                onSelectStyle = { style ->
                    dueNotificationStyle = style
                    settingsManager.setDueNotificationStyle(style)
                    notificationManager.createNotificationChannel()
                },
                onToggleShowAmount = { show ->
                    dueShowAmount = show
                    settingsManager.setDueNotificationShowAmount(show)
                },
            ) { show ->
                dueQuickActions = show
                settingsManager.setDueNotificationQuickActions(show)
            }

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(stringResource(R.string.notif_set_section_ai_summaries))
            AiSummaryNotificationsGroup(
                pushEnabled = pushEnabled,
                aiEnabled = isAiEnabled,
                weeklySummaryEnabled = weeklySummaryEnabled,
                monthlySummaryEnabled = monthlySummaryEnabled,
                onToggleWeekly = { enabled ->
                    weeklySummaryEnabled = enabled
                    settingsManager.setAiWeeklySummaryEnabled(enabled)
                    AiSummaryNotificationWorker.syncScheduling(context)
                },
                onToggleMonthly = { enabled ->
                    monthlySummaryEnabled = enabled
                    settingsManager.setAiMonthlySummaryEnabled(enabled)
                    AiSummaryNotificationWorker.syncScheduling(context)
                },
                onConfigureAi = onOpenAiEngine,
            )

            Text(
                text = if (isAiEnabled) {
                    stringResource(
                        R.string.notif_set_ai_footer_enabled,
                        settingsManager.getActiveAiEngineDisplayName(),
                    )
                } else {
                    stringResource(R.string.notif_set_ai_footer_disabled)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = spacing.sm, start = spacing.xs, end = spacing.xs),
            )

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(stringResource(R.string.notif_set_section_price_alerts))
            PriceIncreaseAlertsGroup(
                pushEnabled = pushEnabled,
                priceIncreaseAlertsEnabled = priceIncreaseAlertsEnabled,
            ) { enabled ->
                priceIncreaseAlertsEnabled = enabled
                settingsManager.setPriceIncreaseNotificationsEnabled(enabled)
                PriceIncreaseScanWorker.syncScheduling(context)
            }

            Spacer(modifier = Modifier.height(spacing.section))

            SectionHeader(stringResource(R.string.notif_set_section_calendar_sync))
            CalendarSyncGroup(
                calendarSyncEnabled = calendarSyncEnabled,
                isSyncing = isSyncingCalendar,
                syncedCount = calendarSyncCount,
                statusMessage = calendarSyncStatusMessage,
                onToggle = ::handleCalendarSyncToggle,
                onSyncNow = ::runCalendarSyncNow,
            )

            Text(
                text = stringResource(R.string.notif_set_calendar_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = spacing.sm, start = spacing.xs, end = spacing.xs),
            )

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
    SystemSettingsNavigator.openAppNotificationSettings(context)
}

private fun openNotificationChannelSettings(context: Context) {
    val activeChannelId = AppNotificationManager(context).getActiveReminderChannelId()
    SystemSettingsNavigator.openNotificationChannelSettings(context, activeChannelId)
}

private fun openExactAlarmSettings(context: Context) {
    SystemSettingsNavigator.openExactAlarmSettings(context)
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
    selectedSoundMode: String,
    selectedSoundName: String,
    onTogglePush: (Boolean) -> Unit,
    onToggleLockscreen: (Boolean) -> Unit,
    onSelectPayablesDefaultSound: () -> Unit,
    onSelectSystemDefaultSound: () -> Unit,
    onSelectSilentSound: () -> Unit,
    onPickSystemRingtone: () -> Unit,
    onImportAudioFile: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val pushInteraction = remember { MutableInteractionSource() }
    val lockscreenInteraction = remember { MutableInteractionSource() }
    var soundMenuExpanded by remember { mutableStateOf(value = false) }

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
                Text(text = stringResource(R.string.notif_set_push_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                AppHoldMarqueeText(
                    text = stringResource(R.string.notif_set_push_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = pushEnabled,
                onCheckedChange = onTogglePush,
            )
        }
    }

    // Middle card - Show on lockscreen (disabled when push notifications are off)
    val lockscreenCardAlpha = if (pushEnabled) 1f else 0.5f

    AppGroupedCard(
        onClick = { if (pushEnabled) onToggleLockscreen(!showOnLockscreen) },
        isFirst = false,
        isLast = false,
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
                    text = stringResource(R.string.notif_set_lockscreen_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = if (pushEnabled) stringResource(R.string.notif_set_lockscreen_subtitle)
                    else stringResource(R.string.notif_set_enable_push_first),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = showOnLockscreen,
                onCheckedChange = { if (pushEnabled) onToggleLockscreen(it) },
                enabled = pushEnabled,
            )
        }
    }

    // Bottom card - Notification sound selector (full-width dropdown list)
    AppGroupedStaticCard(
        isFirst = false,
        isLast = true,
        modifier = Modifier.graphicsLayer { alpha = lockscreenCardAlpha },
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
                AppIconBadge(
                    backgroundColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = ICON_BADGE_ALPHA),
                ) {
                    Icon(
                        Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.notif_set_sound_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AppHoldMarqueeText(
                        text = if (pushEnabled) stringResource(R.string.notif_set_sound_subtitle)
                        else stringResource(R.string.notif_set_enable_push_first),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            ExposedDropdownMenuBox(
                expanded = soundMenuExpanded && pushEnabled,
                onExpandedChange = { if (pushEnabled) soundMenuExpanded = it },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = selectedSoundName,
                    onValueChange = {},
                    readOnly = true,
                    enabled = pushEnabled,
                    singleLine = true,
                    label = { Text(stringResource(R.string.notif_set_selected_tone_label)) },
                    shape = MaterialTheme.shapes.large,
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(
                            expanded = soundMenuExpanded && pushEnabled,
                        )
                    },
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = pushEnabled)
                        .fillMaxWidth(),
                )
                AppExposedDropdownMenu(
                    expanded = soundMenuExpanded && pushEnabled,
                    onDismissRequest = { soundMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(stringResource(R.string.notif_set_sound_payables_default), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = stringResource(R.string.notif_set_sound_payables_default_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        trailingIcon = if (selectedSoundMode == SettingsManager.NOTIFICATION_SOUND_APP_DEFAULT) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            soundMenuExpanded = false
                            onSelectPayablesDefaultSound()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(stringResource(R.string.notif_set_sound_system_default), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = stringResource(R.string.notif_set_sound_system_default_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        trailingIcon = if (selectedSoundMode == SettingsManager.NOTIFICATION_SOUND_SYSTEM_DEFAULT) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            soundMenuExpanded = false
                            onSelectSystemDefaultSound()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(stringResource(R.string.notif_set_sound_choose_ringtone), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = stringResource(R.string.notif_set_sound_choose_ringtone_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        trailingIcon = if (selectedSoundMode == SettingsManager.NOTIFICATION_SOUND_CUSTOM) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            soundMenuExpanded = false
                            onPickSystemRingtone()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(stringResource(R.string.notif_set_sound_choose_audio), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = stringResource(R.string.notif_set_sound_choose_audio_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            soundMenuExpanded = false
                            onImportAudioFile()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(stringResource(R.string.notif_set_sound_silent), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = stringResource(R.string.notif_set_sound_silent_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        trailingIcon = if (selectedSoundMode == SettingsManager.NOTIFICATION_SOUND_SILENT) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        onClick = {
                            soundMenuExpanded = false
                            onSelectSilentSound()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AdvanceReminderOptionsGroup(
    pushEnabled: Boolean,
    advanceReminderEnabled: Boolean,
    selectedTime: String,
    selectedDays: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onPickTime: () -> Unit,
    onSelectDays: (Int) -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val toggleAlpha = if (pushEnabled) 1f else 0.5f
    val subEnabled = pushEnabled && advanceReminderEnabled

    // 1. Enable/disable advance reminder
    AppGroupedCard(
        onClick = { if (pushEnabled) onToggleEnabled(!advanceReminderEnabled) },
        isFirst = true,
        isLast = false,
        enabled = pushEnabled,
        modifier = Modifier.graphicsLayer { alpha = toggleAlpha },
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
                Icon(
                    Icons.Filled.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.notif_set_section_advance_reminder),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = if (pushEnabled) stringResource(R.string.notif_set_advance_reminder_subtitle)
                    else stringResource(R.string.notif_set_enable_push_first),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = advanceReminderEnabled && pushEnabled,
                onCheckedChange = { if (pushEnabled) onToggleEnabled(it) },
                enabled = pushEnabled,
            )
        }
    }

    // 2. Time for advance reminders
    AlertTimeCard(
        selectedTime = selectedTime,
        subtitle = when {
            !pushEnabled -> stringResource(R.string.notif_set_enable_push_first)
            !advanceReminderEnabled -> stringResource(R.string.notif_set_enable_advance_first)
            else -> stringResource(R.string.notif_set_advance_time_subtitle)
        },
        enabled = subEnabled,
        onClick = onPickTime,
    )

    // 3. Lead days before actual due date
    ReminderPreferenceCard(
        selectedDays = selectedDays,
        pushEnabled = pushEnabled,
        advanceReminderEnabled = advanceReminderEnabled,
        onSelect = onSelectDays,
    )
}

@Composable
private fun AlertTimeCard(
    selectedTime: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val interaction = remember { MutableInteractionSource() }
    val cardAlpha = if (enabled) 1f else 0.5f

    AppGroupedCard(
        onClick = onClick,
        isFirst = false,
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
                Text(text = stringResource(R.string.notif_set_time_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                AppHoldMarqueeText(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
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
                    contentDescription = stringResource(R.string.notif_set_set_time_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ReminderPreferenceCard(
    selectedDays: Int,
    pushEnabled: Boolean,
    advanceReminderEnabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val day1Label = stringResource(R.string.notif_set_days_1_before)
    val options = mapOf(
        day1Label to 1,
        stringResource(R.string.notif_set_days_2_before) to 2,
        stringResource(R.string.notif_set_days_3_before) to 3,
        stringResource(R.string.notif_set_days_1_week_before) to 7,
    )
    val enabled = pushEnabled && advanceReminderEnabled
    var expanded by remember { mutableStateOf(value = false) }
    LaunchedEffect(enabled) {
        if (!enabled) expanded = false
    }
    val selectedText = options.entries.find { (_, value) -> value == selectedDays }?.key ?: day1Label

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
                backgroundColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(Icons.Filled.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(text = stringResource(R.string.notif_set_remind_me_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                AppHoldMarqueeText(
                    text = when {
                        !pushEnabled -> stringResource(R.string.notif_set_enable_push_first)
                        !advanceReminderEnabled -> stringResource(R.string.notif_set_enable_advance_first)
                        else -> stringResource(R.string.notif_set_remind_me_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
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
                        contentDescription = stringResource(R.string.notif_set_remind_me_cd),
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
private fun DueDateNotificationOptionsGroup(
    pushEnabled: Boolean,
    dueDateEnabled: Boolean,
    selectedTime: String,
    selectedStyle: String,
    showAmount: Boolean,
    showQuickActions: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onPickTime: () -> Unit,
    onSelectStyle: (String) -> Unit,
    onToggleShowAmount: (Boolean) -> Unit,
    onToggleQuickActions: (Boolean) -> Unit,
) {
    val styleOptions = listOf(
        Triple(
            SettingsManager.DUE_STYLE_STANDARD,
            stringResource(R.string.notif_set_style_standard),
            stringResource(R.string.notif_set_style_standard_desc),
        ),
        Triple(
            SettingsManager.DUE_STYLE_URGENT,
            stringResource(R.string.notif_set_style_urgent),
            stringResource(R.string.notif_set_style_urgent_desc),
        ),
        Triple(
            SettingsManager.DUE_STYLE_SILENT,
            stringResource(R.string.notif_set_style_silent),
            stringResource(R.string.notif_set_style_silent_desc),
        ),
    )
    val enabled = pushEnabled && dueDateEnabled
    var styleMenuExpanded by remember { mutableStateOf(value = false) }
    LaunchedEffect(enabled) {
        if (!enabled) styleMenuExpanded = false
    }
    val (_, selectedStyleLabel, selectedStyleDescription) = styleOptions.firstOrNull { (styleKey) ->
        styleKey == selectedStyle
    } ?: styleOptions.first()

    val (spacing) = LocalAppDimensions.current
    val toggleAlpha = if (pushEnabled) 1f else 0.5f
    val cardAlpha = if (enabled) 1f else 0.5f

    // 1. Enable/disable actual due-date notification
    AppGroupedCard(
        onClick = { if (pushEnabled) onToggleEnabled(!dueDateEnabled) },
        isFirst = true,
        isLast = false,
        enabled = pushEnabled,
        modifier = Modifier.graphicsLayer { alpha = toggleAlpha },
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
                Icon(
                    Icons.Filled.EventAvailable,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.notif_set_section_due_date),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = if (pushEnabled) stringResource(R.string.notif_set_due_date_subtitle)
                    else stringResource(R.string.notif_set_enable_push_first),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = dueDateEnabled && pushEnabled,
                onCheckedChange = { if (pushEnabled) onToggleEnabled(it) },
                enabled = pushEnabled,
            )
        }
    }

    // 2. Time for due-date notifications
    AlertTimeCard(
        selectedTime = selectedTime,
        subtitle = when {
            !pushEnabled -> stringResource(R.string.notif_set_enable_push_first)
            !dueDateEnabled -> stringResource(R.string.notif_set_enable_due_date_first)
            else -> stringResource(R.string.notif_set_due_date_time_subtitle)
        },
        enabled = enabled,
        onClick = onPickTime,
    )

    // 3. Alert style selector
    AppGroupedCard(
        onClick = { if (enabled) styleMenuExpanded = true },
        isFirst = false,
        isLast = false,
        enabled = enabled,
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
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
                Icon(
                    Icons.Filled.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.notif_set_alert_style_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = when {
                        !pushEnabled -> stringResource(R.string.notif_set_enable_push_first)
                        !dueDateEnabled -> stringResource(R.string.notif_set_enable_due_date_first)
                        else -> selectedStyleDescription
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = selectedStyleLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = spacing.sm),
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.notif_set_alert_style_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AppDropdownMenu(
                    expanded = styleMenuExpanded,
                    onDismissRequest = { styleMenuExpanded = false },
                    shape = MaterialTheme.shapes.large,
                ) {
                    styleOptions.forEach { (styleKey, label, description) ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(label, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        text = description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            trailingIcon = if (styleKey == selectedStyle) {
                                { Icon(Icons.Filled.Check, contentDescription = null) }
                            } else {
                                null
                            },
                            onClick = {
                                onSelectStyle(styleKey)
                                styleMenuExpanded = false
                            },
                        )
                    }
                }
            }
        }
    }

    // 4. Show amount & payment method
    AppGroupedCard(
        onClick = { if (enabled) onToggleShowAmount(!showAmount) },
        isFirst = false,
        isLast = false,
        enabled = enabled,
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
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
                Icon(
                    Icons.Filled.AttachMoney,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.notif_set_show_amount_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = when {
                        !pushEnabled -> stringResource(R.string.notif_set_enable_push_first)
                        !dueDateEnabled -> stringResource(R.string.notif_set_enable_due_date_first)
                        else -> stringResource(R.string.notif_set_show_amount_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = showAmount && enabled,
                onCheckedChange = { if (enabled) onToggleShowAmount(it) },
                enabled = enabled,
            )
        }
    }

    // 5. Quick actions (Mark as Paid & Snooze 1h)
    AppGroupedCard(
        onClick = { if (enabled) onToggleQuickActions(!showQuickActions) },
        isFirst = false,
        isLast = true,
        enabled = enabled,
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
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
                    Icons.Filled.TouchApp,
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
                    text = stringResource(R.string.notif_set_quick_actions_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = when {
                        !pushEnabled -> stringResource(R.string.notif_set_enable_push_first)
                        !dueDateEnabled -> stringResource(R.string.notif_set_enable_due_date_first)
                        else -> stringResource(R.string.notif_set_quick_actions_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = showQuickActions && enabled,
                onCheckedChange = { if (enabled) onToggleQuickActions(it) },
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun AiSummaryNotificationsGroup(
    pushEnabled: Boolean,
    aiEnabled: Boolean,
    weeklySummaryEnabled: Boolean,
    monthlySummaryEnabled: Boolean,
    onToggleWeekly: (Boolean) -> Unit,
    onToggleMonthly: (Boolean) -> Unit,
    onConfigureAi: (() -> Unit)?,
) {
    val (spacing) = LocalAppDimensions.current
    val canToggle = pushEnabled && aiEnabled
    val cardAlpha = if (canToggle) 1f else 0.5f

    AppGroupedCard(
        onClick = {
            when {
                canToggle -> onToggleWeekly(!weeklySummaryEnabled)
                pushEnabled && !aiEnabled -> onConfigureAi?.invoke()
            }
        },
        isFirst = true,
        isLast = false,
        enabled = canToggle || (pushEnabled && (onConfigureAi != null)),
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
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
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.notif_set_weekly_ai_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = when {
                        !pushEnabled -> stringResource(R.string.notif_set_enable_push_first)
                        !aiEnabled -> stringResource(R.string.notif_set_configure_ai_first)
                        else -> stringResource(R.string.notif_set_weekly_ai_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = weeklySummaryEnabled && canToggle,
                onCheckedChange = { if (canToggle) onToggleWeekly(it) },
                enabled = canToggle,
            )
        }
    }

    AppGroupedCard(
        onClick = {
            when {
                canToggle -> onToggleMonthly(!monthlySummaryEnabled)
                pushEnabled && !aiEnabled -> onConfigureAi?.invoke()
            }
        },
        isFirst = false,
        isLast = true,
        enabled = canToggle || (pushEnabled && (onConfigureAi != null)),
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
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
                    Icons.Filled.CalendarMonth,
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
                    text = stringResource(R.string.notif_set_monthly_ai_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = when {
                        !pushEnabled -> stringResource(R.string.notif_set_enable_push_first)
                        !aiEnabled -> stringResource(R.string.notif_set_configure_ai_first)
                        else -> stringResource(R.string.notif_set_monthly_ai_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = monthlySummaryEnabled && canToggle,
                onCheckedChange = { if (canToggle) onToggleMonthly(it) },
                enabled = canToggle,
            )
        }
    }
}

@Composable
private fun PriceIncreaseAlertsGroup(
    pushEnabled: Boolean,
    priceIncreaseAlertsEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val cardAlpha = if (pushEnabled) 1f else 0.5f

    AppGroupedCard(
        onClick = { if (pushEnabled) onToggle(!priceIncreaseAlertsEnabled) },
        isFirst = true,
        isLast = true,
        enabled = pushEnabled,
        modifier = Modifier.graphicsLayer { alpha = cardAlpha },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = ICON_BADGE_ALPHA),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.TrendingUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.notif_set_price_alerts_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = if (pushEnabled) {
                        stringResource(R.string.notif_set_price_alerts_subtitle)
                    } else {
                        stringResource(R.string.notif_set_enable_push_first)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = priceIncreaseAlertsEnabled && pushEnabled,
                onCheckedChange = { if (pushEnabled) onToggle(it) },
                enabled = pushEnabled,
            )
        }
    }
}

@Composable
private fun CalendarSyncGroup(
    calendarSyncEnabled: Boolean,
    isSyncing: Boolean,
    syncedCount: Int,
    statusMessage: String?,
    onToggle: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val toggleInteraction = remember { MutableInteractionSource() }
    val syncNowInteraction = remember { MutableInteractionSource() }

    AppGroupedCard(
        onClick = { if (!isSyncing) onToggle(!calendarSyncEnabled) },
        isFirst = true,
        isLast = !calendarSyncEnabled,
        enabled = !isSyncing,
        interactionSource = toggleInteraction,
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
                Icon(
                    imageVector = Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.notif_set_calendar_sync_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = if (!calendarSyncEnabled && !statusMessage.isNullOrBlank()) {
                        statusMessage
                    } else {
                        stringResource(R.string.notif_set_calendar_sync_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            AppSwitch(
                checked = calendarSyncEnabled,
                onCheckedChange = { if (!isSyncing) onToggle(it) },
                enabled = !isSyncing,
            )
        }
    }

    if (calendarSyncEnabled) {
        AppGroupedCard(
            onClick = { if (!isSyncing) onSyncNow() },
            isFirst = false,
            isLast = true,
            enabled = !isSyncing,
            interactionSource = syncNowInteraction,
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
                        imageVector = Icons.Filled.EventAvailable,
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
                        text = stringResource(R.string.notif_set_calendar_sync_now_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AppHoldMarqueeText(
                        text = when {
                            isSyncing -> stringResource(R.string.notif_set_calendar_syncing)
                            !statusMessage.isNullOrBlank() -> statusMessage
                            else -> stringResource(R.string.notif_set_calendar_synced_count, syncedCount)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimePickerDialog(
    title: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    timePickerState: TimePickerState,
) {
    var showDial by remember { mutableStateOf(value = true) }

    AppTimePickerDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
            )
        },
        modeToggleButton = {
            IconButton(onClick = { showDial = !showDial }) {
                Icon(
                    imageVector = if (showDial) Icons.Filled.Keyboard else Icons.Filled.Schedule,
                    contentDescription = if (showDial) {
                        stringResource(R.string.notif_set_switch_text_input_cd)
                    } else {
                        stringResource(R.string.notif_set_switch_clock_dial_cd)
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            AppTextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.notif_set_ok)) }
        },
        dismissButton = {
            AppTextButton(
                onClick = onCancel,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.notif_set_cancel)) }
        },
    ) {
        if (showDial) {
            TimePicker(state = timePickerState)
        } else {
            TimeInput(state = timePickerState)
        }
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
fun NotificationScreenPreview() {
    AppTheme {
        NotificationScreen()
    }
}
