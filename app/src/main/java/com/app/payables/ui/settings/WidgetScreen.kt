package com.app.payables.ui.settings

import android.app.ActivityManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.widget.RemoteViews
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.TouchApp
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.ExchangeRate
import com.app.payables.data.Payable
import com.app.payables.theme.*
import com.app.payables.util.SystemSettingsNavigator
import com.app.payables.util.suppressNextAppLock
import com.app.payables.util.composeColorToStoredArgb
import com.app.payables.util.storedColorToComposeColor
import com.app.payables.widget.PayableWidgetProvider
import com.app.payables.widget.PayableWidgetProvider2x1
import com.app.payables.widget.PayableWidgetProvider2x2
import com.app.payables.widget.WidgetPayablesFilter
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.time.Duration.Companion.milliseconds

private enum class WidgetSize { FourByTwo, TwoByTwo, TwoByOne }

@Composable
fun WidgetScreen(
    onBack: () -> Unit = {},
    onOpenCustomColor: (Color) -> Unit = {},
    onOpenCustomTextColor: (Color) -> Unit = {},
    backgroundColor: Color? = null,
    onBackgroundColorChange: ((Color?) -> Unit)? = null,
    textColor: Color? = null,
    onTextColorChange: ((Color?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    var hasUnrestrictedBackground by remember { mutableStateOf(isWidgetBackgroundUnrestricted(context)) }
    var isPreviewHeld by remember { mutableStateOf(value = false) }
    val previewScale by animateFloatAsState(
        targetValue = if (isPreviewHeld) 1.03f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "widgetPreviewHoldScale",
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasUnrestrictedBackground = isWidgetBackgroundUnrestricted(context)
                isPreviewHeld = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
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
        derivedStateOf { categories.associateBy(keySelector = { (name) -> name }) { (_, _, color) -> color } }
    }

    LaunchedEffect(mainCurrency) {
        currencyExchangeRepository.ensureRatesUpdated(mainCurrency)
    }

    val exchangeRates by currencyExchangeRepository.getAllRates().collectAsState(initial = emptyList())
    val exchangeRatesMap: Map<String, ExchangeRate> by remember(exchangeRates) {
        derivedStateOf { exchangeRates.associateBy { (currencyCode) -> currencyCode } }
    }

    val (spacing) = LocalAppDimensions.current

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
            },
        )
    }
    var textColorLocal by remember {
        mutableStateOf(
            if (settingsManager.hasWidgetTextColor()) {
                storedColorToComposeColor(settingsManager.getWidgetTextColor())
            } else {
                defaultTextColor
            },
        )
    }
    var transparency by remember { mutableFloatStateOf(settingsManager.getWidgetTransparency()) }
    var backgroundBlur by rememberSaveable { mutableFloatStateOf(settingsManager.getWidgetBackgroundBlur()) }
    var customBackground by rememberSaveable { mutableStateOf(settingsManager.getWidgetBackgroundImageUri()) }
    var showTomorrow by remember { mutableStateOf(settingsManager.getWidgetShowTomorrow()) }
    var showUpcoming by remember { mutableStateOf(settingsManager.getWidgetShowUpcoming()) }
    var showPayablesCount by remember { mutableStateOf(settingsManager.getWidgetShowCount()) }
    var payablesFilter by remember { mutableStateOf(settingsManager.getWidgetPayablesFilter()) }

    var updateTick by remember { mutableIntStateOf(0) }
    var pendingBroadcast by remember { mutableStateOf(value = false) }
    var pendingTransparencySave by remember { mutableStateOf(value = false) }
    var pendingBlurSave by remember { mutableStateOf(value = false) }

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

    fun pinSelectedWidget(size: WidgetSize) {
        flushPendingSliderSaves()
        requestPinWidget(context, size)
    }

    // Persist custom colors picked from CustomColorScreen only when changed
    LaunchedEffect(backgroundColor) {
        if (backgroundColor != null) {
            val newArgb = composeColorToStoredArgb(backgroundColor)
            if (!settingsManager.hasWidgetBackgroundColor() || (settingsManager.getWidgetBackgroundColor() != newArgb)) {
                settingsManager.setWidgetBackgroundColor(newArgb)
                hasCustomBgColor = true
                scheduleWidgetUpdate()
            }
        }
    }

    LaunchedEffect(textColor) {
        if (textColor != null) {
            val newArgb = composeColorToStoredArgb(textColor)
            if (!settingsManager.hasWidgetTextColor() || (settingsManager.getWidgetTextColor() != newArgb)) {
                settingsManager.setWidgetTextColor(newArgb)
                hasCustomTextColor = true
                scheduleWidgetUpdate()
            }
        }
    }

    // Debounce slider persistence and widget refresh broadcasts
    LaunchedEffect(updateTick) {
        if (updateTick > 0) {
            delay(500.milliseconds)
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
        (transparency != 0.15f) ||
        (backgroundBlur != 0f) ||
        (customBackground != null) ||
        !showTomorrow ||
        !showUpcoming ||
        !showPayablesCount ||
        (payablesFilter != WidgetPayablesFilter.All)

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
        payablesFilter = WidgetPayablesFilter.All
        pendingTransparencySave = false
        pendingBlurSave = false
        pendingBroadcast = false
        updateTick = 0
        WidgetUtils.notifyAllWidgetsUpdated(app)
    }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.wset_title),
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
                actions = {
                    AppTextButton(
                        onClick = { resetToDefaults() },
                        shapes = ButtonDefaults.shapes(),
                        enabled = hasAnyCustomization,
                    ) {
                        Text(stringResource(R.string.wset_reset))
                    }
                },
            )
        },
    ) { paddingValues ->
        val contentPadding = PaddingValues(
            start = spacing.md,
            end = spacing.md,
            top = 0.dp,
            bottom = 0.dp,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .padding(contentPadding)
                .verticalScroll(
                    state = scrollState,
                    flingBehavior = titleFlingBehavior,
                ),
        ) {
            AppHeroTitle(
                text = stringResource(R.string.wset_title),
                titleTransitionState = titleTransitionState,
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val maxContentWidth = maxWidth.coerceAtMost(420.dp)
                    val sharedHeight = maxContentWidth / 2f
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
                        },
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
                                .graphicsLayer {
                                    scaleX = previewScale
                                    scaleY = previewScale
                                }
                                .pointerInput(size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            isPreviewHeld = true
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            pinSelectedWidget(size)
                                        },
                                        onDrag = { _, _ -> },
                                        onDragEnd = { isPreviewHeld = false },
                                        onDragCancel = { isPreviewHeld = false },
                                    )
                                }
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
                            payablesFilter = payablesFilter,
                            payables = payables,
                            mainCurrency = mainCurrency,
                            exchangeRatesMap = exchangeRatesMap,
                            categoryColorsMap = categoryColorsMap,
                        )
                    }
                }

                Spacer(Modifier.height(spacing.sm))

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { pinSelectedWidget(widgetSize) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.TouchApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.wset_drag_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(spacing.md))

            // Widget size connected button group
            val size4x2Label = stringResource(R.string.wset_size_4x2)
            val size2x2Label = stringResource(R.string.wset_size_2x2)
            val size2x1Label = stringResource(R.string.wset_size_2x1)
            AppConnectedButtonGroup(
                options = listOf(WidgetSize.FourByTwo, WidgetSize.TwoByTwo, WidgetSize.TwoByOne),
                selectedOption = widgetSize,
                onOptionSelected = { widgetSize = it },
                label = { size ->
                    when (size) {
                        WidgetSize.FourByTwo -> size4x2Label
                        WidgetSize.TwoByTwo -> size2x2Label
                        WidgetSize.TwoByOne -> size2x1Label
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(spacing.section))

            if (!hasUnrestrictedBackground) {
                SystemNotificationWarningCard(
                    title = stringResource(R.string.wset_warning_bg_title),
                    message = stringResource(R.string.wset_warning_bg_message),
                    actionLabel = stringResource(R.string.wset_warning_bg_action),
                ) { openUnrestrictedBatterySettings(context) }
                Spacer(Modifier.height(spacing.section))
            }

            // Customization
            SectionHeader(text = stringResource(R.string.wset_section_customization))
            Column {
                CustomizationCard(
                    title = stringResource(R.string.wset_custom_bg_image),
                    isFirst = true,
                    isLast = false,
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
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                )
                                hasPersistableGrant = true
                            } catch (_: SecurityException) {
                                // Ignore if provider doesn't support persistable permissions
                            }
                            coroutineScope.launch {
                                val copiedUri = withContext(Dispatchers.IO) {
                                    val destFile = File(
                                        imageContext.filesDir,
                                        "widget_bg_${System.currentTimeMillis()}.img",
                                    )
                                    val copied = try {
                                        contentResolver.openInputStream(uri)?.use { input ->
                                            destFile.outputStream().use { output -> input.copyTo(output) }
                                        }
                                        destFile.exists() && (destFile.length() > 0L)
                                    } catch (_: Exception) {
                                        destFile.delete()
                                        false
                                    }
                                    if (copied) {
                                        deleteWidgetBackgroundFiles(
                                            imageContext.filesDir,
                                            excludeName = destFile.name,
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
                                        resources.getString(R.string.wset_unable_to_load_image),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppButton(
                            onClick = {
                                context.suppressNextAppLock()
                                imagePicker.launch(arrayOf("image/*"))
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(
                                if (customBackground != null) {
                                    stringResource(R.string.wset_change_image)
                                } else {
                                    stringResource(R.string.wset_choose_image)
                                },
                            )
                        }
                        if (customBackground != null) {
                            AppButton(
                                onClick = {
                                    deleteWidgetBackgroundFiles(imageContext.filesDir)
                                    customBackground = null
                                    settingsManager.setWidgetBackgroundImageUri(null)
                                    scheduleWidgetUpdate()
                                },
                                shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            ) { Text(stringResource(R.string.wset_remove_image)) }
                        }
                    }
                }

                CustomizationCard(
                    title = stringResource(R.string.wset_background_blur),
                    isFirst = false,
                    isLast = false,
                ) {
                    val blurSliderState = rememberSliderState(
                        value = backgroundBlur,
                        trackRange = 0f..25f,
                    )
                    LaunchedEffect(backgroundBlur) {
                        if (blurSliderState.value != backgroundBlur) {
                            blurSliderState.value = backgroundBlur
                        }
                    }
                    Slider(
                        state = blurSliderState,
                        onValueChange = {
                            blurSliderState.value = it
                            backgroundBlur = it
                            pendingBlurSave = true
                            scheduleWidgetUpdate()
                        },
                    )
                }

                CustomizationCard(
                    title = stringResource(R.string.wset_transparency),
                    isFirst = false,
                    isLast = false,
                ) {
                    val transparencySliderState = rememberSliderState(
                        value = transparency,
                    )
                    LaunchedEffect(transparency) {
                        if (transparencySliderState.value != transparency) {
                            transparencySliderState.value = transparency
                        }
                    }
                    Slider(
                        state = transparencySliderState,
                        onValueChange = {
                            transparencySliderState.value = it
                            transparency = it
                            pendingTransparencySave = true
                            scheduleWidgetUpdate()
                        },
                    )
                }

                CustomizationCard(
                    title = stringResource(R.string.wset_background_color),
                    isFirst = false,
                    isLast = false,
                ) {
                    ColorSwatchesRow(
                        options = listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            MaterialTheme.colorScheme.surfaceContainer,
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                        ),
                        selected = currentBackgroundColor,
                        onSelect = { setBackgroundColor(it) },
                    ) { onOpenCustomColor(currentBackgroundColor) }
                }

                CustomizationCard(
                    title = stringResource(R.string.wset_text_color),
                    isFirst = false,
                    isLast = true,
                ) {
                    ColorSwatchesRow(
                        options = listOf(
                            MaterialTheme.colorScheme.onSurface,
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.secondary,
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.inversePrimary,
                        ),
                        selected = currentTextColor,
                        onSelect = { setTextColor(it) },
                    ) { onOpenCustomTextColor(currentTextColor) }
                }
            }

            Spacer(Modifier.height(spacing.section))

            // Options
            SectionHeader(text = stringResource(R.string.wset_section_options))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = LocalAppDimensions.current.spacing.cardToHeader),
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.wset_options_4x2_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val isFourByTwoSelected = widgetSize == WidgetSize.FourByTwo
            Column {
                AnimatedVisibility(
                    visible = isFourByTwoSelected,
                    enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) +
                        fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) +
                        fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
                ) {
                    CustomizationCard(
                        title = stringResource(R.string.wset_payables_to_display),
                        isFirst = true,
                        isLast = false,
                    ) {
                        Text(
                            text = stringResource(R.string.wset_payables_to_display_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        AppConnectedButtonGroup(
                            options = listOf(
                                WidgetPayablesFilter.All,
                                WidgetPayablesFilter.ThisWeek,
                                WidgetPayablesFilter.ThisMonth,
                            ),
                            selectedOption = payablesFilter,
                            onOptionSelected = { filter ->
                                payablesFilter = filter
                                settingsManager.setWidgetPayablesFilter(filter)
                                scheduleWidgetUpdate()
                            },
                            label = { filter -> filter.label },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                OptionToggleCard(
                    title = stringResource(R.string.wset_show_tomorrow_title),
                    subtitle = stringResource(R.string.wset_show_tomorrow_subtitle),
                    checked = showTomorrow,
                    onCheckedChange = {
                        showTomorrow = it
                        settingsManager.setWidgetShowTomorrow(it)
                        scheduleWidgetUpdate()
                    },
                    isFirst = !isFourByTwoSelected,
                )
                OptionToggleCard(
                    title = stringResource(R.string.wset_show_upcoming_title),
                    subtitle = stringResource(R.string.wset_show_upcoming_subtitle),
                    checked = showUpcoming,
                    onCheckedChange = {
                        showUpcoming = it
                        settingsManager.setWidgetShowUpcoming(it)
                        scheduleWidgetUpdate()
                    },
                    isFirst = false,
                )
                OptionToggleCard(
                    title = stringResource(R.string.wset_show_count_title),
                    subtitle = stringResource(R.string.wset_show_count_subtitle),
                    checked = showPayablesCount,
                    onCheckedChange = {
                        showPayablesCount = it
                        settingsManager.setWidgetShowCount(it)
                        scheduleWidgetUpdate()
                    },
                    isFirst = false,
                )
                BackgroundActivityStatusCard(
                    isUnrestricted = hasUnrestrictedBackground,
                ) { openUnrestrictedBatterySettings(context) }
            }

            // Bottom edge-to-edge clearance
            Spacer(Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    AppSectionHeader(text = text)
}


@Composable
private fun CustomizationCard(
    title: String,
    isFirst: Boolean,
    isLast: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    AppGroupedStaticCard(
        isFirst = isFirst,
        isLast = isLast,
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
    onOpenCustom: (() -> Unit)? = null,
) {
    val (_, radii, _, cardDimensions) = LocalAppDimensions.current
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
                    .size(cardDimensions.swatchSize)
                    .background(option, RoundedCornerShape(radii.swatch))
                    .border(width = 2.dp, color = border, shape = RoundedCornerShape(radii.swatch))
                    .clickable { onSelect(option) },
            )
        }
        if (onOpenCustom != null) {
            // Custom color button
            Box(
                modifier = Modifier
                    .size(cardDimensions.swatchSize)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), RoundedCornerShape(radii.swatch))
                    .border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(radii.swatch),
                    )
                    .clickable { onOpenCustom() },
                contentAlignment = Alignment.Center,
            ) {
                Text("+", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun OptionToggleCard(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isFirst: Boolean,
) {
    val interaction = remember { MutableInteractionSource() }
    AppGroupedCard(
        onClick = { onCheckedChange(!checked) },
        isFirst = isFirst,
        isLast = false,
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalAppDimensions.current.spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AppSwitch(checked = checked, onCheckedChange = onCheckedChange)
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
    payablesFilter: WidgetPayablesFilter = WidgetPayablesFilter.All,
    payables: List<Payable> = emptyList(),
    mainCurrency: String = "EUR",
    exchangeRatesMap: Map<String, ExchangeRate> = emptyMap(),
    categoryColorsMap: Map<String, Color> = emptyMap(),
) {
    val innerShape = RoundedCornerShape(LocalAppDimensions.current.radii.groupOuter)
    val today = LocalDate.now()

    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(innerShape)
            .then(if (backgroundImageUri == null) Modifier.background(cardColor) else Modifier),
    ) {
        // Full-bleed background image if provided
        if (backgroundImageUri != null) {
            AsyncImage(
                model = backgroundImageUri,
                contentDescription = stringResource(R.string.wset_preview_bg_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(backgroundBlur.dp, BlurredEdgeTreatment.Rectangle),
            )
            // Dim overlay using cardColor alpha
            Box(modifier = Modifier.matchParentSize().background(cardColor))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (widgetSize) {
                WidgetSize.FourByTwo -> {
                    val (formattedAmount, primaryLabel, count, countLabel, upcomingPayables) = WidgetUtils.buildFourByTwoSummary(
                        payables = payables,
                        mainCurrency = mainCurrency,
                        ratesByCode = exchangeRatesMap,
                        showTomorrow = showTomorrow,
                        today = today,
                        payablesFilter = payablesFilter,
                    )
                    val visibleUpcoming = upcomingPayables.take(5)

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        // Left Column: Amount at top, Count at bottom
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = formattedAmount,
                                    color = textColor,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = primaryLabel,
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                )
                            }

                            Column(modifier = Modifier.alpha(if (showPayablesCount) 1f else 0f)) {
                                Text(
                                    text = count.toString(),
                                    color = textColor,
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = countLabel,
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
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
                                verticalArrangement = Arrangement.Top,
                            ) {
                                visibleUpcoming.forEachIndexed { index, (payable, dueDate) ->
                                    val daysUntil = ChronoUnit.DAYS.between(today, dueDate)
                                    val categoryColor = categoryColorsMap[payable.category]
                                        ?: storedColorToComposeColor(payable.colorValue)

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(categoryColor, RoundedCornerShape(4.dp)),
                                        )

                                        Spacer(Modifier.width(8.dp))

                                        Text(
                                            text = payable.title,
                                            color = textColor,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )

                                        Spacer(Modifier.width(8.dp))

                                        Text(
                                            text = WidgetUtils.formatDueText(daysUntil),
                                            color = textColor.copy(alpha = 0.5f),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }

                                    if (index < visibleUpcoming.lastIndex) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(
                                                    textColor.copy(alpha = 0.15f),
                                                    RoundedCornerShape(0.5.dp),
                                                ),
                                        )
                                    }
                                }

                                if (visibleUpcoming.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.wset_preview_no_upcoming),
                                        color = textColor.copy(alpha = 0.8f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }

                WidgetSize.TwoByTwo -> {
                    val (payable, _, daysUntil, formattedAmount) = WidgetUtils.buildNextDueSummary(
                        payables = payables,
                        mainCurrency = mainCurrency,
                        ratesByCode = exchangeRatesMap,
                        today = today,
                    )

                    Box(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = formattedAmount,
                            color = textColor,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.TopEnd),
                        )

                        Column(modifier = Modifier.align(Alignment.BottomStart)) {
                            if ((payable != null) && (daysUntil != null)) {
                                Text(
                                    text = payable.title,
                                    color = textColor,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = WidgetUtils.formatDueText(daysUntil, capitalizeUnit = true),
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.wset_preview_no_payables),
                                    color = textColor,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                WidgetSize.TwoByOne -> {
                    val (payable, _, daysUntil, formattedAmount) = WidgetUtils.buildNextDueSummary(
                        payables = payables,
                        mainCurrency = mainCurrency,
                        ratesByCode = exchangeRatesMap,
                        today = today,
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val label = if ((payable != null) && (daysUntil != null)) {
                            WidgetUtils.formatDueText(daysUntil, withDuePrefix = true)
                        } else {
                            stringResource(R.string.wset_preview_no_payables)
                        }
                        Text(
                            text = label,
                            color = textColor.copy(alpha = 0.8f),
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = formattedAmount,
                            color = textColor,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun deleteWidgetBackgroundFiles(filesDir: File, excludeName: String? = null) {
    filesDir.listFiles { f ->
        f.name.startsWith("widget_bg_") && (f.name != excludeName)
    }?.forEach { it.delete() }
}

private fun isWidgetBackgroundUnrestricted(context: Context): Boolean {
    return try {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBatteryOpts = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val bgRestricted = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) &&
            (activityManager?.isBackgroundRestricted == true)
        ignoringBatteryOpts && !bgRestricted
    } catch (_: Exception) {
        true
    }
}

private fun requestPinWidget(context: Context, widgetSize: WidgetSize) {
    val appWidgetManager = AppWidgetManager.getInstance(context)
    if (!appWidgetManager.isRequestPinAppWidgetSupported) {
        Toast.makeText(
            context,
            context.getString(R.string.wset_pin_not_supported),
            Toast.LENGTH_LONG,
        ).show()
        return
    }

    val (providerClass, previewLayoutRes) = when (widgetSize) {
        WidgetSize.FourByTwo -> PayableWidgetProvider::class.java to R.layout.widget_payables_preview
        WidgetSize.TwoByTwo -> PayableWidgetProvider2x2::class.java to R.layout.widget_payables_2x2_preview
        WidgetSize.TwoByOne -> PayableWidgetProvider2x1::class.java to R.layout.widget_payables_2x1_preview
    }

    val provider = ComponentName(context, providerClass)
    val previewViews = RemoteViews(context.packageName, previewLayoutRes)
    val extras = Bundle().apply {
        putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, previewViews)
    }
    val callbackIntent = Intent(context, providerClass).apply {
        action = WidgetUtils.ACTION_WIDGET_UPDATE
    }
    val successCallback = PendingIntent.getBroadcast(
        context,
        providerClass.name.hashCode(),
        callbackIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val requested = try {
        appWidgetManager.requestPinAppWidget(provider, extras, successCallback)
    } catch (_: Exception) {
        false
    }
    if (!requested) {
        Toast.makeText(
            context,
            context.getString(R.string.wset_pin_failed),
            Toast.LENGTH_LONG,
        ).show()
    }
}

private fun openUnrestrictedBatterySettings(context: Context) {
    SystemSettingsNavigator.openBatteryRestrictionsSettings(context)
}

@Composable
private fun BackgroundActivityStatusCard(
    isUnrestricted: Boolean,
    onClick: () -> Unit,
) {
    AppGroupedCard(
        onClick = onClick,
        isFirst = false,
        isLast = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalAppDimensions.current.spacing.card),
        ) {
            Text(
                text = stringResource(R.string.wset_bg_activity_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isUnrestricted) {
                    stringResource(R.string.wset_bg_activity_unrestricted)
                } else {
                    stringResource(R.string.wset_bg_activity_restricted)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun WidgetScreenPreview() {
    AppTheme(darkTheme = true, useDynamicColor = false) {
        // Preview with mock data - can't use real PayablesApplication in preview
        val mockPayables = listOf(
            Payable.create(
                id = "preview-1",
                title = "Netflix",
                amount = "15.99",
                billingDate = LocalDate.now().plusDays(1),
                currency = "EUR",
                billingCycle = "Monthly",
            ),
            Payable.create(
                id = "preview-2",
                title = "Spotify",
                amount = "9.99",
                billingDate = LocalDate.now().plusDays(3),
                currency = "EUR",
                billingCycle = "Monthly",
            ),
        )
        WidgetLivePreviewStandalone(
            payables = mockPayables,
            widgetSize = WidgetSize.FourByTwo,
            textColor = Color.White,
            cardColor = Color(0xFF2D2D2D),
            showTomorrow = true,
            showUpcoming = true,
            showPayablesCount = true,
            mainCurrency = "EUR",
        )
    }
}

@Composable
private fun WidgetLivePreviewStandalone(
    payables: List<Payable>,
    widgetSize: WidgetSize,
    textColor: Color,
    cardColor: Color,
    showTomorrow: Boolean,
    showUpcoming: Boolean,
    showPayablesCount: Boolean,
    mainCurrency: String = "EUR",
    categoryColorsMap: Map<String, Color> = emptyMap(),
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
        categoryColorsMap = categoryColorsMap,
    )
}
