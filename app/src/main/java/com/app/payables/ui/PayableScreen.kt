package com.app.payables.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.app.payables.theme.*
import androidx.activity.compose.BackHandler

@Suppress("AssignedValueIsNeverRead")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayableScreen(
    onBack: () -> Unit = {},
    onNavigateToAddPayable: () -> Unit = {},
    onPayableClick: (PayableItemData) -> Unit = {},
    payables: List<PayableItemData> = emptyList(),
    screenTitle: String = "All",
    totalAmountLabel: String = "Monthly expenses",
    mainCurrency: String = "EUR" // User's default currency from settings
) {

    var showTopBarMenu by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSortSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    // State for sorting
    var sortOption by remember { mutableStateOf(SortOption.DueDate) }
    var sortDirection by remember { mutableStateOf(SortDirection.Ascending) }

    // State for filtering
    var filterState by remember { mutableStateOf(FilterState()) }

    // Apply filters to the initial list
    val filteredPayables = remember(payables, filterState) {
        payables.filter { payable ->
            val selectedMethods = filterState.paymentMethods.filterValues { it }.keys

            val cycleMatch = filterState.selectedBillingCycle == null || payable.billingCycle == filterState.selectedBillingCycle
            val methodMatch = selectedMethods.isEmpty() || payable.paymentMethod in selectedMethods

            cycleMatch && methodMatch
        }
    }

    // Filter payables based on search query
    val searchFilteredPayables = remember(filteredPayables, searchQuery) {
        if (searchQuery.isBlank()) {
            filteredPayables
        } else {
            filteredPayables.filter { payable ->
                payable.name.contains(searchQuery, ignoreCase = true) ||
                payable.planType.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    // Apply sorting to the search-filtered list
    val sortedPayables = remember(searchFilteredPayables, sortOption, sortDirection) {
        val sortedList = when (sortOption) {
            SortOption.Name -> searchFilteredPayables.sortedBy { it.name }
            SortOption.Amount -> searchFilteredPayables.sortedBy { it.price.toDoubleOrNull() ?: 0.0 }
            SortOption.DueDate -> searchFilteredPayables.sortedBy { it.nextDueDateMillis }
            SortOption.DateAdded -> searchFilteredPayables.sortedBy { it.createdAt }
        }
        if (sortDirection == SortDirection.Descending) {
            sortedList.reversed()
        } else {
            sortedList
        }
    }

    // Calculate display total based on current filtered/sorted list
    val displayAmount = calculateTotalAmount(sortedPayables, mainCurrency)

    // Determine label: if we have internal filters active, show "Filtered Total"
    // otherwise use the passed label (which comes from Dashboard logic)
    val hasActiveInternalFilters = searchQuery.isNotBlank() || 
                                  (filterState.selectedBillingCycle != null) || 
                                  filterState.paymentMethods.containsValue(true)
    
    val displayLabel = if (hasActiveInternalFilters) "Filtered Total" else totalAmountLabel

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Text(
                        text = screenTitle,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                navigationIcon = { 
                    IconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) { 
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") 
                    } 
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { showTopBarMenu = true },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options")
                        }
                        AppOverflowMenu(
                            expanded = showTopBarMenu,
                            onDismissRequest = {
                                android.util.Log.d("PayableScreenDropdown", "onDismissRequest called")
                                showTopBarMenu = false
                            }
                        ) {
                            AppOverflowMenuItem(
                                text = "Search",
                                onClick = {
                                    showTopBarMenu = false
                                    showSearch = !showSearch
                                    if (!showSearch) {
                                        searchQuery = ""
                                    }
                                }
                            )
                            AppOverflowMenuItem(
                                text = "Add Payable",
                                onClick = {
                                    showTopBarMenu = false
                                    onNavigateToAddPayable()
                                }
                            )
                            AppOverflowMenuItem(
                                text = "Filter",
                                onClick = {
                                    showTopBarMenu = false
                                    showFilterSheet = true
                                }
                            )
                            AppOverflowMenuItem(
                                text = "Sort",
                                onClick = {
                                    showTopBarMenu = false
                                    showSortSheet = true
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors()
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(
                    start = LocalAppDimensions.current.spacing.md,
                    end = LocalAppDimensions.current.spacing.md,
                    top = LocalAppDimensions.current.spacing.md
                )
                .verticalScroll(rememberScrollState())
        ) {
            // Search Bar - appears under top bar with enhanced smooth animation
            AnimatedVisibility(
                visible = showSearch,
                enter = AppTransitions.inlinePanelExpandEnter(),
                exit = AppTransitions.inlinePanelShrinkExit()
            ) {
                Column {
                    SearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onClose = { 
                            showSearch = false
                            searchQuery = ""
                        }
                    )
                    Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.lg))
                }
            }
            
            // Content with Total Payable display
            Column {
                Text(
                    text = "Total Payable",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.xs))
                
                Text(
                    text = when (mainCurrency) {
                        "EUR" -> "€$displayAmount"
                        "USD" -> "$$displayAmount"
                        "GBP" -> "£$displayAmount"
                        "JPY" -> "¥$displayAmount"
                        else -> "$mainCurrency $displayAmount"
                    },
                    style = MaterialTheme.typography.heroAmountText,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.lg))

            // Payables List - Stacked Card Design
            if (sortedPayables.isEmpty() && searchQuery.isNotBlank()) {
                // Empty search results state
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = LocalAppDimensions.current.spacing.xl),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(LocalAppDimensions.current.spacing.md)
                    ) {
                        Icon(
                            Icons.Default.SearchOff,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                        Text(
                            text = "No payables found",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Try searching with different keywords",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            } else if (sortedPayables.isEmpty() && payables.isEmpty()) {
                // Empty state when no payables exist
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = LocalAppDimensions.current.spacing.xl),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(LocalAppDimensions.current.spacing.md)
                    ) {
                        Icon(
                            Icons.Default.Payment,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                        Text(
                            text = "No payables yet",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Add your first payable to get started",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                        Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.sm))
                        Button(
                            onClick = onNavigateToAddPayable,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .padding(top = LocalAppDimensions.current.spacing.sm)
                                .height(48.dp)
                                .padding(horizontal = LocalAppDimensions.current.spacing.md)
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(LocalAppDimensions.current.spacing.sm))
                            Text(
                                "Add Payable",
                                style = MaterialTheme.typography.labelLargeEmphasized
                            )
                        }
                    }
                }
            } else {
                sortedPayables.forEachIndexed { index, payable ->
                    key(payable.id) {
                        PayableCard(
                            title = payable.name,
                            subtitle = payable.planType,
                            amountLabel = when (payable.currency) {
                                "EUR" -> "€${payable.price}"
                                "USD" -> "$${payable.price}"
                                "GBP" -> "£${payable.price}"
                                "JPY" -> "¥${payable.price}"
                                else -> "${payable.currency} ${payable.price}"
                            },
                            originalCurrency = payable.currency,
                            originalPrice = payable.price,
                            convertedAmount = payable.convertedPrice,
                            convertedCurrency = if (payable.currency != mainCurrency) mainCurrency else null,
                            badge = payable.dueDate,
                            icon = payable.icon,
                            backgroundColor = payable.backgroundColor,
                            customIconUri = payable.customIconUri,
                            isFirst = index == 0,
                            isLast = index == sortedPayables.lastIndex,
                            onClick = { onPayableClick(payable) }
                        )
                    }
                }
            }

            // Bottom spacing for navigation bar
            val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            Spacer(Modifier.height(bottomInset + LocalAppDimensions.current.spacing.navBarContentBottomMargin))
        }
    }
    if (showSortSheet) {
        SortOptionsSheet(
            onDismiss = { showSortSheet = false },
            selectedOption = sortOption,
            onSelectOption = { sortOption = it },
            selectedDirection = sortDirection,
            onSelectDirection = { sortDirection = it }
        )
    }

    if (showFilterSheet) {
        FilterOptionsSheet(
            onDismiss = { showFilterSheet = false },
            filterState = filterState,
            onFilterStateChange = { filterState = it },
            paymentMethods = payables.map { it.paymentMethod }.distinct()
        )
    }
    
    // Handle back button when menu is open (highest priority)
    BackHandler(enabled = showTopBarMenu) {
        android.util.Log.d("PayableScreenBackHandler", "Closing menu")
        showTopBarMenu = false
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterOptionsSheet(
    onDismiss: () -> Unit,
    filterState: FilterState,
    onFilterStateChange: (FilterState) -> Unit,
    paymentMethods: List<String>
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = topSheetShape(LocalAppDimensions.current.radii.sheetTop),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LocalAppDimensions.current.spacing.md)
                .padding(bottom = LocalAppDimensions.current.spacing.lg)
        ) {
            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Filter by",
                    style = MaterialTheme.typography.headlineSmallEmphasized
                )
                if (filterState.selectedBillingCycle != null || filterState.paymentMethods.containsValue(true)) {
                    TextButton(
                        onClick = { onFilterStateChange(FilterState()) },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text("Clear")
                    }
                }
            }
            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.lg))
            Text(
                "Billing Cycle",
                style = MaterialTheme.typography.titleMediumEmphasized
            )
            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.sm))
            val billingCycles = listOf("Weekly", "Monthly", "Quarterly", "Yearly")
            Column {
                billingCycles.forEachIndexed { index, cycle ->
                    val isSelected = filterState.selectedBillingCycle == cycle
                    val toggleCycle = {
                        onFilterStateChange(
                            filterState.copy(selectedBillingCycle = if (isSelected) null else cycle)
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
                                onClick = null
                            )
                        },
                    ) {
                        Text(
                            text = cycle,
                            style = if (isSelected) {
                                MaterialTheme.typography.bodyLargeEmphasized
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.lg))
            Text(
                "Payment Method",
                style = MaterialTheme.typography.titleMediumEmphasized
            )
            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.sm))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LocalAppDimensions.current.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(LocalAppDimensions.current.spacing.sm),
            ) {
                paymentMethods.forEach { method ->
                    val selected = filterState.paymentMethods[method] ?: false
                    ToggleButton(
                        checked = selected,
                        onCheckedChange = {
                            val updatedMethods = filterState.paymentMethods.toMutableMap()
                            updatedMethods[method] = !selected
                            onFilterStateChange(filterState.copy(paymentMethods = updatedMethods))
                        },
                        colors = FilledTonalToggleButtonDefaults.colors(),
                    ) {
                        Text(method)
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
    onSelectDirection: (SortDirection) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = topSheetShape(LocalAppDimensions.current.radii.sheetTop),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LocalAppDimensions.current.spacing.md)
                .padding(bottom = LocalAppDimensions.current.spacing.lg)
        ) {
            Text(
                "Sort by",
                style = MaterialTheme.typography.headlineSmallEmphasized
            )
            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.md))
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
                                onClick = null
                            )
                        },
                    ) {
                        Text(
                            text = when (option) {
                                SortOption.DueDate -> "Due Date"
                                SortOption.DateAdded -> "Date Added"
                                else -> option.name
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
            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.lg))
            Text(
                "Direction",
                style = MaterialTheme.typography.headlineSmallEmphasized
            )
            Spacer(modifier = Modifier.height(LocalAppDimensions.current.spacing.md))
            AppConnectedButtonGroup(
                options = SortDirection.entries,
                selectedOption = selectedDirection,
                onOptionSelected = onSelectDirection,
                label = { it.name },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PayableCard(
    title: String,
    subtitle: String,
    amountLabel: String,
    originalCurrency: String,
    originalPrice: String,
    convertedAmount: Double? = null,
    convertedCurrency: String? = null,
    badge: String,
    icon: ImageVector,
    backgroundColor: Color,
    customIconUri: String? = null,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit
) {
    val dashboardTheme = LocalDashboardTheme.current
    val dims = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }
    
    // Calculate text colors based on background brightness
    val contrast = contrastColorsFor(backgroundColor)
    val textColor = contrast.primary
    val secondaryTextColor = contrast.secondary
    val iconTint = contrast.iconTint

    // Expressive stacked card corner radius morphing on press
    val isPressed by interactionSource.collectIsPressedAsState()
    val cardShape = rememberExpressiveGroupedCardShape(
        isFirst = isFirst,
        isLast = isLast,
        isPressed = isPressed,
        topOuterRadius = dashboardTheme.groupTopCornerRadius,
        bottomOuterRadius = dashboardTheme.groupBottomCornerRadius,
        innerRadius = dashboardTheme.groupInnerCornerRadius,
    )

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (isLast) 0.dp else dims.cardDimensions.stackedGap)
            .pressableCard(interactionSource = interactionSource),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = backgroundColor
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = dims.cardDimensions.elevation),
        interactionSource = interactionSource
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dims.spacing.card),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(dims.spacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Service Icon (no container)
                if (customIconUri != null) {
                    var imageModel by remember(customIconUri) { mutableStateOf<Any?>(customIconUri.toUri()) }
                    AsyncImage(
                        model = imageModel,
                        contentDescription = "$title logo",
                        onError = {
                            val currentModel = imageModel.toString()
                            if (currentModel.contains("/symbol")) {
                                imageModel = currentModel.replace("/symbol", "/icon")
                            } else if (currentModel.contains("/icon")) {
                                imageModel = currentModel.replace("/icon", "/logo")
                            }
                        },
                        modifier = Modifier.size(dims.iconSizes.serviceIcon)
                    )
                } else {
                    // Default Material Icon
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(dims.iconSizes.serviceIcon)
                    )
                }

                // Service Details
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Medium
                        ),
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = secondaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(dims.spacing.sm))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(dims.spacing.xs)
                    ) {
                        Icon(
                            Icons.Default.CalendarToday,
                            contentDescription = null,
                            tint = secondaryTextColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryTextColor
                        )
                    }
                }
            }

            // Amount Label with optional converted amount
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // If conversion available, show main currency in container, otherwise show original
                if (convertedAmount != null && convertedCurrency != null) {
                    // Main currency amount in container
                    val mainSymbol = when (convertedCurrency) {
                        "EUR" -> "€"
                        "USD" -> "$"
                        "GBP" -> "£"
                        "JPY" -> "¥"
                        else -> convertedCurrency
                    }
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = textColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "$mainSymbol${String.format(java.util.Locale.US, "%.2f", convertedAmount)}",
                            style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(),
                            color = textColor,
                            modifier = Modifier.padding(
                                horizontal = dims.spacing.md, 
                                vertical = dims.spacing.sm
                            )
                        )
                    }
                    // Original currency below with symbol
                    val originalSymbol = when (originalCurrency) {
                        "EUR" -> "€"
                        "USD" -> "$"
                        "GBP" -> "£"
                        "JPY" -> "¥"
                        "PHP" -> "₱"
                        "CHF" -> "CHF"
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
                        "SEK" -> "kr"
                        "NOK" -> "kr"
                        "DKK" -> "kr"
                        "PLN" -> "zł"
                        "THB" -> "฿"
                        "MYR" -> "RM"
                        "IDR" -> "Rp"
                        "VND" -> "₫"
                        "RUB" -> "₽"
                        "TRY" -> "₺"
                        "ZAR" -> "R"
                        "AED" -> "د.إ"
                        "SAR" -> "﷼"
                        else -> originalCurrency
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$originalSymbol$originalPrice",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor
                    )
                } else {
                    // No conversion - show original currency in container
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = textColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = amountLabel,
                            style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(),
                            color = textColor,
                            modifier = Modifier.padding(
                                horizontal = dims.spacing.md, 
                                vertical = dims.spacing.sm
                            )
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit
) {
    // Add subtle scale animation when search bar appears
    val scale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        )
    )
    
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        placeholder = { 
            Text(
                "Search payables...",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingIcon = { 
            Icon(
                Icons.Default.Search,
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Default.Clear,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                IconButton(
                    onClick = onClose,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Close search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color.Transparent
        )
    )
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
    val iconName: String = "Payment"
)

enum class SortOption {
    Name,
    Amount,
    DueDate,
    DateAdded
}

enum class SortDirection {
    Ascending,
    Descending
}

data class FilterState(
    val selectedBillingCycle: String? = null,
    val paymentMethods: Map<String, Boolean> = emptyMap()
)

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun PayableScreenPreview() {
    AppTheme {
        PayableScreen(
            onNavigateToAddPayable = { /* Preview - no navigation */ },
            onPayableClick = { /* Preview - no navigation */ },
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
                    billingCycle = "Monthly"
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
                    billingCycle = "Monthly"
                )
            )
        )
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun PayableScreenEmptyPreview() {
    AppTheme {
        PayableScreen(
            onNavigateToAddPayable = { /* Preview - no navigation */ },
            onPayableClick = { /* Preview - no navigation */ }
        )
    }
}