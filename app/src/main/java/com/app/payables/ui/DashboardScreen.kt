@file:Suppress("AssignedValueIsNeverRead", "UnusedImport")

package com.app.payables.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.animateContentSize
import com.app.payables.theme.AppTransitions
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.*
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.app.payables.theme.*
import androidx.activity.compose.BackHandler
import java.util.UUID
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.core.content.edit
import com.app.payables.PayablesApplication
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import com.app.payables.util.SettingsManager
import androidx.compose.ui.text.font.FontWeight
import java.util.Locale
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenAddCategory: () -> Unit = {},
    onOpenInsights: () -> Unit = {},
    deepLinkNonce: Int = 0
) {
    // Get repositories from Application
    val context = LocalContext.current
    val app = context.applicationContext as PayablesApplication
    val repository = app.categoryRepository
    val payableRepository = app.payableRepository
    val customPaymentMethodRepository = app.customPaymentMethodRepository
    val currencyExchangeRepository = app.currencyExchangeRepository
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
            exchangeRates.associateBy { it.currencyCode }
        }
    }
    
    // Fetch exchange rates on startup and when mainCurrency changes
    LaunchedEffect(mainCurrency) {
        android.util.Log.d("DashboardScreen", "Fetching exchange rates for main currency: $mainCurrency")
        val success = currencyExchangeRepository.ensureRatesUpdated(mainCurrency)
        android.util.Log.d("DashboardScreen", "Exchange rate fetch result: $success")
    }
    
    var showMenu by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showHideSheet by remember { mutableStateOf(false) }
    var hideCategories by remember { mutableStateOf(settingsManager.getDashboardHideCategories()) }
    var hidePausedFinished by remember { mutableStateOf(settingsManager.getDashboardHidePausedFinished()) }
    var hideInsights by remember { mutableStateOf(settingsManager.getDashboardHideInsights()) }
    var hideUpcomingPayments by remember { mutableStateOf(settingsManager.getDashboardHideUpcomingPayments()) }
    var isEditingCategories by remember { mutableStateOf(false) }
    var editingCategoryIndex by remember { mutableIntStateOf(-1) }
    var showEditCategoryFullScreen by remember { mutableStateOf(false) }
    var showCustomIconsFullScreen by remember { mutableStateOf(false) }
    var showAddPayableFullScreen by remember { mutableStateOf(false) }
    var showPayablesFullScreen by remember { mutableStateOf(false) }
    var showViewPayableFullScreen by remember { mutableStateOf(false) }
    var selectedPayableId by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingSavedPayables = remember { mutableStateMapOf<String, com.app.payables.data.Payable>() }
    val pendingDeletedPayableIds = remember { mutableStateListOf<String>() }
    var selectedPayableFilter by remember { mutableStateOf<PayableFilter>(PayableFilter.All) }
    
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
    
    // State for animated deletion
    val categoriesBeingDeleted = remember { mutableStateListOf<String>() }
    
    // State for delete confirmation dialog
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var categoryToDeleteIndex by remember { mutableIntStateOf(-1) }

    // Preserve scroll position across navigation
    val lazyListState = rememberSaveable(saver = LazyListState.Saver) {
        LazyListState()
    }

    // Load categories from database
    val categories by repository.getAllCategories().collectAsState(initial = emptyList())
    
    // Load all payables - SINGLE SOURCE OF TRUTH
    val allPayablesEntities by payableRepository.getAllPayables().collectAsState(initial = emptyList())

    // Evict optimistic in-memory overrides once Room Flow emits the updated/deleted state
    LaunchedEffect(allPayablesEntities) {
        val entitiesById = allPayablesEntities.associateBy { it.id }
        val savedIterator = pendingSavedPayables.entries.iterator()
        while (savedIterator.hasNext()) {
            val (id, pending) = savedIterator.next()
            val emitted = entitiesById[id]
            if (emitted != null && emitted.updatedAt >= pending.updatedAt) {
                savedIterator.remove()
            }
        }
        pendingDeletedPayableIds.removeAll { id -> id !in entitiesById }
    }

    val mergedPayablesEntities by remember {
        derivedStateOf {
            val deletedIds = pendingDeletedPayableIds.toSet()
            val mergedById = LinkedHashMap<String, com.app.payables.data.Payable>()
            for (entity in allPayablesEntities) {
                if (entity.id !in deletedIds) {
                    mergedById[entity.id] = entity
                }
            }
            for ((id, pending) in pendingSavedPayables) {
                if (id !in deletedIds) {
                    val existing = mergedById[id]
                    if (existing == null || pending.updatedAt > existing.updatedAt) {
                        mergedById[id] = pending
                    }
                }
            }
            mergedById.values.sortedBy { it.billingDateMillis }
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
            selectedPayableId?.let { id -> allPayablesData.find { it.id == id } }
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
        derivedStateOf { allPayablesData.filter { !it.isPaused && !it.isFinished } }
    }
    
    // Derived: Paused Payables
    val pausedPayablesUI by remember { 
        derivedStateOf { allPayablesData.filter { it.isPaused } }
    }
    
    // Derived: Finished Payables
    val finishedPayablesUI by remember { 
        derivedStateOf { allPayablesData.filter { it.isFinished } }
    }
    
    // Derived: Payables Due This Week
    val payablesDueThisWeek by remember { 
        derivedStateOf {
            val todayEpoch = java.time.LocalDate.now().toEpochDay()
            val endOfWeekEpoch = todayEpoch + 6
            activePayablesUI.filter {
                val dueEpoch = it.nextDueDateMillis / com.app.payables.data.Payable.MILLIS_PER_DAY
                dueEpoch in todayEpoch..endOfWeekEpoch
            }
        }
    }
    
    // Derived: Payables Due This Month
    val payablesDueThisMonth by remember { 
        derivedStateOf {
            val today = java.time.LocalDate.now()
            val todayEpoch = today.toEpochDay()
            val endOfMonthEpoch = today.withDayOfMonth(today.lengthOfMonth()).toEpochDay()
            activePayablesUI.filter {
                val dueEpoch = it.nextDueDateMillis / com.app.payables.data.Payable.MILLIS_PER_DAY
                dueEpoch in todayEpoch..endOfMonthEpoch
            }
        }
    }
    
    // Derived: Upcoming Payments for carousel (all payables due this month, sorted by due date)
    val upcomingPaymentsUI by remember {
        derivedStateOf {
            payablesDueThisMonth.sortedBy { it.nextDueDateMillis }
        }
    }
    
    // Calculate dynamic counts directly from UI data to ensure accuracy
    val counts = remember(activePayablesUI, categories) {
        // Single pass: group payables by category and count
        val grouped = activePayablesUI.groupingBy { it.category }.eachCount()
        
        // Ensure all categories exist in map (even with 0 count)
        categories.associate { it.name to (grouped[it.name] ?: 0) }
    }
    
    // Calculate overview counts
    val overviewCounts = remember(activePayablesUI, payablesDueThisWeek, payablesDueThisMonth) {
        mapOf(
            "All" to activePayablesUI.size,
            "This Week" to payablesDueThisWeek.size,
            "This Month" to payablesDueThisMonth.size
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
    val mutableCategories = remember { mutableStateListOf<CategoryData>() }
    val reorderableCategoryIds by remember {
        derivedStateOf { mutableCategories.mapTo(HashSet()) { it.id } }
    }
    var pendingCommittedCategoryIds by remember { mutableStateOf<List<String>?>(null) }

    val persistCategoryOrder: () -> Unit = remember(repository, coroutineScope) {
        {
            val orderedIds = mutableCategories.map { it.id }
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
            val fromIdx = mutableCategories.indexOfFirst { it.id == fromKey }
            val toIdx = mutableCategories.indexOfFirst { it.id == toKey }
            mutableCategories.moveItem(fromIdx, toIdx)
        },
        onCommit = persistCategoryOrder,
    )

    LaunchedEffect(categoriesWithCounts, categoryReorderState.isDragging) {
        if (categoryReorderState.isDragging) return@LaunchedEffect
        val incomingIds = categoriesWithCounts.map { it.id }
        val pendingIds = pendingCommittedCategoryIds
        if (pendingIds != null) {
            if (incomingIds == pendingIds) {
                pendingCommittedCategoryIds = null
            } else {
                // Keep optimistic order until Room emits the committed order; still refresh counts
                val byId = categoriesWithCounts.associateBy { it.id }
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

    // Clean state management with proper sequencing
    LaunchedEffect(showEditCategoryFullScreen, showCustomIconsFullScreen, showAddPayableFullScreen, showViewPayableFullScreen, showPayablesFullScreen) {
        // Reset editing index when all screens are closed
        if (!showCustomIconsFullScreen && !showEditCategoryFullScreen && !showAddPayableFullScreen && !showViewPayableFullScreen && !showPayablesFullScreen) {
            editingCategoryIndex = -1
        }
    }

    // Clear selectedPayableId only after exit transition from ViewPayable/AddPayable completes
    LaunchedEffect(currentEditScreen) {
        if (currentEditScreen != EditScreenState.ViewPayable && currentEditScreen != EditScreenState.AddPayable) {
            kotlinx.coroutines.delay(350)
            if (currentEditScreen != EditScreenState.ViewPayable && currentEditScreen != EditScreenState.AddPayable) {
                selectedPayableId = null
            }
        }
    }

    val density = LocalDensity.current
    val isScrolledPastTitle by remember {
        derivedStateOf {
            lazyListState.firstVisibleItemIndex > 0 ||
                lazyListState.firstVisibleItemScrollOffset > with(density) { 200.dp.toPx() }
        }
    }
    val titleState = rememberCollapsingTitleState(isScrolledPastTitle = isScrolledPastTitle)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    // Complete screen management with smooth page transitions
    AnimatedContent(
        targetState = currentEditScreen,
        transitionSpec = AppTransitions.materialSharedAxisHorizontal(
            isForward = { initial, target ->
                routeDepthForEditScreen(target) > routeDepthForEditScreen(initial)
            },
            clip = false
        ),
        contentKey = { it },
        modifier = Modifier.fillMaxSize()
    ) { screenState ->
        when (screenState) {
            EditScreenState.None -> {
                // Show Dashboard content
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
                                    actionColor = MaterialTheme.colorScheme.inversePrimary
                                )
                            }
                        )
                    },
                    topBar = {
                        AppCollapsingTopBar(
                            title = if (isEditingCategories) "Categories edit mode" else "Payables",
                            topBarAlpha = titleState.topBarAlpha,
                            scrollBehavior = topBarScrollBehavior,
                            actions = {
                                if (isEditingCategories) {
                                    TextButton(
                                        onClick = { isEditingCategories = false },
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Text("Done")
                                    }
                                } else {
                                    AppTopBarOverflowMenu(
                                        expanded = showMenu,
                                        onExpandedChange = { showMenu = it },
                                        contentDescription = "More",
                                    ) {
                                        AppOverflowMenuItem(
                                            text = "Add",
                                            onClick = {
                                                showMenu = false
                                                showAddSheet = true
                                            },
                                        )
                                        AppOverflowMenuItem(
                                            text = "Edit",
                                            onClick = {
                                                showMenu = false
                                                isEditingCategories = true
                                            },
                                        )
                                        AppOverflowMenuItem(
                                            text = "Hide Panel",
                                            onClick = {
                                                showMenu = false
                                                showHideSheet = true
                                            },
                                        )
                                        AppOverflowMenuItem(
                                            text = "Settings",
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
                        modifier = modifier
                            .fillMaxSize()
                            .padding(top = paddingValues.calculateTopPadding()),
                        contentPadding = PaddingValues(
                            bottom = bottomClearance,
                        )
                    ) {
                        // Overview Section
                        item(key = "overview_section", contentType = "overview_section") {
                            OverviewSection(
                                titleFadeProgress = titleState.fadeProgress,
                                onTitlePositionInWindowChange = titleState.onWindowYChanged,
                                onAllClick = { 
                                    selectedPayableFilter = PayableFilter.All
                                    showPayablesFullScreen = true 
                                },
                                onThisWeekClick = {
                                    selectedPayableFilter = PayableFilter.ThisWeek
                                    showPayablesFullScreen = true
                                },
                                onThisMonthClick = {
                                    selectedPayableFilter = PayableFilter.ThisMonth
                                    showPayablesFullScreen = true
                                },
                                overviewCounts = overviewCounts
                            )
                        }

                        // Upcoming Payments - After overview, before categories
                        if (!hideUpcomingPayments && upcomingPaymentsUI.isNotEmpty()) {
                            item(key = "upcoming_payments", contentType = "upcoming_payments") {
                                UpcomingPaymentsCarousel(
                                    upcomingPayments = upcomingPaymentsUI,
                                    mainCurrency = mainCurrency,
                                    onPayableClick = { payable ->
                                        selectedPayableId = payable.id
                                        showViewPayableFullScreen = true
                                    }
                                )
                            }
                        }

                        // Categories Section (flattened into LazyColumn for animateItem + hold-and-drag reorder)
                        if (!hideCategories) {
                            categoriesSection(
                                categories = mutableCategories,
                                isEditing = isEditingCategories,
                                categoriesBeingDeleted = categoriesBeingDeleted,
                                reorderState = categoryReorderState,
                                onEdit = { index ->
                                    if (index in mutableCategories.indices) {
                                        editingCategoryIndex = index
                                        showEditCategoryFullScreen = true
                                    }
                                },
                                onDelete = { index ->
                                    if (index in mutableCategories.indices) {
                                        categoryToDeleteIndex = index
                                        showDeleteConfirmDialog = true
                                    }
                                },
                                onCategoryClick = { categoryName ->
                                    selectedPayableFilter = PayableFilter.Category(categoryName)
                                    showPayablesFullScreen = true
                                },
                                onMoveAccessibility = { fromIdx, toIdx ->
                                    if (mutableCategories.moveItem(fromIdx, toIdx)) {
                                        persistCategoryOrder()
                                    }
                                },
                            )
                        }

                        // Insights Preview Card
                        if (!hideInsights) {
                            item(key = "insights_preview", contentType = "insights_preview") {
                                InsightsPreviewCard(
                                    onClick = onOpenInsights
                                )
                            }
                        }


                        // Paused/Finished Section
                        if (!hidePausedFinished) {
                            item(key = "paused_finished", contentType = "paused_finished") {
                                PausedFinishedSection(
                                    pausedPayables = pausedPayablesUI,
                                    finishedPayables = finishedPayablesUI,
                                    onPausedClick = {
                                        if (pausedPayablesUI.isNotEmpty()) {
                                            selectedPayableFilter = PayableFilter.Paused
                                            showPayablesFullScreen = true
                                        }
                                    },
                                    onFinishedClick = {
                                        if (finishedPayablesUI.isNotEmpty()) {
                                            selectedPayableFilter = PayableFilter.Finished
                                            showPayablesFullScreen = true
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
            EditScreenState.EditCategory -> {
                if (editingCategoryIndex in mutableCategories.indices && mutableCategories.isNotEmpty()) {
                    AddCategoryScreen(
                        onBack = { 
                            showEditCategoryFullScreen = false 
                            editingCategoryIndex = -1
                        },
                        onSave = { updated ->
                            coroutineScope.launch {
                                repository.updateCategory(updated)
                            }
                            showEditCategoryFullScreen = false
                            editingCategoryIndex = -1
                        },
                        onOpenCustomIcons = { showCustomIconsFullScreen = true },
                        initialCategory = mutableCategories[editingCategoryIndex],
                        titleText = "Edit Category"
                    )
                } else {
                    // Handle case where categories are still loading or index is invalid
                    LaunchedEffect(mutableCategories.size) {
                        // If categories loaded but index is invalid, go back to dashboard
                        if (mutableCategories.isNotEmpty() && editingCategoryIndex !in mutableCategories.indices) {
                            showEditCategoryFullScreen = false
                            editingCategoryIndex = -1
                        }
                    }
                    // Show loading or empty state while waiting for data
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (mutableCategories.isEmpty()) {
                            AppLoadingIndicator()
                        } else {
                            // Invalid index, will trigger LaunchedEffect to go back
                            Box(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
            EditScreenState.CustomIcons -> {
                CustomIconsScreen(
                    onBack = { 
                        // Return to EditCategory
                        showCustomIconsFullScreen = false
                    }
                )
            }
            EditScreenState.AddPayable -> {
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
                    editingPayable = selectedPayable // Pass the selected payable for editing
                )
            }
            EditScreenState.Payables -> {
                // Choose data source based on filter
                val sourcePayables = when (selectedPayableFilter) {
                    is PayableFilter.Paused -> pausedPayablesUI
                    is PayableFilter.Finished -> finishedPayablesUI
                    is PayableFilter.ThisWeek -> payablesDueThisWeek
                    is PayableFilter.ThisMonth -> payablesDueThisMonth
                    else -> activePayablesUI
                }
                
                // Filter payables based on selected filter
                val filteredPayables = remember(sourcePayables, selectedPayableFilter) {
                    when (val currentFilter = selectedPayableFilter) { // Variable moved into when
                        is PayableFilter.All,
                        is PayableFilter.Paused,
                        is PayableFilter.ThisWeek,
                        is PayableFilter.ThisMonth,
                        is PayableFilter.Finished -> sourcePayables // Already filtered by data source
                        is PayableFilter.Category -> {
                            // Filter payables by their actual stored category
                            sourcePayables.filter { payable ->
                                payable.category == currentFilter.categoryName
                            }
                        }
                    }
                }
                
                val totalAmountLabel = when (selectedPayableFilter) {
                    is PayableFilter.All -> "Monthly expenses"
                    is PayableFilter.ThisMonth -> "Remaining this month"
                    is PayableFilter.ThisWeek -> "Due this week"
                    is PayableFilter.Paused -> "Total paused"
                    is PayableFilter.Finished -> "Total finished"
                    is PayableFilter.Category -> "Category Total"
                }

                PayableScreen(
                    onBack = { 
                        showPayablesFullScreen = false
                    },
                    onNavigateToAddPayable = {
                        selectedPayableId = null
                        showAddPayableFullScreen = true
                    },
                    onPayableClick = { payable ->
                        selectedPayableId = payable.id
                        showViewPayableFullScreen = true
                    },
                    payables = filteredPayables,
                    screenTitle = selectedPayableFilter.displayTitle,
                    totalAmountLabel = totalAmountLabel,
                    mainCurrency = mainCurrency
                )
            }
            EditScreenState.ViewPayable -> {
                val displayPayable = selectedPayable ?: lastViewedPayable?.takeIf { it.id == selectedPayableId }
                displayPayable?.let { payable ->
                    ViewPayableScreen(
                        payable = payable,
                        customPaymentMethodRepository = customPaymentMethodRepository,
                        onBack = {
                            showViewPayableFullScreen = false
                            showPayablesFullScreen = true
                        },
                        onEdit = {
                            // Navigate to AddPayableScreen in edit mode
                            // Keep selectedPayableId so AddPayableScreen receives editingPayable
                            showAddPayableFullScreen = true
                        },
                        onPause = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.pausePayable(payable.id)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onUnpause = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.unpausePayable(payable.id)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onFinish = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.finishPayable(payable.id)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onUnfinish = {
                            showViewPayableFullScreen = false
                            coroutineScope.launch {
                                payableRepository.unfinishPayable(payable.id)?.let { updated ->
                                    pendingSavedPayables[updated.id] = updated
                                }
                            }
                        },
                        onDelete = {
                            val idToDelete = payable.id
                            pendingDeletedPayableIds.add(idToDelete)
                            pendingSavedPayables.remove(idToDelete)
                            // Use same transition as onBack: return to Payables screen
                            showViewPayableFullScreen = false
                            showPayablesFullScreen = true
                            coroutineScope.launch {
                                payableRepository.deletePayable(idToDelete, repository)
                            }
                        }
                    )
                } ?: run {
                    // Handle case where selectedPayable is null (shouldn't happen)
                    LaunchedEffect(Unit) {
                        showViewPayableFullScreen = false
                    }
                }
            }
        }
    }

    // Add New bottom sheet (Material 3 Modal Bottom Sheet)
    if (showAddSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = sheetState,
            shape = topSheetShape(LocalAppDimensions.current.radii.sheetTop),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            AddNewSheetContent(
                onAddPayable = {
                    showAddSheet = false
                    selectedPayableId = null
                    showAddPayableFullScreen = true
                },
                onAddCategory = {
                    showAddSheet = false
                    onOpenAddCategory()
                }
            )
        }
    }

    // Hide Panel bottom sheet
    if (showHideSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showHideSheet = false },
            sheetState = sheetState,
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
                onToggleUpcomingPayments = {
                    hideUpcomingPayments = it
                    settingsManager.setDashboardHideUpcomingPayments(it)
                }
            )
        }
    }

    // Combined back handler: sub-screens first, then edit mode, then double-back exit
    BackHandler(enabled = true) {
        when {
            currentEditScreen != EditScreenState.None -> {
                android.util.Log.d("DashboardBackHandler", "Handling navigation: $currentEditScreen")
                when (currentEditScreen) {
                    EditScreenState.CustomIcons -> {
                        // Return to EditCategory by disabling CustomIcons only
                        showCustomIconsFullScreen = false
                    }
                    EditScreenState.EditCategory -> {
                        // Return to Dashboard by disabling EditCategory
                        showEditCategoryFullScreen = false
                        editingCategoryIndex = -1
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
                        // Single state change to prevent animation conflicts
                        showViewPayableFullScreen = false
                        // Return to Payables screen when backing out of ViewPayable
                        showPayablesFullScreen = true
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
                if (currentTime - lastBackPressTime < backPressTimeout) {
                    // Second press within timeout - exit app
                    onBack()
                } else {
                    // First press - show snackbar
                    lastBackPressTime = currentTime
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = "Press back again to exit",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
            }
        }
    }

    // Delete confirmation dialog
    if (showDeleteConfirmDialog && categoryToDeleteIndex in mutableCategories.indices) {
        val categoryToDelete = mutableCategories[categoryToDeleteIndex]
        
        fun closeDialog() {
            showDeleteConfirmDialog = false
            categoryToDeleteIndex = -1
        }
        
        AlertDialog(
            onDismissRequest = { closeDialog() },
            title = { Text("Delete Category") },
            text = { Text("Delete \"${categoryToDelete.name}\"?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        categoriesBeingDeleted.add(categoryToDelete.id)
                        coroutineScope.launch {
                            kotlinx.coroutines.delay(300)
                            repository.deleteCategory(categoryToDelete.id)
                            categoriesBeingDeleted.remove(categoryToDelete.id)
                        }
                        closeDialog()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { closeDialog() },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewSection(
    titleFadeProgress: Float = 0f,
    onTitlePositionInWindowChange: (Int) -> Unit = {},
    onAllClick: () -> Unit = {},
    onThisWeekClick: () -> Unit = {},
    onThisMonthClick: () -> Unit = {},
    overviewCounts: Map<String, Int> = emptyMap()
) {
    val dims = LocalAppDimensions.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = dims.spacing.md)
    ) {
        AppHeroTitle(
            text = "Payables",
            fadeProgress = titleFadeProgress,
            onWindowYChanged = onTitlePositionInWindowChange,
        )

        // Section Header
        AppSectionHeader(text = "Overview")

        // Overview Cards
        OverviewCard(
            title = "All",
            subtitle = "View all payables",
            count = (overviewCounts["All"] ?: 0).toString(),
            icon = Icons.Filled.Dashboard,
            isFirst = true,
            isLast = false,
            onClick = onAllClick
        )

        OverviewCard(
            title = "This Week",
            subtitle = "Due this week",
            count = (overviewCounts["This Week"] ?: 0).toString(),
            icon = Icons.Filled.DateRange,
            isFirst = false,
            isLast = false,
            onClick = onThisWeekClick
        )

        OverviewCard(
            title = "This Month",
            subtitle = "Due this month",
            count = (overviewCounts["This Month"] ?: 0).toString(),
            icon = Icons.Filled.CalendarToday,
            isFirst = false,
            isLast = true,
            onClick = onThisMonthClick
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewCard(
    title: String,
    subtitle: String,
    count: String,
    icon: ImageVector,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }

    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon Container
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "$title overview",
                    modifier = Modifier.size(dims.iconSizes.sm),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            // Text Content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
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

            // Count Badge
            if (count.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.secondaryContainer,
                            RoundedCornerShape(dims.radii.badge)
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = count,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddNewSheetContent(
    onAddPayable: () -> Unit,
    onAddCategory: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LocalAppDimensions.current.spacing.md)
            .padding(bottom = LocalAppDimensions.current.spacing.lg)
    ) {
        // Header
        Text(
            text = "Add New",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "What would you like to add?",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.section))

        AddOptionCard(
            title = "Payable",
            subtitle = "Add a new subscription or bill",
            icon = Icons.Filled.Edit,
            badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
            badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            onClick = onAddPayable,
            isFirst = true,
            isLast = false
        )
        AddOptionCard(
            title = "Category",
            subtitle = "Create a new category for payables",
            icon = Icons.Filled.Category,
            badgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
            badgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            onClick = onAddCategory,
            isFirst = false,
            isLast = true
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeContainerColor: Color,
    badgeContentColor: Color,
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean
) {
    val dims = LocalAppDimensions.current
    AppSegmentedListItem(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        leadingContent = {
            AppIconBadge(backgroundColor = badgeContainerColor) {
                Icon(
                    imageVector = icon,
                    contentDescription = "Add $title",
                    modifier = Modifier.size(dims.iconSizes.sm),
                    tint = badgeContentColor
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
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HideOptionCard(
    title: String,
    subtitle: String,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isFirst: Boolean,
    isLast: Boolean
) {
    val dims = LocalAppDimensions.current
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
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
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
                checked = isChecked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LocalAppDimensions.current.spacing.md)
            .padding(bottom = LocalAppDimensions.current.spacing.lg)
    ) {
        Text(
            text = "Hide Panel",
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Select which sections to hide",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.section))

        HideOptionCard(
            title = "Hide Upcoming Payments",
            subtitle = "Hide the Upcoming Payments section",
            isChecked = hideUpcomingPayments,
            onCheckedChange = onToggleUpcomingPayments,
            isFirst = true,
            isLast = false
        )
        HideOptionCard(
            title = "Hide Categories",
            subtitle = "Hide the Categories section",
            isChecked = hideCategories,
            onCheckedChange = onToggleCategories,
            isFirst = false,
            isLast = false
        )
        HideOptionCard(
            title = "Hide Paused/Finished",
            subtitle = "Hide the Paused/Finished section",
            isChecked = hidePausedFinished,
            onCheckedChange = onTogglePausedFinished,
            isFirst = false,
            isLast = false
        )
        HideOptionCard(
            title = "Hide Insights",
            subtitle = "Hide the Spending Insights section",
            isChecked = hideInsights,
            onCheckedChange = onToggleInsights,
            isFirst = false,
            isLast = true
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
fun LazyListScope.categoriesSection(
    categories: SnapshotStateList<CategoryData>,
    isEditing: Boolean,
    categoriesBeingDeleted: List<String>,
    reorderState: LazyListReorderState? = null,
    onEdit: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onCategoryClick: (String) -> Unit = {},
    onMoveAccessibility: ((fromIndex: Int, toIndex: Int) -> Unit)? = null,
) {
    // Section Header (Done button renders in Top App Bar during edit mode)
    item(key = "categories_header", contentType = "section_header") {
        val dims = LocalAppDimensions.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = dims.spacing.md,
                    start = dims.spacing.md,
                    end = dims.spacing.md,
                    bottom = dims.spacing.cardToHeader,
                )
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Categories",
                style = LocalDashboardTheme.current.sectionHeaderTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(1.dp))
        }
    }

    // Categories List with M3 Expressive hold-and-drag reorder + animated deletion
    itemsIndexed(
        items = categories,
        key = { _, category -> category.id },
        contentType = { _, _ -> "category_card" }
    ) { index, category ->
        val dims = LocalAppDimensions.current
        val isBeingDeleted = category.id in categoriesBeingDeleted
        val isDragging = reorderState?.isItemDragging(category.id) == true
        val isDraggedOrSettling = reorderState?.isItemDraggedOrSettling(category.id) == true

        val isFirstCategory = index == 0
        val isLastCategory = index == categories.lastIndex
        val accessibilityActions = remember(
            isEditing,
            category.id,
            isFirstCategory,
            isLastCategory,
            onMoveAccessibility,
        ) {
            if (!isEditing || onMoveAccessibility == null) {
                emptyList()
            } else {
                buildList {
                    if (!isFirstCategory) {
                        add(
                            CustomAccessibilityAction(label = "Move up") {
                                val currentIdx = categories.indexOfFirst { it.id == category.id }
                                if (currentIdx > 0) {
                                    onMoveAccessibility(currentIdx, currentIdx - 1)
                                    true
                                } else {
                                    false
                                }
                            }
                        )
                    }
                    if (!isLastCategory) {
                        add(
                            CustomAccessibilityAction(label = "Move down") {
                                val currentIdx = categories.indexOfFirst { it.id == category.id }
                                if (currentIdx in 0 until categories.lastIndex) {
                                    onMoveAccessibility(currentIdx, currentIdx + 1)
                                    true
                                } else {
                                    false
                                }
                            }
                        )
                    }
                }
            }
        }

        val itemModifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = dims.spacing.md)
            .zIndex(if (isDraggedOrSettling) 1f else 0f)
            .animateItem(
                fadeInSpec = null,
                fadeOutSpec = null,
                placementSpec = if (isDraggedOrSettling) {
                    null
                } else {
                    spring(
                        dampingRatio = 0.92f,
                        stiffness = Spring.StiffnessMedium,
                        visibilityThreshold = IntOffset.VisibilityThreshold,
                    )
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
                        easing = FastOutSlowInEasing
                    )
                ) + fadeOut(
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = LinearOutSlowInEasing
                    )
                ) + scaleOut(
                    targetScale = 0.8f,
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = FastOutSlowInEasing
                    )
                )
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
                            }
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
                    onEdit = {
                        val currentIdx = categories.indexOfFirst { it.id == category.id }
                        if (currentIdx >= 0) onEdit(currentIdx)
                    },
                    onDelete = {
                        val currentIdx = categories.indexOfFirst { it.id == category.id }
                        if (currentIdx >= 0) onDelete(currentIdx)
                    },
                    onCategoryClick = { onCategoryClick(category.name) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryCard(
    modifier: Modifier = Modifier,
    category: CategoryData,
    isFirst: Boolean,
    isLast: Boolean,
    isEditing: Boolean,
    isDragging: Boolean = false,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCategoryClick: () -> Unit = {}
) {

    val dims = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }

    AppGroupedCard(
        onClick = if (!isEditing) onCategoryClick else { {} },
        isFirst = isFirst,
        isLast = isLast,
        enabled = !isEditing, // Disable card navigation click in edit mode; hold-and-drag takes over
        isDragging = isDragging,
        // Keep vertical spacing uniform across every category card in edit mode so bottom-slot swaps never twitch height
        bottomGap = if (isLast && !isEditing) 0.dp else dims.cardDimensions.stackedGap,
        modifier = modifier,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Category icon (always show, regardless of edit mode)
            AppIconBadge(
                backgroundColor = category.color.copy(alpha = 0.18f),
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = "${category.name} category",
                    modifier = Modifier.size(dims.iconSizes.sm),
                    tint = category.color
                )
            }

            // Category Name
            Text(
                text = category.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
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
                contentKey = { editing -> if (editing) "edit_buttons" else "count_badge" }
            ) { editing ->
                if (!editing) {
                    // Show count badge when not editing
                    Box(
                        modifier = Modifier
                            .background(
                                category.color.copy(alpha = 0.18f),
                                RoundedCornerShape(dims.radii.badge)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = category.count,
                            style = MaterialTheme.typography.labelLarge,
                            color = category.color
                        )
                    }
                } else {
                    // Show edit/delete buttons and drag indicator grip when editing
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onEdit,
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(dims.iconSizes.badgeContainer)
                            ) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = "Edit ${category.name}",
                                    modifier = Modifier.size(dims.iconSizes.sm)
                                )
                            }
                            IconButton(
                                onClick = onDelete,
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(dims.iconSizes.badgeContainer)
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete ${category.name}",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(dims.iconSizes.sm)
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
                                    .size(dims.iconSizes.sm)
                            )
                        }
                    }
                }
            }
        }
    }
}

// Removed unused EditCategorySheetContent after migrating to full-screen editor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PausedFinishedSection(
    pausedPayables: List<PayableItemData> = emptyList(),
    finishedPayables: List<PayableItemData> = emptyList(),
    onPausedClick: () -> Unit = {},
    onFinishedClick: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = LocalAppDimensions.current.spacing.section, start = LocalAppDimensions.current.spacing.md, end = LocalAppDimensions.current.spacing.md)
    ) {
        // Section Header
        AppSectionHeader(text = "Paused/Finished")

        // Paused Card
        StatusCard(
            title = "Paused",
            subtitle = "Temporarily paused payables",
            count = pausedPayables.size.toString(),
            icon = Icons.Filled.Pause,
            color = MaterialTheme.colorScheme.tertiary,
            isFirst = true,
            isLast = false,
            onClick = onPausedClick
        )

        // Finished Card
        StatusCard(
            title = "Finished",
            subtitle = "Completed payables",
            count = finishedPayables.size.toString(),
            icon = Icons.Filled.CheckCircle,
            color = MaterialTheme.colorScheme.secondary,
            isFirst = false,
            isLast = true,
            onClick = onFinishedClick
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusCard(
    title: String,
    subtitle: String,
    count: String,
    icon: ImageVector,
    color: Color,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }

    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon badge aligned with Dashboard category & overview rows
            AppIconBadge(backgroundColor = color.copy(alpha = 0.18f)) {
                Icon(
                    imageVector = icon,
                    contentDescription = "$title status",
                    modifier = Modifier.size(dims.iconSizes.sm),
                    tint = color
                )
            }

            // Text Content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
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
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Count Badge
            if (count.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .background(
                            color.copy(alpha = 0.18f),
                            RoundedCornerShape(dims.radii.badge)
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = count,
                        style = MaterialTheme.typography.labelLargeEmphasized.withTabularNumbers(),
                        color = color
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
    val id: String = UUID.randomUUID().toString()
)


// Enum for edit screen states to avoid nested animation conflicts  
private enum class EditScreenState { None, EditCategory, CustomIcons, AddPayable, Payables, ViewPayable }

// Sealed class for payable filtering
private sealed class PayableFilter(val displayTitle: String) {
    object All : PayableFilter("All")
    object ThisWeek : PayableFilter("This Week")
    object ThisMonth : PayableFilter("This Month")
    object Paused : PayableFilter("Paused")
    object Finished : PayableFilter("Finished")
    data class Category(val categoryName: String) : PayableFilter(categoryName)
}

// Helper function to calculate total monthly amount from payables in main currency
internal fun calculateTotalAmount(payables: List<PayableItemData>, mainCurrency: String): String {
    if (payables.isEmpty()) return "0.00"
    
    try {
        val total = payables.sumOf { payable ->
            if (payable.currency == mainCurrency) {
                // Same currency as main, use original price
                payable.price.toDoubleOrNull() ?: 0.0
            } else {
                // Different currency, use converted price if available
                payable.convertedPrice ?: (payable.price.toDoubleOrNull() ?: 0.0)
            }
        }
        
        return String.format(Locale.US, "%.2f", total)
    } catch (_: Exception) {
        return "0.00"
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

@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true, heightDp = 1500)
@Composable
fun DashboardScreenPreview() {
    AppTheme {
        AppBackdropSurface(modifier = Modifier.fillMaxSize()) {
            DashboardScreenContent()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardScreenContent() {
    // Create a preview-friendly version without database dependencies
    val dims = LocalAppDimensions.current
    
    val mockCategories = remember {
        mutableStateListOf(
            CategoryData("Entertainment", "3", Color(0xFF2196F3), Icons.Filled.Movie, id = "preview_1"),
            CategoryData("Utilities", "5", Color(0xFF4CAF50), Icons.Filled.Home, id = "preview_2"),
            CategoryData("Software", "2", Color(0xFFFF9800), Icons.Filled.Computer, id = "preview_3")
        )
    }

    var showMenu by remember { mutableStateOf(false) }
    val previewListState = rememberLazyListState()
    val scrollBehavior = rememberPinnedTopBarScrollBehavior()
    val isPreviewScrolledPastTitle by remember {
        derivedStateOf { previewListState.firstVisibleItemIndex > 0 }
    }
    val titleState = rememberCollapsingTitleState(
        isScrolledPastTitle = isPreviewScrolledPastTitle,
    )

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    AppTopBarScaffold(
        scrollBehavior = scrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "Payables",
                topBarAlpha = titleState.topBarAlpha,
                scrollBehavior = scrollBehavior,
                actions = {
                    AppTopBarOverflowMenu(
                        expanded = showMenu,
                        onExpandedChange = { showMenu = it },
                        contentDescription = "More",
                    ) {
                        AppOverflowMenuItem(text = "Add", onClick = { showMenu = false })
                        AppOverflowMenuItem(text = "Edit", onClick = { showMenu = false })
                        AppOverflowMenuItem(text = "Hide Panel", onClick = { showMenu = false })
                        AppOverflowMenuItem(text = "Settings", onClick = { showMenu = false })
                    }
                },
            )
        },
    ) { paddingValues ->
        LazyColumn(
            state = previewListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            contentPadding = PaddingValues(
                bottom = appBarScreenBottomPadding(),
            )
        ) {
            item {
                OverviewSection(
                    titleFadeProgress = titleState.fadeProgress,
                    onTitlePositionInWindowChange = titleState.onWindowYChanged,
                    onAllClick = { },
                    onThisWeekClick = { },
                    onThisMonthClick = { },
                    overviewCounts = mapOf("All" to 5, "This Week" to 2, "This Month" to 4)
                )
            }

            categoriesSection(
                categories = mockCategories,
                isEditing = false,
                categoriesBeingDeleted = emptyList(),
                onEdit = { },
                onDelete = { },
                onCategoryClick = { }
            )

            item {
                PausedFinishedSection()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsPreviewCard(
    onClick: () -> Unit
) {
    val dims = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = dims.spacing.section,
                start = dims.spacing.md,
                end = dims.spacing.md
            )
    ) {
        AppSectionHeader(text = "Insights")

        AppGroupedCard(
            onClick = onClick,
            isFirst = true,
            isLast = true,
            interactionSource = interactionSource,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = dims.spacing.card,
                        vertical = dims.spacing.lg
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(dims.spacing.md)
                ) {
                    AppIconBadge(
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Icon(
                            Icons.Default.BarChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(dims.iconSizes.sm)
                        )
                    }
                    Column {
                        Text(
                            text = "Spending Insights",
                            style = MaterialTheme.typography.titleMediumEmphasized
                        )
                        Text(
                            text = "Tap to view a breakdown of your spending",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = "View Insights",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// Helper function to get currency symbol
private fun getCurrencySymbol(currency: String): String {
    return when (currency) {
        "EUR" -> "€"
        "USD" -> "$"
        "GBP" -> "£"
        "JPY" -> "¥"
        "PHP" -> "₱"
        "CHF" -> "CHF "
        "CAD" -> "C$"
        "AUD" -> "A$"
        "NZD" -> "NZ$"
        "CNY" -> "¥"
        "INR" -> "₹"
        "KRW" -> "₩"
        "BRL" -> "R$"
        "MXN" -> "MX$"
        "SGD" -> "S$"
        "HKD" -> "HK$"
        "SEK" -> "kr "
        "NOK" -> "kr "
        "DKK" -> "kr "
        "PLN" -> "zł "
        "THB" -> "฿"
        "MYR" -> "RM "
        "IDR" -> "Rp "
        "VND" -> "₫"
        "RUB" -> "₽"
        "TRY" -> "₺"
        "ZAR" -> "R "
        "AED" -> "د.إ "
        "SAR" -> "﷼ "
        else -> "$currency "
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpcomingPaymentsCarousel(
    upcomingPayments: List<PayableItemData>,
    mainCurrency: String,
    onPayableClick: (PayableItemData) -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val lazyListState = androidx.compose.foundation.lazy.rememberLazyListState()
    
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = dims.spacing.lg)
    ) {
        // Header with title and scroll indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = dims.spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Upcoming Payments",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            // Show item count
            if (upcomingPayments.isNotEmpty()) {
                Text(
                    text = "${upcomingPayments.size} upcoming",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        
        Spacer(modifier = Modifier.height(dims.spacing.sm))
        
        if (upcomingPayments.isEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dims.spacing.md),
                shape = MaterialTheme.shapes.largeIncreased,
                colors = CardDefaults.cardColors(
                    containerColor = LocalDashboardTheme.current.cardContainerColor
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No upcoming payments",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Horizontal scroll with snap behavior
            androidx.compose.foundation.lazy.LazyRow(
                state = lazyListState,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = dims.spacing.md),
                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(lazyListState)
            ) {
                items(upcomingPayments.size) { index ->
                    val payable = upcomingPayments[index]
                    
                    UpcomingPaymentCard(
                        payable = payable,
                        mainCurrency = mainCurrency,
                        onClick = { onPayableClick(payable) },
                        modifier = Modifier
                            .width(200.dp)
                            .aspectRatio(4f / 3f)
                    )
                }
            }
            
            // Page indicator dots - show only when scrolling
            if (upcomingPayments.size > 1) {
                // Track if user is scrolling
                val isScrolling by remember {
                    derivedStateOf { lazyListState.isScrollInProgress }
                }
                
                // Track visibility with delay for hiding
                var showDots by remember { mutableStateOf(false) }
                
                LaunchedEffect(isScrolling) {
                    if (isScrolling) {
                        showDots = true
                    } else {
                        // Hide dots after 2 seconds of no scrolling
                        kotlinx.coroutines.delay(2000)
                        showDots = false
                    }
                }
                
                // Use derivedStateOf to avoid frequently changing state reads
                val activeIndex by remember {
                    derivedStateOf {
                        val firstVisible = lazyListState.firstVisibleItemIndex
                        val scrollOffset = lazyListState.firstVisibleItemScrollOffset
                        val itemSize = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 1
                        if (scrollOffset > itemSize / 2) {
                            (firstVisible + 1).coerceAtMost(upcomingPayments.size - 1)
                        } else {
                            firstVisible
                        }
                    }
                }
                
                androidx.compose.animation.AnimatedVisibility(
                    visible = showDots,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(dims.spacing.sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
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
                                            color = if (isSelected)
                                                MaterialTheme.colorScheme.primary
                                            else
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                                            shape = androidx.compose.foundation.shape.CircleShape
                                        )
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
    onClick: () -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val accentColor = payable.backgroundColor

    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = LocalDashboardTheme.current.emphasizedCardContainerColor
        ),
        shape = MaterialTheme.shapes.largeIncreased,
        elevation = CardDefaults.cardElevation(defaultElevation = dims.cardDimensions.elevatedElevation)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top section: Date badge and name
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Date badge
                UpcomingDateBadge(
                    dateMillis = payable.nextDueDateMillis,
                    accentColor = accentColor
                )
                
                // Name and due date
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = payable.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = payable.dueDate,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            // Bottom section: Billing cycle + Price
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                // Billing cycle chip
                Surface(
                    color = accentColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(dims.radii.chip)
                ) {
                    Text(
                        text = payable.billingCycle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                
                // Price
                val displayAmount = payable.convertedPrice ?: (payable.price.toDoubleOrNull() ?: 0.0)
                val currencySymbol = getCurrencySymbol(mainCurrency)
                
                Text(
                    text = String.format(Locale.US, "%s%.2f", currencySymbol, displayAmount),
                    style = MaterialTheme.typography.titleLargeEmphasized.withTabularNumbers(),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun UpcomingDateBadge(
    dateMillis: Long,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    if (dateMillis == 0L) return
    
    val date = java.util.Date(dateMillis)
    val platformLocale = LocalLocale.current.platformLocale
    val dayFormat = java.text.SimpleDateFormat("dd", platformLocale)
    val monthFormat = java.text.SimpleDateFormat("MMM", platformLocale)
    
    // Use shared WCAG relative luminance contrast colors
    val textColor = contrastColorsFor(accentColor).primary

    Surface(
        color = accentColor,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = dayFormat.format(date),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = textColor
            )
            Text(
                text = monthFormat.format(date).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = textColor.copy(alpha = 0.9f)
            )
        }
    }
}
