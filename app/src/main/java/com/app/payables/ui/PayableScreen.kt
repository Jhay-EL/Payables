@file:Suppress("AssignedValueIsNeverRead", "UseDestructuringDeclaration", "UseDestructuring")

package com.app.payables.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.app.payables.R
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.theme.*
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.LocalizedLabelMapper
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.time.Duration.Companion.milliseconds
import java.time.format.DateTimeFormatter

@Composable
fun PayableScreen(
    onBack: () -> Unit = {},
    onNavigateToAddPayable: () -> Unit = {},
    onPayableClick: (PayableItemData) -> Unit = { (_) -> },
    onMarkAsPaid: ((PayableItemData) -> Unit)? = null,
    payables: List<PayableItemData> = emptyList(),
    screenTitle: String = stringResource(R.string.payable_default_title),
    totalAmountLabel: String = stringResource(R.string.payable_default_total_label),
    mainCurrency: String = "EUR", // User's default currency from settings
    isPausedList: Boolean = false,
    isFinishedList: Boolean = false,
    showBackButton: Boolean = true,
    onOpenAddSheet: (() -> Unit)? = null,
    onOpenHidePanel: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
) {

    var showTopBarMenu by remember { mutableStateOf(value = false) }
    var showSearch by rememberSaveable { mutableStateOf(value = false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSortSheet by remember { mutableStateOf(value = false) }
    var showFilterSheet by remember { mutableStateOf(value = false) }
    var pendingMarkAsPaidPayable by remember { mutableStateOf<PayableItemData?>(null) }

    // State for sorting
    var sortOption by rememberSaveable { mutableStateOf(SortOption.DueDate) }
    var sortDirection by rememberSaveable { mutableStateOf(SortDirection.Ascending) }

    // State for filtering
    var filterState by rememberSaveable(
        stateSaver = listSaver(
            save = { (selectedBillingCycle, paymentMethods) ->
                buildList {
                    add(selectedBillingCycle ?: "")
                    paymentMethods.forEach { (k, v) ->
                        if (v) add(k)
                    }
                }
            },
        ) { saved ->
            val cycle = saved.firstOrNull()?.takeIf { it.isNotEmpty() }
            val methods = saved.drop(1).associateWith { true }
            FilterState(selectedBillingCycle = cycle, paymentMethods = methods)
        },
    ) { mutableStateOf(FilterState()) }

    // Apply filters to the initial list
    val filteredPayables = remember(payables, filterState) {
        val selectedMethods = filterState.paymentMethods.filterValues { it }.keys
        buildList {
            for (payable in payables) {
                val cycleMatch = (filterState.selectedBillingCycle == null) ||
                    (payable.billingCycle == filterState.selectedBillingCycle)
                val methodMatch = selectedMethods.isEmpty() || (payable.paymentMethod in selectedMethods)
                if (cycleMatch && methodMatch) {
                    add(payable)
                }
            }
        }
    }

    // Filter payables based on search query
    val searchFilteredPayables = remember(filteredPayables, searchQuery) {
        if (searchQuery.isBlank()) {
            filteredPayables
        } else {
            buildList {
                for (payable in filteredPayables) {
                    if (
                        payable.name.contains(searchQuery, ignoreCase = true) ||
                        payable.planType.contains(searchQuery, ignoreCase = true)
                    ) {
                        add(payable)
                    }
                }
            }
        }
    }

    // Apply sorting to the search-filtered list
    @Suppress("UseDestructuring")
    val sortedPayables = remember(searchFilteredPayables, sortOption, sortDirection, isPausedList, isFinishedList) {
        val sortedList = when (sortOption) {
            SortOption.Name -> searchFilteredPayables.sortedBy(PayableItemData::name)
            SortOption.Amount -> searchFilteredPayables.sortedBy { (_, _, _, price) -> price.toDoubleOrNull() ?: 0.0 }
            SortOption.DueDate -> when {
                isFinishedList -> searchFilteredPayables.sortedByDescending(fun(it) = it.finishedAtMillis ?: it.createdAt)
                isPausedList -> searchFilteredPayables.sortedByDescending(fun(it) = it.pausedAtMillis ?: it.createdAt)
                else -> searchFilteredPayables.sortedBy(PayableItemData::nextDueDateMillis)
            }
            SortOption.DateAdded -> searchFilteredPayables.sortedBy(PayableItemData::createdAt)
        }
        if (sortDirection == SortDirection.Descending) {
            sortedList.reversed()
        } else {
            sortedList
        }
    }

    val platformLocale = LocalLocale.current.platformLocale

    // Calculate display total based on current filtered/sorted list
    val displayAmount = calculateTotalAmount(sortedPayables, mainCurrency, platformLocale)

    // Determine label: if we have internal filters active, show "Filtered Total"
    // otherwise use the passed label (which comes from Dashboard logic)
    val hasFilterCriteria = (filterState.selectedBillingCycle != null) ||
        filterState.paymentMethods.containsValue(value = true)
    val hasActiveInternalFilters = searchQuery.isNotBlank() || hasFilterCriteria
    
    val displayLabel = if (hasActiveInternalFilters) {
        stringResource(R.string.payable_filtered_total)
    } else {
        totalAmountLabel
    }

    val (spacing) = LocalAppDimensions.current
    val listState = rememberLazyListState()
    val scrollBehavior = rememberPinnedTopBarScrollBehavior()
    var relocatingPayableId by remember { mutableStateOf<String?>(null) }
    val previousDueDates = remember { mutableStateMapOf<String, Long>() }

    // Detect when a payable advances to its next billing cycle (marked as paid or cycle rollover)
    // so it floats smoothly over sibling cards while gliding down to its new sorted position.
    @Suppress("UseDestructuring")
    LaunchedEffect(sortedPayables) {
        var newlyAdvancedId: String? = null
        for (i in sortedPayables.indices) {
            val prevDue = previousDueDates[sortedPayables[i].id]
            if ((prevDue != null) && (sortedPayables[i].nextDueDateMillis > prevDue)) {
                newlyAdvancedId = sortedPayables[i].id
            }
            previousDueDates[sortedPayables[i].id] = sortedPayables[i].nextDueDateMillis
        }
        val activeIds = sortedPayables.mapTo(HashSet(), PayableItemData::id)
        previousDueDates.keys.retainAll(activeIds)
        newlyAdvancedId?.let { relocatingPayableId = it }
    }

    LaunchedEffect(relocatingPayableId) {
        val activeId = relocatingPayableId ?: return@LaunchedEffect
        delay(850.milliseconds)
        if (relocatingPayableId == activeId) {
            relocatingPayableId = null
        }
    }

    BackHandler(enabled = showSearch) {
        showSearch = false
        searchQuery = ""
    }

    val density = LocalDensity.current
    val headerCollapseRangePx = remember(density) { with(density) { 116.dp.toPx() }.coerceAtLeast(1f) }
    val headerCollapseProgress = remember(listState, headerCollapseRangePx) {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> (listState.firstVisibleItemScrollOffset / headerCollapseRangePx).coerceIn(0f, 1f)
            }
        }
    }

    AppTopBarScaffold(
        scrollBehavior = scrollBehavior,
        topBar = {
            TopAppBar(
                title = {
                    var amountHeightPx by remember { mutableIntStateOf(0) }
                    Column(verticalArrangement = Arrangement.Center) {
                        Text(
                            text = screenTitle,
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer {
                                val raw = ((headerCollapseProgress.value - 0.55f) / 0.45f).coerceIn(0f, 1f)
                                val eased = FastOutSlowInEasing.transform(raw)
                                translationY = (amountHeightPx * 0.5f) * (1f - eased)
                            },
                        )
                        Text(
                            text = displayAmount,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .onSizeChanged { amountHeightPx = it.height }
                                .graphicsLayer {
                                    val raw = ((headerCollapseProgress.value - 0.55f) / 0.45f).coerceIn(0f, 1f)
                                    val eased = FastOutSlowInEasing.transform(raw)
                                    alpha = eased
                                    translationY = (1f - eased) * 6.dp.toPx()
                                },
                        )
                    }
                },
                navigationIcon = {
                    if (showBackButton) {
                        AppTopBarBackButton(
                            onClick = onBack,
                            contentDescription = stringResource(R.string.payable_cd_back),
                        )
                    }
                },
                colors = appTransparentTopAppBarColors(),
                scrollBehavior = scrollBehavior,
                actions = {
                    AppTopBarOverflowMenu(
                        expanded = showTopBarMenu,
                        onExpandedChange = { showTopBarMenu = it },
                        contentDescription = stringResource(R.string.payable_cd_more_options),
                    ) {
                        val isMergedFoldableMenu = (onOpenAddSheet != null) ||
                            (onOpenHidePanel != null) ||
                            (onOpenSettings != null)

                        if (isMergedFoldableMenu) {
                            onOpenAddSheet?.let { openAdd ->
                                AppOverflowMenuItem(
                                    text = stringResource(R.string.payable_menu_add),
                                    onClick = {
                                        showTopBarMenu = false
                                        openAdd()
                                    },
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                            }
                            AppOverflowMenuItem(
                                text = stringResource(R.string.payable_menu_search),
                                onClick = {
                                    showTopBarMenu = false
                                    showSearch = !showSearch
                                    if (!showSearch) {
                                        searchQuery = ""
                                    }
                                },
                            )
                            AppOverflowMenuItem(
                                text = stringResource(R.string.payable_menu_filter),
                                onClick = {
                                    showTopBarMenu = false
                                    showFilterSheet = true
                                },
                            )
                            AppOverflowMenuItem(
                                text = stringResource(R.string.payable_menu_sort),
                                onClick = {
                                    showTopBarMenu = false
                                    showSortSheet = true
                                },
                            )
                            if ((onOpenHidePanel != null) || (onOpenSettings != null)) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                                onOpenHidePanel?.let { openHide ->
                                    AppOverflowMenuItem(
                                        text = stringResource(R.string.payable_menu_hide_panel),
                                        onClick = {
                                            showTopBarMenu = false
                                            openHide()
                                        },
                                    )
                                }
                                onOpenSettings?.let { openSettings ->
                                    AppOverflowMenuItem(
                                        text = stringResource(R.string.payable_menu_settings),
                                        onClick = {
                                            showTopBarMenu = false
                                            openSettings()
                                        },
                                    )
                                }
                            }
                        } else {
                            AppOverflowMenuItem(
                                text = stringResource(R.string.payable_menu_search),
                                onClick = {
                                    showTopBarMenu = false
                                    showSearch = !showSearch
                                    if (!showSearch) {
                                        searchQuery = ""
                                    }
                                },
                            )
                            if (!isPausedList && !isFinishedList) {
                                AppOverflowMenuItem(
                                    text = stringResource(R.string.payable_add_payable),
                                    onClick = {
                                        showTopBarMenu = false
                                        onNavigateToAddPayable()
                                    },
                                )
                            }
                            AppOverflowMenuItem(
                                text = stringResource(R.string.payable_menu_filter),
                                onClick = {
                                    showTopBarMenu = false
                                    showFilterSheet = true
                                },
                            )
                            AppOverflowMenuItem(
                                text = stringResource(R.string.payable_menu_sort),
                                onClick = {
                                    showTopBarMenu = false
                                    showSortSheet = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { paddingValues ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            contentPadding = PaddingValues(
                start = spacing.md,
                end = spacing.md,
                top = spacing.md,
                bottom = appBarScreenBottomPadding(),
            ),
        ) {
            item(key = "payable_list_header") {
                Column {
                    // Search Bar - appears under top bar with enhanced smooth animation
                    AnimatedVisibility(
                        visible = showSearch,
                        enter = AppTransitions.inlinePanelExpandEnter(),
                        exit = AppTransitions.inlinePanelShrinkExit(),
                    ) {
                        Column {
                            SearchBar(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                            ) {
                                showSearch = false
                                searchQuery = ""
                            }
                            Spacer(modifier = Modifier.height(spacing.lg))
                        }
                    }

                    // Content with Total Payable / Paused / Finished display
                    // Fluid staggered hide/unhide driven 1:1 by scroll progress
                    Column {
                        Text(
                            text = when {
                                isPausedList -> stringResource(R.string.payable_header_paused)
                                isFinishedList -> stringResource(R.string.payable_header_finished)
                                else -> stringResource(R.string.payable_header_total)
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.graphicsLayer {
                                val raw = (headerCollapseProgress.value / 0.48f).coerceIn(0f, 1f)
                                val eased = FastOutSlowInEasing.transform(raw)
                                alpha = 1f - eased
                                val s = 1f - (0.08f * eased)
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                translationY = -10.dp.toPx() * eased
                            },
                        )

                        Spacer(modifier = Modifier.height(spacing.xs))

                        Text(
                            text = displayAmount,
                            style = MaterialTheme.typography.heroAmountText,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.graphicsLayer {
                                val raw = ((headerCollapseProgress.value - 0.14f) / 0.58f).coerceIn(0f, 1f)
                                val eased = FastOutSlowInEasing.transform(raw)
                                alpha = 1f - eased
                                val s = 1f - (0.12f * eased)
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                translationY = -14.dp.toPx() * eased
                            },
                        )
                        Text(
                            text = displayLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.graphicsLayer {
                                val raw = ((headerCollapseProgress.value - 0.28f) / 0.64f).coerceIn(0f, 1f)
                                val eased = FastOutSlowInEasing.transform(raw)
                                alpha = 1f - eased
                                val s = 1f - (0.06f * eased)
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                translationY = -10.dp.toPx() * eased
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(spacing.lg))
                }
            }

            // Payables List - Stacked Card Design with fluid placement animation
            if (sortedPayables.isEmpty() && searchQuery.isNotBlank()) {
                item(key = "empty_search_state") {
                    // Empty search results state
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.xl),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            Icon(
                                Icons.Default.SearchOff,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                            Text(
                                text = stringResource(R.string.payable_empty_search_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(R.string.payable_empty_search_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
            } else if (sortedPayables.isEmpty() && payables.isEmpty()) {
                item(key = "empty_payables_state") {
                    // Empty state when no payables exist
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.xl),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            Icon(
                                when {
                                    isPausedList -> Icons.Default.PauseCircleOutline
                                    isFinishedList -> Icons.Default.CheckCircleOutline
                                    else -> Icons.Default.Payment
                                },
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                            Text(
                                text = when {
                                    isPausedList -> stringResource(R.string.payable_empty_paused_title)
                                    isFinishedList -> stringResource(R.string.payable_empty_finished_title)
                                    else -> stringResource(R.string.payable_empty_active_title)
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = when {
                                    isPausedList -> stringResource(R.string.payable_empty_paused_subtitle)
                                    isFinishedList -> stringResource(R.string.payable_empty_finished_subtitle)
                                    else -> stringResource(R.string.payable_empty_active_subtitle)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                            if (!isPausedList && !isFinishedList) {
                                Spacer(modifier = Modifier.height(spacing.sm))
                                AppButton(
                                    onClick = onNavigateToAddPayable,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .padding(top = spacing.sm)
                                        .height(48.dp)
                                        .padding(horizontal = spacing.md),
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(spacing.sm))
                                    Text(
                                        stringResource(R.string.payable_add_payable),
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = sortedPayables,
                    key = { _, (id) -> id },
                ) { index, payable ->
                    val isFirst = index == 0
                    val isLast = index == sortedPayables.lastIndex
                    val canHoldToMarkPaid = (onMarkAsPaid != null) && !payable.isPaused && !payable.isFinished
                    val isRelocating = relocatingPayableId == payable.id
                    val relocationScale by animateFloatAsState(
                        targetValue = if (isRelocating) 1.025f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        label = "payableRelocationScale",
                    )
                    PayableCard(
                        title = payable.name,
                        subtitle = payable.planType,
                        amountLabel = CurrencyFormatter.formatCurrency(payable.price, payable.currency, platformLocale),
                        originalCurrency = payable.currency,
                        originalPrice = payable.price,
                        convertedAmount = payable.convertedPrice,
                        convertedCurrency = if (payable.currency != mainCurrency) mainCurrency else null,
                        badge = payable.dueDate,
                        icon = payable.icon,
                        backgroundColor = payable.backgroundColor,
                        customIconUri = payable.customIconUri,
                        isDuplicate = payable.isDuplicate,
                        isPaused = payable.isPaused,
                        isFinished = payable.isFinished,
                        isFirst = isFirst,
                        isLast = isLast,
                        modifier = Modifier
                            .zIndex(if (isRelocating) 2f else 0f)
                            .animateItem(
                                fadeInSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                placementSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = 210f,
                                ),
                                fadeOutSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            )
                            .graphicsLayer {
                                scaleX = relocationScale
                                scaleY = relocationScale
                            },
                        onLongHoldMarkAsPaid = if (canHoldToMarkPaid) {
                            { pendingMarkAsPaidPayable = payable }
                        } else {
                            null
                        },
                    ) { onPayableClick(payable) }
                }
            }
        }
    }
    if (showSortSheet) {
        SortOptionsSheet(
            onDismiss = { showSortSheet = false },
            selectedOption = sortOption,
            onSelectOption = { sortOption = it },
            selectedDirection = sortDirection,
        ) { sortDirection = it }
    }

    if (showFilterSheet) {
        val uniquePaymentMethods = buildSet {
            for (payable in payables) {
                add(paymentMethodOf(payable))
            }
        }.toList()
        FilterOptionsSheet(
            onDismiss = { showFilterSheet = false },
            filterState = filterState,
            onFilterStateChange = { filterState = it },
            paymentMethods = uniquePaymentMethods,
        )
    }

    pendingMarkAsPaidPayable?.let { payableToMark ->
        MarkAsPaidConfirmationDialog(
            payable = payableToMark,
            onDismiss = { pendingMarkAsPaidPayable = null },
        ) {
            relocatingPayableId = payableToMark.id
            pendingMarkAsPaidPayable = null
            onMarkAsPaid?.invoke(payableToMark)
        }
    }
}

private val markPaidDialogDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM dd, yyyy")

@Composable
internal fun MarkAsPaidConfirmationDialog(
    payable: PayableItemData,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val (_, nextDueDate) = remember(payable) { Payable.previewMarkAsPaid(payable) }
    val message = if (nextDueDate != null) {
        val nextDateText = nextDueDate.format(markPaidDialogDateFormatter)
        stringResource(R.string.payable_mark_paid_next_due, nextDateText)
    } else {
        stringResource(R.string.payable_mark_paid_final)
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.payable_mark_paid_title)) },
        text = { Text(message) },
        confirmButton = {
            AppTextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.payable_mark_paid_action))
            }
        },
        dismissButton = {
            AppTextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.payable_cancel))
            }
        },
    )
}

@Composable
internal fun MarkAsUnpaidConfirmationDialog(
    payable: PayableItemData,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val (revertedDueDate, reactivatesPayable) = remember(payable) { Payable.previewMarkAsUnpaid(payable) } ?: return
    val revertedDateText = revertedDueDate.format(markPaidDialogDateFormatter)
    val message = if (reactivatesPayable) {
        stringResource(R.string.payable_mark_unpaid_reactivate, revertedDateText)
    } else {
        stringResource(R.string.payable_mark_unpaid_revert, revertedDateText)
    }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.payable_mark_unpaid_title)) },
        text = { Text(message) },
        confirmButton = {
            AppTextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.payable_mark_unpaid_action))
            }
        },
        dismissButton = {
            AppTextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.payable_cancel))
            }
        },
    )
}

private fun paymentMethodOf(payable: PayableItemData): String = payable.paymentMethod

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterOptionsSheet(
    onDismiss: () -> Unit,
    filterState: FilterState,
    onFilterStateChange: (FilterState) -> Unit,
    paymentMethods: List<String>,
) {
    val (spacing, radii) = LocalAppDimensions.current
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = topSheetShape(radii.sheetTop),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md)
                .padding(bottom = spacing.lg),
        ) {
            Spacer(modifier = Modifier.height(spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.payable_filter_by),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
                if ((filterState.selectedBillingCycle != null) || filterState.paymentMethods.containsValue(value = true)) {
                    AppTextButton(
                        onClick = { onFilterStateChange(FilterState()) },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.payable_filter_clear))
                    }
                }
            }
            Spacer(modifier = Modifier.height(spacing.lg))
            Text(
                stringResource(R.string.payable_filter_billing_cycle),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Spacer(modifier = Modifier.height(spacing.sm))
            val billingCycles = listOf("Weekly", "Monthly", "Quarterly", "Yearly")
            Column {
                billingCycles.forEachIndexed { index, cycle ->
                    val isSelected = filterState.selectedBillingCycle == cycle
                    val toggleCycle = {
                        onFilterStateChange(
                            filterState.copy(selectedBillingCycle = if (isSelected) null else cycle),
                        )
                    }
                    AppSegmentedListItem(
                        selected = isSelected,
                        onClick = toggleCycle,
                        isFirst = index == 0,
                        isLast = index == billingCycles.lastIndex,
                        leadingContent = {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                        },
                    ) {
                        Text(
                            text = LocalizedLabelMapper.billingCycleLabel(cycle),
                            style = if (isSelected) {
                                MaterialTheme.typography.bodyLargeEmphasized
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(spacing.lg))
            Text(
                stringResource(R.string.payable_filter_payment_method),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Spacer(modifier = Modifier.height(spacing.sm))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                paymentMethods.forEach { method ->
                    val selected = filterState.paymentMethods[method] ?: false
                    AppToggleButton(
                        checked = selected,
                        onCheckedChange = {
                            val updatedMethods = filterState.paymentMethods.toMutableMap()
                            updatedMethods[method] = !selected
                            onFilterStateChange(filterState.copy(paymentMethods = updatedMethods))
                        },
                        colors = FilledTonalToggleButtonDefaults.colors(),
                    ) {
                        Text(LocalizedLabelMapper.paymentMethodLabel(method))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortOptionsSheet(
    onDismiss: () -> Unit,
    selectedOption: SortOption,
    onSelectOption: (SortOption) -> Unit,
    selectedDirection: SortDirection,
    onSelectDirection: (SortDirection) -> Unit,
) {
    val (spacing, radii) = LocalAppDimensions.current
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = topSheetShape(radii.sheetTop),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md)
                .padding(bottom = spacing.lg),
        ) {
            Text(
                stringResource(R.string.payable_sort_by),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Spacer(modifier = Modifier.height(spacing.md))
            Column {
                SortOption.entries.forEachIndexed { index, option ->
                    val isSelected = selectedOption == option
                    AppSegmentedListItem(
                        selected = isSelected,
                        onClick = { onSelectOption(option) },
                        isFirst = index == 0,
                        isLast = index == SortOption.entries.lastIndex,
                        leadingContent = {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                        },
                    ) {
                        Text(
                            text = when (option) {
                                SortOption.Name -> stringResource(R.string.payable_sort_name)
                                SortOption.Amount -> stringResource(R.string.payable_sort_amount)
                                SortOption.DueDate -> stringResource(R.string.payable_sort_due_date)
                                SortOption.DateAdded -> stringResource(R.string.payable_sort_date_added)
                            },
                            style = if (isSelected) {
                                MaterialTheme.typography.bodyLargeEmphasized
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(spacing.lg))
            Text(
                stringResource(R.string.payable_sort_direction),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Spacer(modifier = Modifier.height(spacing.md))
            val ascendingLabel = stringResource(R.string.payable_sort_ascending)
            val descendingLabel = stringResource(R.string.payable_sort_descending)
            AppConnectedButtonGroup(
                options = SortDirection.entries,
                selectedOption = selectedDirection,
                onOptionSelected = onSelectDirection,
                label = { direction ->
                    when (direction) {
                        SortDirection.Ascending -> ascendingLabel
                        SortDirection.Descending -> descendingLabel
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun PayableCard(
    title: String,
    subtitle: String,
    amountLabel: String,
    badge: String,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    originalCurrency: String = "",
    originalPrice: String = "",
    convertedAmount: Double? = null,
    convertedCurrency: String? = null,
    icon: ImageVector = Icons.Filled.Payment,
    customIconUri: String? = null,
    isDuplicate: Boolean = false,
    isPaused: Boolean = false,
    isFinished: Boolean = false,
    isFirst: Boolean = true,
    isLast: Boolean = true,
    onLongHoldMarkAsPaid: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val (_, _, _, _, _, groupTopCornerRadius, groupBottomCornerRadius, groupInnerCornerRadius) = LocalDashboardTheme.current
    val (spacing, _, iconSizes, cardDimensions) = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }
    val coroutineScope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    val holdProgress = remember { Animatable(0f) }
    var isHoldingAmount by remember { mutableStateOf(value = false) }
    val amountPillScale by animateFloatAsState(
        targetValue = if (isHoldingAmount) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "amountPillHoldScale",
    )
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongHoldMarkAsPaid by rememberUpdatedState(onLongHoldMarkAsPaid)
    
    // Calculate text colors based on background brightness
    val (textColor, secondaryTextColor, iconTint) = contrastColorsFor(backgroundColor)

    // Expressive stacked card corner radius morphing on press
    val isPressed by interactionSource.collectIsPressedAsState()
    var isCardHeld by remember { mutableStateOf(value = false) }
    LaunchedEffect(isPressed) {
        if (isPressed) {
            delay(250.milliseconds)
        }
        isCardHeld = isPressed
    }
    val cardShape = rememberExpressiveGroupedCardShape(
        isFirst = isFirst,
        isLast = isLast,
        isPressed = isPressed,
        topOuterRadius = groupTopCornerRadius,
        bottomOuterRadius = groupBottomCornerRadius,
        innerRadius = groupInnerCornerRadius,
    )

    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val cardModifier = modifier
        .fillMaxWidth()
        .padding(bottom = if (isLast) 0.dp else cardDimensions.stackedGap)
        .then(
            if (onClick != null) {
                Modifier.pressableCard(interactionSource = interactionSource)
            } else {
                Modifier
            },
        )
        .then(
            if (useFrostedGlass) {
                Modifier.frostedGlassCard(
                    shape = cardShape,
                    customTintColor = backgroundColor,
                )
            } else {
                Modifier
            },
        )
    val cardColors = CardDefaults.cardColors(
        containerColor = if (useFrostedGlass) Color.Transparent else backgroundColor,
    )
    val cardElevation = if (useFrostedGlass) {
        zeroCardElevation()
    } else {
        CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
    }
    val cardContent: @Composable ColumnScope.() -> Unit = {
        CompositionLocalProvider(LocalCardHeld provides isCardHeld) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = holdProgress.value
                        alpha = 1f - (0.45f * p)
                        val contentScale = 1f - (0.025f * p)
                        scaleX = contentScale
                        scaleY = contentScale
                    }
                    .padding(spacing.card),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Service Icon (adds a subtle contrasting backing plate only if the icon clashes with backgroundColor)
                if (customIconUri != null) {
                    var imageModel by remember(customIconUri) { mutableStateOf<Any?>(customIconUri.toUri()) }
                    val iconProfile by produceState<com.app.payables.util.IconColorProfile?>(
                        initialValue = null,
                        key1 = customIconUri,
                    ) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.app.payables.util.BrandCardColorOptimizer.analyzeIconFromPathOrUri(customIconUri)
                        }
                    }
                    val backingPlateColor = remember(backgroundColor, iconProfile) {
                        com.app.payables.util.BrandCardColorOptimizer.resolveContrastBackingColor(
                            cardBackgroundColor = backgroundColor,
                            iconProfile = iconProfile,
                        )
                    }
                    if (backingPlateColor != null) {
                        Box(
                            modifier = Modifier
                                .size(iconSizes.serviceIcon)
                                .clip(RoundedCornerShape(12.dp))
                                .background(backingPlateColor)
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = imageModel,
                                contentDescription = stringResource(R.string.payable_cd_logo, title),
                                onError = { (_) ->
                                    val currentModel = imageModel.toString()
                                    if (currentModel.contains("/symbol")) {
                                        imageModel = currentModel.replace("/symbol", "/icon")
                                    } else if (currentModel.contains("/icon")) {
                                        imageModel = currentModel.replace("/icon", "/logo")
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else {
                        AsyncImage(
                            model = imageModel,
                            contentDescription = stringResource(R.string.payable_cd_logo, title),
                            onError = { (_) ->
                                val currentModel = imageModel.toString()
                                if (currentModel.contains("/symbol")) {
                                    imageModel = currentModel.replace("/symbol", "/icon")
                                } else if (currentModel.contains("/icon")) {
                                    imageModel = currentModel.replace("/icon", "/logo")
                                }
                            },
                            modifier = Modifier.size(iconSizes.serviceIcon),
                        )
                    }
                } else {
                    // Default Material Icon
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(iconSizes.serviceIcon),
                    )
                }

                // Service Details
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        AppHoldMarqueeText(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Medium,
                            ),
                            color = textColor,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isDuplicate) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        color = textColor.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.payable_badge_duplicate),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    AppHoldMarqueeText(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = secondaryTextColor,
                    )
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        val statusIcon = when {
                            isFinished -> Icons.Default.CheckCircleOutline
                            isPaused -> Icons.Default.PauseCircleOutline
                            else -> Icons.Default.CalendarToday
                        }
                        val statusText = when {
                            isFinished -> stringResource(R.string.payable_status_finished)
                            isPaused -> stringResource(R.string.payable_status_paused)
                            else -> badge
                        }
                        Icon(
                            statusIcon,
                            contentDescription = null,
                            tint = secondaryTextColor,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryTextColor,
                        )
                    }
                }
            }

            val platformLocale = LocalLocale.current.platformLocale

            // Amount Label with optional converted amount (hold to trigger "Mark as paid")
            val amountHoldModifier = if (onLongHoldMarkAsPaid != null) {
                Modifier
                    .graphicsLayer {
                        scaleX = amountPillScale
                        scaleY = amountPillScale
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                isHoldingAmount = true
                                var holdStarted = false
                                var holdCompleted = false
                                val holdJob = coroutineScope.launch {
                                    delay(120.milliseconds)
                                    holdStarted = true
                                    holdProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(
                                            durationMillis = 2500,
                                            easing = LinearEasing,
                                        ),
                                    )
                                    holdCompleted = true
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    currentOnLongHoldMarkAsPaid?.invoke()
                                    holdProgress.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                    )
                                }

                                val released = try {
                                    tryAwaitRelease()
                                } finally {
                                    isHoldingAmount = false
                                    if (!holdCompleted) {
                                        holdJob.cancel()
                                        if (holdProgress.value > 0f) {
                                            coroutineScope.launch {
                                                holdProgress.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(
                                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                                        stiffness = Spring.StiffnessMedium,
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }

                                if (released && !holdStarted && !holdCompleted) {
                                    currentOnClick?.invoke()
                                }
                            },
                        )
                    }
            } else {
                Modifier
            }
            Column(
                modifier = amountHoldModifier,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // If conversion available, show main currency in container, otherwise show original
                if ((convertedAmount != null) && (convertedCurrency != null)) {
                    // Main currency amount in container
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = textColor.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = CurrencyFormatter.formatCurrency(convertedAmount, convertedCurrency, platformLocale),
                            style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(),
                            color = textColor,
                            modifier = Modifier.padding(
                                horizontal = spacing.md,
                                vertical = spacing.sm,
                            ),
                        )
                    }
                    // Original currency below
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = CurrencyFormatter.formatCurrency(originalPrice, originalCurrency, platformLocale),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor,
                    )
                } else {
                    // No conversion - show original currency in container
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = textColor.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = amountLabel,
                            style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(),
                            color = textColor,
                            modifier = Modifier.padding(
                                horizontal = spacing.md,
                                vertical = spacing.sm,
                            ),
                        )
                    }
                }
            }
        }

            val progress = holdProgress.value
            if (progress > 0.001f) {
                val primaryContainer = MaterialTheme.colorScheme.primaryContainer
                val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
                val primaryColor = MaterialTheme.colorScheme.primary

                // Fluid radial wave bloom expanding outward from the held amount pill
                Canvas(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(cardShape),
                ) {
                    val origin = Offset(x = size.width * 0.84f, y = size.height * 0.5f)
                    val maxRadius = hypot(origin.x, size.height) * 1.15f
                    val currentRadius = (maxRadius * progress).coerceAtLeast(1f)

                    drawRect(color = Color.Black.copy(alpha = 0.18f * progress))

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryContainer.copy(alpha = 0.86f * progress),
                                primaryColor.copy(alpha = 0.52f * progress),
                                primaryColor.copy(alpha = 0.14f * progress),
                            ),
                            center = origin,
                            radius = currentRadius,
                        ),
                        radius = currentRadius,
                        center = origin,
                    )

                    val ringAlpha = ((1f - (progress * 0.65f)) * 0.85f).coerceIn(0f, 1f)
                    drawCircle(
                        color = onPrimaryContainer.copy(alpha = ringAlpha),
                        radius = currentRadius,
                        center = origin,
                        style = Stroke(width = 2.5.dp.toPx()),
                    )
                }

                // Centered "Mark as paid" capsule with live 360° circular progress ring
                val pillProgress = ((progress - 0.02f) / 0.14f).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier.matchParentSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = primaryContainer.copy(alpha = 0.97f),
                        shadowElevation = 6.dp,
                        modifier = Modifier.graphicsLayer {
                            alpha = pillProgress
                            val scale = 0.80f + (0.20f * pillProgress) + (0.04f * progress)
                            scaleX = scale
                            scaleY = scale
                            translationX = (1f - pillProgress) * 28f
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Box(
                                modifier = Modifier.size(22.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val strokeWidth = 2.2.dp.toPx()
                                    drawArc(
                                        color = onPrimaryContainer.copy(alpha = 0.24f),
                                        startAngle = -90f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                                    )
                                    drawArc(
                                        color = onPrimaryContainer,
                                        startAngle = -90f,
                                        sweepAngle = 360f * progress,
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = stringResource(R.string.payable_mark_paid_action),
                                    tint = onPrimaryContainer,
                                    modifier = Modifier
                                        .size(13.dp)
                                        .graphicsLayer {
                                            val checkScale = 0.72f + (0.36f * progress)
                                            scaleX = checkScale
                                            scaleY = checkScale
                                        },
                                )
                            }
                            Text(
                                text = stringResource(R.string.payable_mark_paid_action),
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                color = onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = cardModifier,
            shape = cardShape,
            colors = cardColors,
            elevation = cardElevation,
            interactionSource = interactionSource,
            content = cardContent,
        )
    } else {
        Card(
            modifier = cardModifier,
            shape = cardShape,
            colors = cardColors,
            elevation = cardElevation,
            content = cardContent,
        )
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    val (spacing, _, _, cardDimensions) = LocalAppDimensions.current
    val frostedGlass = rememberFrostedCardsEnabled()
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val scale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "payableSearchBarScale",
    )

    LaunchedEffect(Unit) {
        awaitFrame()
        focusRequester.requestFocus()
    }

    Surface(
        shape = CircleShape,
        color = if (frostedGlass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = if (frostedGlass) 0.dp else cardDimensions.topBarElevation,
        shadowElevation = if (frostedGlass) 0.dp else 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (frostedGlass) {
                    Modifier.frostedGlassCard(shape = CircleShape, emphasized = true)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = spacing.md, end = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = stringResource(R.string.payable_menu_search),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = spacing.sm)
                    .focusRequester(focusRequester),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { keyboardController?.hide() },
                ),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.payable_search_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Default.Clear,
                        contentDescription = stringResource(R.string.payable_cd_clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        keyboardController?.hide()
                        onClose()
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.payable_cd_close_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// Data class for payable items
data class PayableItemData(
    val id: String = "", // Unique identifier for the payable
    val name: String,
    val planType: String,
    val price: String,
    val currency: String,
    val dueDate: String,
    val icon: ImageVector,
    val backgroundColor: Color,
    val category: String = "Not set",
    val customIconUri: String? = null, // URI for custom imported icons
    val notes: String = "", // Notes field for storing user notes
    val website: String = "", // Website field for storing related URLs
    val paymentMethod: String = "Not set", // Payment method for the payable
    val isRecurring: Boolean = true, // Whether the payable recurs
    val isPaused: Boolean = false, // Whether the payable is paused
    val isFinished: Boolean = false, // Whether the payable is finished
    val billingStartDate: String = "", // Original billing start date for editing
    val billingCycle: String = "Monthly", // Billing cycle (Monthly, Weekly, Quarterly, Yearly)
    val endDate: String? = null,
    val createdAt: Long = 0L,
    val billingDateMillis: Long = 0L,
    val nextDueDateMillis: Long = 0L,
    // Currency conversion fields
    val convertedPrice: Double? = null, // Amount in main currency (null if same currency or unavailable)
    val mainCurrency: String? = null,   // The user's main currency code
    val exchangeRate: Double? = null,   // Exchange rate used for conversion (1 source = X main)
    // Pause tracking
    val pausedAtMillis: Long? = null,   // Timestamp when payable was paused (null = never paused or currently active)
    // Finish tracking
    val finishedAtMillis: Long? = null,  // Timestamp when payable was finished (null = never finished or currently active)
    // End date millis for precise calculation
    val endDateMillis: Long? = null,
    // Brand colors from BrandFetch API (comma-separated hex values)
    val brandColors: String? = null,
    // Raw un-fallback description & icon name so editing preserves original values
    val rawDescription: String? = null,
    val iconName: String = "Payment",
    // Chronological price history segments (empty = single constant price from billingDateMillis)
    val priceHistory: List<PriceHistoryEntry> = emptyList(),
    // Configured future/latest price from entity (may differ from active-cycle price before effectiveDate)
    val configuredPrice: String = price,
    val configuredCurrency: String = currency,
    val configuredConvertedPrice: Double? = convertedPrice,
    val configuredMainCurrency: String? = mainCurrency,
    val configuredExchangeRate: Double? = exchangeRate,
    val paidThroughMillis: Long? = null,
    val isDuplicate: Boolean = false,
    val duplicateSourceSignature: String? = null,
)

enum class SortOption {
    Name,
    Amount,
    DueDate,
    DateAdded,
}

enum class SortDirection {
    Ascending,
    Descending,
}

data class FilterState(
    val selectedBillingCycle: String? = null,
    val paymentMethods: Map<String, Boolean> = emptyMap(),
)

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun PayableScreenPreview() {
    AppTheme {
        PayableScreen(
            onNavigateToAddPayable = { /* Preview - no navigation */ },
            onPayableClick = { (_) -> /* Preview - no navigation */ },
            screenTitle = "Entertainment",
            payables = listOf(
                PayableItemData(
                    id = "preview-spotify",
                    name = "Spotify",
                    planType = "Premium Duo",
                    price = "8.99",
                    currency = "EUR",
                    dueDate = "Tomorrow",
                    icon = Icons.Filled.MusicNote,
                    backgroundColor = Color(0xFF1DB954), // Spotify Green
                    category = "Entertainment",
                    notes = "Premium Duo subscription for two accounts",
                    website = "www.spotify.com/account",
                    paymentMethod = "Visa",
                    isFinished = false, // Explicitly active
                    billingStartDate = "October 01, 2024",
                    billingCycle = "Monthly",
                ),
                PayableItemData(
                    id = "preview-netflix",
                    name = "Netflix",
                    planType = "Standard",
                    price = "12.99",
                    currency = "EUR",
                    dueDate = "In 3 days",
                    icon = Icons.Filled.Movie,
                    backgroundColor = Color(0xFFE50914), // Netflix Red
                    category = "Entertainment",
                    notes = "Standard plan with HD streaming",
                    website = "www.netflix.com",
                    paymentMethod = "MasterCard",
                    isFinished = false, // Explicitly active
                    billingStartDate = "September 15, 2024",
                    billingCycle = "Monthly",
                ),
            ),
        )
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun PayableScreenEmptyPreview() {
    AppTheme {
        PayableScreen(
            onNavigateToAddPayable = { /* Preview - no navigation */ },
            onPayableClick = { (_) -> /* Preview - no navigation */ },
        )
    }
}