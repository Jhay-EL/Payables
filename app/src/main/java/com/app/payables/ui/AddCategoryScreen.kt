@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.theme.*
import kotlinx.coroutines.flow.flowOf
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCategoryScreen(
    onBack: () -> Unit = {},
    onSave: (CategoryData) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onOpenCustomIcons: () -> Unit = {},
    initialCategory: CategoryData? = null,
    titleText: String = stringResource(if (initialCategory == null) R.string.add_cat_title_add else R.string.add_cat_title_edit),
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    val context = LocalContext.current
    val categoryRepository = remember(context) {
        (context.applicationContext as? PayablesApplication)?.categoryRepository
    }
    val existingCategories by remember(categoryRepository) {
        categoryRepository?.getAllCategories() ?: flowOf(emptyList())
    }.collectAsState(initial = categoryRepository?.cachedCategories ?: emptyList())

    var name by remember(initialCategory) { mutableStateOf(TextFieldValue(initialCategory?.name ?: "")) }
    val primaryColor = MaterialTheme.colorScheme.primary
    var selectedColor by remember(primaryColor, initialCategory) { mutableStateOf(initialCategory?.color ?: primaryColor) }
    var selectedIcon by remember(initialCategory) { mutableStateOf(initialCategory?.icon ?: Icons.Filled.Category) }
    var showCustomColor by remember { mutableStateOf(value = false) }
    var showDefaultIcons by remember { mutableStateOf(value = false) }
    var showSaveWarning by remember { mutableStateOf(value = false) }

    val trimmedName = name.text.trim()
    val isReservedName = trimmedName.equals("Not set", ignoreCase = true)
    val isDuplicateName = trimmedName.isNotEmpty() && existingCategories.any { existing ->
        existing.id != initialCategory?.id && existing.name.trim().equals(trimmedName, ignoreCase = true)
    }
    val nameError: String? = when {
        isReservedName -> stringResource(R.string.add_cat_error_reserved_name)
        isDuplicateName -> stringResource(R.string.add_cat_error_duplicate_name)
        else -> null
    }
    val canSave = trimmedName.isNotEmpty() && nameError == null

    // Change detection logic
    val hasChanges by remember {
        derivedStateOf {
            val originalName = initialCategory?.name ?: ""
            val originalColor = initialCategory?.color ?: primaryColor
            val originalIcon = initialCategory?.icon ?: Icons.Filled.Category

            (name.text.trim() != originalName) ||
                (selectedColor != originalColor) ||
                (selectedIcon != originalIcon)
        }
    }

    var colorOptions by remember {
        mutableStateOf(DefaultCategoryPalette)
    }

    // Handle back button when custom color picker or dialog is open, or check for changes
    BackHandler(enabled = true) {
        when {
            showCustomColor -> showCustomColor = false
            showSaveWarning -> showSaveWarning = false // Dismiss dialog on back
            hasChanges -> showSaveWarning = true
            else -> onBack()
        }
    }

    // Save Action Helper
    val performSave = {
        if (canSave) {
            onSave(
                CategoryData(
                    name = trimmedName,
                    count = if (initialCategory == null) "0" else initialCategory.count,
                    color = selectedColor,
                    icon = selectedIcon,
                    id = initialCategory?.id ?: UUID.randomUUID().toString(),
                ),
            )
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
    ) { show ->
        if (!show) {
            val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
            rememberTitleMagnetEffect(scrollState = scrollState)
            val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
            val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()
            AppTopBarScaffold(
                scrollBehavior = topBarScrollBehavior,
                topBar = {
                    AppCollapsingTopBar(
                        title = titleText,
                        titleTransitionState = titleTransitionState,
                        scrollBehavior = topBarScrollBehavior,
                        onBack = {
                            if (hasChanges) {
                                showSaveWarning = true
                            } else {
                                onBack()
                            }
                        },
                        actions = {
                            AppTextButton(
                                enabled = canSave,
                                onClick = { performSave() },
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(R.string.add_cat_save)) }
                        },
                    )
                },
            ) { paddingValues ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = paddingValues.calculateTopPadding())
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
                        text = titleText,
                        titleTransitionState = titleTransitionState,
                    )

                    // Category Preview
                    Text(stringResource(R.string.add_cat_preview), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    CategoryPreviewCard(
                        name = name.text,
                        color = selectedColor,
                        icon = selectedIcon,
                    )

                    Spacer(Modifier.height(32.dp))

                    // Name input
                    Text(stringResource(R.string.add_cat_label_name), style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = nameError != null,
                        supportingText = nameError?.let { msg -> { Text(msg) } },
                        shape = MaterialTheme.shapes.large,
                        placeholder = { Text(stringResource(R.string.add_cat_placeholder_name)) },
                    )

                    Spacer(Modifier.height(spacing.section))

                    // Icon selection
                    Text(stringResource(R.string.add_cat_label_icon), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    ChangeIconCard(
                        onClick = { showDefaultIcons = true },
                    ) {
                        AppIconBadge(backgroundColor = selectedColor.copy(alpha = 0.18f)) {
                            Icon(selectedIcon, contentDescription = null, tint = selectedColor, modifier = Modifier.size(iconSizes.sm))
                        }
                    }

                    Spacer(Modifier.height(spacing.section))

                    // Icon color (stacked card styled similar to WidgetScreen's Background color)
                    Text(stringResource(R.string.add_cat_label_icon_color), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    OptionCard(
                        title = stringResource(R.string.add_cat_default_color),
                        isFirst = true,
                        isLast = false,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            colorOptions.forEach { option ->
                                val isSelected = option.value == selectedColor.value
                                val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(option, RoundedCornerShape(percent = 50))
                                        .border(2.dp, borderColor, RoundedCornerShape(percent = 50))
                                        .clickable { selectedColor = option },
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    colorOptions = List(5) {
                                        val hue = (0..360).random().toFloat()
                                        Color.hsv(hue, 0.75f, 0.95f)
                                    }
                                },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Filled.Casino, contentDescription = stringResource(R.string.add_cat_cd_shuffle_colors))
                            }
                        }
                    }

                    OptionCard(
                        title = stringResource(R.string.add_cat_custom_icon_color),
                        isFirst = false,
                        isLast = true,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            AppButton(
                                onClick = { showCustomColor = true },
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(R.string.add_cat_choose_color)) }
                        }
                    }

                    Spacer(Modifier.height(appBarScreenBottomPadding()))
                        }
                    }
                }
            }

            // Default icons bottom sheet
            if (showDefaultIcons) {
                AppModalBottomSheet(
                    onDismissRequest = { showDefaultIcons = false },
                    shape = topSheetShape(radii.sheetTop),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    dragHandle = { BottomSheetDefaults.DragHandle() },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.md)
                            .padding(bottom = spacing.lg),
                    ) {
                        Text(
                            text = stringResource(R.string.add_cat_default_icons_title),
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.add_cat_default_icons_subtitle),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Spacer(modifier = Modifier.height(spacing.section))

                        val defaultIcons = listOf(
                            Icons.Filled.Category,
                            Icons.Filled.PlayArrow,
                            Icons.Filled.Cloud,
                            Icons.Filled.Home,
                            Icons.Filled.Phone,
                            Icons.Filled.AccountBalance,
                            Icons.Filled.ShoppingCart,
                            Icons.Filled.Security,
                            Icons.Filled.FitnessCenter,
                            Icons.Filled.Fastfood,
                            Icons.Filled.DirectionsCar,
                            Icons.Filled.Pets,
                            Icons.Filled.School,
                            Icons.Filled.SportsEsports,
                            Icons.Filled.Work,
                            Icons.Filled.Wifi,
                            Icons.Filled.MusicNote,
                            Icons.Filled.Book,
                            Icons.Filled.Flight,
                            Icons.Filled.Restaurant,
                        )

                        val rows = defaultIcons.chunked(5)
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            rows.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    row.forEach { icon ->
                                        val isSelected = icon == selectedIcon
                                        val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .background(selectedColor.copy(alpha = 0.18f), RoundedCornerShape(percent = 50))
                                                .border(2.dp, borderColor, RoundedCornerShape(percent = 50))
                                                .clickable {
                                                    selectedIcon = icon
                                                    showDefaultIcons = false
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(icon, contentDescription = null, tint = selectedColor, modifier = Modifier.size(24.dp))
                                        }
                                    }
                                    if (row.size < 5) {
                                        repeat(5 - row.size) {
                                            Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(spacing.section))

                        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        Spacer(Modifier.height(bottomInset + spacing.navBarContentBottomMargin))
                    }
                }
            }
        } else {
            CustomColorScreen(
                onBack = { showCustomColor = false },
                onPick = { c -> selectedColor = c },
                showPreview = false,
            )
        }
    }

    if (showSaveWarning) {
        AppAlertDialog(
            onDismissRequest = { showSaveWarning = false },
            title = { Text(stringResource(R.string.add_cat_unsaved_title)) },
            text = { Text(stringResource(R.string.add_cat_unsaved_message)) },
            confirmButton = {
                AppTextButton(
                    enabled = canSave,
                    onClick = {
                        showSaveWarning = false
                        performSave()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.add_cat_save))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = {
                        showSaveWarning = false
                        onBack()
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.add_cat_discard))
                }
            },
        )
    }
}

@Composable
private fun ChangeIconCard(
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
) {
    AppGroupedCard(
        onClick = onClick,
        isFirst = true,
        isLast = true,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalAppDimensions.current.spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.add_cat_change_icon_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.add_cat_change_icon_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun OptionCard(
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

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun AddCategoryScreenPreview() {
    AppTheme {
        AddCategoryScreen()
    }
}

@Composable
private fun CategoryPreviewCard(
    name: String,
    color: Color,
    icon: ImageVector,
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    AppGroupedStaticCard(
        isFirst = true,
        isLast = true,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Category icon
            AppIconBadge(backgroundColor = color.copy(alpha = 0.18f)) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(iconSizes.sm),
                    tint = color,
                )
            }

            // Category Name
            Text(
                text = name.ifBlank { stringResource(R.string.add_cat_preview_name_placeholder) },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            )

            // Count badge (mock)
            Box(
                modifier = Modifier
                    .background(
                        color.copy(alpha = 0.18f),
                        RoundedCornerShape(radii.badge),
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "0",
                    style = MaterialTheme.typography.labelLarge,
                    color = color,
                )
            }
        }
    }
}
