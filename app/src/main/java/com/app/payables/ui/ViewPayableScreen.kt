@file:Suppress("AssignedValueIsNeverRead", "COMPOSE_APPLIER_CALL_MISMATCH")

package com.app.payables.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.data.Payable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import android.content.Intent
import com.app.payables.theme.*
import androidx.compose.material.icons.filled.Payment
import androidx.activity.compose.BackHandler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewPayableScreen(
    payable: PayableItemData,
    customPaymentMethodRepository: CustomPaymentMethodRepository? = null,
    onBack: () -> Unit = {},
    onEdit: () -> Unit = {},
    onPause: () -> Unit = {},
    onUnpause: () -> Unit = {},
    onFinish: () -> Unit = {},
    onUnfinish: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    
    // Menu state
    var showTopBarMenu by remember { mutableStateOf(false) }

    // Delete confirmation dialog state
    var showDeleteDialog by remember { mutableStateOf(false) }
    
    // Fade-to-top-bar setup
    val titleState = rememberCollapsingTitleState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    val customPaymentMethods by customPaymentMethodRepository?.getAllCustomPaymentMethods()
        ?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) }

    val paymentMethodDetails = remember(payable.paymentMethod, customPaymentMethods) {
        customPaymentMethods.find { it.name == payable.paymentMethod }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AppCollapsingTopBar(
                title = payable.name,
                topBarAlpha = titleState.topBarAlpha,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { showTopBarMenu = !showTopBarMenu },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More options")
                    }

                    AppOverflowMenu(
                        expanded = showTopBarMenu,
                        onDismissRequest = {
                            android.util.Log.d("ViewPayableDropdown", "onDismissRequest called")
                            showTopBarMenu = false
                        }
                    ) {
                        AppOverflowMenuItem(
                            text = "Edit",
                            onClick = {
                                showTopBarMenu = false
                                onEdit()
                            }
                        )
                        if (!payable.isFinished) {
                            AppOverflowMenuItem(
                                text = if (payable.isPaused) "Unpause" else "Pause",
                                onClick = {
                                    showTopBarMenu = false
                                    if (payable.isPaused) onUnpause() else onPause()
                                }
                            )
                        }
                        if (!payable.isPaused) {
                            AppOverflowMenuItem(
                                text = if (payable.isFinished) "Unfinish" else "Finish",
                                onClick = {
                                    showTopBarMenu = false
                                    if (payable.isFinished) onUnfinish() else onFinish()
                                }
                            )
                        }
                        AppOverflowMenuItem(
                            text = "Delete",
                            onClick = {
                                showTopBarMenu = false
                                showDeleteDialog = true
                            }
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        @Suppress("COMPOSABLE_INVOCATION_KIND_NOT_INFERRED")
        BoxWithConstraints(modifier = Modifier.padding(paddingValues)) {
            val viewportHeight = this.maxHeight

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // Icon and Title Section with padding
                Column(
                    modifier = Modifier.padding(horizontal = dims.spacing.md)
                ) {
                    // Y reporter for fade effect
                    Box(Modifier.windowYReporter(titleState.onWindowYChanged))

                    // Content with fade-up transform
                    Column {
                        Spacer(modifier = Modifier.height(dims.spacing.md))

                        // Icon and Title Section
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fadeUpTransform(progress = titleState.fadeProgress)
                                .graphicsLayer { alpha = 1f - titleState.fadeProgress },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Service Icon (no container)
                            if (payable.customIconUri != null) {
                                var imageModel by remember(payable.customIconUri) { mutableStateOf<Any?>(payable.customIconUri.toUri()) }
                                // Custom icon from URI - maintains natural aspect ratio, no square constraint
                                AsyncImage(
                                    model = imageModel,
                                    contentDescription = "${payable.name} logo",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                    onError = {
                                        val currentModel = imageModel.toString()
                                        if (currentModel.contains("/symbol")) {
                                            imageModel = currentModel.replace("/symbol", "/icon")
                                        } else if (currentModel.contains("/icon")) {
                                            imageModel = currentModel.replace("/icon", "/logo")
                                        }
                                    },
                                    modifier = Modifier
                                        .height(dims.iconSizes.heroBadgeContainer)
                                        .widthIn(min = 40.dp, max = 120.dp)
                                        .wrapContentWidth()
                                )
                            } else {
                                // Default Material Icon
                                Icon(
                                    imageVector = payable.icon,
                                    contentDescription = "${payable.name} icon",
                                    modifier = Modifier.size(dims.iconSizes.detailHeroIcon),
                                    tint = payable.backgroundColor
                                )
                            }
                            
                            Spacer(modifier = Modifier.height(dims.spacing.md))
                            
                            // Title
                            Text(
                                text = payable.name,
                                style = MaterialTheme.typography.headlineLargeEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            
                            // Subtitle (Plan Type)
                            Text(
                                text = payable.planType,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = dims.spacing.xs)
                            )
                        }
                        
                        Spacer(modifier = Modifier.height(dims.spacing.lg))
                    }
                }
                
                // Extended Card with fixed content
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = viewportHeight),
                    shape = topSheetShape(dims.radii.sheetTop),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = dims.cardDimensions.elevation)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dims.spacing.lg)
                    ) {
                        // === TOP SECTION: Payment Details ===
                        
                        // Amount
                        PayableDetailRow(
                            label = "Amount:",
                            value = when (payable.currency) {
                                "EUR" -> "€${payable.price}"
                                "USD" -> "$${payable.price}"
                                "GBP" -> "£${payable.price}"
                                "JPY" -> "¥${payable.price}"
                                else -> "${payable.currency} ${payable.price}"
                            }
                        )
                        
                        // Converted Amount (if different currency from main)
                        if (payable.convertedPrice != null && payable.mainCurrency != null && payable.currency != payable.mainCurrency) {
                            Spacer(modifier = Modifier.height(dims.spacing.sm))
                            
                            val mainSymbol = when (payable.mainCurrency) {
                                "EUR" -> "€"
                                "USD" -> "$"
                                "GBP" -> "£"
                                "JPY" -> "¥"
                                else -> payable.mainCurrency
                            }
                            
                            PayableDetailRow(
                                label = "In ${payable.mainCurrency}:",
                                value = "$mainSymbol${String.format(java.util.Locale.US, "%.2f", payable.convertedPrice)}"
                            )
                            
                            // Exchange rate (show as 1 main currency = X payable currency)
                            payable.exchangeRate?.let { rate ->
                                Spacer(modifier = Modifier.height(dims.spacing.sm))
                                val invertedRate = 1.0 / rate
                                PayableDetailRow(
                                    label = "Exchange rate:",
                                    value = "1 ${payable.mainCurrency} = ${String.format(java.util.Locale.US, "%.2f", invertedRate)} ${payable.currency}",
                                    valueColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(dims.spacing.md))
                        
                        // Billing Cycle
                        PayableDetailRow(
                            label = "Billing Cycle:",
                            value = payable.billingCycle
                        )
                        
                        // Group separator space
                        Spacer(modifier = Modifier.height(dims.spacing.lg))
                        
                        // Next billing date
                        PayableDetailRow(
                            label = "Next billing date:",
                            value = formatNextBillingDate(payable)
                        )
                        
                        Spacer(modifier = Modifier.height(dims.spacing.md))
                        
                        // End Date
                        PayableDetailRow(
                            label = "End Date:",
                            value = payable.endDate ?: "N/A"
                        )
                        
                        // Group separator space
                        Spacer(modifier = Modifier.height(dims.spacing.lg))
                        
                        // Payment method
                        PayableDetailRow(
                            label = "Payment method:",
                            value = paymentMethodDetails?.let { "${it.name} •••• ${it.lastFourDigits}" } ?: payable.paymentMethod
                        )
                        
                        Spacer(modifier = Modifier.height(dims.spacing.md))
                        
                        // Category
                        PayableDetailRow(
                            label = "Category:",
                            value = payable.category
                        )
                        
                        // Group separator space (consistent with payment details)
                        Spacer(modifier = Modifier.height(dims.spacing.lg))
                        
                        // === BOTTOM SECTIONS: Website and Notes ===
                        val context = LocalContext.current
                        
                        // Website Section
                        PayableDetailRow(
                            label = "Website:",
                            value = payable.website.ifBlank { "Not provided" },
                            valueColor = if (payable.website.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = if (payable.website.isNotBlank()) {
                                {
                                    try {
                                        val url = if (!payable.website.startsWith("http://") && !payable.website.startsWith("https://")) {
                                            "https://${payable.website}"
                                        } else {
                                            payable.website
                                        }
                                        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        // Handle cases where the URL is invalid or no browser is available
                                    }
                                }
                            } else {
                                null
                            }
                        )
                        
                        // Group separator space (consistent with payment details groups)
                        Spacer(modifier = Modifier.height(dims.spacing.lg))
                        
                        // Notes Section
                        Text(
                            text = "Notes:",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                        
                        Spacer(modifier = Modifier.height(dims.spacing.md))
                        
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    MaterialTheme.shapes.large
                                )
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                    shape = MaterialTheme.shapes.large
                                )
                                .padding(dims.spacing.md),
                            contentAlignment = Alignment.TopStart
                        ) {
                            if (payable.notes.isNotBlank()) {
                                Text(
                                    text = payable.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    text = "No notes available",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                        }
                        
                        // Group separator space (consistent with other groups)
                        Spacer(modifier = Modifier.height(dims.spacing.lg))
                        
                        // === SUBSCRIPTION INFO SECTION ===
                        
                        // Subscribed since
                        PayableDetailRow(
                            label = "Subscribed since:",
                            value = calculateSubscribedSince(payable)
                        )
                        
                        Spacer(modifier = Modifier.height(dims.spacing.md))
                        
                        // Total paid
                        PayableDetailRow(
                            label = "Total paid:",
                            value = calculateTotalPaid(payable) // Calculate based on payable data
                        )
                        
                        // Group separator space
                        Spacer(modifier = Modifier.height(dims.spacing.lg))
                        
                        // === LIST OF PAYMENT DATE SECTION ===
                        
                        // Payment dates list
                        val paymentDates = calculatePaymentDates(payable)
                        var isPaymentDatesExpanded by remember { mutableStateOf(false) }
                        
                        // Clickable header with arrow
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isPaymentDatesExpanded = !isPaymentDatesExpanded },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Payment list:",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = paymentDates.size.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                            Icon(
                                imageVector = if (isPaymentDatesExpanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = if (isPaymentDatesExpanded) "Hide payment dates" else "Show payment dates",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                        
                        // Show/hide payment dates based on expanded state
                        if (isPaymentDatesExpanded) {
                            Spacer(modifier = Modifier.height(dims.spacing.md))
                            
                            // Show historical payment dates
                            paymentDates.forEach { item ->
                                PayableDetailRow(
                                    label = item.date,
                                    value = item.status,
                                    valueColor = if (item.isUpcoming) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                                )
                                if (item.date != paymentDates.last().date) {
                                    Spacer(modifier = Modifier.height(dims.spacing.sm))
                                }
                            }
                        }

                        // Bottom spacing for navigation bar
                        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        Spacer(Modifier.height(bottomInset))
                    }
                }
            }
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Payable") },
            text = { Text("Are you sure you want to delete \"${payable.name}\"? This action cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Cancel")
                }
            }
        )
    }
    
    // Handle back button when menu is open (highest priority)
    BackHandler(enabled = showTopBarMenu) {
        android.util.Log.d("ViewPayableBackHandler", "Closing menu")
        showTopBarMenu = false
    }
}

@Composable
private fun PayableDetailRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = valueColor
        )
    }
}

private val viewPayableDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM dd, yyyy")

private fun parseDisplayDate(dateText: String?): LocalDate? {
    if (dateText.isNullOrBlank()) return null
    return try {
        LocalDate.parse(dateText, viewPayableDateFormatter)
    } catch (_: Exception) {
        null
    }
}

private fun millisToLocalDate(millis: Long, zoneId: ZoneId): LocalDate =
    Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()

private fun formatCurrencyAmount(currency: String, amount: Double): String = when (currency) {
    "EUR" -> "€${String.format(java.util.Locale.US, "%.2f", amount)}"
    "USD" -> "$${String.format(java.util.Locale.US, "%.2f", amount)}"
    "GBP" -> "£${String.format(java.util.Locale.US, "%.2f", amount)}"
    "JPY" -> "¥${String.format(java.util.Locale.US, "%.0f", amount)}"
    else -> "$currency ${String.format(java.util.Locale.US, "%.2f", amount)}"
}

// Helper function to calculate subscription start date
internal fun calculateSubscribedSince(
    payable: PayableItemData,
    today: LocalDate = LocalDate.now()
): String {
    val startDate = parseDisplayDate(payable.billingStartDate) ?: today.minusMonths(6)
    return startDate.format(viewPayableDateFormatter)
}

// Helper function to calculate total amount paid (in main currency if available)
// Counts only cycles on or before today, pause/finish timestamp, and planned endDate.
internal fun calculateTotalPaid(
    payable: PayableItemData,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault()
): String {
    val useConverted = payable.convertedPrice != null &&
        payable.mainCurrency != null &&
        payable.currency != payable.mainCurrency
    val displayCurrency = if (useConverted) payable.mainCurrency!! else payable.currency

    return try {
        val startDate = parseDisplayDate(payable.billingStartDate) ?: today.minusMonths(6)
        val plannedEndDate = parseDisplayDate(payable.endDate)

        val statusCutoff = when {
            payable.isPaused && payable.pausedAtMillis != null ->
                millisToLocalDate(payable.pausedAtMillis, zoneId)
            payable.isFinished && payable.finishedAtMillis != null ->
                millisToLocalDate(payable.finishedAtMillis, zoneId)
            else -> today
        }
        val cutoffDate = if (plannedEndDate != null && plannedEndDate.isBefore(statusCutoff)) {
            plannedEndDate
        } else {
            statusCutoff
        }

        val cyclesElapsed = when {
            startDate.isAfter(cutoffDate) -> 0L
            !payable.isRecurring -> 1L
            else -> 1L + when (payable.billingCycle.lowercase()) {
                "weekly" -> ChronoUnit.WEEKS.between(startDate, cutoffDate)
                "monthly" -> ChronoUnit.MONTHS.between(startDate, cutoffDate)
                "quarterly" -> ChronoUnit.MONTHS.between(startDate, cutoffDate) / 3
                "yearly" -> ChronoUnit.YEARS.between(startDate, cutoffDate)
                else -> ChronoUnit.MONTHS.between(startDate, cutoffDate)
            }
        }

        val amountPerCycle = if (useConverted) {
            payable.convertedPrice!!
        } else {
            payable.price.toDoubleOrNull() ?: 0.0
        }

        formatCurrencyAmount(displayCurrency, amountPerCycle * cyclesElapsed)
    } catch (_: Exception) {
        formatCurrencyAmount(displayCurrency, 0.0)
    }
}

internal data class PaymentHistoryItem(
    val date: String,
    val status: String,
    val isUpcoming: Boolean
)

// Helper function to calculate payment dates from subscription start up to pause/finish/endDate/today
internal fun calculatePaymentDates(
    payable: PayableItemData,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault()
): List<PaymentHistoryItem> {
    return try {
        val subscriptionStart = parseDisplayDate(payable.billingStartDate) ?: today.minusMonths(6)
        val plannedEndDate = parseDisplayDate(payable.endDate)

        val eventCutoff = when {
            payable.isPaused && payable.pausedAtMillis != null ->
                millisToLocalDate(payable.pausedAtMillis, zoneId)
            payable.isFinished && payable.finishedAtMillis != null ->
                millisToLocalDate(payable.finishedAtMillis, zoneId)
            else -> null
        }

        if (!payable.isRecurring) {
            if (eventCutoff != null && subscriptionStart.isAfter(eventCutoff)) {
                return emptyList()
            }
            val isUpcoming = subscriptionStart.isAfter(today)
            return listOf(
                PaymentHistoryItem(
                    date = subscriptionStart.format(viewPayableDateFormatter),
                    status = if (isUpcoming) "Scheduled" else "Paid",
                    isUpcoming = isUpcoming
                )
            )
        }

        val endDate = when {
            eventCutoff != null ->
                if (plannedEndDate != null && plannedEndDate.isBefore(eventCutoff)) plannedEndDate else eventCutoff
            plannedEndDate != null -> plannedEndDate
            else -> today
        }

        val paymentItems = mutableListOf<PaymentHistoryItem>()
        var currentDate = subscriptionStart

        while (!currentDate.isAfter(endDate)) {
            val isUpcoming = currentDate.isAfter(today)
            paymentItems.add(
                PaymentHistoryItem(
                    date = currentDate.format(viewPayableDateFormatter),
                    status = if (isUpcoming) "Scheduled" else "Paid",
                    isUpcoming = isUpcoming
                )
            )
            currentDate = Payable.advanceDueDateByCycle(currentDate, payable.billingCycle)
        }

        paymentItems.reversed()
    } catch (_: Exception) {
        emptyList()
    }
}

// Helper function to format next billing date as absolute date (MMMM dd, yyyy), matching PayableScreen
internal fun formatNextBillingDate(
    payable: PayableItemData,
    today: LocalDate = LocalDate.now()
): String {
    return try {
        val billingStartDate = parseDisplayDate(payable.billingStartDate) ?: today
        val endDate = parseDisplayDate(payable.endDate)
        val nextBillingDate = Payable.resolveDisplayDueDate(
            billingDate = billingStartDate,
            cycle = payable.billingCycle,
            isRecurring = payable.isRecurring,
            endDate = endDate,
            today = today
        )
        nextBillingDate.format(viewPayableDateFormatter)
    } catch (_: Exception) {
        payable.dueDate
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun ViewPayableScreenPreview() {
    AppTheme {
        ViewPayableScreen(
            payable = PayableItemData(
                id = "preview-spotify-view",
                name = "Spotify",
                planType = "Premium Duo",
                price = "9.99",
                currency = "EUR",
                dueDate = "September 5, 2024",
                icon = Icons.Default.Payment,
                backgroundColor = Color(0xFF1DB954),
                category = "Entertainment",
                notes = "Premium Duo subscription for two accounts. Includes ad-free music streaming and offline downloads.",
                website = "www.spotify.com/account",
                paymentMethod = "Visa ****1234",
                isFinished = false,
                billingStartDate = "August 05, 2024",
                billingCycle = "Monthly"
            ),
            onEdit = { /* Preview - no action */ },
            onPause = { /* Preview - no action */ },
            onUnpause = { /* Preview - no action */ },
            onFinish = { /* Preview - no action */ },
            onUnfinish = { /* Preview - no action */ },
            onDelete = { /* Preview - no action */ }
        )
    }
}
