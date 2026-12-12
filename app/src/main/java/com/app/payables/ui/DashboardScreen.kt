@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.app.payables.theme.*
import androidx.activity.compose.BackHandler
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.UUID
import android.content.Context
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.data.SpendingInsightsCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.LocalizedLabelMapper
import com.app.payables.util.SettingsManager
import androidx.compose.ui.text.font.FontWeight
import java.util.Locale
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenAddCategory: () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    onOpenAiAdvisor: () -> Unit = {},
    onOpenPriceTracker: () -> Unit = {},
    deepLinkNonce: Int = 0,
    shortcutAddPayableNonce: Int = 0,
) {
    // Get repositories from Application
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as PayablesApplication
    val repository = app.categoryRepository
    val payableRepository = app.payableRepository
    val customPaymentMethodRepository = app.customPaymentMethodRepository
    val currencyExchangeRepository = app.currencyExchangeRepository
    val priceIncreaseAlerts by app.priceIncreaseAlertStore.alerts.collectAsState()
    val activePriceAlertCount by remember {
        derivedStateOf { priceIncreaseAlerts.count { !it.isDismissed } }
    }
    val settingsManager = remember { SettingsManager(context) }
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    
    // Main currency from settings (refresh on resume so CurrencyScreen changes take effect immediately)
    var mainCurrency by remember { mutableStateOf(settingsManager.getDefaultCurrency()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mainCurrency = settingsManager.getDefaultCurrency()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    
    // Exchange rates state
    val exchangeRates by currencyExchangeRepository.getAllRates().collectAsState(initial = emptyList())
    val exchangeRatesMap by remember {
        derivedStateOf { 
            android.util.Log.d("DashboardScreen", "Exchange rates loaded: ${exchangeRates.size} rates, base: ${exchangeRates.firstOrNull()?.baseCurrency}")
            exchangeRates.associateBy(ExchangeRate::currencyCode)
        }
    }
    
    // Fetch exchange rates on startup and when mainCurrency changes
    LaunchedEffect(mainCurrency) {
        android.util.Log.d("DashboardScreen", "Fetching exchange rates for main currency: $mainCurrency")
        val success = currencyExchangeRepository.ensureRatesUpdated(mainCurrency)
        android.util.Log.d("DashboardScreen", "Exchange rate fetch result: $success")
    }
    
    var showMenu by remember { mutableStateOf(value = false) }
    var showAddSheet by remember { mutableStateOf(value = false) }
    var showHideSheet by remember { mutableStateOf(value = false) }
    var hideCategories by remember { mutableStateOf(settingsManager.getDashboardHideCategories()) }
    var hidePausedFinished by remember { mutableStateOf(settingsManager.getDashboardHidePausedFinished()) }
    var hideInsights by remember { mutableStateOf(settingsManager.getDashboardHideInsights()) }
    var hideUpcomingPayments by remember { mutableStateOf(settingsManager.getDashboardHideUpcomingPayments()) }
    var isEditingCategories by rememberSaveable { mutableStateOf(value = false) }
    var editingCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastEditedCategory by remember { mutableStateOf<CategoryData?>(null) }
    val editScreenStateHolder = rememberSaveableStateHolder()
    var showEditCategoryFullScreen by rememberSaveable { mutableStateOf(value = false) }
    var showCustomIconsFullScreen by rememberSaveable { mutableStateOf(value = false) }
    var showAddPayableFullScreen by rememberSaveable { mutableStateOf(value = false) }
    var addPayableSessionId by rememberSaveable { mutableIntStateOf(0) }
    var lastHandledShortcutAddNonce by rememberSaveable { mutableIntStateOf(0) }
    var showPayablesFullScreen by rememberSaveable { mutableStateOf(value = false) }
    var showViewPayableFullScreen by rememberSaveable { mutableStateOf(value = false) }
    var selectedPayableId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingSavedPayables = remember { mutableStateMapOf<String, Payable>() }
    val pendingDeletedPayableIds = remember { mutableStateListOf<String>() }
    var selectedPayableFilter: PayableFilter by rememberSaveable(
        stateSaver = listSaver(
            save = { filter ->
                when (filter) {
                    is PayableFilter.All -> listOf("All")
                    is PayableFilter.ThisWeek -> listOf("ThisWeek")
                    is PayableFilter.ThisMonth -> listOf("ThisMonth")
                    is PayableFilter.Paused -> listOf("Paused")
                    is PayableFilter.Finished -> listOf("Finished")
                    is PayableFilter.Category -> listOf("Category", filter.categoryName)
                }
            },
        ) { saved ->
            when (saved.firstOrNull()) {
                "ThisWeek" -> PayableFilter.ThisWeek
                "ThisMonth" -> PayableFilter.ThisMonth
                "Paused" -> PayableFilter.Paused
                "Finished" -> PayableFilter.Finished
                "Category" -> saved.getOrNull(1)?.let { PayableFilter.Category(it) } ?: PayableFilter.All
                else -> PayableFilter.All
            }
        },
    ) { mutableStateOf(PayableFilter.All) }

    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val isDualPane = adaptiveInfo.isDualPane
    
    // Double-back to exit functionality
    val snackbarHostState = remember { SnackbarHostState() }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }
    val backPressTimeout = 2000L // 2 seconds
    
    // Handle deep links from notifications and home-screen widgets (cold start & onNewIntent)
    LaunchedEffect(deepLinkNonce) {
        val activity = context as? android.app.Activity
        val intent = activity?.intent
        val notifPayableId = if (intent?.getBooleanExtra("OPEN_PAYABLE", false) == true) {
            intent.getStringExtra("PAYABLE_ID")
        } else {
            intent?.getStringExtra("PAYABLE_ID")
        }
        val widgetPayableId = intent?.getStringExtra("widget_payable_id")
        val targetPayableId = notifPayableId ?: widgetPayableId

        if (targetPayableId != null) {
            intent?.removeExtra("PAYABLE_ID")
            intent?.removeExtra("OPEN_PAYABLE")
            intent?.removeExtra("widget_payable_id")
            val payable = payableRepository.getPayableById(targetPayableId)
            payable?.let {
                pendingSavedPayables[it.id] = it
                selectedPayableId = it.id
                showPayablesFullScreen = false
                showViewPayableFullScreen = true
            }
        } else if (intent?.getBooleanExtra("widget_show_all_payables", false) == true) {
            intent.removeExtra("widget_show_all_payables")
            selectedPayableFilter = PayableFilter.All
            showViewPayableFullScreen = false
            showPayablesFullScreen = true
        } else {
            // Legacy fallback if pending_payable_id was stored in prefs
            val prefs = context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("should_open_payable", false)) {
                val payableId = prefs.getString("pending_payable_id", null)
                prefs.edit {
                    remove("pending_payable_id")
                    putBoolean("should_open_payable", false)
                }
                payableId?.let { id ->
                    val payable = payableRepository.getPayableById(id)
                    payable?.let {
                        pendingSavedPayables[it.id] = it
                        selectedPayableId = it.id
                        showViewPayableFullScreen = true
                    }
                }
            }
        }
    }

    LaunchedEffect(shortcutAddPayableNonce) {
        if (shortcutAddPayableNonce > lastHandledShortcutAddNonce) {
            lastHandledShortcutAddNonce = shortcutAddPayableNonce
            showAddSheet = false
            showHideSheet = false
            showEditCategoryFullScreen = false
            showCustomIconsFullScreen = false
            showViewPayableFullScreen = false
            showPayablesFullScreen = false
            selectedPayableId = null
            addPayableSessionId++
            showAddPayableFullScreen = true
        }
    }
    
    // State for animated deletion
    val categoriesBeingDeleted = remember { mutableStateListOf<String>() }
    
    // State for delete confirmation dialog
    var showDeleteConfirmDialog by remember { mutableStateOf(value = false) }
    var categoryToDeleteId by remember { mutableStateOf<String?>(null) }

    // Preserve scroll position across navigation
    val lazyListState = rememberSaveable(saver = LazyListState.Saver) {
        LazyListState()
    }

    // Load categories from database
    val categories by repository.getAllCategories().collectAsState(initial = repository.cachedCategories)
    
    // Load all payables - SINGLE SOURCE OF TRUTH
    val allPayablesEntities by payableRepository.getAllPayables().collectAsState(initial = payableRepository.cachedPayables)

    // Evict optimistic in-memory overrides once Room Flow emits the updated/deleted state
    LaunchedEffect(allPayablesEntities) {
        val entitiesById = allPayablesEntities.associateBy(Payable::id)
        val savedIterator = pendingSavedPayables.entries.iterator()
        while (savedIterator.hasNext()) {
            val (id, pending) = savedIterator.next()
            val emitted = entitiesById[id]
            if ((emitted != null) && (emitted.updatedAt >= pending.updatedAt)) {
                savedIterator.remove()
            }
        }
        pendingDeletedPayableIds.removeAll { id -> id !in entitiesById }
    }

    val mergedPayablesEntities by remember {
        derivedStateOf {
            val deletedIds = pendingDeletedPayableIds.toSet()
            val mergedById = LinkedHashMap<String, Payable>()
            for (entity in allPayablesEntities) {
                if (entity.id !in deletedIds) {
                    mergedById[entity.id] = entity
                }
            }
            for ((id, pending) in pendingSavedPayables) {
                if (id !in deletedIds) {
                    val existing = mergedById[id]
                    if ((existing == null) || (pending.updatedAt > existing.updatedAt)) {
                        mergedById[id] = pending
                    }
                }
            }
            mergedById.values.sortedBy(Payable::billingDateMillis)
        }
    }
    
    // Derive UI models and lists in memory, enriched with currency conversion
    // Using derivedStateOf to ensure proper reactivity when exchangeRatesMap changes
    val allPayablesData by remember {
        derivedStateOf {
            mergedPayablesEntities.map { entity ->
                entity.toEnrichedPayableItemData(mainCurrency, exchangeRatesMap)
            }
        }
    }

    val selectedPayable by remember {
        derivedStateOf {
            selectedPayableId?.let { id -> allPayablesData.find { (payableId) -> payableId == id } }
        }
    }
    var lastViewedPayable by remember { mutableStateOf<PayableItemData?>(null) }
    SideEffect {
        val current = selectedPayable
        if (current != null) {
            lastViewedPayable = current
        } else if (selectedPayableId == null) {
            lastViewedPayable = null
        }
    }
    
    // Derived: Active Payables (Not paused, Not finished)
    val activePayablesUI by remember { 
        derivedStateOf { allPayablesData.filter(::isActivePayable) }
    }

    val dashboardInsightsSummaryState = remember {
        derivedStateOf { SpendingInsightsCalculator.summarizeForDashboard(activePayablesUI) }
    }
    
    // Derived: Paused Payables (strictly mutually exclusive with finished)
    val pausedPayablesUI by remember { 
        derivedStateOf { allPayablesData.filter(::isPausedOnlyPayable) }
    }
    
    // Derived: Finished Payables
    val finishedPayablesUI by remember { 
        derivedStateOf { allPayablesData.filter(PayableItemData::isFinished) }
    }
    
    // Derived: Payables Due This Week
    val payablesDueThisWeek by remember { 
        derivedStateOf {
            val todayEpoch = LocalDate.now().toEpochDay()
            val endOfWeekEpoch = todayEpoch + 6
            activePayablesUI.filter { payable ->
                isPayableDueInRange(payable, todayEpoch, endOfWeekEpoch)
            }
        }
    }
    
    // Derived: Payables Due This Month
    val payablesDueThisMonth by remember { 
        derivedStateOf {
            val today = LocalDate.now()
            val todayEpoch = today.toEpochDay()
            val endOfMonthEpoch = today.withDayOfMonth(today.lengthOfMonth()).toEpochDay()
            activePayablesUI.filter { payable ->
                isPayableDueInRange(payable, todayEpoch, endOfMonthEpoch)
            }
        }
    }
    
    // Derived: Upcoming Payments for carousel (all payables due this month, sorted by due date)
    val upcomingPaymentsUI by remember {
        derivedStateOf {
            payablesDueThisMonth.sortedBy(PayableItemData::nextDueDateMillis)
        }
    }
    
    // Calculate dynamic counts directly from UI data to ensure accuracy
    val counts = remember(activePayablesUI, categories) {
        // Single pass: group payables by category and count
        val grouped = activePayablesUI.groupingBy(PayableItemData::category).eachCount()
        
        // Ensure all categories exist in map (even with 0 count)
        categories.associateBy(CategoryData::name) { (name) -> grouped[name] ?: 0 }
    }
    
    // Calculate overview counts
    val overviewCounts = remember(activePayablesUI, payablesDueThisWeek, payablesDueThisMonth) {
        mapOf(
            "All" to activePayablesUI.size,
            "This Week" to payablesDueThisWeek.size,
            "This Month" to payablesDueThisMonth.size,
        )
    }
    
    // Update categories with real counts
    val categoriesWithCounts = remember(categories, counts) {
        categories.map { category ->
            val count = counts[category.name] ?: 0
            category.copy(count = count.toString())
        }
    }
    
    // Maintain mutable list for live UI reordering without resetting mid-drag on Flow emissions
    val mutableCategories = remember {
        mutableStateListOf<CategoryData>().apply { addAll(categoriesWithCounts) }
    }
    val reorderableCategoryIds by remember {
        derivedStateOf { mutableCategories.mapTo(HashSet(), CategoryData::id) }
    }
    var pendingCommittedCategoryIds by remember { mutableStateOf<List<String>?>(null) }

    val persistCategoryOrder: () -> Unit = remember(repository, coroutineScope) {
        {
            val orderedIds = mutableCategories.map(CategoryData::id)
            pendingCommittedCategoryIds = orderedIds
            coroutineScope.launch {
                try {
                    repository.reorderCategories(orderedIds)
                } catch (_: Exception) {
                    if (pendingCommittedCategoryIds == orderedIds) {
                        pendingCommittedCategoryIds = null
                    }
                }
            }
        }
    }

    val categoryReorderState = rememberLazyListReorderState(
        listState = lazyListState,
        isReorderableKey = { key -> key in reorderableCategoryIds },
        sectionHeaderKey = "categories_header",
        onMoveKeys = { fromKey, toKey ->
            val fromIdx = mutableCategories.indexOfFirst { (_, _, _, _, id) -> id == fromKey }
            val toIdx = mutableCategories.indexOfFirst { (_, _, _, _, id) -> id == toKey }
            mutableCategories.moveItem(fromIdx, toIdx)
        },
        onCommit = persistCategoryOrder,
    )

    LaunchedEffect(categoriesWithCounts, categoryReorderState.isDragging) {
        if (categoryReorderState.isDragging) return@LaunchedEffect
        val incomingIds = categoriesWithCounts.map(CategoryData::id)
        pendingCommittedCategoryIds?.let { pendingIds ->
            if (incomingIds == pendingIds) {
                pendingCommittedCategoryIds = null
            } else {
                // Keep optimistic order until Room emits the committed order; still refresh counts
                val byId = categoriesWithCounts.associateBy(CategoryData::id)
                for (i in mutableCategories.indices) {
                    byId[mutableCategories[i].id]?.let { mutableCategories[i] = it }
                }
                return@LaunchedEffect
            }
        }
        if (mutableCategories.toList() != categoriesWithCounts) {
            mutableCategories.clear()
            mutableCategories.addAll(categoriesWithCounts)
        }
    }

    LaunchedEffect(isEditingCategories) {
        if (!isEditingCategories) {
            categoryReorderState.cancelWithoutCommit()
        }
    }
    
    // Simplified screen state to prevent overlapping renders
    val currentEditScreen by remember {
        derivedStateOf {
            when {
                showCustomIconsFullScreen -> EditScreenState.CustomIcons
                showEditCategoryFullScreen -> EditScreenState.EditCategory
                showAddPayableFullScreen -> EditScreenState.AddPayable
                showViewPayableFullScreen -> EditScreenState.ViewPayable
                showPayablesFullScreen -> EditScreenState.Payables
                else -> EditScreenState.None
            }
        }
    }
    
    // Clean transition logic - removed complex LaunchedEffect

    // Clear transient sub-screen state only after exit transitions complete so exiting screens never flash blank
    LaunchedEffect(currentEditScreen, showPayablesFullScreen, isDualPane) {
        delay(350.milliseconds)
        if ((currentEditScreen != EditScreenState.ViewPayable) && (currentEditScreen != EditScreenState.AddPayable)) {
            selectedPayableId = null
        }
        if ((currentEditScreen != EditScreenState.EditCategory) && (currentEditScreen != EditScreenState.CustomIcons)) {
            editingCategoryId = null
            lastEditedCategory = null
        }
        if (!isDualPane && !showPayablesFullScreen && (currentEditScreen != EditScreenState.Payables)) {
            editScreenStateHolder.removeState(EditScreenState.Payables)
        }
        if (currentEditScreen != EditScreenState.AddPayable) {
            editScreenStateHolder.removeState(EditScreenState.AddPayable)
        }
    }

    val titleTransitionState = rememberDashboardTitleTransitionState(lazyListState = lazyListState)
    rememberDashboardTitleMagnetEffect(
        lazyListState = lazyListState,
        enabled = !isEditingCategories,
    )
    val titleFlingBehavior = rememberDashboardTitleFlingBehavior(
        lazyListState = lazyListState,
        enabled = !isEditingCategories,
    )
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    fun openFilter(filter: PayableFilter) {
        selectedPayableFilter = filter
        showCustomIconsFullScreen = false
        showEditCategoryFullScreen = false
        showAddPayableFullScreen = false
        showViewPayableFullScreen = false
        showPayablesFullScreen = true
    }

    val dashboardPaneContent: @Composable (Boolean) -> Unit = { highlightSelection ->
        val activeFilterForHighlight = if (highlightSelection) selectedPayableFilter else null
        AppTopBarScaffold(
            scrollBehavior = topBarScrollBehavior,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    snackbar = { snackbarData ->
                        Snackbar(
                            snackbarData = snackbarData,
                            containerColor = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                            actionColor = MaterialTheme.colorScheme.inversePrimary,
                        )
                    },
                )
            },
            topBar = {
                DashboardFluidTopBar(
                    isEditingCategories = isEditingCategories,
                    titleTransitionState = titleTransitionState,
                    scrollBehavior = topBarScrollBehavior,
                    actions = {
                        if (isEditingCategories) {
                            AppTextButton(
                                onClick = { isEditingCategories = false },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(R.string.dash_done))
                            }
                        } else if (!isDualPane) {
                            AppTopBarOverflowMenu(
                                expanded = showMenu,
                                onExpandedChange = { showMenu = it },
                                contentDescription = stringResource(R.string.dash_cd_more),
                            ) {
                                AppOverflowMenuItem(
                                    text = stringResource(R.string.dash_menu_add),
                                    onClick = {
                                        showMenu = false
                                        showAddSheet = true
                                    },
                                )
                                AppOverflowMenuItem(
                                    text = stringResource(R.string.dash_menu_hide_panel),
                                    onClick = {
                                        showMenu = false
                                        showHideSheet = true
                                    },
                                )
                                AppOverflowMenuItem(
                                    text = stringResource(R.string.dash_menu_settings),
                                    onClick = {
                                        showMenu = false
                                        onOpenSettings()
                                    },
                                )
                            }
                        }
                    },
                )
            },
        ) { paddingValues ->
            val bottomClearance = appBarScreenBottomPadding()

            LazyColumn(
                state = lazyListState, // Preserve scroll position
                flingBehavior = titleFlingBehavior,
                modifier = modifier
                    .fillMaxSize()
                    .padding(top = paddingValues.calculateTopPadding()),
                contentPadding = PaddingValues(
                    bottom = bottomClearance,
                ),
            ) {
                // Overview Section
                item(key = "overview_section", contentType = "overview_section") {
                    DashboardEditFocusSection(dimmed = isEditingCategories) {
                        OverviewSection(
                            titleTransitionState = titleTransitionState,
                            onAllClick = { openFilter(PayableFilter.All) },
                            onThisWeekClick = { openFilter(PayableFilter.ThisWeek) },
                            onThisMonthClick = { openFilter(PayableFilter.ThisMonth) },
                            overviewCounts = overviewCounts,
                            selectedOverviewKey = when (activeFilterForHighlight) {
                                is PayableFilter.All -> "All"
                                is PayableFilter.ThisWeek -> "This Week"
                                is PayableFilter.ThisMonth -> "This Month"
                                else -> null
                            },
                            enabled = !isEditingCategories,
                        )
                    }
                }

                // Upcoming Payments - After overview, before categories
                if (!hideUpcomingPayments && upcomingPaymentsUI.isNotEmpty()) {
                    item(key = "upcoming_payments", contentType = "upcoming_payments") {
                        DashboardEditFocusSection(dimmed = isEditingCategories) {
                            UpcomingPaymentsCarousel(
                                upcomingPayments = upcomingPaymentsUI,
                                mainCurrency = mainCurrency,
                                enabled = !isEditingCategories,
                            ) { (payableId) ->
                                selectedPayableId = payableId
                                showAddPayableFullScreen = false
                                showEditCategoryFullScreen = false
                                showCustomIconsFullScreen = false
                                showViewPayableFullScreen = true
                            }
                        }
                    }
                }

                // Categories Section (flattened into LazyColumn for animateItem + hold-and-drag reorder)
                if (!hideCategories) {
                    categoriesSection(
                        categories = mutableCategories,
                        isEditing = isEditingCategories,
                        categoriesBeingDeleted = categoriesBeingDeleted,
                        reorderState = categoryReorderState,
                        selectedCategoryName = (activeFilterForHighlight as? PayableFilter.Category)?.categoryName,
                        onEdit = { index ->
                            if (index in mutableCategories.indices) {
                                editingCategoryId = mutableCategories[index].id
                                showEditCategoryFullScreen = true
                            }
                        },
                        onDelete = { index ->
                            if (index in mutableCategories.indices) {
                                categoryToDeleteId = mutableCategories[index].id
                                showDeleteConfirmDialog = true
                            }
                        },
                        onCategoryClick = { categoryName ->
                            openFilter(PayableFilter.Category(categoryName))
                        },
                        onEnterEditMode = {
                            isEditingCategories = true
                        },
                    ) { fromIdx, toIdx ->
                        if (mutableCategories.moveItem(fromIdx, toIdx)) {
                            persistCategoryOrder()
                        }
                    }
                }

                // Insights Preview Card + AI Savings Advisor Card
                if (!hideInsights) {
                    item(key = "insights_preview", contentType = "insights_preview") {
                        val (monthlyTotal, activeCount, topCategoryName) = dashboardInsightsSummaryState.value
                        DashboardEditFocusSection(dimmed = isEditingCategories) {
                            InsightsPreviewCard(
                                onClick = onOpenInsights,
                                onOpenAiAdvisor = onOpenAiAdvisor,
                                onOpenPriceTracker = onOpenPriceTracker,
                                monthlyTotal = monthlyTotal,
                                mainCurrency = mainCurrency,
                                topCategoryName = topCategoryName,
                                activeCount = activeCount,
                                priceAlertCount = activePriceAlertCount,
                                enabled = !isEditingCategories,
                            )
                        }
                    }
                }

                // Paused/Finished Section
                if (!hidePausedFinished) {
                    item(key = "paused_finished", contentType = "paused_finished") {
                        DashboardEditFocusSection(dimmed = isEditingCategories) {
                            PausedFinishedSection(
                                pausedPayables = pausedPayablesUI,
                                finishedPayables = finishedPayablesUI,
                                selectedStatusKey = when (activeFilterForHighlight) {
                                    is PayableFilter.Paused -> "Paused"
                                    is PayableFilter.Finished -> "Finished"
                                    else -> null
                                },
                                enabled = !isEditingCategories,
                                onPausedClick = {
                                    if (pausedPayablesUI.isNotEmpty()) {
                                        openFilter(PayableFilter.Paused)
                                    }
                                },
                            ) {
                                if (finishedPayablesUI.isNotEmpty()) {
                                    openFilter(PayableFilter.Finished)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val subScreenContent: @Composable (EditScreenState, Boolean) -> Unit = { screenState, embeddedInRightPane ->
        when (screenState) {
            EditScreenState.None -> {
                dashboardPaneContent(false)
            }
            EditScreenState.EditCategory -> {
                val liveCategory = editingCategoryId?.let { id ->
                    mutableCategories.find { (_, _, _, _, catId) -> catId == id }
                }
                liveCategory?.let {
                    lastEditedCategory = it
                }
                val editingCategory = liveCategory ?: lastEditedCategory
                if (editingCategory != null) {
                    AddCategoryScreen(
                        onBack = {
                            showEditCategoryFullScreen = false
                        },
                        onSave = { updated ->
                            app.applicationScope.launch {
                                repository.updateCategory(updated)
                            }
                            showEditCategoryFullScreen = false
                        },
                        onOpenCustomIcons = { showCustomIconsFullScreen = true },
                        initialCategory = editingCategory,
                        titleText = stringResource(R.string.dash_edit_category_title),
                    )
                } else {
                    LaunchedEffect(mutableCategories.size, editingCategoryId) {
                        if (mutableCategories.isNotEmpty()) {
                            showEditCategoryFullScreen = false
                        }
                    }
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (mutableCategories.isEmpty()) {
                            AppLoadingIndicator()
                        } else {
                            Box(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
            EditScreenState.CustomIcons -> {
                CustomIconsScreen(
                    onBack = {
                        showCustomIconsFullScreen = false
                    },
                )
            }
            EditScreenState.AddPayable -> {
                val editingPayable = selectedPayable ?: lastViewedPayable?.takeIf { (id) -> id == selectedPayableId }
                AddPayableScreen(
                    onBack = {
                        showAddPayableFullScreen = false
                        if (selectedPayableId != null) {
                            showViewPayableFullScreen = true
                        }
                    },
                    onSave = { savedPayable ->
                        val wasEditing = selectedPayableId != null
                        if (savedPayable != null) {
                            pendingSavedPayables[savedPayable.id] = savedPayable
                            if (wasEditing) {
                                selectedPayableId = savedPayable.id
                                showViewPayableFullScreen = true
                            }
                        }
                        showAddPayableFullScreen = false
                    },
                    payableRepository = payableRepository,
                    categoryRepository = repository,
                    customPaymentMethodRepository = customPaymentMethodRepository,
                    editingPayable = editingPayable,
                    formKey = "${editingPayable?.id ?: selectedPayableId ?: "new"}_$addPayableSessionId",
                )
            }
            EditScreenState.Payables -> {
                val sourcePayables = when (selectedPayableFilter) {
                    is PayableFilter.Paused -> pausedPayablesUI
                    is PayableFilter.Finished -> finishedPayablesUI
                    is PayableFilter.ThisWeek -> payablesDueThisWeek
                    is PayableFilter.ThisMonth -> payablesDueThisMonth
                    else -> activePayablesUI
                }

                val filteredPayables = remember(sourcePayables, selectedPayableFilter) {
                    when (val currentFilter = selectedPayableFilter) {
                        is PayableFilter.Category -> {
                            sourcePayables.filter { payable ->
                                matchesCategory(payable, currentFilter.categoryName)
                            }
                        }
                        else -> sourcePayables
                    }
                }

                val totalAmountLabel = when (selectedPayableFilter) {
                    is PayableFilter.All -> stringResource(R.string.dash_total_monthly_expenses)
                    is PayableFilter.ThisMonth -> stringResource(R.string.dash_total_remaining_this_month)
                    is PayableFilter.ThisWeek -> stringResource(R.string.dash_total_due_this_week)
                    is PayableFilter.Paused -> stringResource(R.string.dash_total_paused)
                    is PayableFilter.Finished -> stringResource(R.string.dash_total_finished)
                    is PayableFilter.Category -> stringResource(R.string.dash_total_category)
                }

                PayableScreen(
                    onBack = {
                        showPayablesFullScreen = false
                    },
                    onNavigateToAddPayable = {
                        selectedPayableId = null
                        addPayableSessionId++
                        showAddPayableFullScreen = true
                    },
                    onPayableClick = { (id) ->
                        selectedPayableId = id
                        showViewPayableFullScreen = true
                    },
                    onMarkAsPaid = if ((selectedPayableFilter !is PayableFilter.Paused) && (selectedPayableFilter !is PayableFilter.Finished)) {
                        { (id) ->
                            coroutineScope.launch {
                                payableRepository.markAsPaid(id, repository)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        }
                    } else {
                        null
                    },
                    payables = filteredPayables,
                    screenTitle = selectedPayableFilter.localizedTitle(),
                    totalAmountLabel = totalAmountLabel,
                    mainCurrency = mainCurrency,
                    isPausedList = selectedPayableFilter is PayableFilter.Paused,
                    isFinishedList = selectedPayableFilter is PayableFilter.Finished,
                    showBackButton = !embeddedInRightPane,
                    onOpenAddSheet = if (embeddedInRightPane) {
                        { showAddSheet = true }
                    } else {
                        null
                    },
                    onOpenHidePanel = if (embeddedInRightPane) {
                        { showHideSheet = true }
                    } else {
                        null
                    },
                    onOpenSettings = if (embeddedInRightPane) {
                        onOpenSettings
                    } else {
                        null
                    },
                )
            }
            EditScreenState.ViewPayable -> {
                val displayPayable = selectedPayable ?: lastViewedPayable?.takeIf { (id) -> id == selectedPayableId }
                displayPayable?.let { payable ->
                    ViewPayableScreen(
                        payable = payable,
                        customPaymentMethodRepository = customPaymentMethodRepository,
                        onBack = {
                            showViewPayableFullScreen = false
                        },
                        onEdit = {
                            addPayableSessionId++
                            showAddPayableFullScreen = true
                        },
                        onDuplicate = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.duplicatePayable(payable.id, repository)?.let { duplicated ->
                                    pendingSavedPayables[duplicated.id] = duplicated
                                }
                            }
                        },
                        onMarkAsPaid = {
                            coroutineScope.launch {
                                payableRepository.markAsPaid(payable.id, repository)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onMarkAsUnpaid = {
                            coroutineScope.launch {
                                payableRepository.markAsUnpaid(payable.id, repository)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onPause = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.pausePayable(payable.id, repository)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onUnpause = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.unpausePayable(payable.id, repository)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onFinish = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.finishPayable(payable.id, repository)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onUnfinish = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.unfinishPayable(payable.id, repository)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                    ) {
                        val idToDelete = payable.id
                        pendingDeletedPayableIds.add(idToDelete)
                        pendingSavedPayables.remove(idToDelete)
                        showViewPayableFullScreen = false
                        coroutineScope.launch {
                            payableRepository.deletePayable(idToDelete, repository)
                        }
                    }
                } ?: run {
                    LaunchedEffect(Unit) {
                        showViewPayableFullScreen = false
                    }
                }
            }
        }
    }

    // Complete screen management: hinge-aware dual-pane when unfolded, single-pane on compact screens
    if (isDualPane) {
        val rightPaneState = if (currentEditScreen == EditScreenState.None) {
            EditScreenState.Payables
        } else {
            currentEditScreen
        }
        AdaptiveTwoPaneLayout(
            adaptiveInfo = adaptiveInfo,
            firstPaneWeight = 0.5f,
            firstPane = {
                dashboardPaneContent(true)
            },
            secondPane = {
                AnimatedContent(
                    targetState = rightPaneState,
                    transitionSpec = AppTransitions.materialSharedAxisHorizontal(
                        isForward = { initial, target ->
                            routeDepthForEditScreen(target) > routeDepthForEditScreen(initial)
                        },
                        clip = true,
                    ),
                    contentKey = { it },
                    modifier = Modifier.fillMaxSize(),
                ) { screenState ->
                    editScreenStateHolder.SaveableStateProvider(screenState) {
                        subScreenContent(screenState, true)
                    }
                }
            },
        )
    } else {
        AnimatedContent(
            targetState = currentEditScreen,
            transitionSpec = AppTransitions.materialSharedAxisHorizontal(
                isForward = { initial, target ->
                    routeDepthForEditScreen(target) > routeDepthForEditScreen(initial)
                },
                clip = false,
            ),
            contentKey = { it },
            modifier = Modifier.fillMaxSize(),
        ) { screenState ->
            editScreenStateHolder.SaveableStateProvider(screenState) {
                subScreenContent(screenState, false)
            }
        }
    }

    // Add New bottom sheet (Material 3 Modal Bottom Sheet)
    if (showAddSheet) {
        AppModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            shape = topSheetShape(LocalAppDimensions.current.radii.sheetTop),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            AddNewSheetContent(
                onAddPayable = {
                    showAddSheet = false
                    selectedPayableId = null
                    addPayableSessionId++
                    showAddPayableFullScreen = true
                },
            ) {
                showAddSheet = false
                onOpenAddCategory()
            }
        }
    }

    // Hide Panel bottom sheet
    if (showHideSheet) {
        AppModalBottomSheet(
            onDismissRequest = { showHideSheet = false },
            shape = topSheetShape(LocalAppDimensions.current.radii.sheetTop),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            HidePanelSheetContent(
                hideCategories = hideCategories,
                onToggleCategories = {
                    hideCategories = it
                    settingsManager.setDashboardHideCategories(it)
                },
                hidePausedFinished = hidePausedFinished,
                onTogglePausedFinished = {
                    hidePausedFinished = it
                    settingsManager.setDashboardHidePausedFinished(it)
                },
                hideInsights = hideInsights,
                onToggleInsights = {
                    hideInsights = it
                    settingsManager.setDashboardHideInsights(it)
                },
                hideUpcomingPayments = hideUpcomingPayments,
            ) {
                hideUpcomingPayments = it
                settingsManager.setDashboardHideUpcomingPayments(it)
            }
        }
    }

    // Combined back handler: sub-screens first, then edit mode, then double-back exit
    BackHandler(enabled = true) {
        val hasPoppableSubScreen = when {
            currentEditScreen == EditScreenState.None -> false
            isDualPane && (currentEditScreen == EditScreenState.Payables) -> false
            else -> true
        }
        when {
            hasPoppableSubScreen -> {
                android.util.Log.d("DashboardBackHandler", "Handling navigation: $currentEditScreen")
                when (currentEditScreen) {
                    EditScreenState.CustomIcons -> {
                        // Return to EditCategory by disabling CustomIcons only
                        showCustomIconsFullScreen = false
                    }
                    EditScreenState.EditCategory -> {
                        // Return to Dashboard by disabling EditCategory
                        showEditCategoryFullScreen = false
                    }
                    EditScreenState.AddPayable -> {
                        showAddPayableFullScreen = false
                        // Return to ViewPayableScreen if we came from there (selectedPayableId exists)
                        // Otherwise return to Payables screen
                        if (selectedPayableId != null) {
                            showViewPayableFullScreen = true
                        }
                    }
                    EditScreenState.ViewPayable -> {
                        // Return to whichever screen opened ViewPayable (Payables or Dashboard)
                        showViewPayableFullScreen = false
                    }
                    EditScreenState.Payables -> {
                        showPayablesFullScreen = false
                    }
                    else -> {} // EditScreenState.None - handled in next branch
                }
            }
            isEditingCategories -> {
                categoryReorderState.cancelWithoutCommit()
                isEditingCategories = false
            }
            else -> {
                // Double-back to exit on Dashboard
                val currentTime = System.currentTimeMillis()
                if ((currentTime - lastBackPressTime) < backPressTimeout) {
                    // Second press within timeout - exit app
                    onBack()
                } else {
                    // First press - show snackbar
                    lastBackPressTime = currentTime
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.dash_press_back_to_exit),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            }
        }
    }

    // Delete confirmation dialog
    val categoryToDelete = if (showDeleteConfirmDialog) {
        categoryToDeleteId?.let { id -> mutableCategories.find { (_, _, _, _, catId) -> catId == id } }
    } else {
        null
    }
    if (categoryToDelete != null) {
        val deleteCategoryName = categoryToDelete.name
        val deleteCategoryId = categoryToDelete.id
        
        fun closeDialog() {
            showDeleteConfirmDialog = false
            categoryToDeleteId = null
        }
        
        val localizedDeleteCategoryName = LocalizedLabelMapper.categoryLabel(deleteCategoryName)
        AppAlertDialog(
            onDismissRequest = { closeDialog() },
            title = { Text(stringResource(R.string.dash_delete_category_title)) },
            text = { Text(stringResource(R.string.dash_delete_category_message, localizedDeleteCategoryName)) },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        categoriesBeingDeleted.add(deleteCategoryId)
                        app.applicationScope.launch {
                            delay(300.milliseconds)
                            repository.deleteCategory(deleteCategoryId)
                            withContext(Dispatchers.Main) {
                                categoriesBeingDeleted.remove(deleteCategoryId)
                            }
                        }
                        closeDialog()
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.dash_delete))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { closeDialog() },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.dash_cancel))
                }
            },
        )
    }
}


@Composable
private fun DashboardFluidTopBar(
    isEditingCategories: Boolean,
    titleTransitionState: State<DashboardTitleTransitionState>,
    scrollBehavior: TopAppBarScrollBehavior,
    actions: @Composable RowScope.() -> Unit,
) {
    val isScrolledBarTitleVisible by remember(titleTransitionState) {
        derivedStateOf { titleTransitionState.value.topBarAlpha >= 0.5f }
    }
    val isBarTitleVisible = isEditingCategories || isScrolledBarTitleVisible
    val motionScheme = MaterialTheme.motionScheme
    TopAppBar(
        scrollBehavior = scrollBehavior,
        title = {
            AnimatedContent(
                targetState = isEditingCategories,
                transitionSpec = {
                    val spatialSpec = motionScheme.defaultSpatialSpec<IntOffset>()
                    val effectsSpec = motionScheme.defaultEffectsSpec<Float>()
                    if (targetState) {
                        (slideInVertically(animationSpec = spatialSpec) { it / 3 } +
                            fadeIn(animationSpec = effectsSpec)) togetherWith
                            (slideOutVertically(animationSpec = spatialSpec) { -it / 3 } +
                                fadeOut(animationSpec = effectsSpec))
                    } else {
                        (slideInVertically(animationSpec = spatialSpec) { -it / 3 } +
                            fadeIn(animationSpec = effectsSpec)) togetherWith
                            (slideOutVertically(animationSpec = spatialSpec) { it / 3 } +
                                fadeOut(animationSpec = effectsSpec))
                    }
                },
                label = "dashboardTopBarTitleMode",
            ) { editing ->
                Text(
                    text = if (editing) {
                        stringResource(R.string.dash_categories_edit_mode)
                    } else {
                        stringResource(R.string.dash_title_payables)
                    },
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .then(if (!isBarTitleVisible) Modifier.clearAndSetSemantics {} else Modifier)
                        .dashboardTopBarTitleMotion(
                            transitionState = titleTransitionState,
                            forceVisible = editing,
                        ),
                )
            }
        },
        actions = actions,
        colors = appTransparentTopAppBarColors(),
    )
}

@Composable
private fun DashboardEditFocusSection(
    dimmed: Boolean,
    content: @Composable () -> Unit,
) {
    val contentAlpha by animateFloatAsState(
        targetValue = if (dimmed) 0.30f else 1f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "dashboardEditFocusAlpha",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = contentAlpha }
            .then(if (dimmed) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        content()
    }
}

@Composable
fun OverviewSection(
    titleTransitionState: State<DashboardTitleTransitionState> = remember {
        mutableStateOf(computeDashboardTitleTransition(0f))
    },
    onAllClick: () -> Unit = {},
    onThisWeekClick: () -> Unit = {},
    onThisMonthClick: () -> Unit = {},
    overviewCounts: Map<String, Int> = emptyMap(),
    selectedOverviewKey: String? = null,
    enabled: Boolean = true,
) {
    val (spacing, _, _, _, titleDimensions) = LocalAppDimensions.current
    val (titleTextStyle) = LocalDashboardTheme.current
    val hideHeroSemantics by remember(titleTransitionState) {
        derivedStateOf { titleTransitionState.value.heroAlpha < 0.05f }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md),
    ) {
        Text(
            text = stringResource(R.string.dash_title_payables),
            style = titleTextStyle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .then(if (hideHeroSemantics) Modifier.clearAndSetSemantics {} else Modifier)
                .dashboardHeroTitleMotion(titleTransitionState)
                .padding(
                    top = titleDimensions.payablesTitleTopPadding,
                    bottom = titleDimensions.payablesTitleToOverviewSpacing,
                ),
        )

        // Section Header
        AppSectionHeader(text = stringResource(R.string.dash_section_overview))

        // Overview Cards
        OverviewCard(
            title = stringResource(R.string.dash_overview_all),
            subtitle = stringResource(R.string.dash_overview_all_subtitle),
            count = (overviewCounts["All"] ?: 0).toString(),
            icon = Icons.Filled.Dashboard,
            isFirst = true,
            isLast = false,
            selected = selectedOverviewKey == "All",
            enabled = enabled,
            onClick = onAllClick,
        )

        OverviewCard(
            title = stringResource(R.string.dash_overview_this_week),
            subtitle = stringResource(R.string.dash_overview_this_week_subtitle),
            count = (overviewCounts["This Week"] ?: 0).toString(),
            icon = Icons.Filled.DateRange,
            isFirst = false,
            isLast = false,
            selected = selectedOverviewKey == "This Week",
            enabled = enabled,
            onClick = onThisWeekClick,
        )

        OverviewCard(
            title = stringResource(R.string.dash_overview_this_month),
            subtitle = stringResource(R.string.dash_overview_this_month_subtitle),
            count = (overviewCounts["This Month"] ?: 0).toString(),
            icon = Icons.Filled.CalendarToday,
            isFirst = false,
            isLast = true,
            selected = selectedOverviewKey == "This Month",
            enabled = enabled,
            onClick = onThisMonthClick,
        )
    }
}

@Composable
fun OverviewCard(
    title: String,
    subtitle: String,
    count: String,
    icon: ImageVector,
    isFirst: Boolean,
    isLast: Boolean,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit = {},
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }

    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        selected = selected,
        enabled = enabled,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Icon Container
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(R.string.dash_cd_overview, title),
                    modifier = Modifier.size(iconSizes.sm),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }

            // Text Content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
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

            // Count Badge
            if (count.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.secondaryContainer,
                            RoundedCornerShape(radii.badge),
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = count,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddNewSheetContent(
    onAddPayable: () -> Unit,
    onAddCategory: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md)
            .padding(bottom = spacing.lg),
    ) {
        // Header
        Text(
            text = stringResource(R.string.dash_add_new_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.dash_add_new_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(spacing.section))

        AddOptionCard(
            title = stringResource(R.string.dash_add_payable_title),
            subtitle = stringResource(R.string.dash_add_payable_subtitle),
            icon = Icons.Filled.Edit,
            badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
            badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            onClick = onAddPayable,
            isFirst = true,
            isLast = false,
        )
        AddOptionCard(
            title = stringResource(R.string.dash_add_category_title),
            subtitle = stringResource(R.string.dash_add_category_subtitle),
            icon = Icons.Filled.Category,
            badgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
            badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            onClick = onAddCategory,
            isFirst = false,
            isLast = true,
        )
    }
}

@Composable
private fun AddOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeContainerColor: Color,
    badgeContentColor: Color,
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val (_, _, iconSizes) = LocalAppDimensions.current
    AppSegmentedListItem(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        leadingContent = {
            AppIconBadge(backgroundColor = badgeContainerColor) {
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(R.string.dash_cd_add_item, title),
                    modifier = Modifier.size(iconSizes.sm),
                    tint = badgeContentColor,
                )
            }
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HideOptionCard(
    title: String,
    subtitle: String,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val (spacing) = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }
    AppGroupedCard(
        onClick = { onCheckedChange(!isChecked) },
        isFirst = isFirst,
        isLast = isLast,
        selected = isChecked,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f),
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
                checked = isChecked,
                onCheckedChange = onCheckedChange,
            )
        }
    }
}

@Composable
private fun HidePanelSheetContent(
    hideCategories: Boolean,
    onToggleCategories: (Boolean) -> Unit,
    hidePausedFinished: Boolean,
    onTogglePausedFinished: (Boolean) -> Unit,
    hideInsights: Boolean,
    onToggleInsights: (Boolean) -> Unit,
    hideUpcomingPayments: Boolean,
    onToggleUpcomingPayments: (Boolean) -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md)
            .padding(bottom = spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.dash_hide_panel_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.dash_hide_panel_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(spacing.section))

        HideOptionCard(
            title = stringResource(R.string.dash_hide_upcoming_title),
            subtitle = stringResource(R.string.dash_hide_upcoming_subtitle),
            isChecked = hideUpcomingPayments,
            onCheckedChange = onToggleUpcomingPayments,
            isFirst = true,
            isLast = false,
        )
        HideOptionCard(
            title = stringResource(R.string.dash_hide_categories_title),
            subtitle = stringResource(R.string.dash_hide_categories_subtitle),
            isChecked = hideCategories,
            onCheckedChange = onToggleCategories,
            isFirst = false,
            isLast = false,
        )
        HideOptionCard(
            title = stringResource(R.string.dash_hide_paused_finished_title),
            subtitle = stringResource(R.string.dash_hide_paused_finished_subtitle),
            isChecked = hidePausedFinished,
            onCheckedChange = onTogglePausedFinished,
            isFirst = false,
            isLast = false,
        )
        HideOptionCard(
            title = stringResource(R.string.dash_hide_insights_title),
            subtitle = stringResource(R.string.dash_hide_insights_subtitle),
            isChecked = hideInsights,
            onCheckedChange = onToggleInsights,
            isFirst = false,
            isLast = true,
        )
    }
}

fun LazyListScope.categoriesSection(
    categories: SnapshotStateList<CategoryData>,
    isEditing: Boolean,
    categoriesBeingDeleted: List<String>,
    reorderState: LazyListReorderState? = null,
    selectedCategoryName: String? = null,
    onEdit: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onCategoryClick: (String) -> Unit = {},
    onEnterEditMode: () -> Unit = {},
    onMoveAccessibility: ((fromIndex: Int, toIndex: Int) -> Unit)? = null,
) {
    // Section Header (Done button renders in Top App Bar during edit mode)
    item(key = "categories_header", contentType = "section_header") {
        val (spacing) = LocalAppDimensions.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = spacing.md,
                    start = spacing.md,
                    end = spacing.md,
                    bottom = spacing.cardToHeader,
                )
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dash_section_categories),
                style = LocalDashboardTheme.current.sectionHeaderTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(1.dp))
        }
    }

    // Categories List with M3 Expressive hold-and-drag reorder + animated deletion
    itemsIndexed(
        items = categories,
        key = { _, (_, _, _, _, id) -> id },
        contentType = { _, (_) -> "category_card" },
    ) { index, category ->
        val (spacing) = LocalAppDimensions.current
        val isBeingDeleted = category.id in categoriesBeingDeleted
        val isDragging = reorderState?.isItemDragging(category.id) == true
        val isDraggedOrSettling = reorderState?.isItemDraggedOrSettling(category.id) == true

        val isFirstCategory = index == 0
        val isLastCategory = index == categories.lastIndex
        val moveUpLabel = stringResource(R.string.dash_a11y_move_up)
        val moveDownLabel = stringResource(R.string.dash_a11y_move_down)
        val accessibilityActions = remember(
            isEditing,
            category.id,
            isFirstCategory,
            isLastCategory,
            onMoveAccessibility,
            moveUpLabel,
            moveDownLabel,
        ) {
            if (!isEditing || (onMoveAccessibility == null)) {
                emptyList()
            } else {
                buildList {
                    if (!isFirstCategory) {
                        add(
                            CustomAccessibilityAction(label = moveUpLabel) {
                                val currentIdx = categories.indexOfFirst { (_, _, _, _, id) -> id == category.id }
                                if (currentIdx > 0) {
                                    onMoveAccessibility(currentIdx, currentIdx - 1)
                                    true
                                } else {
                                    false
                                }
                            },
                        )
                    }
                    if (!isLastCategory) {
                        add(
                            CustomAccessibilityAction(label = moveDownLabel) {
                                val currentIdx = categories.indexOfFirst { (_, _, _, _, id) -> id == category.id }
                                if (currentIdx in (0 until categories.lastIndex)) {
                                    onMoveAccessibility(currentIdx, currentIdx + 1)
                                    true
                                } else {
                                    false
                                }
                            },
                        )
                    }
                }
            }
        }

        val itemModifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md)
            .zIndex(if (isDraggedOrSettling) 1f else 0f)
            .then(
                if (isEditing && !isDraggedOrSettling) {
                    Modifier.animateItem(
                        fadeInSpec = null,
                        fadeOutSpec = null,
                        placementSpec = spring(
                            dampingRatio = 0.92f,
                            stiffness = Spring.StiffnessMedium,
                            visibilityThreshold = IntOffset.VisibilityThreshold,
                        ),
                    )
                } else {
                    Modifier
                },
            )
            .graphicsLayer {
                // Read inside Draw pass so swapped layoutInfo.offset is already up to date (prevents 1-frame teleport)
                translationY = reorderState?.verticalOffsetForKey(category.id) ?: 0f
            }

        Box(modifier = itemModifier) {
            AnimatedVisibility(
                visible = !isBeingDeleted,
                exit = slideOutHorizontally(
                    targetOffsetX = { -it },
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing,
                    ),
                ) + fadeOut(
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = LinearOutSlowInEasing,
                    ),
                ) + scaleOut(
                    targetScale = 0.8f,
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing,
                    ),
                ),
            ) {
                CategoryCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (reorderState != null) {
                                Modifier.reorderableDragHandle(
                                    reorderState = reorderState,
                                    key = category.id,
                                    enabled = isEditing && !isBeingDeleted,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .semantics {
                            if (accessibilityActions.isNotEmpty()) {
                                customActions = accessibilityActions
                            }
                        },
                    category = category,
                    isFirst = index == 0,
                    isLast = index == categories.lastIndex,
                    isEditing = isEditing,
                    isDragging = isDragging,
                    selected = !isEditing && (selectedCategoryName == category.name),
                    onEdit = {
                        val currentIdx = categories.indexOfFirst { (_, _, _, _, id) -> id == category.id }
                        if (currentIdx >= 0) onEdit(currentIdx)
                    },
                    onDelete = {
                        val currentIdx = categories.indexOfFirst { (_, _, _, _, id) -> id == category.id }
                        if (currentIdx >= 0) onDelete(currentIdx)
                    },
                    onEnterEditMode = onEnterEditMode,
                ) { onCategoryClick(category.name) }
            }
        }
    }
}

@Composable
fun CategoryCard(
    modifier: Modifier = Modifier,
    category: CategoryData,
    isFirst: Boolean,
    isLast: Boolean,
    isEditing: Boolean,
    isDragging: Boolean = false,
    selected: Boolean = false,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onEnterEditMode: () -> Unit = {},
    onCategoryClick: () -> Unit = {},
) {

    val (spacing, radii, iconSizes, cardDimensions) = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current

    AppGroupedCard(
        onClick = if (!isEditing) onCategoryClick else { {} },
        onLongClick = if (!isEditing) {
            {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onEnterEditMode()
            }
        } else {
            null
        },
        isFirst = isFirst,
        isLast = isLast,
        selected = selected,
        enabled = !isEditing, // Disable card navigation click in edit mode; hold-and-drag takes over
        isDragging = isDragging,
        // Keep vertical spacing uniform across every category card in edit mode so bottom-slot swaps never twitch height
        bottomGap = if (isLast && !isEditing) 0.dp else cardDimensions.stackedGap,
        modifier = modifier,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val displayCategoryName = LocalizedLabelMapper.categoryLabel(category.name)
            // Category icon (always show, regardless of edit mode)
            AppIconBadge(
                backgroundColor = category.color.copy(alpha = 0.18f),
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = stringResource(R.string.dash_cd_category, displayCategoryName),
                    modifier = Modifier.size(iconSizes.sm),
                    tint = category.color,
                )
            }

            // Category Name
            AppHoldMarqueeText(
                text = displayCategoryName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            )

            AnimatedContent(
                targetState = isEditing,
                transitionSpec = {
                    val duration = 220
                    (slideInHorizontally(animationSpec = tween(duration)) { it / 4 } +
                        fadeIn(animationSpec = tween(duration / 2))) togetherWith
                        (slideOutHorizontally(animationSpec = tween(duration)) { -it / 4 } +
                            fadeOut(animationSpec = tween(duration / 2)))
                },
                label = "trailingEditSwap",
                contentKey = { editing -> if (editing) "edit_buttons" else "count_badge" },
            ) { editing ->
                if (!editing) {
                    // Show count badge when not editing
                    Box(
                        modifier = Modifier
                            .background(
                                category.color.copy(alpha = 0.18f),
                                RoundedCornerShape(radii.badge),
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = category.count,
                            style = MaterialTheme.typography.labelLarge,
                            color = category.color,
                        )
                    }
                } else {
                    // Show edit/delete buttons and drag indicator grip when editing
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onEdit,
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(iconSizes.badgeContainer),
                            ) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = stringResource(R.string.dash_cd_edit_category, displayCategoryName),
                                    modifier = Modifier.size(iconSizes.sm),
                                )
                            }
                            IconButton(
                                onClick = onDelete,
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(iconSizes.badgeContainer),
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.dash_cd_delete_category, displayCategoryName),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(iconSizes.sm),
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = null,
                                tint = if (isDragging) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                },
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .size(iconSizes.sm),
                            )
                        }
                    }
                }
            }
        }
    }
}

// Removed unused EditCategorySheetContent after migrating to full-screen editor

@Composable
fun PausedFinishedSection(
    pausedPayables: List<PayableItemData> = emptyList(),
    finishedPayables: List<PayableItemData> = emptyList(),
    selectedStatusKey: String? = null,
    enabled: Boolean = true,
    onPausedClick: () -> Unit = {},
    onFinishedClick: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.section, start = spacing.md, end = spacing.md),
    ) {
        // Section Header
        AppSectionHeader(text = stringResource(R.string.dash_section_paused_finished))

        // Paused Card
        StatusCard(
            title = stringResource(R.string.dash_status_paused),
            subtitle = stringResource(R.string.dash_status_paused_subtitle),
            count = pausedPayables.size.toString(),
            icon = Icons.Filled.Pause,
            color = MaterialTheme.colorScheme.tertiary,
            isFirst = true,
            isLast = false,
            selected = selectedStatusKey == "Paused",
            enabled = enabled,
            onClick = onPausedClick,
        )

        // Finished Card
        StatusCard(
            title = stringResource(R.string.dash_status_finished),
            subtitle = stringResource(R.string.dash_status_finished_subtitle),
            count = finishedPayables.size.toString(),
            icon = Icons.Filled.CheckCircle,
            color = MaterialTheme.colorScheme.secondary,
            isFirst = false,
            isLast = true,
            selected = selectedStatusKey == "Finished",
            enabled = enabled,
            onClick = onFinishedClick,
        )
    }
}

@Composable
fun StatusCard(
    title: String,
    subtitle: String,
    count: String,
    icon: ImageVector,
    color: Color,
    isFirst: Boolean,
    isLast: Boolean,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit = {},
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }

    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        selected = selected,
        enabled = enabled,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Icon badge aligned with Dashboard category & overview rows
            AppIconBadge(backgroundColor = color.copy(alpha = 0.18f)) {
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(R.string.dash_cd_status, title),
                    modifier = Modifier.size(iconSizes.sm),
                    tint = color,
                )
            }

            // Text Content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AppHoldMarqueeText(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            // Count Badge
            if (count.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .background(
                            color.copy(alpha = 0.18f),
                            RoundedCornerShape(radii.badge),
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = count,
                        style = MaterialTheme.typography.labelLargeEmphasized.withTabularNumbers(),
                        color = color,
                    )
                }
            }
        }
    }
}

// Data Classes
data class CategoryData(
    val name: String,
    val count: String,
    val color: Color,
    val icon: ImageVector,
    val id: String = UUID.randomUUID().toString(),
)


// Enum for edit screen states to avoid nested animation conflicts  
private enum class EditScreenState { None, EditCategory, CustomIcons, AddPayable, Payables, ViewPayable }

// Sealed class for payable filtering
private sealed class PayableFilter {
    object All : PayableFilter()
    object ThisWeek : PayableFilter()
    object ThisMonth : PayableFilter()
    object Paused : PayableFilter()
    object Finished : PayableFilter()
    data class Category(val categoryName: String) : PayableFilter()

    @Composable
    fun localizedTitle(): String = when (this) {
        All -> stringResource(R.string.dash_overview_all)
        ThisWeek -> stringResource(R.string.dash_overview_this_week)
        ThisMonth -> stringResource(R.string.dash_overview_this_month)
        Paused -> stringResource(R.string.dash_status_paused)
        Finished -> stringResource(R.string.dash_status_finished)
        is Category -> LocalizedLabelMapper.categoryLabel(categoryName)
    }
}

private fun payableEffectiveAmount(
    payable: PayableItemData,
    mainCurrency: String,
    locale: Locale,
): Double {
    return if (payable.currency.trim().equals(mainCurrency.trim(), ignoreCase = true)) {
        // Same currency as main, use original price
        CurrencyFormatter.parseAmount(payable.price, locale) ?: 0.0
    } else {
        // Exclude unconverted foreign payables from main-currency totals until rates are available
        payable.convertedPrice ?: 0.0
    }
}

// Helper function to calculate total monthly amount from payables in main currency
internal fun calculateTotalAmount(
    payables: List<PayableItemData>,
    mainCurrency: String,
    locale: Locale = Locale.getDefault(),
): String {
    if (payables.isEmpty()) return CurrencyFormatter.formatCurrency(0.0, mainCurrency, locale)

    return try {
        var total = 0.0
        for (payable in payables) {
            total += payableEffectiveAmount(payable, mainCurrency, locale)
        }

        CurrencyFormatter.formatCurrency(total, mainCurrency, locale)
    } catch (_: Exception) {
        CurrencyFormatter.formatCurrency(0.0, mainCurrency, locale)
    }
}

private fun routeDepthForEditScreen(screen: EditScreenState): Int = when (screen) {
    EditScreenState.None -> 0
    EditScreenState.EditCategory -> 1
    EditScreenState.Payables -> 1
    EditScreenState.ViewPayable -> 2  // Deeper than Payables for correct animation direction
    EditScreenState.AddPayable -> 3  // Deeper than ViewPayable for correct animation direction when editing
    EditScreenState.CustomIcons -> 2
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
fun DashboardScreenPreview() {
    AppTheme {
        AppBackdropSurface(modifier = Modifier.fillMaxSize()) {
            DashboardScreenContent()
        }
    }
}

@Composable
private fun DashboardScreenContent() {
    // Create a preview-friendly version without database dependencies
    val mockCategories = remember {
        mutableStateListOf(
            CategoryData("Entertainment", "3", Color(0xFF2196F3), Icons.Filled.Movie, id = "preview_1"),
            CategoryData("Utilities", "5", Color(0xFF4CAF50), Icons.Filled.Home, id = "preview_2"),
            CategoryData("Software", "2", Color(0xFFFF9800), Icons.Filled.Computer, id = "preview_3"),
        )
    }

    var showMenu by remember { mutableStateOf(value = false) }
    val previewListState = rememberLazyListState()
    val scrollBehavior = rememberPinnedTopBarScrollBehavior()
    val titleTransitionState = rememberDashboardTitleTransitionState(lazyListState = previewListState)

    AppTopBarScaffold(
        scrollBehavior = scrollBehavior,
        topBar = {
            DashboardFluidTopBar(
                isEditingCategories = false,
                titleTransitionState = titleTransitionState,
                scrollBehavior = scrollBehavior,
                actions = {
                    AppTopBarOverflowMenu(
                        expanded = showMenu,
                        onExpandedChange = { showMenu = it },
                        contentDescription = stringResource(R.string.dash_cd_more),
                    ) {
                        AppOverflowMenuItem(text = stringResource(R.string.dash_menu_add), onClick = { showMenu = false })
                        AppOverflowMenuItem(text = stringResource(R.string.dash_menu_edit), onClick = { showMenu = false })
                        AppOverflowMenuItem(text = stringResource(R.string.dash_menu_hide_panel), onClick = { showMenu = false })
                        AppOverflowMenuItem(text = stringResource(R.string.dash_menu_settings), onClick = { showMenu = false })
                    }
                },
            )
        },
    ) { paddingValues ->
        CompositionLocalProvider(LocalUseFrostedGlassCards provides true) {
            LazyColumn(
                state = previewListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = paddingValues.calculateTopPadding()),
                contentPadding = PaddingValues(
                    bottom = appBarScreenBottomPadding(),
                ),
            ) {
                item {
                    OverviewSection(
                        titleTransitionState = titleTransitionState,
                        onAllClick = { },
                        onThisWeekClick = { },
                        onThisMonthClick = { },
                        overviewCounts = mapOf("All" to 5, "This Week" to 2, "This Month" to 4),
                    )
                }

                categoriesSection(
                    categories = mockCategories,
                    isEditing = false,
                    categoriesBeingDeleted = emptyList(),
                    onEdit = { },
                    onDelete = { },
                    onCategoryClick = { },
                )

                item {
                    PausedFinishedSection()
                }
            }
        }
    }
}

@Composable
fun InsightsPreviewCard(
    onClick: () -> Unit,
    onOpenAiAdvisor: () -> Unit = {},
    onOpenPriceTracker: () -> Unit = {},
    monthlyTotal: Double? = null,
    mainCurrency: String = "EUR",
    topCategoryName: String? = null,
    activeCount: Int = 0,
    priceAlertCount: Int = 0,
    enabled: Boolean = true,
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }
    val advisorInteractionSource = remember { MutableInteractionSource() }
    val priceTrackerInteractionSource = remember { MutableInteractionSource() }
    val platformLocale = LocalLocale.current.platformLocale

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = spacing.section,
                start = spacing.md,
                end = spacing.md,
            ),
    ) {
        AppSectionHeader(text = stringResource(R.string.dash_section_insights))

        AppGroupedCard(
            onClick = onClick,
            isFirst = true,
            isLast = false,
            enabled = enabled,
            interactionSource = interactionSource,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = spacing.card,
                        vertical = spacing.lg,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    AppIconBadge(
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Icon(
                            Icons.Default.BarChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(iconSizes.sm),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dash_insights_title),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                        val subtitle = if ((monthlyTotal != null) && (activeCount > 0)) {
                            val formattedMonthly = CurrencyFormatter.formatCurrency(
                                amount = monthlyTotal,
                                currencyCode = mainCurrency,
                                locale = platformLocale,
                            )
                            val topLabel = when (topCategoryName) {
                                null -> null
                                "Not set" -> LocalizedLabelMapper.categoryLabel("Uncategorized")
                                else -> LocalizedLabelMapper.categoryLabel(topCategoryName)
                            }
                            if (topLabel != null) {
                                stringResource(R.string.dash_insights_subtitle_top, formattedMonthly, topLabel)
                            } else {
                                stringResource(R.string.dash_insights_subtitle_active, formattedMonthly, activeCount)
                            }
                        } else {
                            stringResource(R.string.dash_insights_subtitle_empty)
                        }
                        AppHoldMarqueeText(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(spacing.sm))
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = stringResource(R.string.dash_cd_view_insights),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AppGroupedCard(
            onClick = onOpenAiAdvisor,
            isFirst = false,
            isLast = false,
            enabled = enabled,
            interactionSource = advisorInteractionSource,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = spacing.card,
                        vertical = spacing.lg,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    AppIconBadge(
                        backgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(iconSizes.sm),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dash_ai_advisor_title),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                        AppHoldMarqueeText(
                            text = if (activeCount > 0) {
                                stringResource(R.string.dash_ai_advisor_subtitle)
                            } else {
                                stringResource(R.string.dash_ai_advisor_subtitle_empty)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(spacing.sm))
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = stringResource(R.string.dash_cd_open_ai_advisor),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AppGroupedCard(
            onClick = onOpenPriceTracker,
            isFirst = false,
            isLast = true,
            enabled = enabled,
            interactionSource = priceTrackerInteractionSource,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = spacing.card,
                        vertical = spacing.lg,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    AppIconBadge(
                        backgroundColor = if (priceAlertCount > 0) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.TrendingUp,
                            contentDescription = null,
                            tint = if (priceAlertCount > 0) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.size(iconSizes.sm),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dash_price_tracker_title),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                        val trackerSubtitle = when {
                            priceAlertCount == 1 -> stringResource(R.string.dash_price_tracker_subtitle_alerts_one)
                            priceAlertCount > 1 -> stringResource(R.string.dash_price_tracker_subtitle_alerts_other, priceAlertCount)
                            activeCount > 0 -> stringResource(R.string.dash_price_tracker_subtitle)
                            else -> stringResource(R.string.dash_price_tracker_subtitle_empty)
                        }
                        AppHoldMarqueeText(
                            text = trackerSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (priceAlertCount > 0) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                if (priceAlertCount > 0) {
                    Box(
                        modifier = Modifier
                            .padding(start = spacing.sm)
                            .background(
                                MaterialTheme.colorScheme.errorContainer,
                                RoundedCornerShape(radii.badge),
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = priceAlertCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(spacing.sm))
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = stringResource(R.string.dash_cd_open_price_tracker),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun UpcomingPaymentsCarousel(
    upcomingPayments: List<PayableItemData>,
    mainCurrency: String,
    enabled: Boolean = true,
    onPayableClick: (PayableItemData) -> Unit = { (_) -> },
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    val lazyListState = rememberLazyListState()
    
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.lg),
    ) {
        // Header with title and scroll indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dash_upcoming_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
            )
            
            // Show item count
            if (upcomingPayments.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.dash_upcoming_count, upcomingPayments.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        
        Spacer(modifier = Modifier.height(spacing.sm))
        
        if (upcomingPayments.isEmpty()) {
            val useFrostedGlass = LocalUseFrostedGlassCards.current
            val emptyCardShape = MaterialTheme.shapes.largeIncreased
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md)
                    .then(
                        if (useFrostedGlass) {
                            Modifier.frostedGlassCard(shape = emptyCardShape)
                        } else {
                            Modifier
                        },
                    ),
                shape = emptyCardShape,
                colors = CardDefaults.cardColors(
                    containerColor = if (useFrostedGlass) {
                        Color.Transparent
                    } else {
                        LocalDashboardTheme.current.cardContainerColor
                    },
                ),
                elevation = if (useFrostedGlass) {
                    zeroCardElevation()
                } else {
                    CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
                },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.dash_upcoming_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            // Horizontal scroll with snap behavior
            androidx.compose.foundation.lazy.LazyRow(
                state = lazyListState,
                userScrollEnabled = enabled,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = spacing.md),
                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(lazyListState),
            ) {
                items(upcomingPayments.size) { index ->
                    val payable = upcomingPayments[index]
                    
                    UpcomingPaymentCard(
                        payable = payable,
                        mainCurrency = mainCurrency,
                        enabled = enabled,
                        modifier = Modifier
                            .width(200.dp)
                            .aspectRatio(4f / 3f),
                    ) { onPayableClick(payable) }
                }
            }
            
            // Page indicator dots - show only when scrolling
            if (upcomingPayments.size > 1) {
                // Track if user is scrolling
                val isScrolling by remember {
                    derivedStateOf { lazyListState.isScrollInProgress }
                }
                
                // Track visibility with delay for hiding
                var showDots by remember { mutableStateOf(value = false) }
                
                LaunchedEffect(isScrolling) {
                    showDots = if (isScrolling) {
                        true
                    } else {
                        // Hide dots after 2 seconds of no scrolling
                        delay(2000.milliseconds)
                        false
                    }
                }
                
                // Use derivedStateOf to avoid frequently changing state reads
                val activeIndex by remember {
                    derivedStateOf {
                        val firstVisible = lazyListState.firstVisibleItemIndex
                        val scrollOffset = lazyListState.firstVisibleItemScrollOffset
                        val itemSize = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 1
                        if (scrollOffset > (itemSize / 2)) {
                            (firstVisible + 1).coerceAtMost(upcomingPayments.size - 1)
                        } else {
                            firstVisible
                        }
                    }
                }
                
                AnimatedVisibility(
                    visible = showDots,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(spacing.sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            repeat(upcomingPayments.size) { index ->
                                val isSelected = index == activeIndex
                                val dotWidth by animateDpAsState(
                                    targetValue = if (isSelected) 18.dp else 6.dp,
                                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                                    label = "upcomingDotWidth",
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .height(6.dp)
                                        .width(dotWidth)
                                        .background(
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                            },
                                            shape = androidx.compose.foundation.shape.CircleShape,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingPaymentCard(
    payable: PayableItemData,
    mainCurrency: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit = {},
) {
    val (_, radii, _, cardDimensions) = LocalAppDimensions.current
    val accentColor = payable.backgroundColor
    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val cardShape = MaterialTheme.shapes.largeIncreased
    val resolvedContainerColor = if (useFrostedGlass) {
        Color.Transparent
    } else {
        LocalDashboardTheme.current.emphasizedCardContainerColor
    }

    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.then(
            if (useFrostedGlass) {
                Modifier.frostedGlassCard(
                    shape = cardShape,
                    emphasized = true,
                )
            } else {
                Modifier
            },
        ),
        colors = CardDefaults.cardColors(
            containerColor = resolvedContainerColor,
            disabledContainerColor = resolvedContainerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        shape = cardShape,
        elevation = if (useFrostedGlass) {
            zeroCardElevation()
        } else {
            CardDefaults.cardElevation(
                defaultElevation = cardDimensions.elevatedElevation,
                disabledElevation = cardDimensions.elevatedElevation,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top section: Date badge and name
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                // Date badge
                UpcomingDateBadge(
                    dateMillis = payable.nextDueDateMillis,
                    accentColor = accentColor,
                )
                
                // Name and due date
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = payable.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = payable.dueDate,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            
            // Bottom section: Billing cycle + Price
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                // Billing cycle chip
                Surface(
                    color = accentColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(radii.chip),
                ) {
                    Text(
                        text = LocalizedLabelMapper.billingCycleLabel(payable.billingCycle),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                
                // Price
                val platformLocale = LocalLocale.current.platformLocale
                val displayAmount = payable.convertedPrice ?: (CurrencyFormatter.parseAmount(payable.price, platformLocale) ?: 0.0)
                val displayCurrency = if (payable.convertedPrice != null) mainCurrency else payable.currency

                Text(
                    text = CurrencyFormatter.formatCurrency(displayAmount, displayCurrency, platformLocale),
                    style = MaterialTheme.typography.titleLargeEmphasized.withTabularNumbers(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun UpcomingDateBadge(
    dateMillis: Long,
    accentColor: Color = MaterialTheme.colorScheme.primary,
) {
    if (dateMillis == 0L) return
    
    val date = Date(dateMillis)
    val platformLocale = LocalLocale.current.platformLocale
    val dayFormat = SimpleDateFormat("dd", platformLocale)
    val monthFormat = SimpleDateFormat("MMM", platformLocale)
    
    // Use shared WCAG relative luminance contrast colors
    val textColor = contrastColorsFor(accentColor).primary

    Surface(
        color = accentColor,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = dayFormat.format(date),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = textColor,
            )
            Text(
                text = monthFormat.format(date).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = textColor.copy(alpha = 0.9f),
            )
        }
    }
}

private fun isPayableDueInRange(
    payable: PayableItemData,
    startEpoch: Long,
    endEpoch: Long,
): Boolean {
    val dueEpoch = payable.nextDueDateMillis / Payable.MILLIS_PER_DAY
    return dueEpoch in (startEpoch..endEpoch)
}

private fun matchesCategory(
    payable: PayableItemData,
    categoryName: String,
): Boolean = payable.category == categoryName

private fun isActivePayable(payable: PayableItemData): Boolean = !payable.isPaused && !payable.isFinished

private fun isPausedOnlyPayable(payable: PayableItemData): Boolean = payable.isPaused && !payable.isFinished
