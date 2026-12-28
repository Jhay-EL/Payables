@file:Suppress("AssignedValueIsNeverRead", "unused", "VARIABLE_WITH_REDUNDANT_INITIALIZER")

package com.app.payables.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.app.payables.R
import com.app.payables.data.CurrencyList
import com.app.payables.data.Currency
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.data.Payable
import com.app.payables.data.PriceHistoryEntry
import com.app.payables.data.TheSVGCatalogService
import com.app.payables.theme.*
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.app.payables.util.BrandCardColorOptimizer
import com.app.payables.util.BrandLogoResolver
import com.app.payables.util.CurrencyFormatter
import com.app.payables.util.LocalizedLabelMapper
import com.app.payables.util.SettingsManager
import com.app.payables.util.InputValidator
import com.app.payables.util.storedColorToComposeColor
import androidx.core.graphics.toColorInt
import kotlin.math.roundToInt
// Screen state for transitions
private enum class AddPayableScreenState {
    Main, CustomIcons, CustomColor, CustomPaymentMethod
}

private enum class PriceChangeEffectiveMode {
    NextCycle,
    CurrentCycle,
    CustomDate,
    AllPayments
}

private data class PriceChangeEffectiveOption(
    val mode: PriceChangeEffectiveMode,
    val title: String,
    val subtitle: String,
    val effectiveDate: LocalDate?,
)

@Composable
fun AddPayableScreen(
    onBack: () -> Unit = {},
    onSave: (Payable?) -> Unit = {},
    payableRepository: com.app.payables.data.PayableRepository? = null,
    categoryRepository: com.app.payables.data.CategoryRepository? = null,
    customPaymentMethodRepository: CustomPaymentMethodRepository? = null,
    editingPayable: PayableItemData? = null, // Optional payable for editing
    formKey: String = editingPayable?.id ?: "__new__",
) {
    key(formKey) {
        AddPayableScreenContent(
            onBack = onBack,
            onSave = onSave,
            payableRepository = payableRepository,
            categoryRepository = categoryRepository,
            customPaymentMethodRepository = customPaymentMethodRepository,
            editingPayable = editingPayable,
        )
    }
}

@Composable
private fun AddPayableScreenContent(
    onBack: () -> Unit,
    onSave: (Payable?) -> Unit,
    payableRepository: com.app.payables.data.PayableRepository?,
    categoryRepository: com.app.payables.data.CategoryRepository?,
    customPaymentMethodRepository: CustomPaymentMethodRepository?,
    editingPayable: PayableItemData?,
) {
    val dims = LocalAppDimensions.current

    val isDarkTheme = LocalIsDarkTheme.current
    val defaultHeaderColor = defaultPayableHeaderColor(isDarkTheme)

    val context = LocalContext.current
    val resources = LocalResources.current
    val platformLocale = LocalLocale.current.platformLocale
    val settingsManager = remember { SettingsManager(context) }
    val editKey = editingPayable?.id
    val mainScrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Form state
    val dateFormatter = DateTimeFormatter.ofPattern("MMMM dd, yyyy")
    
    // Pre-populate form fields if editing an existing payable (saveable across fold/unfold)
    var title by rememberSaveable(editKey, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(editingPayable?.name ?: ""))
    }
    var amount by rememberSaveable(editKey, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue(
                editingPayable?.configuredPrice?.let { CurrencyFormatter.formatForInput(it, platformLocale) } ?: "",
            ),
        )
    }
    var description by rememberSaveable(editKey, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(editingPayable?.rawDescription ?: editingPayable?.planType ?: ""))
    }
    var isRecurring by rememberSaveable(editKey) { mutableStateOf(editingPayable?.isRecurring ?: true) }
    var billingDate by rememberSaveable(editKey) {
        mutableStateOf(
            editingPayable?.billingDateMillis?.takeIf { it > 0L }?.let { millis ->
                LocalDate.ofEpochDay(millis / Payable.MILLIS_PER_DAY)
            } ?: editingPayable?.billingStartDate?.takeIf { it.isNotBlank() }?.let { startDateText ->
                runCatching { LocalDate.parse(startDateText, dateFormatter) }.getOrNull()
            } ?: LocalDate.now(),
        )
    }
    var endDate by rememberSaveable(editKey) {
        mutableStateOf(
            editingPayable?.endDateMillis?.let { millis ->
                LocalDate.ofEpochDay(millis / Payable.MILLIS_PER_DAY)
            } ?: editingPayable?.endDate?.let { endDateText ->
                runCatching { LocalDate.parse(endDateText, dateFormatter) }.getOrNull()
            },
        )
    }
    var showBillingDatePicker by remember(editKey) { mutableStateOf(value = false) }
    var showEndDatePicker by remember(editKey) { mutableStateOf(value = false) }
    var showEffectiveDatePicker by remember(editKey) { mutableStateOf(value = false) }
    val today = remember(editKey) { LocalDate.now() }
    var customEffectiveDate by rememberSaveable(editKey) {
        mutableStateOf(clampEffectiveDate(today, billingDate, endDate))
    }
    val cycles = listOf("Monthly", "Weekly", "Quarterly", "Yearly")
    var cycleExpanded by remember(editKey) { mutableStateOf(value = false) }
    var selectedCycle by rememberSaveable(editKey) { mutableStateOf(editingPayable?.billingCycle ?: cycles.first()) }
    val currencies = CurrencyList.all
    var currencyExpanded by remember(editKey) { mutableStateOf(value = false) }
    var selectedCurrency by rememberSaveable(editKey) {
        mutableStateOf(editingPayable?.configuredCurrency ?: settingsManager.getDefaultCurrency())
    }
    var selectedCategory by rememberSaveable(editKey) { mutableStateOf(editingPayable?.category ?: "Not set") }
    var categoryExpanded by remember(editKey) { mutableStateOf(value = false) }
    var paymentMethod by rememberSaveable(editKey) { mutableStateOf(editingPayable?.paymentMethod ?: "Not set") }
    var paymentExpanded by remember(editKey) { mutableStateOf(value = false) }
    var website by rememberSaveable(editKey, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(editingPayable?.website ?: ""))
    }
    var notes by rememberSaveable(editKey, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(editingPayable?.notes ?: ""))
    }
    var selectedIcon by remember(editKey) { mutableStateOf(editingPayable?.customIconUri?.toUri()) }
    var selectedColor by remember(editKey) { mutableStateOf(editingPayable?.backgroundColor ?: defaultHeaderColor) }
    var tempColor by remember(editKey) { mutableStateOf(editingPayable?.backgroundColor ?: defaultHeaderColor) }
    var screenState by rememberSaveable(editKey) { mutableStateOf(AddPayableScreenState.Main) }
    var editingPaymentMethod by remember(editKey) { mutableStateOf<CustomPaymentMethod?>(null) }
    var brandColors: List<Color> by remember(editKey) { 
        mutableStateOf(
            editingPayable?.brandColors?.split(",")?.mapNotNull { hex ->
                try {
                    Color(hex.trim().toColorInt())
                } catch (_: Exception) {
                    null
                }
            } ?: emptyList(),
        )
    }

    var isSaving by remember(editKey) { mutableStateOf(value = false) }
    var hasManuallyCustomizedIcon by remember(editKey) {
        mutableStateOf(editingPayable?.customIconUri != null)
    }
    var hasManuallyCustomizedColor by remember(editKey) {
        mutableStateOf(editingPayable?.customIconUri != null)
    }
    var lastAutoAppliedIconUri by remember(editKey) { mutableStateOf<Uri?>(null) }
    val canSave = title.text.isNotBlank() && !isSaving
    val saveableStateHolder = rememberSaveableStateHolder()
    val coroutineScope = rememberCoroutineScope()

    // Capture initial title & color early so Edit mode only auto-matches if the user actively edits an iconless payable's title
    val initialAutoMatchTitle = remember(editKey) { editingPayable?.name ?: "" }
    val initialAutoMatchColor = remember(editKey) { editingPayable?.backgroundColor ?: defaultHeaderColor }

    // Debounced auto-brand logo & color resolution (respects Settings provider + fallback)
    LaunchedEffect(editKey, title.text, website.text, hasManuallyCustomizedIcon) {
        if (hasManuallyCustomizedIcon) return@LaunchedEffect
        if (editingPayable != null && title.text.trim() == initialAutoMatchTitle.trim()) {
            return@LaunchedEffect
        }

        val trimmedTitle = title.text.trim()
        val trimmedWebsite = website.text.trim()

        fun revertAutoAppliedIfNeeded() {
            val lastAuto = lastAutoAppliedIconUri
            if (lastAuto != null && selectedIcon == lastAuto) {
                selectedIcon = null
                lastAutoAppliedIconUri = null
                brandColors = emptyList()
                if (!hasManuallyCustomizedColor) {
                    selectedColor = initialAutoMatchColor
                    tempColor = initialAutoMatchColor
                }
            }
        }

        if (trimmedTitle.length < 2 && trimmedWebsite.isEmpty()) {
            revertAutoAppliedIfNeeded()
            return@LaunchedEffect
        }
        if (trimmedTitle.isNotEmpty() && TheSVGCatalogService.isGenericPersonalBillTitle(trimmedTitle)) {
            revertAutoAppliedIfNeeded()
            return@LaunchedEffect
        }

        delay(450L)
        if (hasManuallyCustomizedIcon) return@LaunchedEffect

        val resolved = BrandLogoResolver.resolve(
            context = context,
            query = trimmedTitle,
            website = trimmedWebsite,
        )
        if (hasManuallyCustomizedIcon) return@LaunchedEffect

        if (resolved != null) {
            val resolvedUri = resolved.fileUri.toUri()
            val rawColors = resolved.brandColorHexes.mapNotNull { hex ->
                runCatching { Color(hex.toColorInt()) }.getOrNull()
            }
            val optimized = BrandCardColorOptimizer.optimizeForIconFile(
                iconPathOrUri = resolved.filePath,
                rawBrandColors = rawColors,
            )
            if (hasManuallyCustomizedIcon) return@LaunchedEffect

            selectedIcon = resolvedUri
            lastAutoAppliedIconUri = resolvedUri
            brandColors = optimized.paletteColors
            if (!hasManuallyCustomizedColor) {
                selectedColor = optimized.recommendedColor
                tempColor = optimized.recommendedColor
            }
        } else {
            revertAutoAppliedIfNeeded()
        }
    }

    // Capture initial form state to detect unsaved input or edits accurately
    val initialTitle = remember(editKey) { title.text }
    val initialAmount = remember(editKey) { amount.text }
    val initialDescription = remember(editKey) { description.text }
    val initialIsRecurring = remember(editKey) { isRecurring }
    val initialBillingDate = remember(editKey) { billingDate }
    val initialEndDate = remember(editKey) { endDate }
    val initialCycle = remember(editKey) { selectedCycle }
    val initialCurrency = remember(editKey) { selectedCurrency }
    val initialCategory = remember(editKey) { selectedCategory }
    val initialPaymentMethod = remember(editKey) { paymentMethod }
    val initialWebsite = remember(editKey) { website.text }
    val initialNotes = remember(editKey) { notes.text }
    val initialIcon = remember(editKey) { selectedIcon }
    val initialColor = remember(editKey) { selectedColor }

    val hasUnsavedChanges = (title.text != initialTitle) ||
        (amount.text != initialAmount) ||
        (description.text != initialDescription) ||
        (isRecurring != initialIsRecurring) ||
        (billingDate != initialBillingDate) ||
        (endDate != initialEndDate) ||
        (selectedCycle != initialCycle) ||
        (selectedCurrency != initialCurrency) ||
        (selectedCategory != initialCategory) ||
        (paymentMethod != initialPaymentMethod) ||
        (website.text != initialWebsite) ||
        (notes.text != initialNotes) ||
        (selectedIcon != initialIcon) ||
        (selectedColor != initialColor)

    var showUnsavedChangesDialog by remember(editKey) { mutableStateOf(value = false) }

    fun handleBackRequest() {
        if (hasUnsavedChanges && !isSaving) {
            showUnsavedChangesDialog = true
        } else {
            onBack()
        }
    }
    
    // Load categories from database
    val categories by categoryRepository?.getAllCategories()?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) }

    // Load custom payment methods from database
    val customPaymentMethods by customPaymentMethodRepository?.getAllCustomPaymentMethods()?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) }
    
    // Create category options list with "Not set" as first option
    val categoryOptions = remember(categories, editingPayable?.category) {
        buildCategoryDropdownOptions(
            categories = categories,
            currentCategory = editingPayable?.category,
        )
    }

    // Create payment method options list with custom payment methods
    val paymentMethodOptions = remember(customPaymentMethods, paymentMethod) {
        buildPaymentMethodDropdownOptions(
            customPaymentMethods = customPaymentMethods,
            currentPaymentMethod = paymentMethod,
        )
    }
    
    // Validation State
    var titleError by remember(editKey) { mutableStateOf<String?>(null) }
    var amountError by remember(editKey) { mutableStateOf<String?>(null) }
    var websiteError by remember(editKey) { mutableStateOf<String?>(null) }

    val canonicalAmountNow = CurrencyFormatter.toCanonicalAmountString(amount.text, platformLocale) ?: amount.text.trim()
    val originalAmountTrimmed = editingPayable?.configuredPrice?.trim() ?: ""
    val amountValueChanged = (editingPayable != null) && run {
        val newNum = CurrencyFormatter.parseAmount(canonicalAmountNow, platformLocale)
        val oldNum = CurrencyFormatter.parseAmount(originalAmountTrimmed, platformLocale)
        if ((newNum != null) && (oldNum != null)) {
            kotlin.math.abs(newNum - oldNum) > 0.000001
        } else {
            canonicalAmountNow != originalAmountTrimmed
        }
    }
    val hasPriceOrCurrencyChanged = (editingPayable != null) &&
        isRecurring &&
        (amountValueChanged || (selectedCurrency != editingPayable.configuredCurrency))
    val hasPastPayments = !billingDate.isAfter(today)
    val showPriceChangeOptions = (payableRepository != null) && hasPriceOrCurrencyChanged && hasPastPayments

    val preservedPaidThroughDate = remember(editingPayable, billingDate, isRecurring) {
        val rawPaidMillis = editingPayable?.paidThroughMillis
        val currentBillingMillis = billingDate.toEpochDay() * Payable.MILLIS_PER_DAY
        if ((editingPayable != null) && (rawPaidMillis != null) && isRecurring && editingPayable.isRecurring && (currentBillingMillis <= rawPaidMillis)) {
            LocalDate.ofEpochDay(rawPaidMillis / Payable.MILLIS_PER_DAY)
        } else {
            null
        }
    }

    val priceFromNextLabel = stringResource(R.string.add_payable_price_from_next)
    val priceFromCurrentLabel = stringResource(R.string.add_payable_price_from_current)
    val priceFromTodayLabel = stringResource(R.string.add_payable_price_from_today)
    val priceFromLatestLabel = stringResource(R.string.add_payable_price_from_latest)
    val priceFromCustomLabel = stringResource(R.string.add_payable_price_from_custom)
    val priceAllPaymentsLabel = stringResource(R.string.add_payable_price_all_payments)
    val priceAllPaymentsSubtitle = stringResource(R.string.add_payable_price_all_payments_subtitle)

    val priceChangeOptions = remember(
        billingDate,
        selectedCycle,
        endDate,
        customEffectiveDate,
        today,
        isRecurring,
        preservedPaidThroughDate,
        priceFromNextLabel,
        priceFromCurrentLabel,
        priceFromTodayLabel,
        priceFromLatestLabel,
        priceFromCustomLabel,
        priceAllPaymentsLabel,
        priceAllPaymentsSubtitle,
    ) {
        if (!isRecurring || billingDate.isAfter(today)) {
            emptyList()
        } else {
            val nextCycleDate = Payable.resolveDisplayDueDate(
                billingDate = billingDate,
                cycle = selectedCycle,
                isRecurring = true,
                endDate = endDate,
                today = today,
                paidThroughDate = preservedPaidThroughDate,
            )
            val latestCycleDate = Payable.latestCycleDateOnOrBefore(
                billingDate = billingDate,
                cycle = selectedCycle,
                isRecurring = true,
                endDate = endDate,
                today = today,
            )
            buildList {
                if (nextCycleDate.isAfter(today)) {
                    add(
                        PriceChangeEffectiveOption(
                            mode = PriceChangeEffectiveMode.NextCycle,
                            title = priceFromNextLabel,
                            subtitle = nextCycleDate.format(dateFormatter),
                            effectiveDate = nextCycleDate,
                        ),
                    )
                    latestCycleDate?.let { cycleDate ->
                        add(
                            PriceChangeEffectiveOption(
                                mode = PriceChangeEffectiveMode.CurrentCycle,
                                title = priceFromCurrentLabel,
                                subtitle = cycleDate.format(dateFormatter),
                                effectiveDate = cycleDate,
                            ),
                        )
                    }
                } else if (nextCycleDate.isEqual(today)) {
                    add(
                        PriceChangeEffectiveOption(
                            mode = PriceChangeEffectiveMode.CurrentCycle,
                            title = priceFromTodayLabel,
                            subtitle = today.format(dateFormatter),
                            effectiveDate = today,
                        ),
                    )
                    val followingCycle = Payable.advanceDueDateByCycle(today, selectedCycle)
                    if ((endDate == null) || !followingCycle.isAfter(endDate)) {
                        add(
                            PriceChangeEffectiveOption(
                                mode = PriceChangeEffectiveMode.NextCycle,
                                title = priceFromNextLabel,
                                subtitle = followingCycle.format(dateFormatter),
                                effectiveDate = followingCycle,
                            ),
                        )
                    }
                } else {
                    latestCycleDate?.let { cycleDate ->
                        add(
                            PriceChangeEffectiveOption(
                                mode = PriceChangeEffectiveMode.CurrentCycle,
                                title = priceFromLatestLabel,
                                subtitle = cycleDate.format(dateFormatter),
                                effectiveDate = cycleDate,
                            ),
                        )
                    }
                }
                add(
                    PriceChangeEffectiveOption(
                        mode = PriceChangeEffectiveMode.CustomDate,
                        title = priceFromCustomLabel,
                        subtitle = customEffectiveDate.format(dateFormatter),
                        effectiveDate = customEffectiveDate,
                    ),
                )
                add(
                    PriceChangeEffectiveOption(
                        mode = PriceChangeEffectiveMode.AllPayments,
                        title = priceAllPaymentsLabel,
                        subtitle = priceAllPaymentsSubtitle,
                        effectiveDate = null,
                    ),
                )
            }
        }
    }

    var userSelectedPriceChangeMode by remember(editKey) { mutableStateOf<PriceChangeEffectiveMode?>(null) }
    val selectedPriceChangeOption = userSelectedPriceChangeMode?.let { mode ->
        priceChangeOptions.find { (optionMode) -> optionMode == mode }
    } ?: priceChangeOptions.firstOrNull()

    // Save payable to database (handles both insert and update)
    fun savePayableToDatabase() {
        if (isSaving) return

        // Reset errors
        titleError = null
        amountError = null
        websiteError = null

        val trimmedTitle = title.text.trim()
        val trimmedAmount = CurrencyFormatter.toCanonicalAmountString(amount.text, platformLocale) ?: amount.text.trim()
        val trimmedWebsite = website.text.trim()

        // Validate Input
        val (titleSuccessful, titleErrMsg) = InputValidator.validateTitle(trimmedTitle)
        val (amountSuccessful, amountErrMsg) = InputValidator.validateAmount(trimmedAmount)
        val (websiteSuccessful, websiteErrMsg) = InputValidator.validateUrl(trimmedWebsite)

        if (!titleSuccessful) {
            titleError = titleErrMsg
        }
        if (!amountSuccessful) {
            amountError = amountErrMsg
        }
        if (!websiteSuccessful) {
            websiteError = websiteErrMsg
        }

        val effectiveEndDate = if (isRecurring) endDate else null
        val endBeforeStart = (effectiveEndDate != null) && effectiveEndDate.isBefore(billingDate)

        if (!titleSuccessful || !amountSuccessful || !websiteSuccessful || endBeforeStart) {
            val scrollTarget = if (titleSuccessful && amountSuccessful && !websiteSuccessful) {
                mainScrollState.maxValue
            } else {
                0
            }
            val dateOrderError = if (endBeforeStart) resources.getString(R.string.add_payable_error_end_before_start) else null
            val firstError = titleError
                ?: amountError
                ?: dateOrderError
                ?: websiteError
                ?: resources.getString(R.string.add_payable_error_check_fields)
            coroutineScope.launch {
                mainScrollState.animateScrollTo(scrollTarget)
                snackbarHostState.showSnackbar(firstError)
            }
            return
        }

        if (payableRepository != null) {
            isSaving = true
            coroutineScope.launch {
                try {
                    val iconName = editingPayable?.iconName ?: "Payment"
                    val customIconUri = selectedIcon?.toString() // Convert Uri to String for storage

                    val mainCurrency = settingsManager.getDefaultCurrency()
                    var savedMainCurrency: String? = null
                    var savedExchangeRate: Double? = null
                    var savedConvertedPrice: Double? = null

                    val app = context.applicationContext as? com.app.payables.PayablesApplication
                    val currencyExchangeRepository = app?.currencyExchangeRepository

                    // Convert immediately using locally cached rates so DB persistence never waits on network I/O
                    if ((selectedCurrency != mainCurrency) && (currencyExchangeRepository != null)) {
                        try {
                            val amountValue = trimmedAmount.toDoubleOrNull() ?: 0.0
                            val cachedConversion = currencyExchangeRepository.getCachedConversion(
                                amount = amountValue,
                                fromCurrency = selectedCurrency,
                                mainCurrency = mainCurrency,
                            )
                            if (cachedConversion != null) {
                                savedMainCurrency = mainCurrency
                                savedExchangeRate = cachedConversion.displayRate
                                savedConvertedPrice = cachedConversion.convertedPrice
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("AddPayableScreen", "Failed to compute cached conversion", e)
                        }
                    }

                    val brandColorsStr = if (brandColors.isNotEmpty()) {
                        brandColors.joinToString(",") { color: Color ->
                            "#%02X%02X%02X".format(
                                (color.red * 255f).roundToInt().coerceIn(0, 255),
                                (color.green * 255f).roundToInt().coerceIn(0, 255),
                                (color.blue * 255f).roundToInt().coerceIn(0, 255),
                            )
                        }
                    } else null

                    if (!customIconUri.isNullOrBlank() && !brandColorsStr.isNullOrBlank()) {
                        com.app.payables.data.ImportedIconsStore.setBrandColors(
                            context = context,
                            uriString = customIconUri,
                            brandColorHexes = brandColorsStr.split(","),
                        )
                    }

                    val persistedPayable = withContext(NonCancellable) {
                        if (editingPayable != null) {
                            val updatedPriceHistory: List<PriceHistoryEntry> = Payable.resolveUpdatedPriceHistoryOnSave(
                                isRecurring = isRecurring,
                                oldBillingDateMillis = editingPayable.billingDateMillis,
                                newBillingDateMillis = billingDate.toEpochDay() * Payable.MILLIS_PER_DAY,
                                oldAmount = editingPayable.configuredPrice,
                                oldCurrency = editingPayable.configuredCurrency,
                                oldSavedMainCurrency = editingPayable.configuredMainCurrency,
                                oldSavedExchangeRate = editingPayable.configuredExchangeRate,
                                oldSavedConvertedPrice = editingPayable.configuredConvertedPrice,
                                existingPriceHistory = editingPayable.priceHistory,
                                newAmount = trimmedAmount,
                                newCurrency = selectedCurrency,
                                newSavedMainCurrency = savedMainCurrency,
                                newSavedExchangeRate = savedExchangeRate,
                                newSavedConvertedPrice = savedConvertedPrice,
                                applyPriceChangeOption = showPriceChangeOptions,
                                effectiveDate = selectedPriceChangeOption?.effectiveDate,
                                endDate = effectiveEndDate,
                                today = today,
                            )
                            val updatedPayable = Payable.create(
                                id = editingPayable.id, // Use existing ID
                                title = trimmedTitle,
                                amount = trimmedAmount,
                                description = description.text.trim(),
                                isRecurring = isRecurring,
                                billingDate = billingDate,
                                endDate = if (isRecurring) endDate else null,
                                billingCycle = selectedCycle,
                                currency = selectedCurrency,
                                category = selectedCategory,
                                paymentMethod = paymentMethod,
                                website = trimmedWebsite,
                                notes = notes.text.trim(),
                                iconName = iconName,
                                customIconUri = customIconUri,
                                color = selectedColor,
                                iconColor = tempColor,
                                isPaused = editingPayable.isPaused,
                                pausedAtMillis = editingPayable.pausedAtMillis,
                                isFinished = editingPayable.isFinished,
                                finishedAtMillis = editingPayable.finishedAtMillis,
                                createdAt = if (editingPayable.createdAt > 0L) editingPayable.createdAt else System.currentTimeMillis(),
                                savedMainCurrency = savedMainCurrency,
                                savedExchangeRate = savedExchangeRate,
                                savedConvertedPrice = savedConvertedPrice,
                                brandColors = brandColorsStr,
                                priceHistory = updatedPriceHistory,
                                paidThroughMillis = preservedPaidThroughDate?.toEpochDay()?.times(Payable.MILLIS_PER_DAY),
                                duplicateSourceSignature = editingPayable.duplicateSourceSignature,
                            )
                            payableRepository.updatePayable(updatedPayable, categoryRepository)
                        } else {
                            payableRepository.insertPayable(
                                id = java.util.UUID.randomUUID().toString(),
                                title = trimmedTitle,
                                amount = trimmedAmount,
                                description = description.text.trim(),
                                isRecurring = isRecurring,
                                billingDate = billingDate,
                                endDate = if (isRecurring) endDate else null,
                                billingCycle = selectedCycle,
                                currency = selectedCurrency,
                                category = selectedCategory,
                                paymentMethod = paymentMethod,
                                website = trimmedWebsite,
                                notes = notes.text.trim(),
                                iconName = iconName,
                                customIconUri = customIconUri,
                                color = selectedColor,
                                iconColor = tempColor,
                                categoryRepository = categoryRepository,
                                savedMainCurrency = savedMainCurrency,
                                savedExchangeRate = savedExchangeRate,
                                savedConvertedPrice = savedConvertedPrice,
                                brandColors = brandColorsStr,
                            )
                        }
                    }

                    // Refresh stale exchange rates in background without delaying Save navigation
                    if ((selectedCurrency != mainCurrency) && (currencyExchangeRepository != null)) {
                        val amountValue = trimmedAmount.toDoubleOrNull() ?: 0.0
                        app.applicationScope.launch {
                            try {
                                if (currencyExchangeRepository.ensureRatesUpdated(mainCurrency)) {
                                    val refreshed = currencyExchangeRepository.getCachedConversion(
                                        amount = amountValue,
                                        fromCurrency = selectedCurrency,
                                        mainCurrency = mainCurrency,
                                    )
                                    if ((refreshed != null) &&
                                        ((refreshed.convertedPrice != savedConvertedPrice) || (savedMainCurrency != mainCurrency))
                                    ) {
                                        payableRepository.updatePayableConversion(
                                            id = persistedPayable.id,
                                            mainCurrency = mainCurrency,
                                            exchangeRate = refreshed.displayRate,
                                            convertedPrice = refreshed.convertedPrice,
                                        )
                                    }
                                }
                            } catch (e: Exception) {
                                android.util.Log.w("AddPayableScreen", "Background exchange rate refresh failed", e)
                            }
                        }
                    }

                    isSaving = false
                    onSave(persistedPayable) // Call the callback after successful save
                } catch (e: Exception) {
                    android.util.Log.e("AddPayableScreen", "Failed to save payable", e)
                    isSaving = false
                    snackbarHostState.showSnackbar(resources.getString(R.string.add_payable_error_save_failed))
                }
            }
        } else {
            // Draft mode (e.g. editing a scanned subscription before importing): return the edited Payable without writing to Room yet
            val brandColorsStr = if (brandColors.isNotEmpty()) {
                brandColors.joinToString(",") { color: Color ->
                    "#%02X%02X%02X".format(
                        (color.red * 255f).roundToInt().coerceIn(0, 255),
                        (color.green * 255f).roundToInt().coerceIn(0, 255),
                        (color.blue * 255f).roundToInt().coerceIn(0, 255),
                    )
                }
            } else null
            val draftPayable = Payable.create(
                id = editingPayable?.id ?: java.util.UUID.randomUUID().toString(),
                title = trimmedTitle,
                amount = trimmedAmount,
                description = description.text.trim(),
                isRecurring = isRecurring,
                billingDate = billingDate,
                endDate = effectiveEndDate,
                billingCycle = selectedCycle,
                currency = selectedCurrency,
                category = selectedCategory,
                paymentMethod = paymentMethod,
                website = trimmedWebsite,
                notes = notes.text.trim(),
                iconName = editingPayable?.iconName ?: "Payment",
                customIconUri = selectedIcon?.toString(),
                color = selectedColor,
                iconColor = tempColor,
                brandColors = brandColorsStr,
            )
            onSave(draftPayable)
        }
    }

    // Intercept system back on Main form when there are unsaved changes
    BackHandler(
        enabled = (screenState == AddPayableScreenState.Main) && hasUnsavedChanges && !showUnsavedChangesDialog,
    ) {
        showUnsavedChangesDialog = true
    }

    AnimatedContent(
        targetState = screenState,
        transitionSpec = AppTransitions.subScreenSharedAxisHorizontal(
            isForward = { initial, target ->
                when {
                    (initial == AddPayableScreenState.Main) && (target != AddPayableScreenState.Main) -> true
                    (initial != AddPayableScreenState.Main) && (target == AddPayableScreenState.Main) -> false
                    else -> true
                }
            },
        ),
        contentKey = { it },
        modifier = Modifier.fillMaxSize(),
    ) { state ->
        saveableStateHolder.SaveableStateProvider(state) {
            when (state) {
                AddPayableScreenState.Main -> MainAddPayableContent(
                    dims = dims,
                    scrollState = mainScrollState,
                    snackbarHostState = snackbarHostState,
                    onBack = ::handleBackRequest,
                    onSave = ::savePayableToDatabase,
                    canSave = canSave,
                    isSaving = isSaving,
                    isEditMode = editingPayable != null,
                    title = title,
                    onTitleChange = {
                        title = it
                        if (titleError != null) titleError = null
                    },
                    amount = amount,
                    onAmountChange = { newValue ->
                        val cleanText = CurrencyFormatter.sanitizeAmountInput(newValue.text, platformLocale)
                        val cursor = if (cleanText == newValue.text) {
                            newValue.selection.end.coerceIn(0, cleanText.length)
                        } else {
                            cleanText.length
                        }
                        amount = TextFieldValue(cleanText, selection = TextRange(cursor))
                        if (amountError != null) amountError = null
                    },
                    description = description,
                    onDescriptionChange = { description = it },
                    selectedCurrency = selectedCurrency,
                    currencyExpanded = currencyExpanded,
                    onCurrencyExpandedChange = { currencyExpanded = it },
                    onCurrencySelect = { code -> selectedCurrency = code },
                    currencies = currencies,
                    isRecurring = isRecurring,
                    onRecurringChange = { isRecurring = it },
                    billingDate = billingDate,
                    onShowBillingDatePicker = { showBillingDatePicker = true },
                    endDate = endDate,
                    onEndDateChange = { endDate = it },
                    onShowEndDatePicker = { showEndDatePicker = true },
                    paidThroughDate = preservedPaidThroughDate,
                    selectedCycle = selectedCycle,
                    cycleExpanded = cycleExpanded,
                    onCycleExpandedChange = { cycleExpanded = it },
                    onCycleSelect = { selectedCycle = it },
                    cycles = cycles,
                    selectedCategory = selectedCategory,
                    categoryExpanded = categoryExpanded,
                    onCategoryExpandedChange = { categoryExpanded = it },
                    onCategorySelect = { selectedCategory = it },
                    categoryOptions = categoryOptions,
                    paymentMethodOptions = paymentMethodOptions,
                    paymentMethod = paymentMethod,
                    paymentExpanded = paymentExpanded,
                    onPaymentExpandedChange = { paymentExpanded = it },
                    onPaymentSelect = { selected ->
                        // If user selects "Custom", open the custom payment method screen
                        if (selected == "Custom") {
                            editingPaymentMethod = null
                            screenState = AddPayableScreenState.CustomPaymentMethod
                        } else {
                            paymentMethod = selected
                        }
                    },
                    selectedIcon = selectedIcon,
                    previewIconVector = editingPayable?.icon ?: Icons.Filled.Payment,
                    selectedColor = selectedColor,
                    tempColor = tempColor,
                    screenState = screenState,
                    onColorSelect = { color ->
                        hasManuallyCustomizedColor = true
                        selectedColor = color
                        tempColor = color
                    },
                    onOpenCustomColor = { 
                        tempColor = selectedColor
                        screenState = AddPayableScreenState.CustomColor
                    },
                    onOpenCustomIcons = { screenState = AddPayableScreenState.CustomIcons },
                    onClearCustomIcon = {
                        hasManuallyCustomizedIcon = true
                        lastAutoAppliedIconUri = null
                        selectedIcon = null
                        brandColors = emptyList()
                    },
                    onOpenCustomPaymentMethod = {
                        editingPaymentMethod = null // Clear editing state for new payment method
                        screenState = AddPayableScreenState.CustomPaymentMethod
                    },
                    customPaymentMethods = customPaymentMethods,
                    onEditCustomPayment = { customMethod ->
                        // Set the payment method being edited and open the edit screen
                        editingPaymentMethod = customMethod
                        screenState = AddPayableScreenState.CustomPaymentMethod
                    },
                    website = website,
                    onWebsiteChange = {
                        website = it
                        if (websiteError != null) websiteError = null
                    },
                    notes = notes,
                    onNotesChange = { notes = it },
                    titleError = titleError,
                    amountError = amountError,
                    websiteError = websiteError,
                    brandColors = brandColors,
                    showPriceChangeOptions = showPriceChangeOptions,
                    priceChangeOptions = priceChangeOptions,
                    selectedPriceChangeMode = selectedPriceChangeOption?.mode ?: PriceChangeEffectiveMode.NextCycle,
                ) { mode ->
                    userSelectedPriceChangeMode = mode
                    if (mode == PriceChangeEffectiveMode.CustomDate) {
                        showEffectiveDatePicker = true
                    }
                }
                
                AddPayableScreenState.CustomIcons -> CustomIconsScreen(
                    onBack = { screenState = AddPayableScreenState.Main },
                    initialQuery = title.text,
                ) { uri, colors ->
                    hasManuallyCustomizedIcon = true
                    lastAutoAppliedIconUri = null
                    selectedIcon = uri
                    screenState = AddPayableScreenState.Main
                    coroutineScope.launch {
                        val optimized = BrandCardColorOptimizer.optimizeForIconFile(
                            iconPathOrUri = uri.toString(),
                            rawBrandColors = colors,
                        )
                        if (selectedIcon == uri) {
                            brandColors = optimized.paletteColors
                            if (!hasManuallyCustomizedColor || colors.isNotEmpty()) {
                                selectedColor = optimized.recommendedColor
                                tempColor = optimized.recommendedColor
                            }
                        }
                    }
                }
                
                AddPayableScreenState.CustomColor -> {
                    val previewAmountValue = CurrencyFormatter.parseAmount(amount.text, platformLocale) ?: 0.0
                    CustomColorScreen(
                        onBack = { 
                            selectedColor = tempColor
                            screenState = AddPayableScreenState.Main
                        },
                        onPick = { color ->
                            hasManuallyCustomizedColor = true
                            tempColor = color
                        },
                        brandColors = brandColors,
                        initialColor = tempColor,
                        previewTitle = title.text.ifBlank {
                            stringResource(if (editingPayable != null) R.string.add_payable_title_edit else R.string.add_payable_title_new)
                        },
                        previewAmount = CurrencyFormatter.formatCurrency(previewAmountValue, selectedCurrency, platformLocale),
                        previewSubtitle = description.text.ifBlank { stringResource(R.string.add_payable_no_description) },
                        previewBadge = formatBillingDateBadge(
                            context = context,
                            billingDate = billingDate,
                            cycle = selectedCycle,
                            isRecurring = isRecurring,
                            endDate = if (isRecurring) endDate else null,
                            paidThroughDate = preservedPaidThroughDate,
                        ),
                        previewIcon = selectedIcon,
                        previewIconVector = editingPayable?.icon ?: Icons.Filled.Payment,
                    )
                }

                AddPayableScreenState.CustomPaymentMethod -> CustomPaymentScreen(
                    customPaymentMethodRepository = customPaymentMethodRepository,
                    onSave = { (_, customMethodName) ->
                        // Add the custom payment method to the payment method value
                        paymentMethod = customMethodName
                        editingPaymentMethod = null
                        screenState = AddPayableScreenState.Main
                    },
                    onCancel = {
                        editingPaymentMethod = null
                        screenState = AddPayableScreenState.Main
                    },
                    onDelete = {
                        if (paymentMethod == editingPaymentMethod?.name) {
                            paymentMethod = "Not set"
                        }
                        editingPaymentMethod = null
                        screenState = AddPayableScreenState.Main
                    },
                    editingPaymentMethod = editingPaymentMethod,
                )
            }
        }
    }

    BackHandler(enabled = screenState != AddPayableScreenState.Main) {
        // Handle back navigation within the AddPayableScreen's own states
        when (screenState) {
            AddPayableScreenState.CustomColor -> {
                selectedColor = tempColor
                screenState = AddPayableScreenState.Main
            }
            AddPayableScreenState.CustomIcons -> screenState = AddPayableScreenState.Main
            AddPayableScreenState.CustomPaymentMethod -> {
                editingPaymentMethod = null
                screenState = AddPayableScreenState.Main
            }
            else -> {
                // Should not happen, but as a fallback, call the main onBack
                onBack()
            }
        }
    }

    // Material 3 DatePicker dialogs (bottom Cancel / Save buttons)
    if (showBillingDatePicker) {
        PayableDatePickerDialog(
            initialDateMillis = billingDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            onDismiss = { showBillingDatePicker = false },
        ) { millis ->
            millis?.let {
                val picked = LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY)
                billingDate = picked
                val currentEnd = endDate
                if ((currentEnd != null) && currentEnd.isBefore(picked)) {
                    endDate = null
                }
                customEffectiveDate = clampEffectiveDate(customEffectiveDate, picked, endDate)
            }
        }
    }

    if (showEndDatePicker) {
        val minEndEpochDay = billingDate.toEpochDay()
        PayableDatePickerDialog(
            initialDateMillis = (endDate ?: billingDate).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    (utcTimeMillis / Payable.MILLIS_PER_DAY) >= minEndEpochDay
            },
            onDismiss = { showEndDatePicker = false },
        ) { millis ->
            millis?.let {
                val picked = LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY)
                endDate = if (picked.isBefore(billingDate)) billingDate else picked
                customEffectiveDate = clampEffectiveDate(customEffectiveDate, billingDate, endDate)
            }
        }
    }

    if (showEffectiveDatePicker) {
        val minEffectiveDay = billingDate.toEpochDay()
        val maxEffectiveDay = endDate?.toEpochDay()
        PayableDatePickerDialog(
            initialDateMillis = clampEffectiveDate(customEffectiveDate, billingDate, endDate)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val day = utcTimeMillis / Payable.MILLIS_PER_DAY
                    return (day >= minEffectiveDay) && ((maxEffectiveDay == null) || (day <= maxEffectiveDay))
                }
            },
            onDismiss = { showEffectiveDatePicker = false },
        ) { millis ->
            millis?.let {
                val picked = LocalDate.ofEpochDay(it / Payable.MILLIS_PER_DAY)
                customEffectiveDate = clampEffectiveDate(picked, billingDate, endDate)
                userSelectedPriceChangeMode = PriceChangeEffectiveMode.CustomDate
            }
        }
    }

    if (showUnsavedChangesDialog) {
        AppAlertDialog(
            onDismissRequest = { showUnsavedChangesDialog = false },
            title = { Text(stringResource(R.string.add_payable_unsaved_title)) },
            text = {
                Text(
                    stringResource(
                        if (editingPayable != null) {
                            R.string.add_payable_unsaved_edit_message
                        } else {
                            R.string.add_payable_unsaved_new_message
                        },
                    ),
                )
            },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        showUnsavedChangesDialog = false
                        savePayableToDatabase()
                    },
                    enabled = !isSaving,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.add_payable_save))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = {
                        showUnsavedChangesDialog = false
                        onBack()
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.add_payable_discard))
                }
            },
        )
    }
}

@Composable
private fun PayableDatePickerDialog(
    initialDateMillis: Long?,
    selectableDates: SelectableDates = DatePickerDefaults.AllDates,
    onDismiss: () -> Unit,
    onConfirmDateMillis: (Long?) -> Unit,
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialDateMillis,
        selectableDates = selectableDates,
    )
    val useFrostedGlass = rememberFrostedSheetsAndDialogsEnabled()
    val datePickerColors = if (useFrostedGlass) {
        DatePickerDefaults.colors(containerColor = Color.Transparent)
    } else {
        DatePickerDefaults.colors()
    }
    AppDatePickerDialog(
        onDismissRequest = onDismiss,
        colors = datePickerColors,
        confirmButton = {
            AppTextButton(
                onClick = {
                    onConfirmDateMillis(datePickerState.selectedDateMillis)
                    onDismiss()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.add_payable_save))
            }
        },
        dismissButton = {
            AppTextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.add_payable_cancel))
            }
        },
    ) {
        DatePicker(state = datePickerState, colors = datePickerColors)
    }
}

@Composable
private fun MainAddPayableContent(
    dims: AppDimensions,
    scrollState: ScrollState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean,
    isSaving: Boolean = false,
    isEditMode: Boolean = false,
    title: TextFieldValue,
    onTitleChange: (TextFieldValue) -> Unit,
    amount: TextFieldValue,
    onAmountChange: (TextFieldValue) -> Unit,
    description: TextFieldValue,
    onDescriptionChange: (TextFieldValue) -> Unit,
    selectedCurrency: String,
    currencyExpanded: Boolean,
    onCurrencyExpandedChange: (Boolean) -> Unit,
    onCurrencySelect: (String) -> Unit,
    currencies: List<Currency>,
    isRecurring: Boolean,
    onRecurringChange: (Boolean) -> Unit,
    billingDate: LocalDate,
    onShowBillingDatePicker: () -> Unit,
    endDate: LocalDate?,
    onEndDateChange: (LocalDate?) -> Unit,
    onShowEndDatePicker: () -> Unit,
    paidThroughDate: LocalDate? = null,
    selectedCycle: String,
    cycleExpanded: Boolean,
    onCycleExpandedChange: (Boolean) -> Unit,
    onCycleSelect: (String) -> Unit,
    cycles: List<String>,
    selectedCategory: String,
    categoryExpanded: Boolean,
    onCategoryExpandedChange: (Boolean) -> Unit,
    onCategorySelect: (String) -> Unit,
    categoryOptions: List<String>,
    paymentMethodOptions: List<String>,
    paymentMethod: String,
    paymentExpanded: Boolean,
    onPaymentExpandedChange: (Boolean) -> Unit,
    onPaymentSelect: (String) -> Unit,
    selectedIcon: Uri?,
    previewIconVector: ImageVector = Icons.Filled.Payment,
    selectedColor: Color,
    tempColor: Color,
    screenState: AddPayableScreenState,
    onColorSelect: (Color) -> Unit,
    onOpenCustomColor: () -> Unit,
    onOpenCustomIcons: () -> Unit,
    onClearCustomIcon: () -> Unit = {},
    onOpenCustomPaymentMethod: () -> Unit,
    customPaymentMethods: List<CustomPaymentMethod> = emptyList(),
    onEditCustomPayment: ((CustomPaymentMethod) -> Unit)? = null,
    website: TextFieldValue,
    onWebsiteChange: (TextFieldValue) -> Unit,
    notes: TextFieldValue,
    onNotesChange: (TextFieldValue) -> Unit,
    titleError: String? = null,
    amountError: String? = null,
    websiteError: String? = null,
    brandColors: List<Color> = emptyList(),
    showPriceChangeOptions: Boolean = false,
    priceChangeOptions: List<PriceChangeEffectiveOption> = emptyList(),
    selectedPriceChangeMode: PriceChangeEffectiveMode = PriceChangeEffectiveMode.NextCycle,
    onSelectPriceChangeOption: (PriceChangeEffectiveMode) -> Unit = {},
) {
    val dateFormatter = DateTimeFormatter.ofPattern("MMMM dd, yyyy")
    val context = LocalContext.current
    val barTitle = stringResource(if (isEditMode) R.string.add_payable_title_edit else R.string.add_payable_title_new)
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = barTitle,
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
                actions = {
                    AppTextButton(
                        onClick = onSave,
                        enabled = canSave,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        if (isSaving) {
                            AppLoadingIndicator(
                                modifier = Modifier.size(dims.iconSizes.md),
                            )
                        } else {
                            Text(stringResource(R.string.add_payable_save))
                        }
                    }
                },
            )
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .imePadding()
                .verticalScroll(
                    state = scrollState,
                    flingBehavior = titleFlingBehavior,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            AdaptiveCenteredContainer(maxWidth = 680.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = dims.spacing.md),
                ) {
            AppHeroTitle(
                text = barTitle,
                titleTransitionState = titleTransitionState,
            )

            // Card preview matching the actual PayableCard on PayableScreen
            val platformLocale = LocalLocale.current.platformLocale
            val currencySymbol = CurrencyFormatter.currencySymbol(selectedCurrency, platformLocale)
            val previewAmount = CurrencyFormatter.parseAmount(amount.text, platformLocale) ?: 0.0
            PayableCard(
                title = title.text.ifBlank { barTitle },
                subtitle = description.text.ifBlank { stringResource(R.string.add_payable_no_description) },
                amountLabel = CurrencyFormatter.formatCurrency(previewAmount, selectedCurrency, platformLocale),
                badge = formatBillingDateBadge(
                    context = context,
                    billingDate = billingDate,
                    cycle = selectedCycle,
                    isRecurring = isRecurring,
                    endDate = if (isRecurring) endDate else null,
                    paidThroughDate = paidThroughDate,
                ),
                icon = previewIconVector,
                backgroundColor = if (screenState == AddPayableScreenState.CustomColor) tempColor else selectedColor,
                customIconUri = selectedIcon?.toString(),
            )

            Spacer(Modifier.height(dims.spacing.section))

            // Payable Information
            SectionHeader(stringResource(R.string.add_payable_section_info))
            OutlinedTextField(
                value = title,
                onValueChange = onTitleChange,
                modifier = Modifier
                    .fillMaxWidth(),
                label = { Text(stringResource(R.string.add_payable_label_title)) },
                leadingIcon = { Icon(Icons.Filled.TextFields, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                isError = titleError != null,
                supportingText = titleError?.let { { Text(it) } },
            )
            Spacer(Modifier.height(dims.spacing.md))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = onAmountChange,
                    modifier = Modifier.weight(2f),
                    label = { Text(stringResource(R.string.add_payable_label_amount)) },
                    leadingIcon = { Text(currencySymbol) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = amountError != null,
                    supportingText = amountError?.let { { Text(it) } },
                )
                CurrencyDropdownField(
                    selectedCurrency = selectedCurrency,
                    expanded = currencyExpanded,
                    onExpandedChange = onCurrencyExpandedChange,
                    currencies = currencies,
                    onSelect = onCurrencySelect,
                    modifier = Modifier.weight(1f),
                )
            }
            if (showPriceChangeOptions && priceChangeOptions.isNotEmpty()) {
                Spacer(Modifier.height(dims.spacing.md))
                SectionHeader(stringResource(R.string.add_payable_section_price_change))
                Column {
                    priceChangeOptions.forEachIndexed { index, (optionMode, optionTitle, optionSubtitle) ->
                        val isSelected = selectedPriceChangeMode == optionMode
                        AppSegmentedListItem(
                            selected = isSelected,
                            onClick = { onSelectPriceChangeOption(optionMode) },
                            isFirst = index == 0,
                            isLast = index == priceChangeOptions.lastIndex,
                            leadingContent = {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = null,
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = optionSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        ) {
                            Text(
                                text = optionTitle,
                                style = if (isSelected) {
                                    MaterialTheme.typography.bodyLargeEmphasized
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(dims.spacing.md))
            OutlinedTextField(
                value = description,
                onValueChange = onDescriptionChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.add_payable_label_plan_details)) },
                leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
            )

            Spacer(Modifier.height(dims.spacing.section))

            // Recurring toggle (M3 Expressive Connected ButtonGroup)
            val recurringLabel = stringResource(R.string.add_payable_recurring)
            val oneTimeLabel = stringResource(R.string.add_payable_one_time)
            AppConnectedButtonGroup(
                options = listOf(true, false),
                selectedOption = isRecurring,
                onOptionSelected = onRecurringChange,
                label = { recurring -> if (recurring) recurringLabel else oneTimeLabel },
                leadingIcon = { recurring, _ ->
                    Icon(
                        imageVector = if (recurring) Icons.Filled.Repeat else Icons.Filled.Event,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(FilledTonalToggleButtonDefaults.IconSize),
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            )

            Spacer(Modifier.height(dims.spacing.section))

            // Billing Information
            SectionHeader(stringResource(R.string.add_payable_section_billing))
            OutlinedTextField(
                value = billingDate.format(dateFormatter),
                onValueChange = {},
                readOnly = true,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.add_payable_label_billing_date)) },
                shape = MaterialTheme.shapes.large,
                trailingIcon = {
                    IconButton(
                        onClick = onShowBillingDatePicker,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Event, contentDescription = stringResource(R.string.add_payable_cd_select_date))
                    }
                },
            )
            if (isRecurring) {
                Spacer(Modifier.height(dims.spacing.md))
                OutlinedTextField(
                    value = endDate?.format(dateFormatter) ?: "",
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.add_payable_label_end_date)) },
                    shape = MaterialTheme.shapes.large,
                    trailingIcon = {
                        Row {
                            if (endDate != null) {
                                IconButton(
                                    onClick = { onEndDateChange(null) },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.add_payable_cd_clear))
                                }
                            }
                            IconButton(
                                onClick = onShowEndDatePicker,
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Filled.Event, contentDescription = stringResource(R.string.add_payable_cd_select_date))
                            }
                        }
                    },
                )
                Spacer(Modifier.height(dims.spacing.md))
                ExposedDropdownField(
                    label = stringResource(R.string.add_payable_label_billing_cycle),
                    value = LocalizedLabelMapper.billingCycleLabel(selectedCycle),
                    expanded = cycleExpanded,
                    onExpandedChange = onCycleExpandedChange,
                    options = cycles,
                    onSelect = onCycleSelect,
                    modifier = Modifier.fillMaxWidth(),
                    optionLabel = { LocalizedLabelMapper.billingCycleLabel(it) },
                )

                Spacer(Modifier.height(dims.spacing.section))
            } else {
                Spacer(Modifier.height(dims.spacing.section))
            }

            // Category & Payment
            SectionHeader(stringResource(R.string.add_payable_section_category_payment))
            ExposedDropdownField(
                label = stringResource(R.string.add_payable_label_category),
                value = LocalizedLabelMapper.categoryLabel(selectedCategory),
                expanded = categoryExpanded,
                onExpandedChange = onCategoryExpandedChange,
                options = categoryOptions,
                onSelect = onCategorySelect,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Filled.Category, contentDescription = null) },
                optionLabel = { LocalizedLabelMapper.categoryLabel(it) },
            )
            Spacer(Modifier.height(dims.spacing.md))
            val selectedCustomPayment = remember(paymentMethod, customPaymentMethods) {
                customPaymentMethods.find { (_, name) -> name == paymentMethod }
            }
            PaymentMethodSelectorCard(
                selectedPaymentMethod = paymentMethod,
                selectedCustomMethod = selectedCustomPayment,
                onClick = { onPaymentExpandedChange(true) },
                onEditCustomMethod = selectedCustomPayment?.let { method ->
                    { onEditCustomPayment?.invoke(method) }
                },
            )

            if (paymentExpanded) {
                PaymentMethodPickerBottomSheet(
                    selectedPaymentMethod = paymentMethod,
                    customPaymentMethods = customPaymentMethods,
                    onSelectMethod = { selected ->
                        onPaymentSelect(selected)
                        onPaymentExpandedChange(false)
                    },
                    onAddCustomMethod = {
                        onPaymentExpandedChange(false)
                        onOpenCustomPaymentMethod()
                    },
                    onEditCustomMethod = { customMethod ->
                        onPaymentExpandedChange(false)
                        onEditCustomPayment?.invoke(customMethod)
                    },
                ) { onPaymentExpandedChange(false) }
            }

            Spacer(Modifier.height(dims.spacing.section))

            // Customization (stacked cards style like Dashboard)
            SectionHeader(stringResource(R.string.add_payable_section_customization))
            CustomizationOptionCard(
                title = stringResource(R.string.add_payable_color_title),
                subtitle = stringResource(R.string.add_payable_color_subtitle),
                icon = Icons.Filled.Palette,
                onClick = onOpenCustomColor,
                isFirst = true,
                isLast = false,
                iconContainerColor = selectedColor,
                iconTint = contrastColorsFor(selectedColor).iconTint,
                additionalContent = {
                    // Use brand colors if available, otherwise use default colors
                    val defaultColors = DefaultColorPickerPresets.take(5)
                    ColorSwatchesRow(
                        options = if (brandColors.isNotEmpty()) brandColors.take(5) else defaultColors,
                        selected = selectedColor,
                        onSelect = onColorSelect,
                        onOpenCustom = onOpenCustomColor,
                    )
                },
            )
            CustomizationOptionCard(
                title = stringResource(R.string.add_payable_icon_title),
                subtitle = stringResource(R.string.add_payable_icon_subtitle),
                icon = Icons.Filled.GridView,
                onClick = onOpenCustomIcons,
                isFirst = false,
                isLast = true,
                selectedIconUri = selectedIcon,
                onClearCustomIcon = if (selectedIcon != null) onClearCustomIcon else null,
                iconTint = selectedColor,
            )

            Spacer(Modifier.height(dims.spacing.section))

            // Additional Details
            SectionHeader(stringResource(R.string.add_payable_section_additional))
            OutlinedTextField(
                value = website,
                onValueChange = onWebsiteChange,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.add_payable_placeholder_website)) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                isError = websiteError != null,
                supportingText = { websiteError?.let { Text(it) } },
            )
            Spacer(Modifier.height(dims.spacing.md))
            OutlinedTextField(
                value = notes,
                onValueChange = onNotesChange,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp),
                label = { Text(stringResource(R.string.add_payable_label_notes)) },
            )

            Spacer(Modifier.height(appBarScreenBottomPadding()))
                }
            }
        }
    }
}

@Composable
private fun CustomizationOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    iconTint: Color? = null,
    iconContainerColor: Color? = null,
    additionalContent: (@Composable () -> Unit)? = null,
    selectedIconUri: Uri? = null,
    onClearCustomIcon: (() -> Unit)? = null,
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }

    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        interactionSource = interactionSource,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectedIconUri != null) {
                    var imageModel by remember(selectedIconUri) { mutableStateOf<Any?>(selectedIconUri) }
                    AsyncImage(
                        model = imageModel,
                        contentDescription = stringResource(R.string.add_payable_cd_selected_icon),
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
                            .size(iconSizes.badgeContainer)
                            .clip(RoundedCornerShape(radii.badge)),
                    )
                } else {
                    AppIconBadge(
                        backgroundColor = iconContainerColor ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.41f),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(iconSizes.sm),
                            tint = iconTint ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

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

                onClearCustomIcon?.let { clearIcon ->
                    IconButton(
                        onClick = clearIcon,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.add_payable_cd_clear_custom_icon),
                        )
                    }
                }
            }
            
            // Additional content below the main row
            additionalContent?.let { content ->
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    AppSectionHeader(text = text)
}

@Composable
private fun ExposedDropdownField(
    label: String,
    value: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    options: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    optionLabel: @Composable (String) -> String = { it },
) {
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange, modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            leadingIcon = leadingIcon,
        )
        AppExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = { onSelect(option); onExpandedChange(false) },
                )
            }
        }
    }
}

internal fun paymentMethodIconFor(iconNameOrMethod: String): ImageVector = when (iconNameOrMethod) {
    "CreditCard", "Credit Card" -> Icons.Filled.CreditCard
    "Debit Card" -> Icons.Filled.Payment
    "AccountBalance", "Bank Transfer" -> Icons.Filled.AccountBalance
    "PayPal" -> Icons.Filled.AccountBalanceWallet
    "Money" -> Icons.Filled.Money
    "Savings" -> Icons.Filled.Savings
    "Home" -> Icons.Filled.Home
    "Business" -> Icons.Filled.Business
    "LocalAtm" -> Icons.Filled.LocalAtm
    "Not set" -> Icons.Filled.CreditCardOff
    else -> Icons.Filled.CreditCard
}

@Composable
private fun PaymentMethodSelectorCard(
    selectedPaymentMethod: String,
    selectedCustomMethod: CustomPaymentMethod?,
    onClick: () -> Unit,
    onEditCustomMethod: (() -> Unit)? = null,
) {
    val (spacing) = LocalAppDimensions.current
    val isDarkTheme = LocalIsDarkTheme.current
    val interaction = remember { MutableInteractionSource() }
    val isNotSet = selectedPaymentMethod == "Not set"
    val iconVector = selectedCustomMethod?.let { (_, _, _, iconName) -> paymentMethodIconFor(iconName) }
        ?: paymentMethodIconFor(selectedPaymentMethod)
    val customAccent = selectedCustomMethod?.let { storedColorToComposeColor(it.colorValue) }
    val badgeBg = customAccent ?: if (isNotSet) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val badgeTint = customAccent?.let { contrastColorsFor(it).iconTint } ?: if (isNotSet) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val cardContainerColor = if (customAccent != null) {
        lerp(
            LocalDashboardTheme.current.cardContainerColor,
            customAccent,
            if (isDarkTheme) 0.16f else 0.10f,
        )
    } else {
        LocalDashboardTheme.current.cardContainerColor
    }
    val primaryTitle = selectedCustomMethod?.name ?: LocalizedLabelMapper.paymentMethodLabel(selectedPaymentMethod)
    val subtitleText = when {
        (selectedCustomMethod != null) && selectedCustomMethod.lastFourDigits.isNotBlank() ->
            "•••• ${selectedCustomMethod.lastFourDigits}"
        isNotSet -> stringResource(R.string.add_payable_payment_tap_to_choose)
        else -> stringResource(R.string.add_payable_label_payment_method)
    }

    AppGroupedCard(
        onClick = onClick,
        isFirst = true,
        isLast = true,
        containerColor = cardContainerColor,
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            AppIconBadge(
                backgroundColor = badgeBg,
                size = 44.dp,
            ) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = badgeTint,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.add_payable_label_payment_method),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = primaryTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if ((selectedCustomMethod != null) && (onEditCustomMethod != null)) {
                IconButton(
                    onClick = onEditCustomMethod,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.add_payable_cd_edit_payment, selectedCustomMethod.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentMethodPickerBottomSheet(
    selectedPaymentMethod: String,
    customPaymentMethods: List<CustomPaymentMethod>,
    onSelectMethod: (String) -> Unit,
    onAddCustomMethod: () -> Unit,
    onEditCustomMethod: (CustomPaymentMethod) -> Unit,
    onDismiss: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    val standardMethods = remember(selectedPaymentMethod, customPaymentMethods) {
        buildList {
            add("Not set")
            add("Credit Card")
            add("Debit Card")
            add("Bank Transfer")
            add("PayPal")
            val hasCustomMatch = customPaymentMethods.any { (_, name) -> name == selectedPaymentMethod }
            if (selectedPaymentMethod.isNotBlank() &&
                (selectedPaymentMethod != "Custom") &&
                !hasCustomMatch &&
                (selectedPaymentMethod !in this)
            ) {
                add(selectedPaymentMethod)
            }
        }
    }

    AppModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.lg)
                .padding(bottom = spacing.xl),
        ) {
            // Header row with "+ Add Card" action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.add_payable_label_payment_method),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FilledTonalButton(
                    onClick = onAddCustomMethod,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.add_payable_payment_add_card),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            Spacer(Modifier.height(spacing.lg))

            // Section 1: Saved Custom Cards & Accounts
            Text(
                text = stringResource(R.string.add_payable_payment_section_saved),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.sm),
            )

            if (customPaymentMethods.isEmpty()) {
                val emptyInteraction = remember { MutableInteractionSource() }
                AppGroupedCard(
                    onClick = onAddCustomMethod,
                    isFirst = true,
                    isLast = true,
                    interactionSource = emptyInteraction,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.card),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        AppIconBadge(
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            size = 42.dp,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddCard,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.add_payable_payment_empty_cards_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.add_payable_payment_empty_cards_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                val isDarkTheme = LocalIsDarkTheme.current
                customPaymentMethods.forEachIndexed { index, method ->
                    val isSelected = selectedPaymentMethod == method.name
                    val methodColor = storedColorToComposeColor(method.colorValue)
                    val methodContrast = contrastColorsFor(methodColor)
                    val interaction = remember { MutableInteractionSource() }
                    AppGroupedCard(
                        onClick = { onSelectMethod(method.name) },
                        isFirst = index == 0,
                        isLast = index == customPaymentMethods.lastIndex,
                        containerColor = if (isSelected) {
                            lerp(
                                LocalDashboardTheme.current.cardContainerColor,
                                methodColor,
                                if (isDarkTheme) 0.22f else 0.14f,
                            )
                        } else {
                            LocalDashboardTheme.current.cardContainerColor
                        },
                        interactionSource = interaction,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.card, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        ) {
                            AppIconBadge(
                                backgroundColor = methodColor,
                                size = 40.dp,
                            ) {
                                Icon(
                                    imageVector = paymentMethodIconFor(method.iconName),
                                    contentDescription = null,
                                    tint = methodContrast.iconTint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = method.name,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (method.lastFourDigits.isNotBlank()) {
                                    Text(
                                        text = "•••• ${method.lastFourDigits}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = { onEditCustomMethod(method) },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = stringResource(R.string.add_payable_cd_edit_payment, method.name),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(spacing.lg))

            // Section 2: Standard Payment Methods
            Text(
                text = stringResource(R.string.add_payable_payment_section_standard),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.sm),
            )

            standardMethods.forEachIndexed { index, methodName ->
                val isSelected = selectedPaymentMethod == methodName
                val interaction = remember { MutableInteractionSource() }
                AppGroupedCard(
                    onClick = { onSelectMethod(methodName) },
                    isFirst = index == 0,
                    isLast = index == standardMethods.lastIndex,
                    containerColor = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        LocalDashboardTheme.current.cardContainerColor
                    },
                    interactionSource = interaction,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.card, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        AppIconBadge(
                            backgroundColor = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            size = 38.dp,
                        ) {
                            Icon(
                                imageVector = paymentMethodIconFor(methodName),
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Text(
                            text = LocalizedLabelMapper.paymentMethodLabel(methodName),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencyDropdownField(
    selectedCurrency: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    currencies: List<Currency>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange, modifier = modifier) {
        OutlinedTextField(
            value = selectedCurrency,
            onValueChange = {},
            readOnly = true,
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            label = { Text(stringResource(R.string.add_payable_label_currency)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
        )
        AppExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier
                .heightIn(max = 320.dp) // Make dropdown larger
                .widthIn(min = 180.dp), // Make dropdown wider
        ) {
            currencies.forEach { (code) ->
                DropdownMenuItem(
                    text = { Text(code) },
                    onClick = {
                        onSelect(code)
                        onExpandedChange(false)
                    },
                )
            }
        }
    }
}

@Composable
private fun ColorSwatchesRow(
    options: List<Color>,
    selected: Color,
    onSelect: (Color) -> Unit,
    onOpenCustom: (() -> Unit)? = null,
) {
    val (_, radii, _, cardDimensions) = LocalAppDimensions.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        options.forEach { option ->
            val border = if (option == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            val interactionSource = remember { MutableInteractionSource() }
            
            Surface(
                onClick = { onSelect(option) },
                modifier = Modifier.size(cardDimensions.swatchSize),
                shape = RoundedCornerShape(radii.swatch),
                color = option,
                border = BorderStroke(width = 2.dp, color = border),
                interactionSource = interactionSource,
            ) {
                // Empty content - just the colored surface
            }
        }
        if (onOpenCustom != null) {
            // Custom color button
            val interactionSource = remember { MutableInteractionSource() }
            Surface(
                onClick = onOpenCustom,
                modifier = Modifier.size(cardDimensions.swatchSize),
                shape = RoundedCornerShape(radii.swatch),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                border = BorderStroke(width = 2.dp, color = MaterialTheme.colorScheme.primary),
                interactionSource = interactionSource,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Text("+", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

internal fun buildCategoryDropdownOptions(
    categories: List<CategoryData>,
    currentCategory: String? = null,
): List<String> = buildList {
    add("Not set")
    categories.forEach { category ->
        val name = category.name
        if (name.isNotBlank() && (name !in this)) {
            add(name)
        }
    }
    if (!currentCategory.isNullOrBlank() && (currentCategory !in this)) {
        add(currentCategory)
    }
}

internal fun buildPaymentMethodDropdownOptions(
    customPaymentMethods: List<CustomPaymentMethod>,
    currentPaymentMethod: String? = null,
): List<String> = buildList {
    add("Not set")
    add("Credit Card")
    add("Debit Card")
    add("Bank Transfer")
    add("PayPal")
    add("Custom")
    customPaymentMethods.forEach { (_, name, lastFourDigits) ->
        val displayText = if (lastFourDigits.isNotBlank()) {
            "$name •••• $lastFourDigits"
        } else {
            name
        }
        if (displayText !in this) {
            add(displayText)
        }
    }
    val hasCustomMatch = !currentPaymentMethod.isNullOrBlank() &&
        customPaymentMethods.any { (_, name) -> name == currentPaymentMethod }
    if (!currentPaymentMethod.isNullOrBlank() &&
        (currentPaymentMethod != "Custom") &&
        !hasCustomMatch &&
        (currentPaymentMethod !in this)
    ) {
        add(currentPaymentMethod)
    }
}

private fun clampEffectiveDate(
    candidate: LocalDate,
    billingDate: LocalDate,
    endDate: LocalDate?,
): LocalDate {
    var clamped = if (candidate.isBefore(billingDate)) billingDate else candidate
    if ((endDate != null) && clamped.isAfter(endDate)) {
        clamped = endDate
    }
    return clamped
}

// Helper function to format header card due badge identically to PayableScreen
private fun formatBillingDateBadge(
    context: Context,
    billingDate: LocalDate,
    cycle: String = "Monthly",
    isRecurring: Boolean = true,
    endDate: LocalDate? = null,
    paidThroughDate: LocalDate? = null,
): String {
    val nextDueDate = Payable.resolveDisplayDueDate(
        billingDate = billingDate,
        cycle = cycle,
        isRecurring = isRecurring,
        endDate = endDate,
        paidThroughDate = paidThroughDate,
    )
    val formatted = Payable.formatDueDate(nextDueDate)
    return if (formatted == "Overdue") {
        context.getString(R.string.add_payable_badge_overdue)
    } else {
        context.getString(R.string.add_payable_badge_due, formatted.replaceFirstChar { it.lowercase() })
    }
}

@Preview(showBackground = true, heightDp = 1720)
@Composable
private fun AddPayableScreenPreview() {
    AppTheme {
        AddPayableScreen()
    }
}
