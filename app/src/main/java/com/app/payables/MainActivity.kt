@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables

import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateListOf
import com.app.payables.theme.AdaptiveTwoPaneLayout
import com.app.payables.theme.AppAlertDialog
import com.app.payables.theme.AppBackdropSurface
import com.app.payables.theme.AppColorPaletteMode
import com.app.payables.theme.AppGradientPreset
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.AppTheme
import com.app.payables.theme.LocalAdaptiveLayoutInfo
import com.app.payables.theme.LocalFrostedGlassConfig
import com.app.payables.theme.LocalSuppressTopBarBackButton
import com.app.payables.theme.LocalUseFrostedGlassCards
import com.app.payables.theme.brandPrimary
import com.app.payables.theme.rememberAdaptiveLayoutInfo
import com.app.payables.ui.AiAdvisorScreen
import com.app.payables.ui.DashboardScreen
import com.app.payables.ui.AddCategoryScreen
import com.app.payables.ui.SettingsScreen
import com.app.payables.ui.settings.AboutScreen
import com.app.payables.ui.settings.AgentApiSettingsScreen
import com.app.payables.ui.settings.AgentPayableReviewScreen
import com.app.payables.ui.settings.AiEngineSettingsScreen
import com.app.payables.ui.settings.AppApiSettingsScreen
import com.app.payables.ui.settings.BrandLogoSettingsScreen
import com.app.payables.ui.settings.NotificationScreen
import com.app.payables.ui.settings.AppearanceScreen
import com.app.payables.ui.settings.SecurityScreen
import com.app.payables.ui.settings.AppThemeChoice
import com.app.payables.ui.security.AppLockGateOverlay
import com.app.payables.ui.settings.CurrencyScreen
import com.app.payables.ui.settings.LanguageScreen
import com.app.payables.ui.settings.WidgetScreen
import com.app.payables.ui.settings.BackupScreen
import com.app.payables.ui.settings.ConnectEmailAccountScreen
import com.app.payables.ui.settings.EmailScanReviewScreen
import com.app.payables.ui.settings.EmailScannerSettingsScreen
import com.app.payables.ui.settings.RestoreScreen
import com.app.payables.ui.settings.EraseDataScreen
import com.app.payables.ui.CustomColorScreen
import com.app.payables.ui.CustomIconsScreen
import androidx.compose.animation.AnimatedContent
import com.app.payables.theme.AppTransitions
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import com.app.payables.ui.InsightsScreen
import com.app.payables.ui.PriceIncreaseTrackerScreen
import com.app.payables.util.AppNotificationManager
import com.app.payables.util.AppShortcutManager
import com.app.payables.util.SettingsManager
import com.app.payables.util.SystemSettingsNavigator
import com.app.payables.util.composeColorToStoredArgb
import com.app.payables.util.storedColorToComposeColor
import com.app.payables.widget.WidgetUtils
import com.app.payables.work.WidgetRefreshWorker

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_OPEN_AGENT_REVIEW = "OPEN_AGENT_PAYABLE_REVIEW"
        const val EXTRA_OPEN_PRICE_TRACKER = "OPEN_PRICE_INCREASE_TRACKER"
        const val EXTRA_SHORTCUT_DESTINATION = "SHORTCUT_DESTINATION"
        const val SHORTCUT_ADD_PAYABLE = "add_payable"
        const val SHORTCUT_SPENDING_INSIGHTS = "spending_insights"
        const val EXTRA_OPEN_AI_ENGINE_SETTINGS = "OPEN_AI_ENGINE_SETTINGS"
        const val EXTRA_OPEN_AI_ADVISOR = "OPEN_AI_ADVISOR"
    }
    
    private var showAlarmPermDialog by mutableStateOf(false)
    private var showNotificationPermDialog by mutableStateOf(false)
    private var deepLinkNonce by mutableIntStateOf(0)
    private var shortcutAddPayableNonce by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { uri ->
            (applicationContext as? PayablesApplication)?.outlookOAuthScannerClient?.onOAuthRedirect(uri)
        }
        deepLinkNonce++
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Always ensure notification channel exists on Android 8+
        AppNotificationManager(this).createNotificationChannel()

        val app = applicationContext as? PayablesApplication
        val initialSettingsManager = app?.settingsManager ?: SettingsManager(this)
        applyRecentsPrivacyFlag(initialSettingsManager.isHideInRecentsEnabled())
        app?.appLockSessionManager?.initializeIfNeeded(initialSettingsManager.isAppLockEnabled())

        // Request permissions on first launch
        requestInitialPermissionsIfNeeded()

        // Check if permissions already granted but toggle not set (e.g., after reinstall)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED
            ) {
                val settingsManager = SettingsManager(this)
                if (!settingsManager.hasRequestedPermissions()) {
                    // Permission granted, but we haven't recorded it - fix the state
                    settingsManager.setPermissionsRequested()
                    onPermissionsGranted(settingsManager)
                }
            }
        } else {
            // Pre-Android 13, check if we need to set up notifications
            val settingsManager = SettingsManager(this)
            if (!settingsManager.hasRequestedPermissions()) {
                settingsManager.setPermissionsRequested()
                onPermissionsGranted(settingsManager)
            }
        }

        setContent {
            val activity = this@MainActivity
            val app = activity.applicationContext as? PayablesApplication
            val settingsManager = remember { app?.settingsManager ?: SettingsManager(activity) }
            val appLockSessionManager = app?.appLockSessionManager
            val isAppLocked by (
                appLockSessionManager?.isLocked?.collectAsState()
                    ?: remember { mutableStateOf(false) }
                )
            var securityRefreshNonce by remember { mutableIntStateOf(0) }
            var themeChoice by remember {
                val saved = settingsManager.getAppTheme()
                mutableStateOf(
                    AppThemeChoice.entries.firstOrNull { it.name == saved } ?: AppThemeChoice.System,
                )
            }
            var colorPaletteMode by remember {
                mutableStateOf(settingsManager.getColorPaletteMode())
            }
            var customPaletteColorArgb by remember {
                mutableLongStateOf(settingsManager.getCustomPaletteColorArgb())
            }
            var useGradientBackground by remember {
                mutableStateOf(settingsManager.isGradientBackgroundEnabled())
            }
            var gradientPreset by remember {
                mutableStateOf(
                    AppGradientPreset.fromStoredValue(settingsManager.getGradientBackgroundPreset()),
                )
            }
            var frostedGlassConfig by remember {
                mutableStateOf(settingsManager.getFrostedGlassConfig())
            }

            var paletteRefreshNonce by remember { mutableIntStateOf(0) }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        paletteRefreshNonce++
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            val useDarkTheme = when (themeChoice) {
                AppThemeChoice.Light -> false
                AppThemeChoice.Dark -> true
                AppThemeChoice.System -> isSystemInDarkTheme()
            }

            val adaptiveInfo = rememberAdaptiveLayoutInfo(activity)

            AppTheme(
                darkTheme = useDarkTheme,
                colorPaletteMode = colorPaletteMode,
                customSeedColor = storedColorToComposeColor(customPaletteColorArgb),
                paletteRefreshKey = paletteRefreshNonce,
            ) {
                CompositionLocalProvider(
                    LocalAdaptiveLayoutInfo provides adaptiveInfo,
                    LocalUseFrostedGlassCards provides frostedGlassConfig.cardsEffective,
                    LocalFrostedGlassConfig provides frostedGlassConfig,
                ) {
                    AppBackdropSurface(
                        modifier = Modifier.fillMaxSize(),
                        useGradient = useGradientBackground,
                        gradientPreset = gradientPreset,
                    ) {
                    val backStack = rememberSaveable(
                        saver = listSaver(
                            save = { list -> list.map(AppRoute::name) },
                            restore = { saved ->
                                mutableStateListOf<AppRoute>().apply {
                                    saved.mapNotNullTo(this) { name ->
                                        AppRoute.entries.firstOrNull { it.name == name }
                                    }
                                    if (isEmpty()) add(AppRoute.Dashboard)
                                }
                            },
                        ),
                    ) {
                        mutableStateListOf(AppRoute.Dashboard)
                    }
                    var isNavigatingForward by remember { mutableStateOf(true) }

                    // Handle deep links from notifications, widgets, launcher shortcuts, and AI Agent payable reviews
                    LaunchedEffect(deepLinkNonce) {
                        val currentIntent = activity.intent
                        val openAgentReview = currentIntent?.getBooleanExtra(EXTRA_OPEN_AGENT_REVIEW, false) == true
                        val openPriceTracker = currentIntent?.getBooleanExtra(EXTRA_OPEN_PRICE_TRACKER, false) == true
                        val openAiEngineSettings = currentIntent?.getBooleanExtra(EXTRA_OPEN_AI_ENGINE_SETTINGS, false) == true
                        val openAiAdvisor = currentIntent?.getBooleanExtra(EXTRA_OPEN_AI_ADVISOR, false) == true
                        val shortcutDest = currentIntent?.getStringExtra(EXTRA_SHORTCUT_DESTINATION) ?: when (currentIntent?.data?.toString()) {
                            AppShortcutManager.URI_ADD_PAYABLE -> SHORTCUT_ADD_PAYABLE
                            AppShortcutManager.URI_SPENDING_INSIGHTS -> SHORTCUT_SPENDING_INSIGHTS
                            else -> null
                        }
                        if (openAgentReview) {
                            currentIntent.removeExtra(EXTRA_OPEN_AGENT_REVIEW)
                            if (backStack.lastOrNull() != AppRoute.AgentPayableReview) {
                                isNavigatingForward = true
                                backStack.add(AppRoute.AgentPayableReview)
                            }
                        } else if (openPriceTracker) {
                            currentIntent.removeExtra(EXTRA_OPEN_PRICE_TRACKER)
                            if (backStack.lastOrNull() != AppRoute.PriceIncreaseTracker) {
                                isNavigatingForward = true
                                backStack.add(AppRoute.PriceIncreaseTracker)
                            }
                        } else if (openAiEngineSettings) {
                            currentIntent.removeExtra(EXTRA_OPEN_AI_ENGINE_SETTINGS)
                            isNavigatingForward = true
                            backStack.clear()
                            backStack.add(AppRoute.Dashboard)
                            backStack.add(AppRoute.Settings)
                            backStack.add(AppRoute.AiEngine)
                        } else if (openAiAdvisor) {
                            currentIntent.removeExtra(EXTRA_OPEN_AI_ADVISOR)
                            isNavigatingForward = true
                            backStack.clear()
                            backStack.add(AppRoute.Dashboard)
                            backStack.add(AppRoute.AiAdvisor)
                        } else if (shortcutDest == SHORTCUT_ADD_PAYABLE) {
                            AppShortcutManager.reportShortcutUsed(activity, AppShortcutManager.SHORTCUT_ID_ADD_PAYABLE)
                            currentIntent?.removeExtra(EXTRA_SHORTCUT_DESTINATION)
                            currentIntent?.data = null
                            isNavigatingForward = false
                            if (backStack.size > 1) {
                                backStack.clear()
                                backStack.add(AppRoute.Dashboard)
                            }
                            shortcutAddPayableNonce++
                        } else if (shortcutDest == SHORTCUT_SPENDING_INSIGHTS) {
                            AppShortcutManager.reportShortcutUsed(activity, AppShortcutManager.SHORTCUT_ID_SPENDING_INSIGHTS)
                            currentIntent?.removeExtra(EXTRA_SHORTCUT_DESTINATION)
                            currentIntent?.data = null
                            isNavigatingForward = true
                            if (backStack.lastOrNull() != AppRoute.Insights) {
                                backStack.clear()
                                backStack.add(AppRoute.Dashboard)
                                backStack.add(AppRoute.Insights)
                            }
                        } else if (deepLinkNonce > 0) {
                            val hasDeepLink = (currentIntent?.getBooleanExtra("OPEN_PAYABLE", false) == true) ||
                                (currentIntent?.getStringExtra("PAYABLE_ID") != null) ||
                                (currentIntent?.getStringExtra("widget_payable_id") != null) ||
                                (currentIntent?.getBooleanExtra("widget_show_all_payables", false) == true)
                            if (hasDeepLink && (backStack.size > 1)) {
                                isNavigatingForward = false
                                backStack.clear()
                                backStack.add(AppRoute.Dashboard)
                            }
                        }
                    }
                    
                    // Get repository and coroutine scope for database operations
                    val repository = (applicationContext as PayablesApplication).categoryRepository
                    val coroutineScope = rememberCoroutineScope()

                    var customColorTargetName by rememberSaveable { mutableStateOf<String?>(null) }
                    var customColorInitialArgb by rememberSaveable { mutableStateOf<Long?>(null) }
                    var widgetBackgroundColorArgb by rememberSaveable { mutableStateOf<Long?>(null) }
                    var widgetTextColorArgb by rememberSaveable { mutableStateOf<Long?>(null) }

                    val currentRoute = backStack.last()
                    val isInSettingsTwoPane = adaptiveInfo.isDualPane &&
                        (AppRoute.Settings in backStack) &&
                        (
                            currentRoute == AppRoute.Settings ||
                                currentRoute.isSettingsTopLevel() ||
                                currentRoute.isSettingsNested()
                            )
                    val activeSettingsDetailRoute = if (currentRoute == AppRoute.Settings) {
                        AppRoute.Notifications
                    } else {
                        currentRoute
                    }
                    val activeSettingsHighlightRoute = backStack.lastOrNull(AppRoute::isSettingsTopLevel)
                        ?: AppRoute.Notifications

                    fun navigateTo(route: AppRoute) {
                        if (backStack.last() != route) {
                            isNavigatingForward = true
                            backStack.add(route)
                        }
                    }

                    fun selectSettingsDestination(route: AppRoute) {
                        if (route == AppRoute.Widget) {
                            widgetBackgroundColorArgb = null
                            widgetTextColorArgb = null
                            customColorInitialArgb = null
                            customColorTargetName = null
                        }
                        if (isInSettingsTwoPane) {
                            val settingsIdx = backStack.indexOf(AppRoute.Settings)
                            if (settingsIdx >= 0) {
                                isNavigatingForward = true
                                while (backStack.size > settingsIdx + 1) {
                                    backStack.removeAt(backStack.lastIndex)
                                }
                                backStack.add(route)
                            } else {
                                navigateTo(route)
                            }
                        } else {
                            navigateTo(route)
                        }
                    }

                    fun exitSettingsGraph() {
                        val settingsIdx = backStack.indexOf(AppRoute.Settings)
                        if (settingsIdx > 0) {
                            isNavigatingForward = false
                            while (backStack.size > settingsIdx) {
                                backStack.removeAt(backStack.lastIndex)
                            }
                        } else if (backStack.size > 1) {
                            isNavigatingForward = false
                            backStack.removeAt(backStack.lastIndex)
                        } else {
                            activity.finish()
                        }
                    }

                    fun back() {
                        if ((backStack.lastOrNull() == AppRoute.CustomColor) &&
                            (customColorTargetName == CustomColorTarget.AppPalette.name)
                        ) {
                            settingsManager.setCustomPaletteColorArgb(customPaletteColorArgb)
                            settingsManager.setColorPaletteMode(AppColorPaletteMode.Custom)
                            WidgetUtils.notifyAllWidgetsUpdated(activity)
                        }
                        if (isInSettingsTwoPane) {
                            if (currentRoute.isSettingsNested() && backStack.size > 1) {
                                isNavigatingForward = false
                                backStack.removeAt(backStack.lastIndex)
                            } else {
                                exitSettingsGraph()
                            }
                        } else if (backStack.size > 1) {
                            isNavigatingForward = false
                            backStack.removeAt(backStack.lastIndex)
                        } else {
                            activity.finish()
                        }
                    }

                    val saveableStateHolder = rememberSaveableStateHolder()

                    BackHandler(enabled = backStack.size > 1) {
                        back()
                    }

                    val renderRoute: @Composable (AppRoute) -> Unit = { route ->
                        when (route) {
                            AppRoute.Dashboard ->
                                DashboardScreen(
                                    onBack = { back() },
                                    onOpenSettings = { navigateTo(AppRoute.Settings) },
                                    onOpenAddCategory = {
                                        navigateTo(AppRoute.AddCategory)
                                    },
                                    onOpenInsights = { navigateTo(AppRoute.Insights) },
                                    onOpenAiAdvisor = { navigateTo(AppRoute.AiAdvisor) },
                                    onOpenPriceTracker = { navigateTo(AppRoute.PriceIncreaseTracker) },
                                    deepLinkNonce = deepLinkNonce,
                                    shortcutAddPayableNonce = shortcutAddPayableNonce,
                                )
                            AppRoute.Settings ->
                                SettingsScreen(
                                    onBack = { back() },
                                    selectedItemKey = if (isInSettingsTwoPane) activeSettingsHighlightRoute.name else null,
                                    securityRefreshNonce = securityRefreshNonce,
                                    onOpenNotifications = { selectSettingsDestination(AppRoute.Notifications) },
                                    onOpenAppearance = { selectSettingsDestination(AppRoute.Appearance) },
                                    onOpenSecurity = { selectSettingsDestination(AppRoute.Security) },
                                    onOpenCurrency = { selectSettingsDestination(AppRoute.Currency) },
                                    onOpenLanguage = { selectSettingsDestination(AppRoute.Language) },
                                    onOpenWidget = { selectSettingsDestination(AppRoute.Widget) },
                                    onOpenAiEngine = { selectSettingsDestination(AppRoute.AiEngine) },
                                    onOpenEmailScanner = { selectSettingsDestination(AppRoute.EmailScanner) },
                                    onOpenAgentApi = { selectSettingsDestination(AppRoute.AgentApi) },
                                    onOpenBrandLogos = { selectSettingsDestination(AppRoute.BrandLogos) },
                                    onOpenAppApi = { selectSettingsDestination(AppRoute.AppApi) },
                                    onOpenBackup = { selectSettingsDestination(AppRoute.Backup) },
                                    onOpenRestore = { selectSettingsDestination(AppRoute.Restore) },
                                    onOpenAbout = { selectSettingsDestination(AppRoute.About) },
                                )
                            AppRoute.AiEngine ->
                                AiEngineSettingsScreen(
                                    onBack = { back() },
                                    onOpenEmailScanner = { selectSettingsDestination(AppRoute.EmailScanner) },
                                    onOpenAiAdvisor = { navigateTo(AppRoute.AiAdvisor) },
                                    onOpenPriceTracker = { navigateTo(AppRoute.PriceIncreaseTracker) },
                                    onOpenAppApi = { selectSettingsDestination(AppRoute.AppApi) },
                                )
                            AppRoute.EmailScanner ->
                                EmailScannerSettingsScreen(
                                    onBack = { back() },
                                    onOpenAiEngine = { selectSettingsDestination(AppRoute.AiEngine) },
                                    onOpenConnectAccount = { navigateTo(AppRoute.ConnectEmailAccount) },
                                    onStartScan = { navigateTo(AppRoute.EmailScanReview) },
                                )
                            AppRoute.AgentApi ->
                                AgentApiSettingsScreen(
                                    onBack = { back() },
                                    onOpenPendingReview = { navigateTo(AppRoute.AgentPayableReview) },
                                )
                            AppRoute.AgentPayableReview ->
                                AgentPayableReviewScreen(
                                    onBack = { back() },
                                    onSavedComplete = {
                                        isNavigatingForward = false
                                        backStack.clear()
                                        backStack.add(AppRoute.Dashboard)
                                    },
                                )
                            AppRoute.BrandLogos ->
                                BrandLogoSettingsScreen(
                                    onBack = { back() },
                                    onOpenAppApi = { selectSettingsDestination(AppRoute.AppApi) },
                                )
                            AppRoute.AppApi ->
                                AppApiSettingsScreen(
                                    onBack = { back() },
                                    onOpenBrandLogos = { selectSettingsDestination(AppRoute.BrandLogos) },
                                )
                            AppRoute.ConnectEmailAccount ->
                                ConnectEmailAccountScreen(
                                    onBack = { back() },
                                    onAccountConnected = { back() },
                                )
                            AppRoute.EmailScanReview ->
                                EmailScanReviewScreen(
                                    onBack = { back() },
                                    onImportComplete = {
                                        // Return to Dashboard after importing so user sees new payables immediately
                                        isNavigatingForward = false
                                        backStack.clear()
                                        backStack.add(AppRoute.Dashboard)
                                    },
                                )
                            AppRoute.Backup ->
                                BackupScreen(
                                    onBack = { back() },
                                )
                            AppRoute.Restore ->
                                RestoreScreen(
                                    onBack = { back() },
                                )
                            AppRoute.About ->
                                AboutScreen(
                                    onBack = { back() },
                                    onOpenEraseData = { navigateTo(AppRoute.EraseData) },
                                )
                            AppRoute.EraseData ->
                                EraseDataScreen(
                                    onBack = { back() },
                                )
                            AppRoute.Notifications ->
                                NotificationScreen(
                                    onBack = { back() },
                                    onOpenAiEngine = { selectSettingsDestination(AppRoute.AiEngine) },
                                )
                            AppRoute.Language ->
                                LanguageScreen(
                                    onBack = { back() },
                                )
                            AppRoute.Appearance ->
                                AppearanceScreen(
                                    onBack = { back() },
                                    selectedTheme = themeChoice,
                                    onSelectTheme = { choice ->
                                        themeChoice = choice
                                        settingsManager.setAppTheme(choice.name)
                                        WidgetUtils.notifyAllWidgetsUpdated(activity)
                                    },
                                    colorPaletteMode = colorPaletteMode,
                                    onSelectColorPaletteMode = { mode ->
                                        colorPaletteMode = mode
                                        settingsManager.setColorPaletteMode(mode)
                                        WidgetUtils.notifyAllWidgetsUpdated(activity)
                                    },
                                    customPaletteColor = storedColorToComposeColor(customPaletteColorArgb),
                                    onSelectCustomPalettePreset = { preset ->
                                        customPaletteColorArgb = preset.argb
                                        colorPaletteMode = AppColorPaletteMode.Custom
                                        settingsManager.setCustomPaletteColorArgb(preset.argb)
                                        settingsManager.setColorPaletteMode(AppColorPaletteMode.Custom)
                                        WidgetUtils.notifyAllWidgetsUpdated(activity)
                                    },
                                    onOpenCustomPaletteColorPicker = {
                                        customColorTargetName = CustomColorTarget.AppPalette.name
                                        customColorInitialArgb = customPaletteColorArgb
                                        navigateTo(AppRoute.CustomColor)
                                    },
                                    useGradientBackground = useGradientBackground,
                                    onToggleGradientBackground = { enabled ->
                                        useGradientBackground = enabled
                                        settingsManager.setGradientBackgroundEnabled(enabled)
                                    },
                                    selectedGradientPreset = gradientPreset,
                                    onSelectGradientPreset = { preset ->
                                        gradientPreset = preset
                                        settingsManager.setGradientBackgroundPreset(preset.storageKey)
                                    },
                                    frostedGlassConfig = frostedGlassConfig,
                                    onUpdateFrostedGlassConfig = { updated ->
                                        frostedGlassConfig = updated
                                        settingsManager.setFrostedGlassConfig(updated)
                                    },
                                )
                            AppRoute.Currency ->
                                CurrencyScreen(
                                    onBack = { back() },
                                )
                            AppRoute.Security ->
                                SecurityScreen(
                                    onBack = { back() },
                                    onHideInRecentsChanged = { enabled ->
                                        activity.applyRecentsPrivacyFlag(enabled)
                                    },
                                    onSecurityStateChanged = {
                                        securityRefreshNonce++
                                    },
                                )
                            AppRoute.Widget ->
                                WidgetScreen(
                                    onBack = { back() },
                                    onOpenCustomColor = { currentColor ->
                                        customColorTargetName = CustomColorTarget.Background.name
                                        customColorInitialArgb = composeColorToStoredArgb(currentColor)
                                        navigateTo(AppRoute.CustomColor)
                                    },
                                    onOpenCustomTextColor = { currentColor ->
                                        customColorTargetName = CustomColorTarget.Text.name
                                        customColorInitialArgb = composeColorToStoredArgb(currentColor)
                                        navigateTo(AppRoute.CustomColor)
                                    },
                                    backgroundColor = widgetBackgroundColorArgb?.let(::storedColorToComposeColor),
                                    onBackgroundColorChange = { c ->
                                        widgetBackgroundColorArgb = c?.let(::composeColorToStoredArgb)
                                    },
                                    textColor = widgetTextColorArgb?.let(::storedColorToComposeColor),
                                    onTextColorChange = { c ->
                                        widgetTextColorArgb = c?.let(::composeColorToStoredArgb)
                                    },
                                )
                            AppRoute.CustomColor ->
                                CustomColorScreen(
                                    onBack = { back() },
                                    onPick = { c ->
                                        val argb = composeColorToStoredArgb(c)
                                        when (customColorTargetName) {
                                            CustomColorTarget.Background.name -> widgetBackgroundColorArgb = argb
                                            CustomColorTarget.Text.name -> widgetTextColorArgb = argb
                                            CustomColorTarget.AppPalette.name -> {
                                                customPaletteColorArgb = argb
                                                colorPaletteMode = AppColorPaletteMode.Custom
                                            }
                                        }
                                    },
                                    initialColor = customColorInitialArgb?.let(::storedColorToComposeColor)
                                        ?: brandPrimary,
                                    showPreview = false,
                                )
                            AppRoute.AddCategory ->
                                AddCategoryScreen(
                                    onBack = { back() },
                                    onSave = { categoryData ->
                                        coroutineScope.launch {
                                            repository.insertCategory(categoryData)
                                            back()
                                        }
                                    },
                                    onOpenCustomIcons = { navigateTo(AppRoute.CustomIcons) },
                                )
                            AppRoute.CustomIcons ->
                                CustomIconsScreen(
                                    onBack = { back() },
                                    onOpenBrandLogoSettings = { navigateTo(AppRoute.BrandLogos) },
                                )
                            AppRoute.Insights ->
                                InsightsScreen(
                                    onBack = { back() },
                                )
                            AppRoute.AiAdvisor ->
                                AiAdvisorScreen(
                                    onBack = { back() },
                                    onOpenAiEngineSettings = { navigateTo(AppRoute.AiEngine) },
                                )
                            AppRoute.PriceIncreaseTracker ->
                                PriceIncreaseTrackerScreen(
                                    onBack = { back() },
                                    onOpenAiEngineSettings = { navigateTo(AppRoute.AiEngine) },
                                )
                        }
                    }

                    val rootTargetRoute = if (isInSettingsTwoPane) AppRoute.Settings else currentRoute

                    AnimatedContent(
                        targetState = rootTargetRoute,
                        transitionSpec = AppTransitions.materialSharedAxisHorizontal(
                            isForward = { _, _ -> isNavigatingForward },
                        ),
                        contentKey = { it.ordinal },
                        modifier = Modifier.fillMaxSize(),
                    ) { route ->
                        saveableStateHolder.SaveableStateProvider(route) {
                            if (route == AppRoute.Settings && isInSettingsTwoPane) {
                                AdaptiveTwoPaneLayout(
                                    adaptiveInfo = adaptiveInfo,
                                    firstPaneWeight = 0.5f,
                                    firstPane = {
                                        renderRoute(AppRoute.Settings)
                                    },
                                    secondPane = {
                                        AnimatedContent(
                                            targetState = activeSettingsDetailRoute,
                                            transitionSpec = AppTransitions.materialSharedAxisHorizontal(
                                                isForward = { _, _ -> isNavigatingForward },
                                            ),
                                            contentKey = { it.ordinal },
                                            modifier = Modifier.fillMaxSize(),
                                        ) { detailRoute ->
                                            saveableStateHolder.SaveableStateProvider(detailRoute) {
                                                CompositionLocalProvider(
                                                    LocalSuppressTopBarBackButton provides !detailRoute.isSettingsNested(),
                                                ) {
                                                    renderRoute(detailRoute)
                                                }
                                            }
                                        }
                                    },
                                )
                            } else {
                                renderRoute(route)
                            }
                        }
                    }
                    
                    // Notification permission dialog
                    if (!isAppLocked && showNotificationPermDialog) {
                        val permissionLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.RequestPermission(),
                        ) { isGranted ->
                            showNotificationPermDialog = false
                            val settingsManager = SettingsManager(activity)
                            if (isGranted) {
                                onPermissionsGranted(settingsManager)
                            } else {
                                settingsManager.setPushNotificationsEnabled(false)
                            }
                            // After handling notification permission, check alarm permission
                            checkAlarmPermission()
                        }
                        
                        LaunchedEffect(Unit) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                showNotificationPermDialog = false
                                checkAlarmPermission()
                            }
                        }
                    }
                    
                    // Alarm permission dialog
                    if (!isAppLocked && showAlarmPermDialog) {
                        AppAlertDialog(
                            onDismissRequest = { showAlarmPermDialog = false },
                            confirmButton = {
                                AppTextButton(
                                    onClick = {
                                        showAlarmPermDialog = false
                                        SystemSettingsNavigator.openExactAlarmSettings(activity)
                                    },
                                    shapes = ButtonDefaults.shapes(),
                                ) { Text(stringResource(R.string.common_open_settings)) }
                            },
                            dismissButton = {
                                AppTextButton(
                                    onClick = { showAlarmPermDialog = false },
                                    shapes = ButtonDefaults.shapes(),
                                ) { Text(stringResource(R.string.common_skip)) }
                            },
                            title = { Text(stringResource(R.string.alarm_permission_title)) },
                            text = { Text(stringResource(R.string.alarm_permission_message)) },
                        )
                    }

                    if (isAppLocked) {
                        AppLockGateOverlay(
                            settingsManager = settingsManager,
                            useGradientBackground = useGradientBackground,
                            gradientPreset = gradientPreset,
                            onUnlocked = {
                                appLockSessionManager?.unlock()
                            },
                        )
                    }
                }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = applicationContext as? PayablesApplication
        val settingsManager = app?.settingsManager ?: SettingsManager(this)
        applyRecentsPrivacyFlag(settingsManager.isHideInRecentsEnabled())
        AppShortcutManager.syncShortcutsAsync(this)
        app?.appLockSessionManager?.onAppForegrounded(
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            isLockEnabled = settingsManager.isAppLockEnabled(),
            timeout = settingsManager.getAppLockTimeout(),
        )
    }

    override fun onStop() {
        super.onStop()
        val app = applicationContext as? PayablesApplication
        app?.appLockSessionManager?.onAppBackgrounded(
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            isChangingConfigurations = isChangingConfigurations,
        )
        if (WidgetUtils.hasAnyActiveWidgets(this)) {
            WidgetRefreshWorker.syncSchedulingWithActiveWidgets(this)
            WidgetRefreshWorker.enqueueImmediate(this)
            val app = applicationContext as? PayablesApplication
            app?.applicationScope?.launch {
                runCatching { WidgetUtils.updateAllWidgetProviders(app) }
            }
        }
    }

    private fun requestInitialPermissionsIfNeeded() {
        val settingsManager = SettingsManager(this)
        
        // Only request once on first launch
        if (!settingsManager.hasRequestedPermissions()) {
            settingsManager.setPermissionsRequested()
            
            // Step 1: Request notification permission first
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) 
                    == PackageManager.PERMISSION_GRANTED) {
                    // Already granted, enable notifications
                    onPermissionsGranted(settingsManager)
                    // Then check alarm permission
                    checkAlarmPermission()
                } else {
                    // Show notification permission dialog
                    showNotificationPermDialog = true
                }
            } else {
                // Pre-Android 13, notifications don't need runtime permission
                onPermissionsGranted(settingsManager)
                // Then check alarm permission
                checkAlarmPermission()
            }
        }
    }

    private fun checkAlarmPermission() {
        // Step 2: Check SCHEDULE_EXACT_ALARM permission (Android 12+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                // Show dialog explaining why we need this permission
                showAlarmPermDialog = true
            }
        }
    }

    private fun onPermissionsGranted(settingsManager: SettingsManager) {
        // Enable push notifications by default
        settingsManager.setPushNotificationsEnabled(true)
        
        // Create notification channel
        val notificationManager = AppNotificationManager(this)
        notificationManager.createNotificationChannel()
    }

    private fun applyRecentsPrivacyFlag(enabled: Boolean) {
        if (enabled) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

private enum class AppRoute { Dashboard, Settings, Notifications, Appearance, Security, Currency, Language, Widget, AiEngine, EmailScanner, AgentApi, AgentPayableReview, BrandLogos, AppApi, ConnectEmailAccount, EmailScanReview, Backup, Restore, About, EraseData, CustomColor, AddCategory, CustomIcons, Insights, AiAdvisor, PriceIncreaseTracker }

private fun AppRoute.isSettingsTopLevel(): Boolean = when (this) {
    AppRoute.Notifications,
    AppRoute.Appearance,
    AppRoute.Security,
    AppRoute.Currency,
    AppRoute.Language,
    AppRoute.Widget,
    AppRoute.AiEngine,
    AppRoute.EmailScanner,
    AppRoute.AgentApi,
    AppRoute.BrandLogos,
    AppRoute.AppApi,
    AppRoute.Backup,
    AppRoute.Restore,
    AppRoute.About,
    -> true
    else -> false
}

private fun AppRoute.isSettingsNested(): Boolean = when (this) {
    AppRoute.CustomColor,
    AppRoute.ConnectEmailAccount,
    AppRoute.EmailScanReview,
    AppRoute.AgentPayableReview,
    AppRoute.EraseData,
    -> true
    else -> false
}

private enum class CustomColorTarget { Background, Text, AppPalette }
