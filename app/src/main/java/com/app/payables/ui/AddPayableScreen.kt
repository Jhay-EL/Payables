@file:Suppress("AssignedValueIsNeverRead", "unused")

package com.app.payables.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.net.Uri
import androidx.core.net.toUri
import com.app.payables.data.CurrencyList
import com.app.payables.data.Currency
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.data.Payable
import com.app.payables.theme.*
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import com.app.payables.util.SettingsManager
import com.app.payables.util.InputValidator
import androidx.core.graphics.toColorInt
import kotlin.math.roundToInt
// Screen state for transitions
private enum class AddPayableScreenState {
    Main, CustomIcons, CustomColor, CustomPaymentMethod
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPayableScreen(
    onBack: () -> Unit = {},
    onSave: (Payable?) -> Unit = {},
    payableRepository: com.app.payables.data.PayableRepository? = null,
    categoryRepository: com.app.payables.data.CategoryRepository? = null,
    customPaymentMethodRepository: CustomPaymentMethodRepository? = null,
    editingPayable: PayableItemData? = null // Optional payable for editing
) {
    val dims = LocalAppDimensions.current

    val isDarkTheme = LocalIsDarkTheme.current
    val defaultHeaderColor = defaultPayableHeaderColor(isDarkTheme)

    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    val editKey = editingPayable?.id
    val titleState = rememberCollapsingTitleState(key = editKey)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val mainScrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Form state
    val dateFormatter = DateTimeFormatter.ofPattern("MMMM dd, yyyy")
    
    // Pre-populate form fields if editing an existing payable
    var title by remember(editKey) { mutableStateOf(TextFieldValue(editingPayable?.name ?: "")) }
    var amount by remember(editKey) { mutableStateOf(TextFieldValue(editingPayable?.price ?: "")) }
    var description by remember(editKey) {
        mutableStateOf(TextFieldValue(editingPayable?.let { it.rawDescription ?: it.planType } ?: ""))
    }
    var isRecurring by remember(editKey) { mutableStateOf(editingPayable?.isRecurring ?: true) }
    var billingDate by remember(editKey) { 
        mutableStateOf(
            editingPayable?.let { payable ->
                // Parse the billing start date from the existing payable
                try {
                    if (payable.billingStartDate.isNotBlank()) {
                        LocalDate.parse(payable.billingStartDate, dateFormatter)
                    } else {
                        LocalDate.now()
                    }
                } catch (_: Exception) {
                    LocalDate.now()
                }
            } ?: LocalDate.now()
        ) 
    }
    var endDate by remember(editKey) { 
        mutableStateOf(
            editingPayable?.endDate?.let {
                try {
                    LocalDate.parse(it, dateFormatter)
                } catch (_: Exception) {
                    null
                }
            }
        ) 
    }
    var showBillingDatePicker by remember(editKey) { mutableStateOf(false) }
    var showEndDatePicker by remember(editKey) { mutableStateOf(false) }
    val cycles = listOf("Monthly", "Weekly", "Quarterly", "Yearly")
    var cycleExpanded by remember(editKey) { mutableStateOf(false) }
    var selectedCycle by remember(editKey) { mutableStateOf(editingPayable?.billingCycle ?: cycles.first()) }
    val currencies = CurrencyList.all
    var currencyExpanded by remember(editKey) { mutableStateOf(false) }
    var selectedCurrency by remember(editKey) { mutableStateOf(editingPayable?.currency ?: settingsManager.getDefaultCurrency()) }
    var selectedCategory by remember(editKey) { mutableStateOf(editingPayable?.category ?: "Not set") }
    var categoryExpanded by remember(editKey) { mutableStateOf(false) }
    var paymentMethod by remember(editKey) { mutableStateOf(editingPayable?.paymentMethod ?: "Not set") }
    var paymentExpanded by remember(editKey) { mutableStateOf(false) }
    var website by remember(editKey) { mutableStateOf(TextFieldValue(editingPayable?.website ?: "")) }
    var notes by remember(editKey) { mutableStateOf(TextFieldValue(editingPayable?.notes ?: "")) }
    var selectedIcon by remember(editKey) { mutableStateOf(editingPayable?.customIconUri?.toUri()) }
    var selectedColor by remember(editKey) { mutableStateOf(editingPayable?.backgroundColor ?: defaultHeaderColor) }
    var tempColor by remember(editKey) { mutableStateOf(editingPayable?.backgroundColor ?: defaultHeaderColor) }
    var screenState by remember(editKey) { mutableStateOf(AddPayableScreenState.Main) }
    var editingPaymentMethod by remember(editKey) { mutableStateOf<CustomPaymentMethod?>(null) }
    var brandColors: List<Color> by remember(editKey) { 
        mutableStateOf(
            editingPayable?.brandColors?.split(",")?.mapNotNull { hex ->
                try {
                    Color(hex.trim().toColorInt())
                } catch (e: Exception) {
                    null
                }
            } ?: emptyList()
        )
    }

    var isSaving by remember(editKey) { mutableStateOf(false) }
    val canSave = title.text.isNotBlank() && !isSaving
    val saveableStateHolder = rememberSaveableStateHolder()
    val coroutineScope = rememberCoroutineScope()
    
    // Load categories from database
    val categories by categoryRepository?.getAllCategories()?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) }

    // Load custom payment methods from database
    val customPaymentMethods by customPaymentMethodRepository?.getAllCustomPaymentMethods()?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) }
    
    // Create category options list with "Not set" as first option
    val categoryOptions = remember(categories) {
        listOf("Not set") + categories.map { it.name }
    }

    // Create payment method options list with custom payment methods
    val paymentMethodOptions = remember(customPaymentMethods) {
        val customMethods = customPaymentMethods.map { method ->
            if (method.lastFourDigits.isNotBlank()) {
                "${method.name} •••• ${method.lastFourDigits}"
            } else {
                method.name
            }
        }
        listOf("Not set", "Credit Card", "Debit Card", "Bank Transfer", "PayPal", "Custom") + customMethods
    }
    
    // Validation State
    var titleError by remember(editKey) { mutableStateOf<String?>(null) }
    var amountError by remember(editKey) { mutableStateOf<String?>(null) }
    var websiteError by remember(editKey) { mutableStateOf<String?>(null) }

    // Save payable to database (handles both insert and update)
    fun savePayableToDatabase() {
        if (isSaving) return

        // Reset errors
        titleError = null
        amountError = null
        websiteError = null

        val trimmedTitle = title.text.trim()
        val trimmedAmount = amount.text.trim()
        val trimmedWebsite = website.text.trim()

        // Validate Input
        val titleResult = InputValidator.validateTitle(trimmedTitle)
        val amountResult = InputValidator.validateAmount(trimmedAmount)
        val websiteResult = InputValidator.validateUrl(trimmedWebsite)

        if (!titleResult.successful) {
            titleError = titleResult.errorMessage
        }
        if (!amountResult.successful) {
            amountError = amountResult.errorMessage
        }
        if (!websiteResult.successful) {
            websiteError = websiteResult.errorMessage
        }

        if (!titleResult.successful || !amountResult.successful || !websiteResult.successful) {
            val scrollTarget = if (titleResult.successful && amountResult.successful) {
                mainScrollState.maxValue
            } else {
                0
            }
            val firstError = titleError ?: amountError ?: websiteError ?: "Please check the highlighted fields"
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
                    if (selectedCurrency != mainCurrency && currencyExchangeRepository != null) {
                        try {
                            val amountValue = trimmedAmount.toDoubleOrNull() ?: 0.0
                            val cachedConversion = currencyExchangeRepository.getCachedConversion(
                                amount = amountValue,
                                fromCurrency = selectedCurrency,
                                mainCurrency = mainCurrency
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
                                (color.blue * 255f).roundToInt().coerceIn(0, 255)
                            )
                        }
                    } else null

                    val persistedPayable = withContext(NonCancellable) {
                        if (editingPayable != null) {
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
                                brandColors = brandColorsStr
                            )
                            payableRepository.updatePayable(updatedPayable)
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
                                brandColors = brandColorsStr
                            )
                        }
                    }

                    // Refresh stale exchange rates in background without delaying Save navigation
                    if (selectedCurrency != mainCurrency && currencyExchangeRepository != null) {
                        val amountValue = trimmedAmount.toDoubleOrNull() ?: 0.0
                        app.applicationScope.launch {
                            try {
                                if (currencyExchangeRepository.ensureRatesUpdated(mainCurrency)) {
                                    val refreshed = currencyExchangeRepository.getCachedConversion(
                                        amount = amountValue,
                                        fromCurrency = selectedCurrency,
                                        mainCurrency = mainCurrency
                                    )
                                    if (refreshed != null &&
                                        (refreshed.convertedPrice != savedConvertedPrice || savedMainCurrency != mainCurrency)
                                    ) {
                                        payableRepository.updatePayableConversion(
                                            id = persistedPayable.id,
                                            mainCurrency = mainCurrency,
                                            exchangeRate = refreshed.displayRate,
                                            convertedPrice = refreshed.convertedPrice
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
                    snackbarHostState.showSnackbar("Failed to save payable. Please try again.")
                }
            }
        } else {
            // If no repository, just call the callback (for preview/testing)
            onSave(null)
        }
    }

    // BackHandler removed - DashboardScreen now handles all back navigation
    // Internal screen state changes are handled by onBack callbacks

    AnimatedContent(
        targetState = screenState,
        transitionSpec = AppTransitions.subScreenSharedAxisHorizontal(
            isForward = { initial, target ->
                when {
                    initial == AddPayableScreenState.Main && target != AddPayableScreenState.Main -> true
                    initial != AddPayableScreenState.Main && target == AddPayableScreenState.Main -> false
                    else -> true
                }
            },
        ),
        contentKey = { it },
        modifier = Modifier.fillMaxSize()
    ) { state ->
        saveableStateHolder.SaveableStateProvider(state) {
            when (state) {
                AddPayableScreenState.Main -> MainAddPayableContent(
                    dims = dims,
                    topBarAlpha = titleState.topBarAlpha,
                    scrollBehavior = scrollBehavior,
                    scrollState = mainScrollState,
                    snackbarHostState = snackbarHostState,
                    onBack = onBack,
                    onSave = ::savePayableToDatabase,
                    canSave = canSave,
                    isSaving = isSaving,
                    isEditMode = editingPayable != null,
                    onTitleYUpdate = titleState.onWindowYChanged,
                    title = title,
                    onTitleChange = {
                        title = it
                        if (titleError != null) titleError = null
                    },
                    amount = amount,
                    onAmountChange = { newValue ->
                        val normalized = newValue.text.replace(',', '.')
                        val filtered = normalized.filter { it.isDigit() || it == '.' }
                        val parts = filtered.split('.')
                        val cleanText = if (parts.size > 2) {
                            parts[0] + "." + parts.drop(1).joinToString("")
                        } else {
                            filtered
                        }
                        val cursor = if (cleanText == normalized) {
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
                    selectedColor = selectedColor,
                    tempColor = tempColor,
                    screenState = screenState,
                    onColorSelect = { color ->
                        selectedColor = color
                        tempColor = color
                    },
                    onOpenCustomColor = { 
                        tempColor = selectedColor
                        screenState = AddPayableScreenState.CustomColor
                    },
                    onOpenCustomIcons = { screenState = AddPayableScreenState.CustomIcons },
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
                    brandColors = brandColors
                )
                
                AddPayableScreenState.CustomIcons -> CustomIconsScreen(
                    onBack = { screenState = AddPayableScreenState.Main },
                    onPick = { uri, colors ->
                        selectedIcon = uri
                        if (colors.isNotEmpty()) {
                            brandColors = colors
                            // Auto-select first color as selected color
                            selectedColor = colors.first()
                            tempColor = colors.first()
                        }
                        screenState = AddPayableScreenState.Main
                    }
                )
                
                AddPayableScreenState.CustomColor -> {
                    val selectedCurrencyData = currencies.find { it.code == selectedCurrency }
                    val currencySymbol = selectedCurrencyData?.symbol ?: selectedCurrency
                    CustomColorScreen(
                        onBack = { 
                            selectedColor = tempColor
                            screenState = AddPayableScreenState.Main
                        },
                        onPick = { color ->
                            tempColor = color
                        },
                        brandColors = brandColors,
                        initialColor = tempColor,
                        previewTitle = title.text.ifBlank { if (editingPayable != null) "Edit Payable" else "New Payable" },
                        previewAmount = "$currencySymbol ${amount.text.ifEmpty { "0.00" }}",
                        previewSubtitle = description.text.ifBlank { "No description" },
                        previewBadge = formatBillingDateBadge(
                            billingDate = billingDate,
                            cycle = selectedCycle,
                            isRecurring = isRecurring,
                            endDate = if (isRecurring) endDate else null
                        ),
                        previewIcon = selectedIcon
                    )
                }

                AddPayableScreenState.CustomPaymentMethod -> CustomPaymentScreen(
                    customPaymentMethodRepository = customPaymentMethodRepository,
                    onSave = { customPaymentMethod ->
                        // Add the custom payment method to the payment method value
                        paymentMethod = customPaymentMethod.name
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
                    editingPaymentMethod = editingPaymentMethod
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
            AddPayableScreenState.CustomPaymentMethod -> screenState = AddPayableScreenState.Main
            else -> {
                // Should not happen, but as a fallback, call the main onBack
                onBack()
            }
        }
    }

    // Date picker dialogs
    if (showBillingDatePicker) {
        Dialog(
            onDismissRequest = { showBillingDatePicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = billingDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            )
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Select Billing Date") },
                        navigationIcon = {
                            IconButton(
                                onClick = { showBillingDatePicker = false },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close")
                            }
                        },
                        actions = {
                            TextButton(
                                onClick = {
                                    datePickerState.selectedDateMillis?.let { millis ->
                                        billingDate = LocalDate.ofEpochDay(millis / com.app.payables.data.Payable.MILLIS_PER_DAY)
                                    }
                                    showBillingDatePicker = false
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("Save")
                            }
                        }
                    )
                }
            ) { paddingValues ->
                DatePicker(
                    state = datePickerState,
                    modifier = Modifier.padding(paddingValues)
                )
            }
        }
    }

    if (showEndDatePicker) {
        Dialog(
            onDismissRequest = { showEndDatePicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val datePickerState = rememberDatePickerState(
                initialSelectedDateMillis = endDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
            )
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Select End Date") },
                        navigationIcon = {
                            IconButton(
                                onClick = { showEndDatePicker = false },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close")
                            }
                        },
                        actions = {
                            TextButton(
                                onClick = {
                                    datePickerState.selectedDateMillis?.let { millis ->
                                        endDate = LocalDate.ofEpochDay(millis / com.app.payables.data.Payable.MILLIS_PER_DAY)
                                    }
                                    showEndDatePicker = false
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("Save")
                            }
                        }
                    )
                }
            ) { paddingValues ->
                DatePicker(
                    state = datePickerState,
                    modifier = Modifier.padding(paddingValues)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainAddPayableContent(
    dims: AppDimensions,
    topBarAlpha: Float,
    scrollBehavior: TopAppBarScrollBehavior,
    scrollState: ScrollState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean,
    isSaving: Boolean = false,
    isEditMode: Boolean = false,
    onTitleYUpdate: (Int) -> Unit,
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
    selectedColor: Color,
    tempColor: Color,
    screenState: AddPayableScreenState,
    onColorSelect: (Color) -> Unit,
    onOpenCustomColor: () -> Unit,
    onOpenCustomIcons: () -> Unit,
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
    brandColors: List<Color> = emptyList()
) {
    val dateFormatter = DateTimeFormatter.ofPattern("MMMM dd, yyyy")
    
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AppCollapsingTopBar(
                title = if (isEditMode) "Edit Payable" else "New Payable",
                topBarAlpha = topBarAlpha,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                actions = {
                    TextButton(
                        onClick = onSave,
                        enabled = canSave,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        if (isSaving) {
                            AppLoadingIndicator(
                                modifier = Modifier.size(dims.iconSizes.md),
                            )
                        } else {
                            Text("Save")
                        }
                    }
                },
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = dims.spacing.md)
                .verticalScroll(scrollState)
        ) {
            // Y reporter for header fade
            Box(Modifier.windowYReporter { y -> onTitleYUpdate(y) })

            // Header card similar to screenshot
            val selectedCurrencyData = currencies.find { it.code == selectedCurrency }
            val currencySymbol = selectedCurrencyData?.symbol ?: selectedCurrency
            HeaderCard(
                title = title.text.ifBlank { if (isEditMode) "Edit Payable" else "New Payable" },
                amountLabel = "$currencySymbol ${amount.text.ifEmpty { "0.00" }}",
                subtitle = description.text.ifBlank { "No description" },
                badge = formatBillingDateBadge(
                    billingDate = billingDate,
                    cycle = selectedCycle,
                    isRecurring = isRecurring,
                    endDate = if (isRecurring) endDate else null
                ),
                customIcon = selectedIcon,
                backgroundColor = if (screenState == AddPayableScreenState.CustomColor) tempColor else selectedColor
            )

            Spacer(Modifier.height(dims.spacing.section))

            // Payable Information
            SectionHeader("Payable Information")
            OutlinedTextField(
                value = title,
                onValueChange = onTitleChange,
                modifier = Modifier
                    .fillMaxWidth(),
                label = { Text("Title") },
                leadingIcon = { Icon(Icons.Filled.TextFields, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                isError = titleError != null,
                supportingText = titleError?.let { { Text(it) } }
            )
            Spacer(Modifier.height(dims.spacing.md))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = onAmountChange,
                    modifier = Modifier.weight(2f),
                    label = { Text("Amount") },
                    leadingIcon = { Text(currencySymbol) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = amountError != null,
                    supportingText = amountError?.let { { Text(it) } }
                )
                CurrencyDropdownField(
                    selectedCurrency = selectedCurrency,
                    expanded = currencyExpanded,
                    onExpandedChange = onCurrencyExpandedChange,
                    currencies = currencies,
                    onSelect = onCurrencySelect,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(dims.spacing.md))
            OutlinedTextField(
                value = description,
                onValueChange = onDescriptionChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Plan Details") },
                leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
            )

            Spacer(Modifier.height(dims.spacing.section))

            // Recurring toggle (M3 Expressive Connected ButtonGroup)
            AppConnectedButtonGroup(
                options = listOf(true, false),
                selectedOption = isRecurring,
                onOptionSelected = onRecurringChange,
                label = { recurring -> if (recurring) "Recurring" else "One time" },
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
            SectionHeader("Billing Information")
            OutlinedTextField(
                value = billingDate.format(dateFormatter),
                onValueChange = {},
                readOnly = true,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Billing Date") },
                shape = MaterialTheme.shapes.large,
                trailingIcon = {
                    IconButton(
                        onClick = onShowBillingDatePicker,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Event, contentDescription = "Select date")
                    }
                }
            )
            if (isRecurring) {
                Spacer(Modifier.height(dims.spacing.md))
                OutlinedTextField(
                    value = endDate?.format(dateFormatter) ?: "",
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("End Date (Optional)") },
                    shape = MaterialTheme.shapes.large,
                    trailingIcon = {
                        Row {
                            if (endDate != null) {
                                IconButton(
                                    onClick = { onEndDateChange(null) },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear")
                                }
                            }
                            IconButton(
                                onClick = onShowEndDatePicker,
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Filled.Event, contentDescription = "Select date")
                            }
                        }
                    }
                )
                Spacer(Modifier.height(dims.spacing.md))
                ExposedDropdownField(
                    label = "Billing Cycle",
                    value = selectedCycle,
                    expanded = cycleExpanded,
                    onExpandedChange = onCycleExpandedChange,
                    options = cycles,
                    onSelect = onCycleSelect,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(dims.spacing.section))
            } else {
                Spacer(Modifier.height(dims.spacing.section))
            }

            // Category & Payment
            SectionHeader("Category & Payment")
            ExposedDropdownField(
                label = "Category",
                value = selectedCategory,
                expanded = categoryExpanded,
                onExpandedChange = onCategoryExpandedChange,
                options = categoryOptions,
                onSelect = onCategorySelect,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Filled.Category, contentDescription = null) }
            )
            Spacer(Modifier.height(dims.spacing.md))
            ExposedDropdownField(
                label = "Payment Method",
                value = paymentMethod,
                expanded = paymentExpanded,
                onExpandedChange = onPaymentExpandedChange,
                options = paymentMethodOptions,
                onSelect = { selected ->
                    // If user selects "Custom", open the custom payment method screen
                    if (selected == "Custom") {
                        onOpenCustomPaymentMethod()
                    } else {
                        // Check if this is a custom payment method (contains "••••")
                        if (selected.contains("••••")) {
                            // Extract the method name (everything before "••••")
                            val methodName = selected.substringBefore(" ••••").trim()
                            onPaymentSelect(methodName)
                        } else {
                            onPaymentSelect(selected)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Filled.CreditCard, contentDescription = null) },
                customPaymentMethods = customPaymentMethods,
                onEditCustomPayment = onEditCustomPayment
            )

            Spacer(Modifier.height(dims.spacing.section))

            // Customization (stacked cards style like Dashboard)
            SectionHeader("Customization")
            CustomizationOptionCard(
                title = "Color",
                subtitle = "Choose theme color for your payable",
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
                        onOpenCustom = onOpenCustomColor
                    )
                }
            )
            CustomizationOptionCard(
                title = "Choose Icon",
                subtitle = "Browse and select from icon library",
                icon = Icons.Filled.GridView,
                onClick = onOpenCustomIcons,
                isFirst = false,
                isLast = true,
                selectedIconUri = selectedIcon,
                iconTint = selectedColor
            )

            Spacer(Modifier.height(dims.spacing.section))

            // Additional Details
            SectionHeader("Additional Details")
            OutlinedTextField(
                value = website,
                onValueChange = onWebsiteChange,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                placeholder = { Text("Website (Optional)") },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                isError = websiteError != null,
                supportingText = { websiteError?.let { Text(it) } }
            )
            Spacer(Modifier.height(dims.spacing.md))
            OutlinedTextField(
                value = notes,
                onValueChange = onNotesChange,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp),
                label = { Text("Notes (Optional)") }
            )

            val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            Spacer(Modifier.height(bottomInset + dims.spacing.navBarContentBottomMargin))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomizationOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    iconTint: Color? = null,
    iconContainerColor: Color? = null,
    additionalContent: (@Composable () -> Unit)? = null,
    selectedIconUri: Uri? = null
) {
    val dims = LocalAppDimensions.current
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
                .padding(dims.spacing.card)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedIconUri != null) {
                    var imageModel by remember(selectedIconUri) { mutableStateOf<Any?>(selectedIconUri) }
                    AsyncImage(
                        model = imageModel,
                        contentDescription = "Selected Icon",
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
                            .size(dims.iconSizes.badgeContainer)
                            .clip(RoundedCornerShape(dims.radii.badge))
                    )
                } else {
                    AppIconBadge(
                        backgroundColor = iconContainerColor ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.41f),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(dims.iconSizes.sm),
                            tint = iconTint ?: MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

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
private fun HeaderCard(
    title: String,
    amountLabel: String,
    subtitle: String,
    badge: String,
    customIcon: Uri? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)
) {
    // Calculate if the background is bright or dark to determine text color
    val contrast = contrastColorsFor(backgroundColor)
    val textColor = contrast.primary
    val secondaryTextColor = contrast.secondary
    val iconTint = contrast.secondary
    val dims = LocalAppDimensions.current
    val dashboardTheme = LocalDashboardTheme.current
    Card(
        modifier = Modifier
            .fillMaxWidth(),
        shape = RoundedCornerShape(dashboardTheme.groupTopCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = backgroundColor
        )
    ) {
        Column(modifier = Modifier.padding(dims.spacing.card)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Icon aligned to center of content
                if (customIcon != null) {
                    var imageModel by remember(customIcon) { mutableStateOf<Any?>(customIcon) }
                    // Custom icon - maintains natural aspect ratio, no square constraint
                    AsyncImage(
                        model = imageModel,
                        contentDescription = "Brand Logo",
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
                    // Default icon with background container
                    AppIconBadge(
                        backgroundColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                        size = dims.iconSizes.heroBadgeContainer,
                    ) {
                        Icon(Icons.Filled.Dashboard, contentDescription = null)
                    }
                }

                // Main content column with title, subtitle, and badge
                Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
                    // Title and subtitle in a column
                    Text(title, style = MaterialTheme.typography.titleLargeEmphasized, color = textColor)

                    Spacer(Modifier.height(4.dp))

                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = secondaryTextColor)

                    Spacer(Modifier.height(12.dp))

                    // Badge row
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Event, contentDescription = null, tint = iconTint)
                        Spacer(Modifier.width(8.dp))
                        Text(badge, style = MaterialTheme.typography.bodyMedium, color = secondaryTextColor)
                    }
                }

                // Amount label on the right
                Box(
                    modifier = Modifier
                        .background(textColor.copy(alpha = 0.16f), MaterialTheme.shapes.medium)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) { Text(amountLabel, style = MaterialTheme.typography.titleMediumEmphasized.withTabularNumbers(), color = textColor) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    customPaymentMethods: List<CustomPaymentMethod> = emptyList(),
    onEditCustomPayment: ((CustomPaymentMethod) -> Unit)? = null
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
            leadingIcon = leadingIcon
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            options.forEach { option ->
                // Check if this option is a custom payment method
                val customMethod = customPaymentMethods.find { method ->
                    val displayText = if (method.lastFourDigits.isNotBlank()) {
                        "${method.name} •••• ${method.lastFourDigits}"
                    } else {
                        method.name
                    }
                    displayText == option
                }

                if (customMethod != null) {
                    // Custom payment method - show with edit button
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = { onSelect(option); onExpandedChange(false) },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    onEditCustomPayment?.invoke(customMethod)
                                    onExpandedChange(false)
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = "Edit ${customMethod.name}",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    )
                } else {
                    // Standard payment method - no edit button
                    DropdownMenuItem(
                        text = {
                            val color = if (option == "Custom") MaterialTheme.colorScheme.primary else Color.Unspecified
                            Text(option, color = color)
                        },
                        onClick = { onSelect(option); onExpandedChange(false) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyDropdownField(
    selectedCurrency: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    currencies: List<Currency>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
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
            label = { Text("Currency") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) }
        )
        ExposedDropdownMenu(
            expanded = expanded, 
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier
                .heightIn(max = 320.dp) // Make dropdown larger
                .widthIn(min = 180.dp) // Make dropdown wider
        ) {
            currencies.forEach { currency ->
                DropdownMenuItem(
                    text = { Text(currency.code) }, 
                    onClick = { 
                        onSelect(currency.code)
                        onExpandedChange(false) 
                    }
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
    onOpenCustom: (() -> Unit)? = null
) {
    val dims = LocalAppDimensions.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        options.forEach { option ->
            val border = if (option == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            val interactionSource = remember { MutableInteractionSource() }
            
            Surface(
                onClick = { onSelect(option) },
                modifier = Modifier.size(dims.cardDimensions.swatchSize),
                shape = RoundedCornerShape(dims.radii.swatch),
                color = option,
                border = BorderStroke(width = 2.dp, color = border),
                interactionSource = interactionSource
            ) {
                // Empty content - just the colored surface
            }
        }
        if (onOpenCustom != null) {
            // Custom color button
            val interactionSource = remember { MutableInteractionSource() }
            Surface(
                onClick = onOpenCustom,
                modifier = Modifier.size(dims.cardDimensions.swatchSize),
                shape = RoundedCornerShape(dims.radii.swatch),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                border = BorderStroke(width = 2.dp, color = MaterialTheme.colorScheme.primary),
                interactionSource = interactionSource
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text("+", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

// Helper function to format header card due badge identically to PayableScreen
private fun formatBillingDateBadge(
    billingDate: LocalDate,
    cycle: String = "Monthly",
    isRecurring: Boolean = true,
    endDate: LocalDate? = null
): String {
    val nextDueDate = Payable.resolveDisplayDueDate(
        billingDate = billingDate,
        cycle = cycle,
        isRecurring = isRecurring,
        endDate = endDate
    )
    val formatted = Payable.formatDueDate(nextDueDate)
    return if (formatted == "Overdue") "Overdue" else "Due ${formatted.replaceFirstChar { it.lowercase() }}"
}

@Preview(showBackground = true, heightDp = 1720)
@Composable
private fun AddPayableScreenPreview() {
    AppTheme {
        AddPayableScreen()
    }
}
