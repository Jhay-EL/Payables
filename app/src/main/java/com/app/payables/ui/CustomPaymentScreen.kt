@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.R
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.theme.*
import com.app.payables.util.storedColorToComposeColor
import kotlinx.coroutines.launch
import java.util.Locale

private val PaymentMethodIcons: List<Pair<String, ImageVector>> = listOf(
    "CreditCard" to Icons.Filled.CreditCard,
    "AccountBalance" to Icons.Filled.AccountBalance,
    "Money" to Icons.Filled.Money,
    "Savings" to Icons.Filled.Savings,
    "Home" to Icons.Filled.Home,
    "Business" to Icons.Filled.Business,
    "LocalAtm" to Icons.Filled.LocalAtm,
)

@Composable
fun CustomPaymentScreen(
    customPaymentMethodRepository: CustomPaymentMethodRepository? = null,
    onSave: (CustomPaymentMethod) -> Unit = { (_) -> },
    onCancel: () -> Unit = {},
    onDelete: () -> Unit = {},
    editingPaymentMethod: CustomPaymentMethod? = null, // Optional parameter for editing
) {
    val (spacing, _, iconSizes) = LocalAppDimensions.current
    val coroutineScope = rememberCoroutineScope()
    var showDeleteDialog by remember { mutableStateOf(value = false) }
    var showCustomColor by remember { mutableStateOf(value = false) }

    // Determine if we're editing or creating
    val isEditing = editingPaymentMethod != null
    val screenTitle = stringResource(R.string.custom_pay_title)

    // Form state with TextFieldValue for better text handling - pre-populate if editing
    var paymentMethodName by remember(editingPaymentMethod) {
        mutableStateOf(TextFieldValue(editingPaymentMethod?.name ?: ""))
    }
    var lastFourDigits by remember(editingPaymentMethod) {
        mutableStateOf(TextFieldValue(editingPaymentMethod?.lastFourDigits ?: ""))
    }
    var selectedIcon by remember(editingPaymentMethod) {
        mutableStateOf(editingPaymentMethod?.iconName ?: "CreditCard")
    }
    var selectedColor by remember(editingPaymentMethod) {
        mutableStateOf(editingPaymentMethod?.colorValue?.let(::storedColorToComposeColor) ?: brandPrimary)
    }
    var colorOptions by remember {
        mutableStateOf(DefaultCategoryPalette)
    }

    var isProcessing by remember { mutableStateOf(value = false) }
    val trimmedName = paymentMethodName.text.trim()
    val isReservedNotSet = trimmedName.equals("Not set", ignoreCase = true)
    val isReservedCustom = trimmedName.equals("Custom", ignoreCase = true)
    val canSave = !isProcessing &&
        trimmedName.isNotBlank() &&
        !isReservedNotSet &&
        !isReservedCustom &&
        lastFourDigits.text.isNotBlank()

    // Save custom payment method to database
    fun saveCustomPaymentMethod() {
        if (isProcessing || !canSave) return
        val digits = lastFourDigits.text.trim()
        val colorLong = selectedColor.value.toLong()
        if (customPaymentMethodRepository != null) {
            isProcessing = true
            coroutineScope.launch {
                try {
                    if (isEditing) {
                        val updatedMethod = editingPaymentMethod.copy(
                            name = trimmedName,
                            lastFourDigits = digits,
                            iconName = selectedIcon,
                            colorValue = colorLong,
                            updatedAt = System.currentTimeMillis(),
                        )
                        customPaymentMethodRepository.updateCustomPaymentMethod(updatedMethod)
                        onSave(updatedMethod)
                    } else {
                        val customPaymentMethod = CustomPaymentMethod.create(
                            name = trimmedName,
                            lastFourDigits = digits,
                            iconName = selectedIcon,
                            colorValue = colorLong,
                        )
                        customPaymentMethodRepository.insertCustomPaymentMethod(customPaymentMethod)
                        onSave(customPaymentMethod)
                    }
                } catch (_: Exception) {
                    // Repository error handled gracefully
                } finally {
                    isProcessing = false
                }
            }
        } else {
            val result = if (isEditing) {
                editingPaymentMethod.copy(
                    name = trimmedName,
                    lastFourDigits = digits,
                    iconName = selectedIcon,
                    colorValue = colorLong,
                )
            } else {
                CustomPaymentMethod.create(
                    name = trimmedName,
                    lastFourDigits = digits,
                    iconName = selectedIcon,
                    colorValue = colorLong,
                )
            }
            onSave(result)
        }
    }

    val scrollState = rememberScrollState()

    AnimatedContent(
        targetState = showCustomColor,
        transitionSpec = AppTransitions.subScreenSharedAxisHorizontal(
            isForward = { initial, target -> !initial && target },
        ),
        contentKey = { it },
        modifier = Modifier.fillMaxSize(),
        label = "customPaymentSubScreen",
    ) { showingColorPicker ->
        if (!showingColorPicker) {
            val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
            rememberTitleMagnetEffect(scrollState = scrollState)
            val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
            val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

            AppTopBarScaffold(
                scrollBehavior = topBarScrollBehavior,
                topBar = {
                    AppCollapsingTopBar(
                        title = screenTitle,
                        titleTransitionState = titleTransitionState,
                        scrollBehavior = topBarScrollBehavior,
                        onBack = onCancel,
                        actions = {
                            AppTextButton(
                                onClick = { saveCustomPaymentMethod() },
                                shapes = ButtonDefaults.shapes(),
                                enabled = canSave,
                            ) {
                                if (isProcessing) {
                                    AppLoadingIndicator(
                                        modifier = Modifier.size(iconSizes.md),
                                    )
                                } else {
                                    Text(stringResource(R.string.custom_pay_save))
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
                                .padding(horizontal = spacing.md),
                        ) {
                            AppHeroTitle(
                                text = screenTitle,
                                titleTransitionState = titleTransitionState,
                            )

                            // Live Expressive Payment Card Preview
                            PaymentMethodPreviewCard(
                                name = trimmedName,
                                lastFourDigits = lastFourDigits.text.trim(),
                                iconName = selectedIcon,
                                accentColor = selectedColor,
                            )

                            Spacer(Modifier.height(spacing.section))

                            // Card Details Section
                            AppSectionHeader(
                                text = stringResource(R.string.custom_pay_section_card_details),
                                bottomPadding = spacing.cardToHeader,
                            )

                            AppGroupedStaticCard(
                                isFirst = true,
                                isLast = true,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.card),
                                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                                ) {
                                    OutlinedTextField(
                                        value = paymentMethodName,
                                        onValueChange = { paymentMethodName = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text(stringResource(R.string.custom_pay_label_name)) },
                                        placeholder = { Text(stringResource(R.string.custom_pay_placeholder_name)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = paymentMethodIconFor(selectedIcon),
                                                contentDescription = null,
                                            )
                                        },
                                        trailingIcon = if (paymentMethodName.text.isNotEmpty()) {
                                            {
                                                IconButton(
                                                    onClick = { paymentMethodName = TextFieldValue("") },
                                                    shapes = IconButtonDefaults.shapes(),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Close,
                                                        contentDescription = stringResource(R.string.add_payable_cd_clear),
                                                    )
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                        isError = isReservedNotSet,
                                        supportingText = if (isReservedNotSet) {
                                            { Text(stringResource(R.string.add_cat_error_reserved_name)) }
                                        } else {
                                            null
                                        },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.large,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Words,
                                            imeAction = ImeAction.Next,
                                        ),
                                    )

                                    OutlinedTextField(
                                        value = lastFourDigits,
                                        onValueChange = { newValue ->
                                            val cleanText = newValue.text.filter(Char::isDigit).take(4)
                                            lastFourDigits = TextFieldValue(
                                                text = cleanText,
                                                selection = TextRange(cleanText.length),
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text(stringResource(R.string.custom_pay_label_last_four)) },
                                        placeholder = { Text(stringResource(R.string.custom_pay_placeholder_last_four)) },
                                        leadingIcon = { Icon(Icons.Filled.Tag, contentDescription = null) },
                                        prefix = {
                                            Text(
                                                text = "•••• ",
                                                style = MaterialTheme.typography.bodyLarge.withTabularNumbers(),
                                            )
                                        },
                                        trailingIcon = if (lastFourDigits.text.isNotEmpty()) {
                                            {
                                                IconButton(
                                                    onClick = { lastFourDigits = TextFieldValue("") },
                                                    shapes = IconButtonDefaults.shapes(),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Close,
                                                        contentDescription = stringResource(R.string.add_payable_cd_clear),
                                                    )
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                        supportingText = {
                                            Text(
                                                text = "${lastFourDigits.text.length}/4",
                                                style = MaterialTheme.typography.bodySmall.withTabularNumbers(),
                                            )
                                        },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.large,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Number,
                                            imeAction = ImeAction.Done,
                                        ),
                                    )
                                }
                            }

                            Spacer(Modifier.height(spacing.section))

                            // Choose Icon Section
                            AppSectionHeader(
                                text = stringResource(R.string.custom_pay_section_choose_icon),
                                bottomPadding = spacing.cardToHeader,
                            )

                            AppGroupedStaticCard(
                                isFirst = true,
                                isLast = true,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.card),
                                ) {
                                    Text(
                                        text = stringResource(R.string.custom_pay_choose_icon_subtitle),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = spacing.md),
                                    )

                                    PaymentIconGrid(
                                        selectedIcon = selectedIcon,
                                        onSelectIcon = { selectedIcon = it },
                                    )
                                }
                            }

                            Spacer(Modifier.height(spacing.section))

                            // Accent Color Section
                            AppSectionHeader(
                                text = stringResource(R.string.add_payable_color_title),
                                bottomPadding = spacing.cardToHeader,
                            )

                            AppGroupedStaticCard(
                                isFirst = true,
                                isLast = false,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.card),
                                ) {
                                    Text(
                                        text = stringResource(R.string.add_cat_default_color),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        colorOptions.forEach { option ->
                                            PaymentColorSwatch(
                                                color = option,
                                                isSelected = option.toArgb() == selectedColor.toArgb(),
                                                onClick = { selectedColor = option },
                                            )
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        AppIconButton(
                                            onClick = {
                                                colorOptions = List(5) {
                                                    val hue = (0..360).random().toFloat()
                                                    Color.hsv(hue, 0.75f, 0.92f)
                                                }
                                            },
                                            shapes = IconButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Casino,
                                                contentDescription = stringResource(R.string.add_cat_cd_shuffle_colors),
                                            )
                                        }
                                    }
                                }
                            }

                            val hexCode = remember(selectedColor) {
                                String.format(Locale.US, "#%06X", selectedColor.toArgb() and 0xFFFFFF)
                            }
                            AppGroupedCard(
                                onClick = { showCustomColor = true },
                                isFirst = false,
                                isLast = true,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(spacing.card),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                                ) {
                                    AppIconBadge(backgroundColor = selectedColor) {
                                        Icon(
                                            imageVector = Icons.Filled.Palette,
                                            contentDescription = null,
                                            tint = contrastColorsFor(selectedColor).iconTint,
                                            modifier = Modifier.size(iconSizes.sm),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.custom_color_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = hexCode,
                                            style = MaterialTheme.typography.bodyMedium.withTabularNumbers(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            if (isEditing) {
                                Spacer(Modifier.height(spacing.section))
                                AppButton(
                                    onClick = { showDeleteDialog = true },
                                    enabled = !isProcessing,
                                    shapes = ButtonDefaults.shapes(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(iconSizes.sm),
                                    )
                                    Spacer(Modifier.width(spacing.sm))
                                    Text(
                                        text = stringResource(R.string.custom_pay_delete),
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                    )
                                }
                            }

                            // Bottom edge-to-edge clearance
                            Spacer(Modifier.height(appBarScreenBottomPadding()))
                        }
                    }
                }
            }
        } else {
            CustomColorScreen(
                onBack = { showCustomColor = false },
                onPick = { picked -> selectedColor = picked },
                initialColor = selectedColor,
                showPreview = false,
            )
        }
    }

    if (showDeleteDialog) {
        AppAlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text(stringResource(R.string.custom_pay_delete_title)) },
            text = { Text(stringResource(R.string.custom_pay_delete_message, editingPaymentMethod?.name.orEmpty())) },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        if (isProcessing) return@AppTextButton
                        showDeleteDialog = false
                        editingPaymentMethod?.let { method ->
                            isProcessing = true
                            coroutineScope.launch {
                                try {
                                    customPaymentMethodRepository?.deleteCustomPaymentMethod(method)
                                    onDelete()
                                } finally {
                                    isProcessing = false
                                }
                            }
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.custom_pay_delete))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { showDeleteDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.custom_pay_cancel))
                }
            },
        )
    }

    BackHandler(enabled = true) {
        when {
            showCustomColor -> showCustomColor = false
            showDeleteDialog -> showDeleteDialog = false
            else -> onCancel()
        }
    }
}

@Composable
private fun PaymentMethodPreviewCard(
    name: String,
    lastFourDigits: String,
    iconName: String,
    accentColor: Color,
) {
    val (spacing, radii) = LocalAppDimensions.current
    val isDarkTheme = LocalIsDarkTheme.current
    val baseCardColor = LocalDashboardTheme.current.cardContainerColor

    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "previewAccentColor",
    )
    val previewContainerColor = remember(baseCardColor, animatedAccent, isDarkTheme) {
        lerp(baseCardColor, animatedAccent, if (isDarkTheme) 0.22f else 0.14f)
    }
    val badgeContrast = contrastColorsFor(animatedAccent)
    val displayDigits = lastFourDigits.ifBlank {
        stringResource(R.string.custom_pay_preview_placeholder_digits)
    }

    AppGroupedStaticCard(
        isFirst = true,
        isLast = true,
        containerColor = previewContainerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconBadge(
                    backgroundColor = animatedAccent,
                    size = 52.dp,
                    cornerRadius = radii.badge,
                ) {
                    val motionScheme = MaterialTheme.motionScheme
                    AnimatedContent(
                        targetState = iconName,
                        transitionSpec = {
                            (scaleIn(
                                initialScale = 0.82f,
                                animationSpec = motionScheme.fastSpatialSpec(),
                            ) + fadeIn(
                                animationSpec = motionScheme.defaultEffectsSpec(),
                            )) togetherWith (scaleOut(
                                targetScale = 0.82f,
                                animationSpec = motionScheme.fastSpatialSpec(),
                            ) + fadeOut(
                                animationSpec = motionScheme.defaultEffectsSpec(),
                            ))
                        },
                        label = "previewIconSwap",
                    ) { targetIcon ->
                        Icon(
                            imageVector = paymentMethodIconFor(targetIcon),
                            contentDescription = null,
                            tint = badgeContrast.iconTint,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDarkTheme) 0.42f else 0.72f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    ),
                ) {
                    Text(
                        text = "•••• $displayDigits",
                        style = MaterialTheme.typography.labelLargeEmphasized.withTabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            Spacer(Modifier.height(spacing.md))

            Text(
                text = name.ifBlank {
                    stringResource(R.string.custom_pay_preview_placeholder_name)
                },
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = if (name.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(animatedAccent),
                )
                Text(
                    text = stringResource(R.string.custom_pay_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PaymentIconGrid(
    selectedIcon: String,
    onSelectIcon: (String) -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        PaymentMethodIcons.chunked(4).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                modifier = Modifier.fillMaxWidth(),
            ) {
                row.forEach { (iconName, iconVector) ->
                    PaymentIconTile(
                        iconVector = iconVector,
                        isSelected = selectedIcon == iconName,
                        onClick = { onSelectIcon(iconName) },
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f),
                    )
                }
                if (row.size < 4) {
                    repeat(4 - row.size) {
                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentIconTile(
    iconVector: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val cornerRadius by animateDpAsState(
        targetValue = when {
            isPressed -> radii.groupPressed
            isSelected -> radii.extraLargeIncreased
            else -> radii.lg
        },
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "iconTileCorner",
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "iconTileScale",
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "iconTileContainer",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "iconTileBorder",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "iconTileTint",
    )

    val tileShape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(tileShape)
            .background(containerColor, tileShape)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = borderColor,
                shape = tileShape,
            )
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick,
            )
            .padding(spacing.sm),
    ) {
        Icon(
            imageVector = iconVector,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .size(iconSizes.md)
                .align(Alignment.Center),
        )

        AnimatedVisibility(
            visible = isSelected,
            enter = scaleIn(
                initialScale = 0.5f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            ) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = scaleOut(
                targetScale = 0.5f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            ) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier.align(Alignment.TopEnd),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

@Composable
private fun PaymentColorSwatch(
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val swatchSize = LocalAppDimensions.current.cardDimensions.categorySwatchSize
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.88f
            isSelected -> 1.08f
            else -> 1f
        },
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "paymentSwatchScale",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "paymentSwatchBorder",
    )

    Box(
        modifier = Modifier
            .size(swatchSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(color, CircleShape)
            .border(
                width = if (isSelected) 2.5.dp else 1.5.dp,
                color = borderColor,
                shape = CircleShape,
            )
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = isSelected,
            enter = scaleIn(
                initialScale = 0.5f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            ) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = scaleOut(
                targetScale = 0.5f,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            ) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = contrastColorsFor(color).iconTint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Preview(showBackground = true, name = "Add Custom Payment Method", heightDp = 1500)
@Composable
private fun CustomPaymentScreenPreview() {
    AppTheme {
        AppBackdropSurface {
            CustomPaymentScreen()
        }
    }
}

@Preview(showBackground = true, name = "Edit Custom Payment Method", heightDp = 1500)
@Composable
private fun CustomPaymentScreenEditPreview() {
    AppTheme {
        AppBackdropSurface {
            CustomPaymentScreen(
                editingPaymentMethod = CustomPaymentMethod.create(
                    name = "My Chase Card",
                    lastFourDigits = "1234",
                    iconName = "CreditCard",
                    colorValue = brandPrimary.value.toLong(),
                ),
            )
        }
    }
}
