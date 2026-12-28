@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.content.Context
import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.DetectedSubscription
import com.app.payables.data.EmailAccountConfig
import com.app.payables.data.EmailAccountStore
import com.app.payables.data.EmailAuthMode
import com.app.payables.data.FilteredEmailMessage
import com.app.payables.data.GeminiResult
import com.app.payables.data.ImapFetchResult
import com.app.payables.data.ImportedIconsStore
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.data.ReviewedSubscriptionItem
import com.app.payables.data.ScanProgress
import com.app.payables.data.ScanSummary
import com.app.payables.data.SubscriptionDeduplicator
import com.app.payables.data.SubscriptionMatchStatus
import com.app.payables.data.TheSVGCatalogService
import com.app.payables.theme.*
import com.app.payables.ui.AddPayableScreen
import com.app.payables.ui.CategoryData
import com.app.payables.ui.PayableItemData
import com.app.payables.util.BrandCardColorOptimizer
import com.app.payables.util.BrandLogoProvider
import com.app.payables.util.BrandLogoResolver
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.LocalizedLabelMapper
import com.app.payables.util.LogoKitService
import com.app.payables.util.ResolvedBrandLogo
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

@Composable
fun EmailScanReviewScreen(
    onBack: () -> Unit = {},
    onImportComplete: () -> Unit = onBack,
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val platformLocale = LocalLocale.current.platformLocale
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val payableRepository = app?.payableRepository
    val categoryRepository = app?.categoryRepository
    val customPaymentMethodRepository = app?.customPaymentMethodRepository
    val geminiNanoService = app?.geminiNanoSubscriptionService
    val localLlmService = app?.localLlmSubscriptionService
    val imapClient = app?.imapEmailScannerClient
    val gmailClient = app?.gmailOAuthScannerClient
    val outlookClient = app?.outlookOAuthScannerClient
    val coroutineScope = rememberCoroutineScope()

    var scanRunNonce by remember { mutableIntStateOf(0) }
    var progress by remember { mutableStateOf<ScanProgress>(ScanProgress.Idle) }
    var reviewItems by remember { mutableStateOf<List<ReviewedSubscriptionItem>>(emptyList()) }
    var editingItemIndex by remember { mutableStateOf<Int?>(null) }
    var isImporting by remember { mutableStateOf(value = false) }
    var importResultMessage by remember { mutableStateOf<String?>(null) }

    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    // Execute scan + on-device AI extraction + Brandfetch logo/color enrichment pipeline
    LaunchedEffect(scanRunNonce) {
        if ((imapClient == null) || (payableRepository == null)) {
            progress = ScanProgress.Failed(resources.getString(R.string.scan_rev_error_services_unavailable))
            return@LaunchedEffect
        }

        val activeEngine = settingsManager.getEmailScannerAiEngine()
        val useOnDeviceNano = activeEngine == SettingsManager.AI_ENGINE_ON_DEVICE
        val useLocalModel = activeEngine == SettingsManager.AI_ENGINE_LOCAL_MODEL
        if (!useOnDeviceNano && !useLocalModel) {
            progress = ScanProgress.Failed(resources.getString(R.string.scan_rev_error_on_device_required))
            return@LaunchedEffect
        }
        if (useLocalModel && (localLlmService?.isModelReady(settingsManager) != true)) {
            progress = ScanProgress.Failed(resources.getString(R.string.scan_rev_error_local_model_not_ready))
            return@LaunchedEffect
        }

        val enabledAccounts = EmailAccountStore.loadAccounts(settingsManager).filter(EmailAccountConfig::enabled)
        if (enabledAccounts.isEmpty()) {
            progress = ScanProgress.Failed(resources.getString(R.string.scan_rev_error_no_accounts))
            return@LaunchedEffect
        }

        val windowMonths = settingsManager.getEmailScanWindowMonths()
        val defaultCurrency = settingsManager.getDefaultCurrency()
        val existingCategories = runCatching {
            categoryRepository?.getAllCategories()?.first()?.map(CategoryData::name).orEmpty()
        }.getOrDefault(emptyList())
        val existingPaymentMethods = runCatching {
            val saved = customPaymentMethodRepository?.getAllCustomPaymentMethodsList()?.map(CustomPaymentMethod::name).orEmpty()
            (saved + listOf("PayPal", "Apple Pay", "Google Pay", "Credit Card", "Debit Card", "Bank Transfer")).distinct()
        }.getOrDefault(emptyList())

        val allCandidates = mutableListOf<FilteredEmailMessage>()
        val warnings = mutableListOf<String>()
        var accountsScanned = 0

        try {
            for ((index, account) in enabledAccounts.withIndex()) {
                progress = ScanProgress.Connecting(
                    accountLabel = account.displayLabel,
                    accountIndex = index + 1,
                    totalAccounts = enabledAccounts.size,
                )
                val onProgress: (Int) -> Unit = { count ->
                    progress = ScanProgress.Fetching(
                        accountLabel = account.displayLabel,
                        matchedCount = count,
                    )
                }
                val fetchResult = when (account.authMode) {
                    EmailAuthMode.GOOGLE_OAUTH -> {
                        gmailClient?.fetchBillingCandidates(
                            account = account,
                            windowMonths = windowMonths,
                            onMatchedProgress = onProgress,
                        ) ?: ImapFetchResult.Error(resources.getString(R.string.scan_rev_error_gmail_unavailable))
                    }
                    EmailAuthMode.MICROSOFT_OAUTH -> {
                        outlookClient?.fetchBillingCandidates(
                            account = account,
                            windowMonths = windowMonths,
                            settingsManager = settingsManager,
                            onMatchedProgress = onProgress,
                        ) ?: ImapFetchResult.Error(resources.getString(R.string.scan_rev_error_outlook_unavailable))
                    }
                    EmailAuthMode.IMAP_PASSWORD -> {
                        imapClient.fetchBillingCandidates(
                            account = account,
                            windowMonths = windowMonths,
                            onMatchedProgress = onProgress,
                        )
                    }
                }
                when (fetchResult) {
                    is ImapFetchResult.Success -> {
                        accountsScanned++
                        allCandidates.addAll(fetchResult.messages)
                    }
                    is ImapFetchResult.Error -> {
                        warnings.add(fetchResult.message)
                    }
                }
            }

            if ((accountsScanned == 0) && warnings.isNotEmpty()) {
                progress = ScanProgress.Failed(warnings.first())
                return@LaunchedEffect
            }

            if (allCandidates.isEmpty()) {
                val emptySummary = ScanSummary(
                    accountsScanned = accountsScanned,
                    emailsMatched = 0,
                    emailsAnalyzed = 0,
                    items = emptyList(),
                    warnings = warnings,
                )
                reviewItems = emptyList()
                progress = ScanProgress.Completed(emptySummary)
                return@LaunchedEffect
            }

            val extractionResult = if (useLocalModel) {
                localLlmService?.extractSubscriptions(
                    emails = allCandidates,
                    existingCategoryNames = existingCategories,
                    settingsManager = settingsManager,
                    existingPaymentMethods = existingPaymentMethods,
                    defaultCurrency = defaultCurrency,
                ) { emailIndex, totalEmails ->
                    progress = ScanProgress.Analyzing(
                        batchIndex = emailIndex,
                        totalBatches = totalEmails,
                        totalCandidates = allCandidates.size,
                    )
                } ?: GeminiResult.NetworkError(resources.getString(R.string.scan_rev_error_local_model_not_ready))
            } else {
                geminiNanoService?.extractSubscriptions(
                    emails = allCandidates,
                    existingCategoryNames = existingCategories,
                    existingPaymentMethods = existingPaymentMethods,
                    defaultCurrency = defaultCurrency,
                ) { emailIndex, totalEmails ->
                    progress = ScanProgress.Analyzing(
                        batchIndex = emailIndex,
                        totalBatches = totalEmails,
                        totalCandidates = allCandidates.size,
                    )
                } ?: GeminiResult.NetworkError(resources.getString(R.string.scan_rev_error_nano_unavailable))
            }

            when (extractionResult) {
                is GeminiResult.Success -> {
                    val existingPayables = payableRepository.getAllPayablesList()
                    val classified = SubscriptionDeduplicator.consolidateAndClassify(
                        detected = extractionResult.value,
                        existingPayables = existingPayables,
                    )

                    // Enrich each detected subscription with official brand logo + brand color palette
                    val enriched = if (classified.isNotEmpty()) {
                        val doneCount = AtomicInteger(0)
                        progress = ScanProgress.Enriching(completed = 0, total = classified.size)
                        enrichWithBrandAssets(
                            context = context,
                            items = classified,
                        ) {
                            val c = doneCount.incrementAndGet()
                            progress = ScanProgress.Enriching(completed = c, total = classified.size)
                        }
                    } else {
                        classified
                    }

                    reviewItems = enriched
                    progress = ScanProgress.Completed(
                        ScanSummary(
                            accountsScanned = accountsScanned,
                            emailsMatched = allCandidates.size,
                            emailsAnalyzed = allCandidates.size,
                            items = enriched,
                            warnings = warnings,
                        ),
                    )
                }
                is GeminiResult.MissingApiKey ->
                    progress = ScanProgress.Failed(resources.getString(R.string.scan_rev_error_missing_api_key))
                is GeminiResult.InvalidApiKey ->
                    progress = ScanProgress.Failed(extractionResult.detail ?: resources.getString(R.string.scan_rev_error_invalid_api_key))
                is GeminiResult.RateLimitExceeded ->
                    progress = ScanProgress.Failed(resources.getString(R.string.scan_rev_error_rate_limit))
                is GeminiResult.HttpError ->
                    progress = ScanProgress.Failed(
                        resources.getString(R.string.scan_rev_error_http, extractionResult.statusCode, extractionResult.detail.orEmpty()),
                    )
                is GeminiResult.NetworkError ->
                    progress = ScanProgress.Failed(
                        resources.getString(R.string.scan_rev_error_network, extractionResult.message.orEmpty()),
                    )
                is GeminiResult.ParseError ->
                    progress = ScanProgress.Failed(
                        resources.getString(R.string.scan_rev_error_parse, extractionResult.message.orEmpty()),
                    )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            progress = ScanProgress.Failed(e.message ?: resources.getString(R.string.scan_rev_error_generic))
        }
    }

    // Full Edit Payable Screen with smooth shared-axis transition when user taps Edit on a detected subscription
    val activeEditIdx = editingItemIndex
    val activeEditItem = activeEditIdx?.let { reviewItems.getOrNull(it) }
    val isEditingItem = (activeEditIdx != null) && (activeEditItem != null)
    var lastEditingPair by remember { mutableStateOf<Pair<Int, ReviewedSubscriptionItem>?>(null) }
    if ((activeEditIdx != null) && (activeEditItem != null)) {
        lastEditingPair = activeEditIdx to activeEditItem
    }

    BackHandler(enabled = isEditingItem) {
        editingItemIndex = null
    }

    val selectedCount = remember(reviewItems) { reviewItems.count(ReviewedSubscriptionItem::selected) }

    AnimatedContent(
        targetState = isEditingItem,
        transitionSpec = AppTransitions.subScreenSharedAxisHorizontal(
            isForward = { initial, target -> !initial && target },
        ),
        contentKey = { it },
        modifier = Modifier.fillMaxSize(),
    ) { editing ->
        if (editing) {
            val pair = if ((activeEditIdx != null) && (activeEditItem != null)) {
                activeEditIdx to activeEditItem
            } else {
                lastEditingPair
            }
            if (pair != null) {
                val (editIdx, editItem) = pair
                val draftItemData = remember(editItem.detected) {
                    editItem.detected.toDraftPayableItemData(resources)
                }
                AddPayableScreen(
                    onBack = { editingItemIndex = null },
                    onSave = { editedDraft ->
                        if (editedDraft != null) {
                            val updatedDetected = editItem.detected.mergeFromDraftPayable(editedDraft)
                            reviewItems = reviewItems.mapIndexed { idx, existing ->
                                if (idx == editIdx) existing.copy(detected = updatedDetected) else existing
                            }
                        }
                        editingItemIndex = null
                    },
                    payableRepository = null, // Draft mode: saves back to review list until user taps Import Selected
                    categoryRepository = categoryRepository,
                    customPaymentMethodRepository = customPaymentMethodRepository,
                    editingPayable = draftItemData,
                )
            }
        } else {
            AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.scan_rev_title)) },
                navigationIcon = {
                    AppTopBarBackButton(onClick = onBack)
                },
                actions = {
                    if ((progress is ScanProgress.Completed) || (progress is ScanProgress.Failed)) {
                        IconButton(
                            onClick = { scanRunNonce++ },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.scan_rev_rescan_cd))
                        }
                    }
                },
                colors = appTransparentTopAppBarColors(),
                scrollBehavior = topBarScrollBehavior,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (val current = progress) {
                    is ScanProgress.Idle,
                    is ScanProgress.Connecting,
                    is ScanProgress.Fetching,
                    is ScanProgress.Analyzing,
                    is ScanProgress.Enriching,
                    -> {
                        ScanInProgressContent(
                            progress = current,
                            onCancel = onBack,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = spacing.lg),
                        )
                    }

                    is ScanProgress.Failed -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(spacing.lg),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Error,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(modifier = Modifier.height(spacing.md))
                            Text(
                                text = stringResource(R.string.scan_rev_failed_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Spacer(modifier = Modifier.height(spacing.xs))
                            Text(
                                text = current.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(spacing.lg))
                            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                                AppTextButton(
                                    onClick = onBack,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text(stringResource(R.string.scan_rev_back))
                                }
                                AppButton(onClick = { scanRunNonce++ }) {
                                    Text(stringResource(R.string.scan_rev_retry))
                                }
                            }
                        }
                    }

                    is ScanProgress.Completed -> {
                        if (reviewItems.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(spacing.lg),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp),
                                )
                                Spacer(modifier = Modifier.height(spacing.md))
                                Text(
                                    text = stringResource(R.string.scan_rev_empty_title),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Spacer(modifier = Modifier.height(spacing.xs))
                                Text(
                                    text = stringResource(
                                        R.string.scan_rev_empty_message,
                                        current.summary.accountsScanned,
                                        current.summary.emailsAnalyzed,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(spacing.lg))
                                AppButton(onClick = onBack) {
                                    Text(stringResource(R.string.scan_rev_back_to_settings))
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = spacing.md,
                                    end = spacing.md,
                                    top = spacing.sm,
                                    bottom = spacing.lg,
                                ),
                                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                item(key = "scan_summary") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = spacing.sm),
                                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                                    ) {
                                        Text(
                                            text = if (reviewItems.size == 1) {
                                                stringResource(
                                                    R.string.scan_rev_summary_found_one,
                                                    reviewItems.size,
                                                    current.summary.emailsAnalyzed,
                                                )
                                            } else {
                                                stringResource(
                                                    R.string.scan_rev_summary_found_many,
                                                    reviewItems.size,
                                                    current.summary.emailsAnalyzed,
                                                )
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (current.summary.warnings.isNotEmpty()) {
                                            Card(
                                                colors = CardDefaults.cardColors(
                                                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                                ),
                                                shape = MaterialTheme.shapes.medium,
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(spacing.sm),
                                                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Warning,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                    Text(
                                                        text = current.summary.warnings.joinToString("\n"),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                itemsIndexed(
                                    items = reviewItems,
                                    key = { _, (detected) -> detected.id },
                                ) { index, item ->
                                    ReviewedSubscriptionCard(
                                        item = item,
                                        isFirst = index == 0,
                                        isLast = index == reviewItems.lastIndex,
                                        locale = platformLocale,
                                        onToggleSelect = { checked ->
                                            reviewItems = reviewItems.mapIndexed { i, existing ->
                                                if (i == index) existing.copy(selected = checked) else existing
                                            }
                                        },
                                    ) { editingItemIndex = index }
                                }
                            }
                        }
                    }
                }
            }

            if ((progress is ScanProgress.Completed) && reviewItems.isNotEmpty()) {
                Surface(
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = spacing.md, vertical = spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppButton(
                            onClick = {
                                if ((payableRepository == null) || isImporting) return@AppButton
                                isImporting = true
                                coroutineScope.launch {
                                    var inserted = 0
                                    var updated = 0
                                    val selectedItems = reviewItems.filter(ReviewedSubscriptionItem::selected)
                                    for ((d, status, matchedPayableId) in selectedItems) {
                                        val billingDate = runCatching { LocalDate.parse(d.billingDate.take(10)) }
                                            .getOrElse { LocalDate.now() }
                                        val endDate = d.endDate?.takeIf { it.isNotBlank() }?.let {
                                            runCatching { LocalDate.parse(it.take(10)) }.getOrNull()
                                        }

                                        if ((status == SubscriptionMatchStatus.PRICE_CHANGED) && (matchedPayableId != null)) {
                                            val existing = payableRepository.getPayableById(matchedPayableId)
                                            if (existing != null) {
                                                val todayMillis = LocalDate.now().toEpochDay() * Payable.MILLIS_PER_DAY
                                                val history = existing.priceHistory.toMutableList()
                                                if (history.isEmpty()) {
                                                    history.add(
                                                        PriceHistoryEntry(
                                                            effectiveDateMillis = existing.billingDateMillis,
                                                            amount = existing.amount,
                                                            currency = existing.currency,
                                                            savedMainCurrency = existing.savedMainCurrency,
                                                            savedExchangeRate = existing.savedExchangeRate,
                                                            savedConvertedPrice = existing.savedConvertedPrice,
                                                        ),
                                                    )
                                                }
                                                history.add(
                                                    PriceHistoryEntry(
                                                        effectiveDateMillis = todayMillis,
                                                        amount = d.amount,
                                                        currency = d.currency,
                                                    ),
                                                )
                                                payableRepository.updatePayable(
                                                    payable = existing.copy(
                                                        amount = d.amount,
                                                        currency = d.currency,
                                                        priceHistory = history,
                                                    ),
                                                    categoryRepository = categoryRepository,
                                                )
                                                updated++
                                            }
                                        } else {
                                            val resolvedColor = parseBrandColor(d.brandColorHex) ?: Color(0xFF2196F3)
                                            if (!d.customIconUri.isNullOrBlank()) {
                                                val hexes = d.brandColorsCsv
                                                    ?.split(",")
                                                    ?.asSequence()
                                                    ?.map { it.trim() }
                                                    ?.filter { it.isNotEmpty() }
                                                    ?.toList()
                                                    .orEmpty()
                                                ImportedIconsStore.addIcon(context, d.customIconUri, hexes)
                                            }
                                            val finalNotes = d.notes.ifBlank {
                                                if (d.sourceSubject.isNotBlank()) {
                                                    resources.getString(R.string.scan_rev_imported_note_with_subject, d.sourceSubject)
                                                } else {
                                                    resources.getString(R.string.scan_rev_imported_note)
                                                }
                                            }
                                            payableRepository.insertPayable(
                                                id = UUID.randomUUID().toString(),
                                                title = d.title,
                                                amount = d.amount,
                                                description = d.description,
                                                isRecurring = d.isRecurring,
                                                billingDate = billingDate,
                                                endDate = endDate,
                                                billingCycle = d.billingCycle,
                                                currency = d.currency,
                                                category = d.suggestedCategory.ifBlank { "Not set" },
                                                paymentMethod = d.paymentMethod.ifBlank { "Not set" },
                                                website = d.website,
                                                notes = finalNotes,
                                                iconName = d.iconName.ifBlank { "Payment" },
                                                customIconUri = d.customIconUri,
                                                color = resolvedColor,
                                                iconColor = resolvedColor,
                                                brandColors = d.brandColorsCsv,
                                                categoryRepository = categoryRepository,
                                            )
                                            inserted++
                                        }
                                    }
                                    isImporting = false
                                    importResultMessage = when {
                                        (inserted > 0) && (updated > 0) ->
                                            resources.getString(R.string.scan_rev_import_result_both, inserted, updated)
                                        inserted == 1 ->
                                            resources.getString(R.string.scan_rev_import_result_inserted_one, inserted)
                                        inserted > 1 ->
                                            resources.getString(R.string.scan_rev_import_result_inserted_many, inserted)
                                        updated == 1 ->
                                            resources.getString(R.string.scan_rev_import_result_updated_one, updated)
                                        updated > 1 ->
                                            resources.getString(R.string.scan_rev_import_result_updated_many, updated)
                                        else ->
                                            resources.getString(R.string.scan_rev_import_result_none)
                                    }
                                }
                            },
                            enabled = (selectedCount > 0) && !isImporting,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isImporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.scan_rev_importing))
                            } else {
                                Text(stringResource(R.string.scan_rev_import_selected, selectedCount))
                            }
                        }
                    }
                }
            }
        }
        }
        }
    }

    // Import completion dialog
    importResultMessage?.let { msg ->
        AppAlertDialog(
            onDismissRequest = {
                importResultMessage = null
                onImportComplete()
            },
            title = { Text(stringResource(R.string.scan_rev_import_complete_title)) },
            text = { Text(msg) },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        importResultMessage = null
                        onImportComplete()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.scan_rev_done))
                }
            },
        )
    }
}

/**
 * Enriches detected subscriptions with official brand logos and brand colors using the
 * user's configured primary source (preinstalled offline theSVG catalog by default)
 * with automatic fallback to Brandfetch when an API key is configured.
 */
private suspend fun enrichWithBrandAssets(
    context: Context,
    items: List<ReviewedSubscriptionItem>,
    onItemEnriched: () -> Unit,
): List<ReviewedSubscriptionItem> {
    if (items.isEmpty()) return items

    val app = context.applicationContext as? PayablesApplication
    val settings = app?.settingsManager ?: SettingsManager(context)
    val catalog = app?.theSvgCatalogService ?: TheSVGCatalogService(context, settings)
    val preferredProvider = settings.getBrandLogoProvider()
    val brandfetchAvailable = LogoKitService.isBrandfetchConfigured(context)

    val result = items.toMutableList()
    val offlineSlugCache = HashMap<String, ResolvedBrandLogo>()

    suspend fun tryOfflineMatch(item: ReviewedSubscriptionItem): ResolvedBrandLogo? = withContext(Dispatchers.IO) {
        val d = item.detected
        val brand = catalog.findBestMatch(title = d.title, website = d.website) ?: return@withContext null
        val slugKey = "${brand.slug}/${brand.primaryVariant}"
        offlineSlugCache[slugKey]?.let { return@withContext it }
        BrandLogoResolver.materializeTheSvgBrand(context = context, catalog = catalog, brand = brand)
            ?.also { offlineSlugCache[slugKey] = it }
    }

    suspend fun applyResolved(item: ReviewedSubscriptionItem, resolved: ResolvedBrandLogo?): ReviewedSubscriptionItem {
        val d = item.detected
        if (resolved == null) {
            return item.copy(detected = d.copy(brandColorsCsv = d.brandColorHex.takeIf { it.isNotBlank() }))
        }
        val rawColors = resolved.brandColorHexes.mapNotNull { hex ->
            runCatching { Color(hex.toColorInt()) }.getOrNull()
        }
        val optimized = BrandCardColorOptimizer.optimizeForIconFile(
            iconPathOrUri = resolved.filePath,
            rawBrandColors = rawColors,
        )
        val recommendedHex = BrandCardColorOptimizer.colorToHex(optimized.recommendedColor)
        val paletteHexes = optimized.paletteColors.map { BrandCardColorOptimizer.colorToHex(it) }
        return item.copy(
            detected = d.copy(
                website = d.website.ifBlank { resolved.domainHost.orEmpty() },
                customIconUri = resolved.fileUri,
                brandColorHex = recommendedHex,
                brandColorsCsv = paletteHexes.joinToString(","),
            ),
        )
    }

    suspend fun resolveBrandfetchBatch(
        indices: List<Int>,
    ): Map<Int, ResolvedBrandLogo?> {
        if (!brandfetchAvailable || indices.isEmpty()) return emptyMap()
        val uniqueQueries = LinkedHashMap<String, Pair<String, String>>()
        val indexToKey = HashMap<Int, String>(indices.size)
        for (idx in indices) {
            val d = result[idx].detected
            val query = d.website.ifBlank { TheSVGCatalogService.stripSubscriptionNoise(d.title) }.trim()
            val key = query.lowercase()
            indexToKey[idx] = key
            if (!uniqueQueries.containsKey(key)) {
                uniqueQueries[key] = query to d.title
            }
        }

        val semaphore = Semaphore(4)
        val fetchedByKey: Map<String, ResolvedBrandLogo?> = coroutineScope {
            uniqueQueries.entries.map { (key, pair) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val resolved = try {
                            BrandLogoResolver.fetchFromBrandfetch(
                                context = context,
                                query = pair.first,
                                fallbackBrandName = pair.second,
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        key to resolved
                    }
                }
            }.awaitAll().toMap()
        }

        return indices.associateWith { idx -> fetchedByKey[indexToKey[idx]] }
    }

    if (preferredProvider == BrandLogoProvider.THE_SVG) {
        // Phase 1: Instant offline theSVG catalog lookup with per-slug deduplication
        val unmatchedIndices = ArrayList<Int>()
        for (idx in result.indices) {
            val resolved = try {
                tryOfflineMatch(result[idx])
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (resolved != null || !brandfetchAvailable) {
                result[idx] = applyResolved(result[idx], resolved)
                onItemEnriched()
            } else {
                unmatchedIndices.add(idx)
            }
        }

        // Phase 2: Bounded deduplicated Brandfetch fallback for unmatched items only
        if (unmatchedIndices.isNotEmpty()) {
            val fallbackResults = resolveBrandfetchBatch(unmatchedIndices)
            for (idx in unmatchedIndices) {
                result[idx] = applyResolved(result[idx], fallbackResults[idx])
                onItemEnriched()
            }
        }
    } else {
        // Brandfetch primary (if key configured) -> offline theSVG fallback
        val allIndices = result.indices.toList()
        val cloudResults = resolveBrandfetchBatch(allIndices)
        for (idx in allIndices) {
            val cloud = cloudResults[idx]
            val finalResolved = cloud ?: try {
                tryOfflineMatch(result[idx])
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            result[idx] = applyResolved(result[idx], finalResolved)
            onItemEnriched()
        }
    }

    return result
}

private fun parseBrandColor(hex: String?): Color? {
    val cleaned = hex?.trim().orEmpty()
    if (!Regex("""^#[0-9A-Fa-f]{6}$""").matches(cleaned)) return null
    return runCatching { Color(cleaned.toColorInt()) }.getOrNull()
}

private fun colorToHex(color: Color): String {
    return "#%02X%02X%02X".format(
        (color.red * 255f).roundToInt().coerceIn(0, 255),
        (color.green * 255f).roundToInt().coerceIn(0, 255),
        (color.blue * 255f).roundToInt().coerceIn(0, 255),
    )
}

private fun DetectedSubscription.toDraftPayableItemData(resources: Resources): PayableItemData {
    val parsedBillingDate = runCatching { LocalDate.parse(billingDate.take(10)) }
        .getOrElse { LocalDate.now() }
    val parsedEndDate = endDate?.takeIf { it.isNotBlank() }?.let {
        runCatching { LocalDate.parse(it.take(10)) }.getOrNull()
    }
    val resolvedColor = parseBrandColor(brandColorHex) ?: Color(0xFF2196F3)
    val effectiveNotes = notes.ifBlank {
        if (sourceSubject.isNotBlank()) {
            resources.getString(R.string.scan_rev_imported_note_with_subject, sourceSubject)
        } else {
            ""
        }
    }
    val draftPayable = Payable.create(
        id = id,
        title = title,
        amount = amount,
        description = description,
        isRecurring = isRecurring,
        billingDate = parsedBillingDate,
        endDate = parsedEndDate,
        billingCycle = billingCycle,
        currency = currency,
        category = suggestedCategory.ifBlank { "Not set" },
        paymentMethod = paymentMethod.ifBlank { "Not set" },
        website = website,
        notes = effectiveNotes,
        iconName = iconName.ifBlank { "Payment" },
        customIconUri = customIconUri,
        color = resolvedColor,
        iconColor = resolvedColor,
        brandColors = brandColorsCsv ?: brandColorHex.takeIf { it.isNotBlank() },
    )
    return draftPayable.toPayableItemData()
}

private fun DetectedSubscription.mergeFromDraftPayable(draft: Payable): DetectedSubscription {
    val draftBillingDate = LocalDate.ofEpochDay(draft.billingDateMillis / Payable.MILLIS_PER_DAY).toString()
    val draftEndDate = draft.endDateMillis?.let {
        LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY).toString()
    }
    val draftColorHex = colorToHex(com.app.payables.util.storedColorToComposeColor(draft.colorValue))
    return copy(
        title = draft.title,
        amount = draft.amount,
        description = draft.description,
        isRecurring = draft.isRecurring,
        billingDate = draftBillingDate,
        endDate = draftEndDate,
        billingCycle = draft.billingCycle,
        currency = draft.currency,
        suggestedCategory = draft.category,
        paymentMethod = draft.paymentMethod,
        website = draft.website,
        notes = draft.notes,
        iconName = draft.iconName,
        customIconUri = draft.customIconUri,
        brandColorHex = draftColorHex,
        brandColorsCsv = draft.brandColors ?: brandColorsCsv,
    )
}

@Composable
private fun ScanInProgressContent(
    progress: ScanProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (spacing) = LocalAppDimensions.current
    val statusTitle = when (progress) {
        is ScanProgress.Idle -> stringResource(R.string.scan_rev_status_preparing)
        is ScanProgress.Connecting -> stringResource(
            R.string.scan_rev_status_connecting,
            progress.accountLabel,
            progress.accountIndex,
            progress.totalAccounts,
        )
        is ScanProgress.Fetching -> stringResource(R.string.scan_rev_status_fetching, progress.accountLabel)
        is ScanProgress.Analyzing -> {
            if ((progress.totalBatches == progress.totalCandidates) && (progress.totalCandidates > 1)) {
                stringResource(R.string.scan_rev_status_analyzing_email, progress.batchIndex, progress.totalBatches)
            } else {
                stringResource(R.string.scan_rev_status_analyzing_batch, progress.batchIndex, progress.totalBatches)
            }
        }
        is ScanProgress.Enriching -> stringResource(R.string.scan_rev_status_enriching, progress.completed, progress.total)
        else -> ""
    }
    val statusDetail = when (progress) {
        is ScanProgress.Fetching -> stringResource(R.string.scan_rev_detail_fetching, progress.matchedCount)
        is ScanProgress.Analyzing -> stringResource(R.string.scan_rev_detail_analyzing, progress.totalCandidates)
        is ScanProgress.Enriching -> stringResource(R.string.scan_rev_detail_enriching)
        else -> stringResource(R.string.scan_rev_detail_default)
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp),
        )
        Spacer(modifier = Modifier.height(spacing.md))
        Text(
            text = statusTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(spacing.xs))
        Text(
            text = statusDetail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(spacing.lg))
        when (progress) {
            is ScanProgress.Analyzing -> {
                if (progress.totalBatches > 0) {
                    LinearProgressIndicator(
                        progress = { progress.batchIndex.toFloat() / progress.totalBatches.toFloat() },
                        modifier = Modifier.fillMaxWidth(0.75f),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(0.75f),
                    )
                }
            }
            is ScanProgress.Enriching -> {
                if (progress.total > 0) {
                    LinearProgressIndicator(
                        progress = { progress.completed.toFloat() / progress.total.toFloat() },
                        modifier = Modifier.fillMaxWidth(0.75f),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(0.75f),
                    )
                }
            }
            else -> {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(0.75f),
                )
            }
        }
        Spacer(modifier = Modifier.height(spacing.lg))
        AppTextButton(
            onClick = onCancel,
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(stringResource(R.string.scan_rev_cancel))
        }
    }
}

@Composable
private fun ReviewedSubscriptionCard(
    item: ReviewedSubscriptionItem,
    isFirst: Boolean,
    isLast: Boolean,
    locale: java.util.Locale,
    onToggleSelect: (Boolean) -> Unit,
    onEditClick: () -> Unit,
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val (d, status, _, _, matchedPayableAmount, matchedPayableCurrency, selected) = item
    val formattedPrice = CurrencyFormatter.formatCurrency(
        amount = d.amount.toDoubleOrNull() ?: 0.0,
        currencyCode = d.currency,
        locale = locale,
    )
    val brandAccent = parseBrandColor(d.brandColorHex) ?: MaterialTheme.colorScheme.primary

    val (badgeLabel, badgeBg, badgeFg) = when (status) {
        SubscriptionMatchStatus.NEW -> Triple(
            stringResource(R.string.scan_rev_badge_new),
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        SubscriptionMatchStatus.PRICE_CHANGED -> Triple(
            stringResource(R.string.scan_rev_badge_price_update),
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        SubscriptionMatchStatus.ALREADY_TRACKED -> Triple(
            stringResource(R.string.scan_rev_badge_already_tracked),
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    AppGroupedCard(
        onClick = { onToggleSelect(!selected) },
        isFirst = isFirst,
        isLast = isLast,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = onToggleSelect,
            )

            // Official brand logo / color badge
            Box(
                modifier = Modifier
                    .size(iconSizes.badgeContainer)
                    .clip(RoundedCornerShape(radii.badge))
                    .background(brandAccent.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                if (!d.customIconUri.isNullOrBlank()) {
                    AsyncImage(
                        model = d.customIconUri.toUri(),
                        contentDescription = stringResource(R.string.scan_rev_logo_cd, d.title),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(radii.badge)),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Payment,
                        contentDescription = null,
                        tint = brandAccent,
                        modifier = Modifier.size(iconSizes.sm),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AppHoldMarqueeText(
                        text = d.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Box(
                        modifier = Modifier
                            .background(badgeBg, RoundedCornerShape(radii.badge))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                        )
                    }
                }

                val cycleLabel = if (d.isRecurring) {
                    LocalizedLabelMapper.billingCycleLabel(d.billingCycle)
                } else {
                    LocalizedLabelMapper.billingCycleLabel("One-time")
                }
                val categoryLabel = if (d.suggestedCategory != "Not set") {
                    LocalizedLabelMapper.categoryLabel(d.suggestedCategory)
                } else {
                    null
                }
                AppHoldMarqueeText(
                    text = buildString {
                        append(formattedPrice)
                        append(" · ")
                        append(cycleLabel)
                        if (categoryLabel != null) {
                            append(" · ")
                            append(categoryLabel)
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                val localizedPaymentMethod = if (d.paymentMethod.isNotBlank() && !d.paymentMethod.equals("Not set", ignoreCase = true)) {
                    LocalizedLabelMapper.paymentMethodLabel(d.paymentMethod)
                } else {
                    null
                }
                val detailsLine = buildList {
                    localizedPaymentMethod?.let { add(it) }
                    if (d.website.isNotBlank()) {
                        add(d.website)
                    }
                }.joinToString(" · ")

                if (detailsLine.isNotEmpty()) {
                    AppHoldMarqueeText(
                        text = detailsLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val metaLine = when (status) {
                    SubscriptionMatchStatus.PRICE_CHANGED -> {
                        val oldPrice = CurrencyFormatter.formatCurrency(
                            amount = matchedPayableAmount?.toDoubleOrNull() ?: 0.0,
                            currencyCode = matchedPayableCurrency ?: d.currency,
                            locale = locale,
                        )
                        stringResource(R.string.scan_rev_meta_price_changed, oldPrice, formattedPrice)
                    }
                    else -> {
                        if (d.receiptCount > 1) {
                            stringResource(R.string.scan_rev_meta_last_charge_receipts, d.billingDate, d.receiptCount)
                        } else {
                            stringResource(R.string.scan_rev_meta_last_charge, d.billingDate)
                        }
                    }
                }
                AppHoldMarqueeText(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(
                onClick = onEditClick,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.scan_rev_edit_cd, d.title),
                )
            }
        }
    }
}
