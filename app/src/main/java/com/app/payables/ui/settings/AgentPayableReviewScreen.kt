@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.api.PendingAgentPayableDraft
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.theme.*
import com.app.payables.ui.AddPayableScreen
import com.app.payables.ui.PayableItemData
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.LocalizedLabelMapper
import com.app.payables.util.SettingsManager
import com.app.payables.util.composeColorToStoredArgb
import com.app.payables.util.storedColorToComposeColor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentPayableReviewScreen(
    onBack: () -> Unit = {},
    onSavedComplete: () -> Unit = onBack,
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val platformLocale = LocalLocale.current.platformLocale
    val app = context.applicationContext as? PayablesApplication
    val pendingStore = app?.agentPendingPayableStore
    val payableRepository = app?.payableRepository
    val categoryRepository = app?.categoryRepository
    val customPaymentMethodRepository = app?.customPaymentMethodRepository
    val currencyExchangeRepository = app?.currencyExchangeRepository
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val drafts by (pendingStore?.drafts?.collectAsState() ?: remember { mutableStateOf(emptyList()) })
    var editingDraftId by remember { mutableStateOf<String?>(null) }
    var lastEditingDraft by remember { mutableStateOf<PendingAgentPayableDraft?>(null) }
    var existingActiveTitles by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        pendingStore?.reload()
        existingActiveTitles = runCatching {
            payableRepository?.getAllPayablesList()
                ?.filter { !it.isPaused && !it.isFinished }
                ?.map { it.title.trim().lowercase(Locale.ROOT) }
                ?.toSet()
                .orEmpty()
        }.getOrDefault(emptySet())
    }

    val activeEditingDraft = remember(editingDraftId, drafts) {
        editingDraftId?.let { id -> drafts.firstOrNull { it.id == id } }
    }
    LaunchedEffect(activeEditingDraft) {
        if (activeEditingDraft != null) {
            lastEditingDraft = activeEditingDraft
        }
    }
    val isEditingDraft = activeEditingDraft != null

    BackHandler(enabled = isEditingDraft) {
        editingDraftId = null
    }

    suspend fun persistDraftToDatabase(draft: PendingAgentPayableDraft): Boolean {
        val repo = payableRepository ?: return false
        val parsedBillingDate = runCatching { LocalDate.parse(draft.billingDateIso.take(10)) }
            .getOrElse { LocalDate.now() }
        val parsedEndDate = draft.endDateIso?.takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it.take(10)) }.getOrNull()
        }
        val mainCurrency = settingsManager.getDefaultCurrency()
        val ratesMap = runCatching {
            currencyExchangeRepository?.getAllRates()?.first()?.associateBy(ExchangeRate::currencyCode).orEmpty()
        }.getOrDefault(emptyMap())
        val numericAmount = draft.amount.toDoubleOrNull() ?: 0.0
        val conversion = if (!draft.currency.equals(mainCurrency, ignoreCase = true)) {
            Payable.resolveCurrencyConversion(numericAmount, draft.currency, mainCurrency, ratesMap)
        } else {
            null
        }
        val resolvedColor = draft.colorArgb?.let(::storedColorToComposeColor) ?: Color(0xFF2196F3)
        repo.insertPayable(
            id = UUID.randomUUID().toString(),
            title = draft.title,
            amount = draft.amount,
            description = draft.description,
            isRecurring = draft.isRecurring,
            billingDate = parsedBillingDate,
            endDate = parsedEndDate,
            billingCycle = draft.billingCycle,
            currency = draft.currency,
            category = draft.category.ifBlank { "Not set" },
            paymentMethod = draft.paymentMethod.ifBlank { "Not set" },
            website = draft.website,
            notes = draft.notes,
            iconName = draft.iconName.ifBlank { "Payment" },
            customIconUri = draft.customIconUri,
            color = resolvedColor,
            iconColor = resolvedColor,
            savedMainCurrency = mainCurrency,
            savedExchangeRate = conversion?.displayRate,
            savedConvertedPrice = conversion?.convertedPrice,
            brandColors = draft.brandColors,
            categoryRepository = categoryRepository,
        )
        pendingStore?.remove(draft.id)
        existingActiveTitles = existingActiveTitles + draft.title.trim().lowercase(Locale.ROOT)
        return true
    }

    AnimatedContent(
        targetState = isEditingDraft,
        transitionSpec = AppTransitions.subScreenSharedAxisHorizontal(
            isForward = { initial, target -> !initial && target },
        ),
        contentKey = { it },
        modifier = Modifier.fillMaxSize(),
    ) { editing ->
        if (editing) {
            val draftToEdit = activeEditingDraft ?: lastEditingDraft
            if (draftToEdit != null) {
                val draftItemData = remember(draftToEdit) { draftToEdit.toDraftPayableItemData() }
                AddPayableScreen(
                    onBack = { editingDraftId = null },
                    onSave = { editedDraft ->
                        if (editedDraft != null) {
                            pendingStore?.update(draftToEdit.mergeFromDraftPayable(editedDraft))
                        }
                        editingDraftId = null
                    },
                    payableRepository = null, // Draft mode: updates pending review item without inserting into DB
                    categoryRepository = categoryRepository,
                    customPaymentMethodRepository = customPaymentMethodRepository,
                    editingPayable = draftItemData,
                )
            }
        } else {
            val scrollState = rememberScrollState()
            val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
            rememberTitleMagnetEffect(scrollState = scrollState)
            val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
            val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()
            val displayDateFormatter = remember(platformLocale) {
                DateTimeFormatter.ofPattern("MMM dd, yyyy", platformLocale)
            }

            AppTopBarScaffold(
                scrollBehavior = topBarScrollBehavior,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    AppCollapsingTopBar(
                        title = stringResource(R.string.agent_review_title),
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
                        text = stringResource(R.string.agent_review_title),
                        titleTransitionState = titleTransitionState,
                    )

                    Text(
                        text = stringResource(R.string.agent_review_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = spacing.lg),
                    )

                    if (drafts.isEmpty()) {
                        AppGroupedCard(
                            onClick = {},
                            enabled = false,
                            isFirst = true,
                            isLast = true,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.lg),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp),
                                )
                                Text(
                                    text = stringResource(R.string.agent_review_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = stringResource(R.string.agent_review_empty_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(spacing.xs))
                                AppButton(onClick = onSavedComplete) {
                                    Text(stringResource(R.string.common_done))
                                }
                            }
                        }
                    } else {
                        if (drafts.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = spacing.md),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                AppButton(
                                    onClick = {
                                        if (isSaving) return@AppButton
                                        isSaving = true
                                        coroutineScope.launch {
                                            val toSave = drafts.toList()
                                            var count = 0
                                            for (d in toSave) {
                                                if (persistDraftToDatabase(d)) count++
                                            }
                                            isSaving = false
                                            if (count > 0) {
                                                onSavedComplete()
                                            }
                                        }
                                    },
                                    enabled = !isSaving,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.agent_review_confirm_all, drafts.size))
                                }
                                AppTextButton(
                                    onClick = { pendingStore?.clear() },
                                    enabled = !isSaving,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text(stringResource(R.string.agent_review_discard_all))
                                }
                            }
                        }

                        drafts.forEachIndexed { index, draft ->
                            val isPotentialDuplicate =
                                draft.title.trim().lowercase(Locale.ROOT) in existingActiveTitles
                            val formattedAmount = CurrencyFormatter.formatCurrency(
                                amount = draft.amount.toDoubleOrNull() ?: 0.0,
                                currencyCode = draft.currency,
                                locale = platformLocale,
                            )
                            val formattedDate = runCatching {
                                LocalDate.parse(draft.billingDateIso.take(10)).format(displayDateFormatter)
                            }.getOrDefault(draft.billingDateIso)
                            val localizedCycle = if (draft.isRecurring) {
                                LocalizedLabelMapper.billingCycleLabel(context, draft.billingCycle)
                            } else {
                                stringResource(R.string.agent_review_one_time)
                            }
                            val badgeColor = draft.colorArgb?.let(::storedColorToComposeColor)
                                ?: MaterialTheme.colorScheme.primaryContainer
                            val badgeTint = if (draft.colorArgb != null) {
                                contrastColorsFor(badgeColor).iconTint
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }

                            AppGroupedCard(
                                onClick = { editingDraftId = draft.id },
                                enabled = !isSaving,
                                isFirst = index == 0,
                                isLast = index == drafts.lastIndex,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.card),
                                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                                    ) {
                                        AppIconBadge(backgroundColor = badgeColor) {
                                            Icon(
                                                imageVector = Payable.getIconFromName(draft.iconName),
                                                contentDescription = null,
                                                tint = badgeTint,
                                                modifier = Modifier.size(iconSizes.sm),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = draft.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (draft.description.isNotBlank()) {
                                                Text(
                                                    text = draft.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Text(
                                            text = formattedAmount,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }

                                    if (isPotentialDuplicate) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Warning,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = stringResource(R.string.agent_review_duplicate_warning),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.RecordVoiceOver,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.agent_review_meta_line,
                                                localizedCycle,
                                                formattedDate,
                                                draft.category.ifBlank { "Not set" },
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    if (draft.notes.isNotBlank()) {
                                        Text(
                                            text = draft.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AppTextButton(
                                            onClick = { pendingStore?.remove(draft.id) },
                                            enabled = !isSaving,
                                            shapes = ButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.agent_review_discard))
                                        }
                                        AppTextButton(
                                            onClick = { editingDraftId = draft.id },
                                            enabled = !isSaving,
                                            shapes = ButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Edit,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.agent_review_edit))
                                        }
                                        Spacer(modifier = Modifier.width(spacing.xs))
                                        AppButton(
                                            onClick = {
                                                if (isSaving) return@AppButton
                                                isSaving = true
                                                val wasLast = drafts.size <= 1
                                                coroutineScope.launch {
                                                    val ok = persistDraftToDatabase(draft)
                                                    isSaving = false
                                                    if (ok) {
                                                        if (wasLast) {
                                                            onSavedComplete()
                                                        } else {
                                                            snackbarHostState.showSnackbar(
                                                                context.getString(R.string.agent_review_added_snackbar, draft.title),
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                            enabled = !isSaving,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.agent_review_confirm_add))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
                }
            }
        }
    }
}

private fun PendingAgentPayableDraft.toDraftPayableItemData(): PayableItemData {
    val parsedBillingDate = runCatching { LocalDate.parse(billingDateIso.take(10)) }
        .getOrElse { LocalDate.now() }
    val parsedEndDate = endDateIso?.takeIf { it.isNotBlank() }?.let {
        runCatching { LocalDate.parse(it.take(10)) }.getOrNull()
    }
    val resolvedColor = colorArgb?.let(::storedColorToComposeColor) ?: Color(0xFF2196F3)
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
        category = category.ifBlank { "Not set" },
        paymentMethod = paymentMethod.ifBlank { "Not set" },
        website = website,
        notes = notes,
        iconName = iconName.ifBlank { "Payment" },
        customIconUri = customIconUri,
        color = resolvedColor,
        iconColor = resolvedColor,
        brandColors = brandColors,
    )
    return draftPayable.toPayableItemData()
}

private fun PendingAgentPayableDraft.mergeFromDraftPayable(draft: Payable): PendingAgentPayableDraft {
    val draftBillingDate = LocalDate.ofEpochDay(draft.billingDateMillis / Payable.MILLIS_PER_DAY).toString()
    val draftEndDate = draft.endDateMillis?.let {
        LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY).toString()
    }
    return copy(
        title = draft.title,
        amount = draft.amount,
        description = draft.description,
        isRecurring = draft.isRecurring,
        billingDateIso = draftBillingDate,
        endDateIso = draftEndDate,
        billingCycle = draft.billingCycle,
        currency = draft.currency,
        category = draft.category,
        paymentMethod = draft.paymentMethod,
        website = draft.website,
        notes = draft.notes,
        iconName = draft.iconName,
        customIconUri = draft.customIconUri,
        colorArgb = composeColorToStoredArgb(storedColorToComposeColor(draft.colorValue)),
        brandColors = draft.brandColors,
    )
}
