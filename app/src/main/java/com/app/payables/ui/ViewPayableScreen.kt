@file:Suppress("AssignedValueIsNeverRead", "COMPOSE_APPLIER_CALL_MISMATCH")

package com.app.payables.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.app.payables.R
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.data.Payable
import com.app.payables.theme.*
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.LocalizedLabelMapper
import com.app.payables.util.PayableFileExporter
import com.app.payables.util.SettingsManager
import com.app.payables.util.SinglePayableExportGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ViewPayableScreen(
    payable: PayableItemData,
    customPaymentMethodRepository: CustomPaymentMethodRepository? = null,
    onBack: () -> Unit = {},
    onEdit: () -> Unit = {},
    onDuplicate: () -> Unit = {},
    onMarkAsPaid: () -> Unit = {},
    onMarkAsUnpaid: () -> Unit = {},
    onPause: () -> Unit = {},
    onUnpause: () -> Unit = {},
    onFinish: () -> Unit = {},
    onUnfinish: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    val (spacing, radii, iconSizes, cardDimensions) = LocalAppDimensions.current
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val platformLocale = LocalLocale.current.platformLocale
    val context = LocalContext.current
    val resources = LocalResources.current
    val settingsManager = remember { SettingsManager(context) }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    
    // Dialog, export sheet, and top bar overflow menu state
    var showDeleteDialog by remember { mutableStateOf(value = false) }
    var showMarkAsPaidDialog by remember { mutableStateOf(value = false) }
    var showMarkAsUnpaidDialog by remember { mutableStateOf(value = false) }
    var showTopBarMenu by remember { mutableStateOf(value = false) }
    var showExportSheet by remember { mutableStateOf(value = false) }
    var exportDestination by remember { mutableStateOf(SinglePayableExportDestination.SaveToDownloads) }
    var activeExportFormat by remember { mutableStateOf<SinglePayableExportFormat?>(null) }
    var pendingLegacyExportAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingLegacyExportAction
        pendingLegacyExportAction = null
        if (granted) {
            action?.invoke()
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(resources.getString(R.string.view_payable_export_storage_permission))
            }
        }
    }

    val customPaymentMethods by customPaymentMethodRepository?.getAllCustomPaymentMethods()
        ?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) }

    val paymentMethodDetails = remember(payable.paymentMethod, customPaymentMethods) {
        customPaymentMethods.find { (_, name) -> name == payable.paymentMethod }
    }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(
        scrollState = scrollState,
        collapseDistanceDp = 140.dp,
    )
    rememberTitleMagnetEffect(
        scrollState = scrollState,
        collapseDistanceDp = 140.dp,
    )
    val titleFlingBehavior = rememberTitleFlingBehavior(
        scrollState = scrollState,
        collapseDistanceDp = 140.dp,
    )
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()
    val hideHeroSemantics by remember(titleTransitionState) {
        derivedStateOf { titleTransitionState.value.heroAlpha < 0.05f }
    }

    fun executeExport(
        format: SinglePayableExportFormat,
        destination: SinglePayableExportDestination,
    ) {
        if (activeExportFormat != null) return

        val runExport: () -> Unit = {
            activeExportFormat = format
            coroutineScope.launch {
                try {
                    val mainCurrency = payable.mainCurrency ?: settingsManager.getDefaultCurrency()
                    val exportData = withContext(Dispatchers.Default) {
                        SinglePayableExportGenerator.prepareSinglePayableExportData(
                            payable = payable,
                            paymentMethodDetails = paymentMethodDetails,
                            mainCurrencyOverride = mainCurrency,
                            locale = platformLocale,
                        )
                    }
                    val filename = PayableFileExporter.buildSafeExportFilename(
                        baseName = payable.name,
                        extension = format.extension,
                    )

                    // Preload bitmap on coroutine before entering synchronous OutputStream lambda
                    val preloadedPdfBitmap = if (format == SinglePayableExportFormat.Pdf) {
                        SinglePayableExportGenerator.loadCustomIconBitmap(
                            context = context,
                            customIconUri = payable.customIconUri,
                        )
                    } else {
                        null
                    }
                    val syncWriter: (java.io.OutputStream) -> Unit = { outputStream ->
                        when (format) {
                            SinglePayableExportFormat.Pdf -> {
                                SinglePayableExportGenerator.writeSinglePayablePdf(
                                    data = exportData,
                                    iconBitmap = preloadedPdfBitmap,
                                    outputStream = outputStream,
                                )
                            }
                            SinglePayableExportFormat.Excel -> {
                                SinglePayableExportGenerator.writeSinglePayableExcel(
                                    data = exportData,
                                    outputStream = outputStream,
                                )
                            }
                            SinglePayableExportFormat.Json -> {
                                val jsonText = SinglePayableExportGenerator.buildSinglePayableJson(exportData)
                                outputStream.write(jsonText.toByteArray(Charsets.UTF_8))
                            }
                        }
                    }

                    when (destination) {
                        SinglePayableExportDestination.SaveToDownloads -> {
                            val saved = withContext(Dispatchers.IO) {
                                PayableFileExporter.saveToDownloads(
                                    context = context,
                                    filename = filename,
                                    mimeType = format.mimeType,
                                    writer = syncWriter,
                                )
                            }
                            showExportSheet = false
                            snackbarHostState.showSnackbar(
                                if (saved) {
                                    resources.getString(R.string.view_payable_export_saved, filename)
                                } else {
                                    resources.getString(R.string.view_payable_export_failed)
                                },
                            )
                        }
                        SinglePayableExportDestination.Share -> {
                            val chooserIntent = withContext(Dispatchers.IO) {
                                PayableFileExporter.prepareShareIntent(
                                    context = context,
                                    filename = filename,
                                    mimeType = format.mimeType,
                                    chooserTitle = resources.getString(R.string.view_payable_export_share_title, payable.name),
                                    subject = resources.getString(R.string.view_payable_export_share_subject, payable.name),
                                    writer = syncWriter,
                                )
                            }
                            showExportSheet = false
                            context.startActivity(chooserIntent)
                        }
                    }
                } catch (_: Exception) {
                    showExportSheet = false
                    snackbarHostState.showSnackbar(resources.getString(R.string.view_payable_export_failed))
                } finally {
                    activeExportFormat = null
                }
            }
        }

        if ((destination == SinglePayableExportDestination.SaveToDownloads) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) &&
            (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
        ) {
            pendingLegacyExportAction = runExport
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            runExport()
        }
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = payable.name,
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
                actions = {
                    AppTopBarOverflowMenu(
                        expanded = showTopBarMenu,
                        onExpandedChange = { showTopBarMenu = it },
                        contentDescription = stringResource(R.string.view_payable_cd_more_options),
                    ) {
                        val isActive = !payable.isPaused && !payable.isFinished
                        // Payable actions
                        if (!payable.isFinished) {
                            AppOverflowMenuItem(
                                text = stringResource(R.string.view_payable_menu_edit),
                                onClick = {
                                    showTopBarMenu = false
                                    onEdit()
                                },
                            )
                        }
                        if (isActive) {
                            AppOverflowMenuItem(
                                text = stringResource(R.string.view_payable_menu_duplicate),
                                onClick = {
                                    showTopBarMenu = false
                                    onDuplicate()
                                },
                            )
                            AppOverflowMenuItem(
                                text = stringResource(R.string.view_payable_menu_mark_paid),
                                onClick = {
                                    showTopBarMenu = false
                                    showMarkAsPaidDialog = true
                                },
                            )
                        }
                        if (Payable.canMarkAsUnpaid(payable.paidThroughMillis, payable.isPaused, payable.isFinished)) {
                            AppOverflowMenuItem(
                                text = stringResource(R.string.view_payable_menu_mark_unpaid),
                                onClick = {
                                    showTopBarMenu = false
                                    showMarkAsUnpaidDialog = true
                                },
                            )
                        }
                        AppOverflowMenuItem(
                            text = stringResource(R.string.view_payable_menu_export),
                            onClick = {
                                showTopBarMenu = false
                                showExportSheet = true
                            },
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        )

                        // Status & lifecycle controls
                        if (payable.isPaused && !payable.isFinished) {
                            AppOverflowMenuItem(
                                text = stringResource(R.string.view_payable_menu_resume),
                                onClick = {
                                    showTopBarMenu = false
                                    onUnpause()
                                },
                            )
                        }
                        if (payable.isFinished) {
                            AppOverflowMenuItem(
                                text = stringResource(R.string.view_payable_menu_reactivate),
                                onClick = {
                                    showTopBarMenu = false
                                    onUnfinish()
                                },
                            )
                        }
                        if (isActive) {
                            AppOverflowMenuItem(
                                text = stringResource(R.string.view_payable_menu_pause),
                                onClick = {
                                    showTopBarMenu = false
                                    onPause()
                                },
                            )
                        }
                        if (!payable.isFinished) {
                            AppOverflowMenuItem(
                                text = stringResource(R.string.view_payable_menu_finish),
                                onClick = {
                                    showTopBarMenu = false
                                    onFinish()
                                },
                            )
                        }
                        AppOverflowMenuItem(
                            text = stringResource(R.string.view_payable_delete),
                            onClick = {
                                showTopBarMenu = false
                                showDeleteDialog = true
                            },
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        val heroHeaderContent: @Composable (Boolean) -> Unit = { applyScrollMotion ->
            Column(
                modifier = Modifier.padding(horizontal = spacing.md),
            ) {
                Column {
                    Spacer(modifier = Modifier.height(spacing.md))

                    // Icon and Title Section
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (applyScrollMotion && hideHeroSemantics) Modifier.clearAndSetSemantics {} else Modifier)
                            .then(
                                if (applyScrollMotion) {
                                    Modifier.dashboardHeroTitleMotion(
                                        transitionState = titleTransitionState,
                                        pivotX = 0.5f,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Service Icon (no container)
                        if (payable.customIconUri != null) {
                            var imageModel by remember(payable.customIconUri) { mutableStateOf<Any?>(payable.customIconUri.toUri()) }
                            AsyncImage(
                                model = imageModel,
                                contentDescription = stringResource(R.string.view_payable_cd_logo, payable.name),
                                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                onError = { (_) ->
                                    val currentModel = imageModel.toString()
                                    if (currentModel.contains("/symbol")) {
                                        imageModel = currentModel.replace("/symbol", "/icon")
                                    } else if (currentModel.contains("/icon")) {
                                        imageModel = currentModel.replace("/icon", "/logo")
                                    }
                                },
                                modifier = Modifier
                                    .height(iconSizes.heroBadgeContainer)
                                    .widthIn(min = 40.dp, max = 120.dp)
                                    .wrapContentWidth(),
                            )
                        } else {
                            Icon(
                                imageVector = payable.icon,
                                contentDescription = stringResource(R.string.view_payable_cd_icon, payable.name),
                                modifier = Modifier.size(iconSizes.detailHeroIcon),
                                tint = payable.backgroundColor,
                            )
                        }

                        Spacer(modifier = Modifier.height(spacing.md))

                        // Title
                        Text(
                            text = payable.name,
                            style = MaterialTheme.typography.headlineLargeEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )

                        // Subtitle (Plan Type)
                        Text(
                            text = payable.planType,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = spacing.xs),
                        )

                        if (payable.isFinished || payable.isPaused) {
                            Spacer(modifier = Modifier.height(spacing.sm))
                            val pillContainer = if (payable.isFinished) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            }
                            val pillContent = if (payable.isFinished) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            }
                            Row(
                                modifier = Modifier
                                    .background(
                                        color = pillContainer,
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = if (payable.isFinished) {
                                        Icons.Default.CheckCircleOutline
                                    } else {
                                        Icons.Default.PauseCircleOutline
                                    },
                                    contentDescription = null,
                                    tint = pillContent,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = stringResource(
                                        if (payable.isFinished) {
                                            R.string.view_payable_status_finished
                                        } else {
                                            R.string.view_payable_status_paused
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = pillContent,
                                )
                            }
                        }
                    }

                    if (applyScrollMotion) {
                        Spacer(modifier = Modifier.height(spacing.lg))
                    }
                }
            }
        }

        val detailsCardContent: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { minHeight ->
            val useFrostedGlass = LocalUseFrostedGlassCards.current
            val sheetShape = topSheetShape(radii.sheetTop)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .then(
                        if (useFrostedGlass) {
                            Modifier.frostedGlassCard(
                                shape = sheetShape,
                                emphasized = true,
                            )
                        } else {
                            Modifier
                        },
                    ),
                shape = sheetShape,
                colors = CardDefaults.cardColors(
                    containerColor = if (useFrostedGlass) {
                        Color.Transparent
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                ),
                elevation = if (useFrostedGlass) {
                    zeroCardElevation()
                } else {
                    CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.lg),
                ) {
                        // === TOP SECTION: Payment Details ===
                        
                        // Amount (currently active cycle)
                        PayableDetailRow(
                            label = stringResource(R.string.view_payable_label_amount),
                            value = CurrencyFormatter.formatCurrency(payable.price, payable.currency, platformLocale),
                        )

                        // Next scheduled price change (if a future effective entry exists before endDate)
                        val nextScheduledPrice = remember(payable.priceHistory, payable.endDateMillis) {
                            val todayMillis = LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY
                            val endMillis = payable.endDateMillis
                            Payable.normalizePriceHistory(payable.priceHistory).firstOrNull { (effectiveDateMillis) ->
                                (effectiveDateMillis > todayMillis) && ((endMillis == null) || (effectiveDateMillis <= endMillis))
                            }
                        }
                        if (!payable.isPaused &&
                            !payable.isFinished &&
                            (nextScheduledPrice != null) &&
                            ((nextScheduledPrice.amount != payable.price) || (nextScheduledPrice.currency != payable.currency))
                        ) {
                            Spacer(modifier = Modifier.height(spacing.sm))
                            val effectiveDate = LocalDate.ofEpochDay(nextScheduledPrice.effectiveDateMillis / Payable.MILLIS_PER_DAY)
                            PayableDetailRow(
                                label = stringResource(R.string.view_payable_label_from_date, effectiveDate.format(viewPayableDateFormatter)),
                                value = CurrencyFormatter.formatCurrency(nextScheduledPrice.amount, nextScheduledPrice.currency, platformLocale),
                                valueColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                        
                        // Converted Amount (if different currency from main)
                        if ((payable.convertedPrice != null) && (payable.mainCurrency != null) && (payable.currency != payable.mainCurrency)) {
                            Spacer(modifier = Modifier.height(spacing.sm))
                            
                            PayableDetailRow(
                                label = stringResource(R.string.view_payable_label_in_currency, payable.mainCurrency),
                                value = CurrencyFormatter.formatCurrency(payable.convertedPrice, payable.mainCurrency, platformLocale),
                            )
                            
                            // Exchange rate (show as 1 main currency = X payable currency)
                            payable.exchangeRate?.let { rate ->
                                Spacer(modifier = Modifier.height(spacing.sm))
                                val invertedRate = 1.0 / rate
                                PayableDetailRow(
                                    label = stringResource(R.string.view_payable_label_exchange_rate),
                                    value = "1 ${payable.mainCurrency} = ${CurrencyFormatter.formatNumber(invertedRate, locale = platformLocale)} ${payable.currency}",
                                    valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(spacing.md))
                        
                        // Billing Cycle
                        PayableDetailRow(
                            label = stringResource(R.string.view_payable_label_billing_cycle),
                            value = LocalizedLabelMapper.billingCycleLabel(payable.billingCycle),
                        )
                        
                        // Group separator space
                        Spacer(modifier = Modifier.height(spacing.lg))
                        
                        // Next billing date (or status date when Paused / Finished)
                        when {
                            payable.isFinished -> {
                                val finishedDateText = payable.finishedAtMillis?.let {
                                    millisToLocalDate(it, ZoneId.systemDefault()).format(viewPayableDateFormatter)
                                }
                                PayableDetailRow(
                                    label = stringResource(
                                        if (finishedDateText != null) {
                                            R.string.view_payable_label_finished_on
                                        } else {
                                            R.string.view_payable_label_status
                                        },
                                    ),
                                    value = finishedDateText ?: stringResource(R.string.view_payable_status_finished),
                                    valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            payable.isPaused -> {
                                val pausedDateText = payable.pausedAtMillis?.let {
                                    millisToLocalDate(it, ZoneId.systemDefault()).format(viewPayableDateFormatter)
                                }
                                PayableDetailRow(
                                    label = stringResource(
                                        if (pausedDateText != null) {
                                            R.string.view_payable_label_paused_on
                                        } else {
                                            R.string.view_payable_label_status
                                        },
                                    ),
                                    value = pausedDateText ?: stringResource(R.string.view_payable_status_paused),
                                    valueColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            else -> {
                                PayableDetailRow(
                                    label = stringResource(R.string.view_payable_label_next_billing_date),
                                    value = formatNextBillingDate(payable),
                                )
                            }
                        }
                        
                        Spacer(modifier = Modifier.height(spacing.md))
                        
                        // End Date
                        PayableDetailRow(
                            label = stringResource(R.string.view_payable_label_end_date),
                            value = payable.endDate ?: stringResource(R.string.view_payable_not_applicable),
                        )
                        
                        // Group separator space
                        Spacer(modifier = Modifier.height(spacing.lg))
                        
                        // Payment method
                        PayableDetailRow(
                            label = stringResource(R.string.view_payable_label_payment_method),
                            value = paymentMethodDetails?.let { (_, name, lastFourDigits) -> "$name •••• $lastFourDigits" }
                                ?: LocalizedLabelMapper.paymentMethodLabel(payable.paymentMethod),
                        )
                        
                        Spacer(modifier = Modifier.height(spacing.md))
                        
                        // Category
                        PayableDetailRow(
                            label = stringResource(R.string.view_payable_label_category),
                            value = LocalizedLabelMapper.categoryLabel(payable.category),
                        )
                        
                        // Group separator space (consistent with payment details)
                        Spacer(modifier = Modifier.height(spacing.lg))
                        
                        // === BOTTOM SECTIONS: Website and Notes ===
                        
                        // Website Section
                        PayableDetailRow(
                            label = stringResource(R.string.view_payable_label_website),
                            value = payable.website.ifBlank { stringResource(R.string.view_payable_not_provided) },
                            valueColor = if (payable.website.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = if (payable.website.isNotBlank()) {
                                {
                                    try {
                                        val scheme = payable.website.substringBefore("://", missingDelimiterValue = "").lowercase()
                                        val httpsScheme = "https"
                                        val url = if (scheme !in setOf("http", httpsScheme)) {
                                            "$httpsScheme://${payable.website}"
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
                            },
                        )
                        
                        // Group separator space (consistent with payment details groups)
                        Spacer(modifier = Modifier.height(spacing.lg))
                        
                        // Notes Section
                        Text(
                            text = stringResource(R.string.view_payable_label_notes),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                        
                        Spacer(modifier = Modifier.height(spacing.md))
                        
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    MaterialTheme.shapes.large,
                                )
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                    shape = MaterialTheme.shapes.large,
                                )
                                .padding(spacing.md),
                            contentAlignment = Alignment.TopStart,
                        ) {
                            if (payable.notes.isNotBlank()) {
                                Text(
                                    text = payable.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.view_payable_no_notes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            }
                        }
                        
                        // Group separator space (consistent with other groups)
                        Spacer(modifier = Modifier.height(spacing.lg))
                        
                        // === SUBSCRIPTION INFO SECTION ===
                        
                        // Subscribed since
                        PayableDetailRow(
                            label = stringResource(R.string.view_payable_label_subscribed_since),
                            value = calculateSubscribedSince(payable),
                        )
                        
                        Spacer(modifier = Modifier.height(spacing.md))
                        
                        // Total paid
                        PayableDetailRow(
                            label = stringResource(R.string.view_payable_label_total_paid),
                            value = calculateTotalPaid(payable, locale = platformLocale), // Calculate based on payable data
                        )
                        
                        // Group separator space
                        Spacer(modifier = Modifier.height(spacing.lg))
                        
                        // === LIST OF PAYMENT DATE SECTION ===
                        
                        // Payment dates list
                        val paymentDates = calculatePaymentDates(payable, locale = platformLocale)
                        var isPaymentDatesExpanded by remember { mutableStateOf(value = false) }
                        
                        // Clickable header with arrow
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isPaymentDatesExpanded = !isPaymentDatesExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.view_payable_label_payment_list),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = paymentDates.size.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                            Icon(
                                imageVector = if (isPaymentDatesExpanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(
                                    if (isPaymentDatesExpanded) {
                                        R.string.view_payable_cd_hide_payment_dates
                                    } else {
                                        R.string.view_payable_cd_show_payment_dates
                                    },
                                ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                        
                        // Show/hide payment dates based on expanded state
                        if (isPaymentDatesExpanded) {
                            Spacer(modifier = Modifier.height(spacing.md))

                            if (payable.isFinished || payable.isPaused) {
                                Text(
                                    text = stringResource(
                                        if (payable.isFinished) {
                                            R.string.view_payable_finished_no_further
                                        } else {
                                            R.string.view_payable_paused_no_upcoming
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                )
                                Spacer(modifier = Modifier.height(spacing.sm))
                            }

                            if (paymentDates.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.view_payable_no_payments_recorded),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            } else {
                                val scheduledLabel = stringResource(R.string.view_payable_payment_scheduled)
                                val paidLabel = stringResource(R.string.view_payable_payment_paid)
                                // Show historical payment dates
                                paymentDates.forEachIndexed { index, (date, _, isUpcoming, formattedAmount) ->
                                    val localizedStatus = if (isUpcoming) scheduledLabel else paidLabel
                                    val statusDisplay = if (formattedAmount.isNotBlank()) {
                                        "$formattedAmount · $localizedStatus"
                                    } else {
                                        localizedStatus
                                    }
                                    PayableDetailRow(
                                        label = date,
                                        value = statusDisplay,
                                        valueColor = if (isUpcoming) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                    )
                                    if (index < paymentDates.lastIndex) {
                                        Spacer(modifier = Modifier.height(spacing.sm))
                                    }
                                }
                            }
                        }

                        // Bottom edge-to-edge clearance
                        Spacer(Modifier.height(appBarScreenBottomPadding()))
                    }
                }
            }

        if (adaptiveInfo.isTabletop) {
            AdaptiveTabletopLayout(
                adaptiveInfo = adaptiveInfo,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = paddingValues.calculateTopPadding()),
                topPane = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        heroHeaderContent(false)
                    }
                },
                bottomPane = {
                    AdaptiveCenteredContainer(
                        maxWidth = 720.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState),
                    ) {
                        detailsCardContent(0.dp)
                    }
                },
            )
        } else {
            @Suppress("COMPOSABLE_INVOCATION_KIND_NOT_INFERRED")
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = paddingValues.calculateTopPadding()),
            ) {
                val viewportHeight = this.maxHeight

                AdaptiveCenteredContainer(
                    maxWidth = 720.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(
                                state = scrollState,
                                flingBehavior = titleFlingBehavior,
                            ),
                    ) {
                        heroHeaderContent(true)
                        detailsCardContent(viewportHeight)
                    }
                }
            }
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        AppAlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.view_payable_delete_title)) },
            text = { Text(stringResource(R.string.view_payable_delete_message, payable.name)) },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.view_payable_delete))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { showDeleteDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.view_payable_cancel))
                }
            },
        )
    }

    if (showMarkAsPaidDialog) {
        MarkAsPaidConfirmationDialog(
            payable = payable,
            onDismiss = { showMarkAsPaidDialog = false },
            onConfirm = {
                showMarkAsPaidDialog = false
                onMarkAsPaid()
            },
        )
    }

    if (showMarkAsUnpaidDialog) {
        MarkAsUnpaidConfirmationDialog(
            payable = payable,
            onDismiss = { showMarkAsUnpaidDialog = false },
            onConfirm = {
                showMarkAsUnpaidDialog = false
                onMarkAsUnpaid()
            },
        )
    }

    if (showExportSheet) {
        ExportPayableBottomSheet(
            payableTitle = payable.name,
            selectedDestination = exportDestination,
            onSelectDestination = { exportDestination = it },
            activeExportFormat = activeExportFormat,
            onSelectFormat = { format -> executeExport(format, exportDestination) },
            onDismiss = {
                if (activeExportFormat == null) {
                    showExportSheet = false
                }
            },
        )
    }
}

private enum class SinglePayableExportDestination {
    SaveToDownloads,
    Share,
}

private enum class SinglePayableExportFormat(
    val extension: String,
    val mimeType: String,
) {
    Pdf(extension = "pdf", mimeType = "application/pdf"),
    Excel(extension = "xlsx", mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    Json(extension = "json", mimeType = "application/json"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportPayableBottomSheet(
    payableTitle: String,
    selectedDestination: SinglePayableExportDestination,
    onSelectDestination: (SinglePayableExportDestination) -> Unit,
    activeExportFormat: SinglePayableExportFormat?,
    onSelectFormat: (SinglePayableExportFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val saveLabel = stringResource(R.string.view_payable_export_dest_save)
    val shareLabel = stringResource(R.string.view_payable_export_dest_share)
    val isExporting = activeExportFormat != null

    AppModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg)
                .padding(bottom = spacing.xl),
        ) {
            Text(
                text = stringResource(R.string.view_payable_export_sheet_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = payableTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )

            Spacer(modifier = Modifier.height(spacing.md))

            AppConnectedButtonGroup(
                options = SinglePayableExportDestination.entries,
                selectedOption = selectedDestination,
                onOptionSelected = { if (!isExporting) onSelectDestination(it) },
                label = { dest ->
                    when (dest) {
                        SinglePayableExportDestination.SaveToDownloads -> saveLabel
                        SinglePayableExportDestination.Share -> shareLabel
                    }
                },
                leadingIcon = { dest, _ ->
                    Icon(
                        imageVector = when (dest) {
                            SinglePayableExportDestination.SaveToDownloads -> Icons.Filled.Download
                            SinglePayableExportDestination.Share -> Icons.Filled.Share
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                optionEnabled = { !isExporting },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(spacing.lg))

            ExportFormatOptionCard(
                title = stringResource(R.string.view_payable_export_pdf_title),
                subtitle = stringResource(R.string.view_payable_export_pdf_subtitle),
                icon = Icons.Filled.PictureAsPdf,
                iconTint = MaterialTheme.colorScheme.tertiary,
                isLoading = activeExportFormat == SinglePayableExportFormat.Pdf,
                enabled = !isExporting,
                isFirst = true,
                isLast = false,
                onClick = { onSelectFormat(SinglePayableExportFormat.Pdf) },
            )
            ExportFormatOptionCard(
                title = stringResource(R.string.view_payable_export_excel_title),
                subtitle = stringResource(R.string.view_payable_export_excel_subtitle),
                icon = Icons.Filled.GridOn,
                iconTint = MaterialTheme.colorScheme.primary,
                isLoading = activeExportFormat == SinglePayableExportFormat.Excel,
                enabled = !isExporting,
                isFirst = false,
                isLast = false,
                onClick = { onSelectFormat(SinglePayableExportFormat.Excel) },
            )
            ExportFormatOptionCard(
                title = stringResource(R.string.view_payable_export_json_title),
                subtitle = stringResource(R.string.view_payable_export_json_subtitle),
                icon = Icons.Filled.Code,
                iconTint = MaterialTheme.colorScheme.secondary,
                isLoading = activeExportFormat == SinglePayableExportFormat.Json,
                enabled = !isExporting,
                isFirst = false,
                isLast = true,
                onClick = { onSelectFormat(SinglePayableExportFormat.Json) },
            )
        }
    }
}

@Composable
private fun ExportFormatOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    isLoading: Boolean,
    enabled: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val interaction = remember { MutableInteractionSource() }
    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        enabled = enabled,
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            ) {
                if (isLoading) {
                    AppLoadingIndicator(modifier = Modifier.size(22.dp))
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = spacing.md),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    },
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun PayableDetailRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = valueColor,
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

private fun formatCurrencyAmount(
    currency: String,
    amount: Double,
    locale: Locale = Locale.getDefault(),
): String = CurrencyFormatter.formatCurrency(amount, currency, locale)

// Helper function to calculate subscription start date
internal fun calculateSubscribedSince(
    payable: PayableItemData,
    today: LocalDate = LocalDate.now(),
): String {
    val startDate = parseDisplayDate(payable.billingStartDate) ?: today.minusMonths(6)
    return startDate.format(viewPayableDateFormatter)
}

private fun resolveEntryAmountInCurrency(
    entry: com.app.payables.data.PriceHistoryEntry,
    targetCurrency: String,
    payable: PayableItemData,
): Double? {
    val rawAmount = entry.amount.toDoubleOrNull() ?: 0.0
    if (entry.currency == targetCurrency) return rawAmount
    if ((entry.savedMainCurrency == targetCurrency) && (entry.savedConvertedPrice != null)) {
        return entry.savedConvertedPrice
    }
    if ((entry.currency == payable.currency) && (payable.mainCurrency == targetCurrency) && (payable.exchangeRate != null)) {
        return rawAmount * payable.exchangeRate
    }
    return null
}

// Helper function to calculate total amount paid (in main currency if available)
// Counts only cycles on or before today, pause/finish timestamp, and planned endDate,
// resolving each cycle's amount from priceHistory so price updates don't rewrite past payments.
internal fun calculateTotalPaid(
    payable: PayableItemData,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    val fallbackMainCurrency = payable.mainCurrency
    val fallbackDisplayCurrency = if ((payable.convertedPrice != null) && (fallbackMainCurrency != null) && (payable.currency != fallbackMainCurrency)) {
        fallbackMainCurrency
    } else {
        payable.currency
    }

    return try {
        val startDate = parseDisplayDate(payable.billingStartDate) ?: today.minusMonths(6)
        val plannedEndDate = parseDisplayDate(payable.endDate)
        val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }

        val statusCutoff = when {
            payable.isPaused && (payable.pausedAtMillis != null) ->
                millisToLocalDate(payable.pausedAtMillis, zoneId)
            payable.isFinished && (payable.finishedAtMillis != null) -> {
                val finishedDate = millisToLocalDate(payable.finishedAtMillis, zoneId)
                if ((paidThroughDate != null) && paidThroughDate.isAfter(finishedDate)) paidThroughDate else finishedDate
            }
            (paidThroughDate != null) && paidThroughDate.isAfter(today) -> paidThroughDate
            else -> today
        }
        val cutoffDate = if ((plannedEndDate != null) && plannedEndDate.isBefore(statusCutoff)) {
            plannedEndDate
        } else {
            statusCutoff
        }

        if (startDate.isAfter(cutoffDate)) {
            return formatCurrencyAmount(fallbackDisplayCurrency, 0.0, locale)
        }

        val paidEntries = mutableListOf<com.app.payables.data.PriceHistoryEntry>()
        if (!payable.isRecurring) {
            paidEntries.add(
                Payable.resolvePriceEntryForDate(
                    date = startDate,
                    fallbackAmount = payable.price,
                    fallbackCurrency = payable.currency,
                    fallbackMainCurrency = payable.mainCurrency,
                    fallbackExchangeRate = payable.exchangeRate,
                    fallbackConvertedPrice = payable.convertedPrice,
                    priceHistory = payable.priceHistory,
                ),
            )
        } else {
            var currentDate = startDate
            while (!currentDate.isAfter(cutoffDate)) {
                paidEntries.add(
                    Payable.resolvePriceEntryForDate(
                        date = currentDate,
                        fallbackAmount = payable.price,
                        fallbackCurrency = payable.currency,
                        fallbackMainCurrency = payable.mainCurrency,
                        fallbackExchangeRate = payable.exchangeRate,
                        fallbackConvertedPrice = payable.convertedPrice,
                        priceHistory = payable.priceHistory,
                    ),
                )
                currentDate = Payable.advanceDueDateByCycle(currentDate, payable.billingCycle)
            }
        }

        val mainCurrency = payable.mainCurrency
        var hasForeignEntry = payable.currency != mainCurrency
        if (!hasForeignEntry) {
            for ((_, _, entryCurrency) in paidEntries) {
                if (entryCurrency != mainCurrency) {
                    hasForeignEntry = true
                    break
                }
            }
        }
        val convertedAmountsToMain = if ((mainCurrency != null) && hasForeignEntry) {
            paidEntries.map { resolveEntryAmountInCurrency(it, mainCurrency, payable) }
        } else {
            null
        }

        val (displayCurrency, totalPaid) = if (
            (mainCurrency != null) &&
            (convertedAmountsToMain != null) &&
            convertedAmountsToMain.all { it != null }
        ) {
            mainCurrency to convertedAmountsToMain.sumOf { it ?: 0.0 }
        } else {
            val targetCurrency = payable.currency
            val total = paidEntries.sumOf { entry ->
                resolveEntryAmountInCurrency(entry, targetCurrency, payable)
                    ?: (entry.amount.toDoubleOrNull() ?: 0.0)
            }
            targetCurrency to total
        }

        formatCurrencyAmount(displayCurrency, totalPaid, locale)
    } catch (_: Exception) {
        formatCurrencyAmount(fallbackDisplayCurrency, 0.0, locale)
    }
}

internal data class PaymentHistoryItem(
    val date: String,
    val status: String,
    val isUpcoming: Boolean,
    val formattedAmount: String = "",
)

// Helper function to calculate payment dates from subscription start up to pause/finish/endDate/today
internal fun calculatePaymentDates(
    payable: PayableItemData,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): List<PaymentHistoryItem> {
    return try {
        val subscriptionStart = parseDisplayDate(payable.billingStartDate) ?: today.minusMonths(6)
        val plannedEndDate = parseDisplayDate(payable.endDate)
        val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }

        val isInactive = payable.isPaused || payable.isFinished
        val eventCutoff = when {
            payable.isFinished ->
                payable.finishedAtMillis?.let { millisToLocalDate(it, zoneId) } ?: today
            payable.isPaused ->
                payable.pausedAtMillis?.let { millisToLocalDate(it, zoneId) } ?: today
            else -> null
        }

        fun formattedAmountFor(date: LocalDate): String {
            val (_, entryAmount, entryCurrency) = Payable.resolvePriceEntryForDate(
                date = date,
                fallbackAmount = payable.price,
                fallbackCurrency = payable.currency,
                fallbackMainCurrency = payable.mainCurrency,
                fallbackExchangeRate = payable.exchangeRate,
                fallbackConvertedPrice = payable.convertedPrice,
                priceHistory = payable.priceHistory,
            )
            return formatCurrencyAmount(entryCurrency, entryAmount.toDoubleOrNull() ?: 0.0, locale)
        }

        if (!payable.isRecurring) {
            val isPaid = (paidThroughDate != null) && !subscriptionStart.isAfter(paidThroughDate)
            if ((eventCutoff != null) && subscriptionStart.isAfter(eventCutoff) && !isPaid) {
                return emptyList()
            }
            val isUpcoming = !isInactive && !isPaid && subscriptionStart.isAfter(today)
            return listOf(
                PaymentHistoryItem(
                    date = subscriptionStart.format(viewPayableDateFormatter),
                    status = if (isUpcoming) "Scheduled" else "Paid",
                    isUpcoming = isUpcoming,
                    formattedAmount = formattedAmountFor(subscriptionStart),
                ),
            )
        }

        val baseEndDate = when {
            eventCutoff != null ->
                if ((plannedEndDate != null) && plannedEndDate.isBefore(eventCutoff)) plannedEndDate else eventCutoff
            plannedEndDate != null -> plannedEndDate
            else -> today
        }
        val endDate = if (!payable.isPaused && (paidThroughDate != null) && paidThroughDate.isAfter(baseEndDate)) {
            if ((plannedEndDate != null) && paidThroughDate.isAfter(plannedEndDate)) plannedEndDate else paidThroughDate
        } else {
            baseEndDate
        }

        val paymentItems = mutableListOf<PaymentHistoryItem>()
        var currentDate = subscriptionStart

        while (!currentDate.isAfter(endDate)) {
            val isPaid = (paidThroughDate != null) && !currentDate.isAfter(paidThroughDate)
            val isUpcoming = !isInactive && !isPaid && currentDate.isAfter(today)
            paymentItems.add(
                PaymentHistoryItem(
                    date = currentDate.format(viewPayableDateFormatter),
                    status = if (isUpcoming) "Scheduled" else "Paid",
                    isUpcoming = isUpcoming,
                    formattedAmount = formattedAmountFor(currentDate),
                ),
            )
            currentDate = Payable.advanceDueDateByCycle(currentDate, payable.billingCycle)
        }

        // Display paid payments first (most recent first), followed by upcoming scheduled dates chronologically
        val paidItems = paymentItems.filterNot(PaymentHistoryItem::isUpcoming)
        val upcomingItems = paymentItems.filter(PaymentHistoryItem::isUpcoming)
        paidItems.reversed() + upcomingItems
    } catch (_: Exception) {
        emptyList()
    }
}

// Helper function to format next billing date as absolute date (MMMM dd, yyyy), matching PayableScreen
internal fun formatNextBillingDate(
    payable: PayableItemData,
    today: LocalDate = LocalDate.now(),
): String {
    return try {
        val billingStartDate = parseDisplayDate(payable.billingStartDate) ?: today
        val endDate = parseDisplayDate(payable.endDate)
        val paidThroughDate = payable.paidThroughMillis?.let { LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY) }
        val nextBillingDate = Payable.resolveDisplayDueDate(
            billingDate = billingStartDate,
            cycle = payable.billingCycle,
            isRecurring = payable.isRecurring,
            endDate = endDate,
            today = today,
            paidThroughDate = paidThroughDate,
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
                billingCycle = "Monthly",
            ),
            onEdit = { /* Preview - no action */ },
            onPause = { /* Preview - no action */ },
            onUnpause = { /* Preview - no action */ },
            onFinish = { /* Preview - no action */ },
            onUnfinish = { /* Preview - no action */ },
        ) { /* Preview - no action */ }
    }
}
