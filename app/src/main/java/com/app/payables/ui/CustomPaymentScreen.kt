@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.R
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.theme.*
import kotlinx.coroutines.launch

@Composable
fun CustomPaymentScreen(
    customPaymentMethodRepository: CustomPaymentMethodRepository? = null,
    onSave: (CustomPaymentMethod) -> Unit = { (_) -> },
    onCancel: () -> Unit = {},
    onDelete: () -> Unit = {},
    editingPaymentMethod: CustomPaymentMethod? = null, // Optional parameter for editing
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val coroutineScope = rememberCoroutineScope()
    var showDeleteDialog by remember { mutableStateOf(value = false) }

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
        mutableStateOf(editingPaymentMethod?.colorValue?.let { Color(it.toULong()) } ?: brandPrimary)
    }

    // Available icons for payment methods
    val paymentIcons = listOf(
        "CreditCard" to Icons.Filled.CreditCard,
        "AccountBalance" to Icons.Filled.AccountBalance,
        "Money" to Icons.Filled.Money,
        "Savings" to Icons.Filled.Savings,
        "Home" to Icons.Filled.Home,
        "Business" to Icons.Filled.Business,
        "LocalAtm" to Icons.Filled.LocalAtm,
    )

    var isProcessing by remember { mutableStateOf(value = false) }
    val trimmedName = paymentMethodName.text.trim()
    val canSave = !isProcessing &&
        trimmedName.isNotBlank() &&
        !trimmedName.equals("Custom", ignoreCase = true) &&
        !trimmedName.equals("Not set", ignoreCase = true) &&
        lastFourDigits.text.isNotBlank()

    // Save custom payment method to database
    fun saveCustomPaymentMethod() {
        if (isProcessing) return
        if ((customPaymentMethodRepository != null) && canSave) {
            isProcessing = true
            coroutineScope.launch {
                try {
                    if (isEditing) {
                        // Update existing payment method
                        val updatedMethod = editingPaymentMethod.copy(
                            name = trimmedName,
                            lastFourDigits = lastFourDigits.text.trim(),
                            iconName = selectedIcon,
                            colorValue = selectedColor.value.toLong(),
                            updatedAt = System.currentTimeMillis(),
                        )
                        customPaymentMethodRepository.updateCustomPaymentMethod(updatedMethod)
                        onSave(updatedMethod)
                    } else {
                        // Create new payment method
                        val customPaymentMethod = CustomPaymentMethod.create(
                            name = trimmedName,
                            lastFourDigits = lastFourDigits.text.trim(),
                            iconName = selectedIcon,
                            colorValue = selectedColor.value.toLong(),
                        )
                        customPaymentMethodRepository.insertCustomPaymentMethod(customPaymentMethod)
                        onSave(customPaymentMethod)
                    }
                } catch (_: Exception) {
                    // Handle error - in a real app you might show a snack bar or dialog
                } finally {
                    isProcessing = false
                }
            }
        } else {
            // If no repository, just call the callback (for preview/testing)
            if (isEditing) {
                val updatedMethod = editingPaymentMethod.copy(
                    name = trimmedName,
                    lastFourDigits = lastFourDigits.text.trim(),
                    iconName = selectedIcon,
                    colorValue = selectedColor.value.toLong(),
                )
                onSave(updatedMethod)
            } else {
                val customPaymentMethod = CustomPaymentMethod.create(
                    name = trimmedName,
                    lastFourDigits = lastFourDigits.text.trim(),
                    iconName = selectedIcon,
                    colorValue = selectedColor.value.toLong(),
                )
                onSave(customPaymentMethod)
            }
        }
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
                        Text(stringResource(R.string.custom_pay_save))
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .imePadding()
                .padding(horizontal = spacing.md)
                .verticalScroll(
                    state = scrollState,
                    flingBehavior = titleFlingBehavior,
                ),
        ) {
            AppHeroTitle(
                text = screenTitle,
                titleTransitionState = titleTransitionState,
            )

            // Live Card Preview
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    AppIconBadge(
                        backgroundColor = MaterialTheme.colorScheme.primary,
                        size = 46.dp,
                    ) {
                        Icon(
                            imageVector = paymentMethodIconFor(selectedIcon),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = paymentMethodName.text.trim().ifBlank {
                                stringResource(R.string.custom_pay_preview_placeholder_name)
                            },
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "•••• ${lastFourDigits.text.trim().ifBlank { stringResource(R.string.custom_pay_preview_placeholder_digits) }}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(spacing.section))

            // Card Details Section Header
            AppSectionHeader(
                text = stringResource(R.string.custom_pay_section_card_details),
                bottomPadding = spacing.card,
            )

            // Payment Method Name
            OutlinedTextField(
                value = paymentMethodName,
                onValueChange = { paymentMethodName = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.custom_pay_label_name)) },
                placeholder = { Text(stringResource(R.string.custom_pay_placeholder_name)) },
                leadingIcon = { Icon(Icons.Filled.CreditCard, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
            )

            Spacer(Modifier.height(spacing.md))

            // Last 4 Digits
            OutlinedTextField(
                value = lastFourDigits,
                onValueChange = { newValue ->
                    val filtered = newValue.text.filter { it.isDigit() }
                    val cleanText = if (filtered.length <= 4) filtered else filtered.take(4)
                    lastFourDigits = TextFieldValue(cleanText, selection = TextRange(cleanText.length))
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.custom_pay_label_last_four)) },
                placeholder = { Text(stringResource(R.string.custom_pay_placeholder_last_four)) },
                leadingIcon = { Icon(Icons.Filled.Tag, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )

            Spacer(Modifier.height(spacing.section))

            // Choose Icon Section Header
            AppSectionHeader(
                text = stringResource(R.string.custom_pay_section_choose_icon),
                bottomPadding = spacing.card,
            )

            Text(
                text = stringResource(R.string.custom_pay_choose_icon_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.md),
            )

            // Icon grid with proper theme styling
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                paymentIcons.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { (iconName, iconVector) ->
                            val isSelected = selectedIcon == iconName
                            val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            val backgroundColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else LocalDashboardTheme.current.cardContainerColor

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(radii.sm))
                                    .background(backgroundColor)
                                    .border(2.dp, borderColor, RoundedCornerShape(radii.sm))
                                    .clickable { selectedIcon = iconName }
                                    .padding(spacing.sm),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = iconVector,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(iconSizes.md),
                                )
                            }
                        }
                        if (row.size < 4) repeat(4 - row.size) {
                            Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                        }
                    }
                }
            }

            Spacer(Modifier.height(spacing.section))

            if (isEditing) {
                Spacer(Modifier.height(spacing.section))
                AppButton(
                    onClick = { showDeleteDialog = true },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.custom_pay_delete),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }

            // Bottom edge-to-edge clearance
            Spacer(Modifier.height(appBarScreenBottomPadding()))
        }
    }

    if (showDeleteDialog) {
        AppAlertDialog(
            onDismissRequest = { showDeleteDialog = false },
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

    // Handle system back button
    BackHandler(enabled = true) { onCancel() }
}

@Preview(showBackground = true, name = "Add Custom Payment Method", heightDp = 1500)
@Composable
private fun CustomPaymentScreenPreview() {
    AppTheme {
        CustomPaymentScreen()
    }
}

@Preview(showBackground = true, name = "Edit Custom Payment Method", heightDp = 1500)
@Composable
private fun CustomPaymentScreenEditPreview() {
    AppTheme {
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
