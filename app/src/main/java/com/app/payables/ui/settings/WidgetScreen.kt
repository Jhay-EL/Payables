package com.app.payables.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.app.payables.PayablesApplication
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.theme.*
import com.app.payables.util.composeColorToStoredArgb
import com.app.payables.util.storedColorToComposeColor
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private enum class WidgetSize { FourByTwo, TwoByTwo, TwoByOne }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetScreen(
    onBack: () -> Unit = {},
    onOpenCustomColor: (Color) -> Unit = {},
    onOpenCustomTextColor: (Color) -> Unit = {},
    backgroundColor: Color? = null,
    onBackgroundColorChange: ((Color?) -> Unit)? = null,
    textColor: Color? = null,
    onTextColorChange: ((Color?) -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val app = context.applicationContext as PayablesApplication
    val settingsManager = app.settingsManager
    val repository = app.payableRepository
    val categoryRepository = app.categoryRepository
    val currencyExchangeRepository = app.currencyExchangeRepository

    // Fetch real data for preview
    val payables by repository.getActivePayables().collectAsState(initial = emptyList())
    val categories by categoryRepository.getAllCategories().collectAsState(initial = emptyList())
    val mainCurrency = remember { settingsManager.getDefaultCurrency() }

    val categoryColorsMap: Map<String, Color> by remember(categories) {
        derivedStateOf { categories.associate { it.name to it.color } }
    }

    LaunchedEffect(mainCurrency) {
        currencyExchangeRepository.ensureRatesUpdated(mainCurrency)
    }

    val exchangeRates by currencyExchangeRepository.getAllRates().collectAsState(initial = emptyList())
    val exchangeRatesMap: Map<String, ExchangeRate> by remember(exchangeRates) {
        derivedStateOf { exchangeRates.associateBy { it.currencyCode } }
    }

    val dims = LocalAppDimensions.current
    var titleInitialY by remember { mutableStateOf<Int?>(null) }
    var titleWindowY by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val fadeProgress = rememberFadeToTopBarProgress(titleInitialY, titleWindowY)
    val topBarAlpha = computeTopBarAlphaFromContentFade(fadeProgress, appearAfterFraction = 0.9f)
    val topBarContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp).copy(alpha = topBarAlpha)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    val defaultBgColor = MaterialTheme.colorScheme.primaryContainer
    val defaultTextColor = MaterialTheme.colorScheme.onSurface

    var hasCustomBgColor by remember { mutableStateOf(settingsManager.hasWidgetBackgroundColor()) }
    var hasCustomTextColor by remember { mutableStateOf(settingsManager.hasWidgetTextColor()) }

    var backgroundColorLocal by remember {
        mutableStateOf(
            if (settingsManager.hasWidgetBackgroundColor()) {
                storedColorToComposeColor(settingsManager.getWidgetBackgroundColor())
            } else {
                defaultBgColor
            }
        )
    }
    var textColorLocal by remember {
        mutableStateOf(
            if (settingsManager.hasWidgetTextColor()) {
                storedColorToComposeColor(settingsManager.getWidgetTextColor())
            } else {
                defaultTextColor
            }
        )
    }
    var transparency by remember { mutableFloatStateOf(settingsManager.getWidgetTransparency()) }
    var backgroundBlur by rememberSaveable { mutableFloatStateOf(settingsManager.getWidgetBackgroundBlur()) }
    var customBackground by rememberSaveable { mutableStateOf(settingsManager.getWidgetBackgroundImageUri()) }
    var showTomorrow by remember { mutableStateOf(settingsManager.getWidgetShowTomorrow()) }
    var showUpcoming by remember { mutableStateOf(settingsManager.getWidgetShowUpcoming()) }
    var showPayablesCount by remember { mutableStateOf(settingsManager.getWidgetShowCount()) }

    var updateTick by remember { mutableIntStateOf(0) }
    var pendingBroadcast by remember { mutableStateOf(false) }
    var pendingTransparencySave by remember { mutableStateOf(false) }
    var pendingBlurSave by remember { mutableStateOf(false) }

    fun flushPendingSliderSaves() {
        if (pendingTransparencySave) {
            settingsManager.setWidgetTransparency(transparency)
            pendingTransparencySave = false
        }
        if (pendingBlurSave) {
            settingsManager.setWidgetBackgroundBlur(backgroundBlur)
            pendingBlurSave = false
        }
    }

    fun scheduleWidgetUpdate() {
        pendingBroadcast = true
        updateTick++
    }

    // Persist custom colors picked from CustomColorScreen only when changed
    LaunchedEffect(backgroundColor) {
        if (backgroundColor != null) {
            val newArgb = composeColorToStoredArgb(backgroundColor)
            if (!settingsManager.hasWidgetBackgroundColor() || settingsManager.getWidgetBackgroundColor() != newArgb) {
                settingsManager.setWidgetBackgroundColor(newArgb)
                hasCustomBgColor = true
                scheduleWidgetUpdate()
            }
        }
    }

    LaunchedEffect(textColor) {
        if (textColor != null) {
            val newArgb = composeColorToStoredArgb(textColor)
            if (!settingsManager.hasWidgetTextColor() || settingsManager.getWidgetTextColor() != newArgb) {
                settingsManager.setWidgetTextColor(newArgb)
                hasCustomTextColor = true
                scheduleWidgetUpdate()
            }
        }
    }

    // Debounce slider persistence and widget refresh broadcasts
    LaunchedEffect(updateTick) {
        if (updateTick > 0) {
            delay(500)
            flushPendingSliderSaves()
            pendingBroadcast = false
            WidgetUtils.notifyAllWidgetsUpdated(app)
        }
    }

    // Flush any pending slider writes and widget update if user leaves within the debounce window
    DisposableEffect(Unit) {
        onDispose {
            if (pendingBroadcast || pendingTransparencySave || pendingBlurSave) {
                flushPendingSliderSaves()
                pendingBroadcast = false
                WidgetUtils.notifyAllWidgetsUpdated(app)
            }
        }
    }

    // Widget size selector (affects preview aspect ratio and width)
    var widgetSize by remember { mutableStateOf(WidgetSize.FourByTwo) }
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val maxContentWidth = screenWidth - (dims.spacing.md * 2)
    val sharedHeight = maxContentWidth / 2f

    // Controlled vs uncustomized theme-default vs locally chosen color
    val currentBackgroundColor = backgroundColor ?: if (hasCustomBgColor) backgroundColorLocal else defaultBgColor
    val currentTextColor = textColor ?: if (hasCustomTextColor) textColorLocal else defaultTextColor

    val setBackgroundColor: (Color) -> Unit = { c ->
        hasCustomBgColor = true
        backgroundColorLocal = c
        onBackgroundColorChange?.invoke(c)
        settingsManager.setWidgetBackgroundColor(composeColorToStoredArgb(c))
        scheduleWidgetUpdate()
    }
    val setTextColor: (Color) -> Unit = { c ->
        hasCustomTextColor = true
        textColorLocal = c
        onTextColorChange?.invoke(c)
        settingsManager.setWidgetTextColor(composeColorToStoredArgb(c))
        scheduleWidgetUpdate()
    }

    val hasAnyCustomization = hasCustomBgColor ||
        hasCustomTextColor ||
        transparency != 0.15f ||
        backgroundBlur != 0f ||
        customBackground != null ||
        !showTomorrow ||
        !showUpcoming ||
        !showPayablesCount

    fun resetToDefaults() {
        settingsManager.clearWidgetCustomization()
        deleteWidgetBackgroundFiles(context.filesDir)
        onBackgroundColorChange?.invoke(null)
        onTextColorChange?.invoke(null)
        hasCustomBgColor = false
        hasCustomTextColor = false
        backgroundColorLocal = defaultBgColor
        textColorLocal = defaultTextColor
        transparency = 0.15f
        backgroundBlur = 0f
        customBackground = null
        showTomorrow = true
        showUpcoming = true
        showPayablesCount = true
        pendingTransparencySave = false
        pendingBlurSave = false
        pendingBroadcast = false
        updateTick = 0
        WidgetUtils.notifyAllWidgetsUpdated(app)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text(text = "Widget Settings", modifier = Modifier.graphicsLayer(alpha = topBarAlpha)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { resetToDefaults() },
                        enabled = hasAnyCustomization
                    ) {
                        Text("Reset")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = topBarContainerColor,
                    scrolledContainerColor = topBarContainerColor
                )
            )
        }
    ) { paddingValues ->
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(
            start = dims.spacing.md,
            end = dims.spacing.md,
            top = 0.dp,
            bottom = 0.dp
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
        ) {
            // Position reporter
            Box(Modifier.windowYReporter { y -> if (titleInitialY == null) titleInitialY = y; titleWindowY = y })

            // Title
            Column(Modifier.fadeUpTransform(progress = fadeProgress)) {
                Text(
                    text = "Widget Settings",
                    style = LocalDashboardTheme.current.titleTextStyle,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 1f - fadeProgress),
                    modifier = Modifier.padding(
                        top = dims.titleDimensions.payablesTitleTopPadding,
                        bottom = dims.titleDimensions.payablesTitleToOverviewSpacing
                    )
                )
            }

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = widgetSize,
                    transitionSpec = {
                        (
                            (
                                scaleIn(initialScale = 0.92f, animationSpec = tween(durationMillis = 260)) +
                                    fadeIn(animationSpec = tween(durationMillis = 160))
                            ) togetherWith (
                                scaleOut(targetScale = 0.98f, animationSpec = tween(durationMillis = 260)) +
                                    fadeOut(animationSpec = tween(durationMillis = 160))
                            )
                        ).using(SizeTransform(clip = false))
                    }
                ) { size ->
                    val aspect = when (size) {
                        WidgetSize.FourByTwo -> 2f
                        WidgetSize.TwoByTwo -> 1f
                        WidgetSize.TwoByOne -> 2f
                    }
                    val width = when (size) {
                        WidgetSize.FourByTwo -> sharedHeight * 2f
                        WidgetSize.TwoByTwo -> sharedHeight * 1f
                        WidgetSize.TwoByOne -> maxContentWidth * 0.6f
                    }
                    WidgetLivePreview(
                        modifier = Modifier
                            .width(width)
                            .animateContentSize(),
                        aspectRatio = aspect,
                        widgetSize = size,
                        textColor = currentTextColor,
                        cardColor = currentBackgroundColor.copy(alpha = 1f - transparency),
                        backgroundImageUri = customBackground,
                        backgroundBlur = backgroundBlur,
                        showTomorrow = showTomorrow,
                        showUpcoming = showUpcoming,
                        showPayablesCount = showPayablesCount,
                        payables = payables,
                        mainCurrency = mainCurrency,
                        exchangeRatesMap = exchangeRatesMap,
                        categoryColorsMap = categoryColorsMap
                    )
                }
            }

            Spacer(Modifier.height(dims.spacing.md))

            // Widget size segmented buttons
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = widgetSize == WidgetSize.FourByTwo,
                    onClick = { widgetSize = WidgetSize.FourByTwo },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3)
                ) { Text("4×2") }
                SegmentedButton(
                    selected = widgetSize == WidgetSize.TwoByTwo,
                    onClick = { widgetSize = WidgetSize.TwoByTwo },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3)
                ) { Text("2×2") }
                SegmentedButton(
                    selected = widgetSize == WidgetSize.TwoByOne,
                    onClick = { widgetSize = WidgetSize.TwoByOne },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3)
                ) { Text("2×1") }
            }

            Spacer(Modifier.height(dims.spacing.section))

            // Customization
            SectionHeader(text = "Customization")
            Column {
                CustomizationCard(
                    title = "Custom background image",
                    isFirst = true,
                    isLast = false
                ) {
                    val imageContext = LocalContext.current
                    val contentResolver = imageContext.contentResolver

                    // Copy picked image into internal storage so home-screen widget updates can always read it
                    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                        if (uri != null) {
                            var hasPersistableGrant = false
                            try {
                                contentResolver.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                                hasPersistableGrant = true
                            } catch (_: SecurityException) {
                                // Ignore if provider doesn't support persistable permissions
                            }
                            coroutineScope.launch {
                                val copiedUri = withContext(Dispatchers.IO) {
                                    val destFile = File(
                                        imageContext.filesDir,
                                        "widget_bg_${System.currentTimeMillis()}.img"
                                    )
                                    val copied = try {
                                        contentResolver.openInputStream(uri)?.use { input ->
                                            destFile.outputStream().use { output -> input.copyTo(output) }
                                        }
                                        destFile.exists() && destFile.length() > 0L
                                    } catch (_: Exception) {
                                        destFile.delete()
                                        false
                                    }
                                    if (copied) {
                                        deleteWidgetBackgroundFiles(
                                            imageContext.filesDir,
                                            excludeName = destFile.name
                                        )
                                        Uri.fromFile(destFile).toString()
                                    } else if (hasPersistableGrant) {
                                        uri.toString()
                                    } else {
                                        null
                                    }
                                }
                                if (copiedUri != null) {
                                    customBackground = copiedUri
                                    settingsManager.setWidgetBackgroundImageUri(copiedUri)
                                    scheduleWidgetUpdate()
                                } else {
                                    Toast.makeText(
                                        imageContext,
                                        "Unable to load selected image",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = {
                            imagePicker.launch(arrayOf("image/*"))
                        }) { Text(if (customBackground != null) "Change image" else "Choose image") }
                        if (customBackground != null) {
                            Button(
                                onClick = {
                                    deleteWidgetBackgroundFiles(imageContext.filesDir)
                                    customBackground = null
                                    settingsManager.setWidgetBackgroundImageUri(null)
                                    scheduleWidgetUpdate()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            ) { Text("Remove image") }
                        }
                    }
                }

                CustomizationCard(
                    title = "Background blur",
                    isFirst = false,
                    isLast = false
                ) {
                    Slider(
                        value = backgroundBlur,
                        onValueChange = {
                            backgroundBlur = it
                            pendingBlurSave = true
                            scheduleWidgetUpdate()
                        },
                        valueRange = 0f..25f
                    )
                }

                CustomizationCard(
                    title = "Transparency",
                    isFirst = false,
                    isLast = false
                ) {
                    Slider(
                        value = transparency,
                        onValueChange = {
                            transparency = it
                            pendingTransparencySave = true
                            scheduleWidgetUpdate()
                        }
                    )
                }

                CustomizationCard(
                    title = "Background color",
                    isFirst = false,
                    isLast = false
                ) {
                    ColorSwatchesRow(
                        options = listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.surfaceContainer,
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer
                        ),
                        selected = currentBackgroundColor,
                        onSelect = { setBackgroundColor(it) },
                        onOpenCustom = { onOpenCustomColor(currentBackgroundColor) }
                    )
                }

                CustomizationCard(
                    title = "Text color",
                    isFirst = false,
                    isLast = true
                ) {
                    ColorSwatchesRow(
                        options = listOf(
                            MaterialTheme.colorScheme.onSurface,
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.secondary,
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.inversePrimary
                        ),
                        selected = currentTextColor,
                        onSelect = { setTextColor(it) },
                        onOpenCustom = { onOpenCustomTextColor(currentTextColor) }
                    )
                }
            }

            Spacer(Modifier.height(dims.spacing.section))

            // Options
            SectionHeader(text = "Options")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = LocalAppDimensions.current.spacing.cardToHeader)
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Changes in this section apply only to the 4×2 widget.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column {
                OptionToggleCard(
                    title = "Show Tomorrow",
                    subtitle = "Display the next due amount on the left",
                    checked = showTomorrow,
                    onCheckedChange = {
                        showTomorrow = it
                        settingsManager.setWidgetShowTomorrow(it)
                        scheduleWidgetUpdate()
                    },
                    isFirst = true,
                    isLast = false
                )
                OptionToggleCard(
                    title = "Show Upcoming",
                    subtitle = "Show the list of upcoming payables",
                    checked = showUpcoming,
                    onCheckedChange = {
                        showUpcoming = it
                        settingsManager.setWidgetShowUpcoming(it)
                        scheduleWidgetUpdate()
                    },
                    isFirst = false,
                    isLast = false
                )
                OptionToggleCard(
                    title = "Show Payables Count",
                    subtitle = "Show count pill at the bottom",
                    checked = showPayablesCount,
                    onCheckedChange = {
                        showPayablesCount = it
                        settingsManager.setWidgetShowCount(it)
                        scheduleWidgetUpdate()
                    },
                    isFirst = false,
                    isLast = true
                )
            }

            // Final spacer so content doesn't sit under the navigation bar
            Spacer(Modifier.height(bottomInset + dims.spacing.navBarContentBottomMargin))
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = LocalDashboardTheme.current.sectionHeaderTextStyle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = LocalAppDimensions.current.spacing.cardToHeader)
    )
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomizationCard(
    title: String,
    isFirst: Boolean,
    isLast: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val corners = when {
        isFirst -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
        isLast -> RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
        else -> RoundedCornerShape(5.dp)
    }
    Card(
        onClick = {},
        enabled = false,
        modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 2.dp),
        shape = corners,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        interactionSource = interaction
    ) {
        Column(modifier = Modifier.padding(LocalAppDimensions.current.spacing.card)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            content()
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
    val selectedArgb = composeColorToStoredArgb(selected)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        options.forEach { option ->
            val border = if (composeColorToStoredArgb(option) == selectedArgb) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            }
            Box(
                modifier = Modifier
                .size(36.dp)
                .background(option, RoundedCornerShape(18.dp))
                .border(width = 2.dp, color = border, shape = RoundedCornerShape(18.dp))
                .clickable { onSelect(option) },
            )
        }
        if (onOpenCustom != null) {
            // Custom color button
            Box(
                modifier = Modifier
                .size(36.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                .border(
                    width = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(18.dp)
                )
                .clickable { onOpenCustom() },
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionToggleCard(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isFirst: Boolean,
    isLast: Boolean
) {
    val interaction = remember { MutableInteractionSource() }
    val corners = when {
        isFirst -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
        isLast -> RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
        else -> RoundedCornerShape(5.dp)
    }
    Card(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 2.dp)
        .pressableCard(interactionSource = interaction),
        shape = corners,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        interactionSource = interaction
    ) {
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(LocalAppDimensions.current.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun WidgetLivePreview(
    modifier: Modifier = Modifier,
    aspectRatio: Float = 2.2f,
    widgetSize: WidgetSize = WidgetSize.FourByTwo,
    textColor: Color,
    cardColor: Color,
    backgroundImageUri: String? = null,
    backgroundBlur: Float = 0f,
    showTomorrow: Boolean,
    showUpcoming: Boolean,
    showPayablesCount: Boolean,
    payables: List<Payable> = emptyList(),
    mainCurrency: String = "EUR",
    exchangeRatesMap: Map<String, ExchangeRate> = emptyMap(),
    categoryColorsMap: Map<String, Color> = emptyMap()
) {
    val innerShape = RoundedCornerShape(24.dp)
    val today = LocalDate.now()

    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(innerShape)
            .then(if (backgroundImageUri == null) Modifier.background(cardColor) else Modifier)
    ) {
        // Full-bleed background image if provided
        if (backgroundImageUri != null) {
            AsyncImage(
                model = backgroundImageUri,
                contentDescription = "Widget background",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(backgroundBlur.dp, BlurredEdgeTreatment.Rectangle)
            )
            // Dim overlay using cardColor alpha
            Box(modifier = Modifier.matchParentSize().background(cardColor))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            when (widgetSize) {
                WidgetSize.FourByTwo -> {
                    val summary = WidgetUtils.buildFourByTwoSummary(
                        payables = payables,
                        mainCurrency = mainCurrency,
                        ratesByCode = exchangeRatesMap,
                        showTomorrow = showTomorrow,
                        today = today
                    )
                    val visibleUpcoming = summary.upcomingPayables.take(5)

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Left Column: Amount at top, Count at bottom
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = summary.formattedAmount,
                                    color = textColor,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = summary.primaryLabel,
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Column(modifier = Modifier.alpha(if (showPayablesCount) 1f else 0f)) {
                                Text(
                                    text = "${summary.count}",
                                    color = textColor,
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = summary.countLabel,
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (showUpcoming) {
                            Spacer(Modifier.width(12.dp))

                            // Right Column: Upcoming payables list with category dots and separators
                            Column(
                                modifier = Modifier
                                    .weight(1.4f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.Top
                            ) {
                                visibleUpcoming.forEachIndexed { index, (payable, dueDate) ->
                                    val daysUntil = ChronoUnit.DAYS.between(today, dueDate)
                                    val categoryColor = categoryColorsMap[payable.category]
                                        ?: storedColorToComposeColor(payable.colorValue)

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(categoryColor, RoundedCornerShape(4.dp))
                                        )

                                        Spacer(Modifier.width(8.dp))

                                        Text(
                                            text = payable.title,
                                            color = textColor,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )

                                        Spacer(Modifier.width(8.dp))

                                        Text(
                                            text = WidgetUtils.formatDueText(daysUntil),
                                            color = textColor.copy(alpha = 0.5f),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }

                                    if (index < visibleUpcoming.lastIndex) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(
                                                    textColor.copy(alpha = 0.15f),
                                                    RoundedCornerShape(0.5.dp)
                                                )
                                        )
                                    }
                                }

                                if (visibleUpcoming.isEmpty()) {
                                    Text(
                                        text = "No upcoming payables",
                                        color = textColor.copy(alpha = 0.8f),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    }
                }

                WidgetSize.TwoByTwo -> {
                    val summary = WidgetUtils.buildNextDueSummary(
                        payables = payables,
                        mainCurrency = mainCurrency,
                        ratesByCode = exchangeRatesMap,
                        today = today
                    )

                    Box(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = summary.formattedAmount,
                            color = textColor,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.TopEnd)
                        )

                        Column(modifier = Modifier.align(Alignment.BottomStart)) {
                            if (summary.payable != null && summary.daysUntil != null) {
                                Text(
                                    text = summary.payable.title,
                                    color = textColor,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = WidgetUtils.formatDueText(summary.daysUntil, capitalizeUnit = true),
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            } else {
                                Text(
                                    text = "No Payables",
                                    color = textColor,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                WidgetSize.TwoByOne -> {
                    val summary = WidgetUtils.buildNextDueSummary(
                        payables = payables,
                        mainCurrency = mainCurrency,
                        ratesByCode = exchangeRatesMap,
                        today = today
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        val label = if (summary.payable != null && summary.daysUntil != null) {
                            WidgetUtils.formatDueText(summary.daysUntil, withDuePrefix = true)
                        } else {
                            "No Payables"
                        }
                        Text(
                            text = label,
                            color = textColor.copy(alpha = 0.8f),
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = summary.formattedAmount,
                            color = textColor,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun deleteWidgetBackgroundFiles(filesDir: File, excludeName: String? = null) {
    filesDir.listFiles { f ->
        f.name.startsWith("widget_bg_") && f.name != excludeName
    }?.forEach { it.delete() }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun WidgetScreenPreview() {
    // Use MaterialTheme directly instead of AppTheme to avoid preview-incompatible dependencies
    MaterialTheme(
        colorScheme = darkColorScheme()
    ) {
        // Preview with mock data - can't use real PayablesApplication in preview
        val mockPayables = listOf(
            com.app.payables.data.Payable.create(
                id = "preview-1",
                title = "Netflix",
                amount = "15.99",
                billingDate = java.time.LocalDate.now().plusDays(1),
                currency = "EUR",
                billingCycle = "Monthly"
            ),
            com.app.payables.data.Payable.create(
                id = "preview-2",
                title = "Spotify",
                amount = "9.99",
                billingDate = java.time.LocalDate.now().plusDays(3),
                currency = "EUR",
                billingCycle = "Monthly"
            )
        )
        WidgetLivePreviewStandalone(
            payables = mockPayables,
            widgetSize = WidgetSize.FourByTwo,
            textColor = Color.White,
            cardColor = Color(0xFF2D2D2D),
            showTomorrow = true,
            showUpcoming = true,
            showPayablesCount = true,
            mainCurrency = "EUR"
        )
    }
}

@Composable
private fun WidgetLivePreviewStandalone(
    payables: List<com.app.payables.data.Payable>,
    widgetSize: WidgetSize,
    textColor: Color,
    cardColor: Color,
    showTomorrow: Boolean,
    showUpcoming: Boolean,
    showPayablesCount: Boolean,
    mainCurrency: String = "EUR",
    categoryColorsMap: Map<String, Color> = emptyMap()
) {
    WidgetLivePreview(
        modifier = Modifier.width(300.dp),
        aspectRatio = when (widgetSize) {
            WidgetSize.FourByTwo -> 2f
            WidgetSize.TwoByTwo -> 1f
            WidgetSize.TwoByOne -> 2f
        },
        widgetSize = widgetSize,
        textColor = textColor,
        cardColor = cardColor,
        showTomorrow = showTomorrow,
        showUpcoming = showUpcoming,
        showPayablesCount = showPayablesCount,
        payables = payables,
        mainCurrency = mainCurrency,
        categoryColorsMap = categoryColorsMap
    )
}
