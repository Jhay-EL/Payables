@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.app.payables.theme.*
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCategoryScreen(
    onBack: () -> Unit = {},
    onSave: (CategoryData) -> Unit = {},
    onOpenCustomIcons: () -> Unit = {},
    initialCategory: CategoryData? = null,
    titleText: String = if (initialCategory == null) "Add Category" else "Edit Category"
) {
    val dims = LocalAppDimensions.current
    val titleState = rememberCollapsingTitleState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    var name by remember(initialCategory) { mutableStateOf(TextFieldValue(initialCategory?.name ?: "")) }
    val primaryColor = MaterialTheme.colorScheme.primary
    var selectedColor by remember(primaryColor, initialCategory) { mutableStateOf(initialCategory?.color ?: primaryColor) }
    var selectedIcon by remember(initialCategory) { mutableStateOf(initialCategory?.icon ?: Icons.Filled.Category) }
    var showCustomColor by remember { mutableStateOf(false) }
    var showDefaultIcons by remember { mutableStateOf(false) }
    var showSaveWarning by remember { mutableStateOf(false) }

    // Change detection logic
    val hasChanges by remember {
        derivedStateOf {
            val originalName = initialCategory?.name ?: ""
            val originalColor = initialCategory?.color ?: primaryColor
            val originalIcon = initialCategory?.icon ?: Icons.Filled.Category

            name.text.trim() != originalName ||
            selectedColor != originalColor ||
            selectedIcon != originalIcon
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
        if (name.text.isNotBlank()) {
            onSave(
                CategoryData(
                    name = name.text.trim(),
                    count = if (initialCategory == null) "0" else initialCategory.count,
                    color = selectedColor,
                    icon = selectedIcon,
                    id = initialCategory?.id ?: UUID.randomUUID().toString()
                )
            )
        }
    }

    // Use Crossfade to eliminate transition glitches
    Crossfade(
        targetState = showCustomColor,
        animationSpec = tween(durationMillis = 250),
        modifier = Modifier.fillMaxSize()
    ) { show ->
        if (!show) {
            Scaffold(
                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                topBar = {
                    AppCollapsingTopBar(
                        title = titleText,
                        topBarAlpha = titleState.topBarAlpha,
                        scrollBehavior = scrollBehavior,
                        onBack = {
                            if (hasChanges) {
                                showSaveWarning = true
                            } else {
                                onBack()
                            }
                        },
                        actions = {
                            val canSave = name.text.isNotBlank()
                            TextButton(
                                enabled = canSave,
                                onClick = { performSave() },
                                shapes = ButtonDefaults.shapes(),
                            ) { Text("Save") }
                        }
                    )
                }
            ) { paddingValues ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .padding(horizontal = dims.spacing.md)
                        .verticalScroll(rememberScrollState())
                ) {
                    AppHeroTitle(
                        text = titleText,
                        state = titleState,
                    )

                    // Category Preview
                    Text("Preview", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    CategoryPreviewCard(
                        name = name.text,
                        color = selectedColor,
                        icon = selectedIcon
                    )

                    Spacer(Modifier.height(32.dp))

                    // Name input
                    Text("Category name", style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        placeholder = { Text("e.g. Entertainment") }
                    )

                    Spacer(Modifier.height(dims.spacing.section))

                    // Icon selection
                    Text("Icon", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    ChoiceCard(
                        title = "Change icon",
                        description = "Pick from built-in icons",
                        isFirst = true,
                        isLast = true,
                        onClick = {
                            showDefaultIcons = true
                        },
                        leading = {
                            AppIconBadge(backgroundColor = selectedColor.copy(alpha = 0.18f)) {
                                Icon(selectedIcon, contentDescription = null, tint = selectedColor, modifier = Modifier.size(dims.iconSizes.sm))
                            }
                        }
                    )

                    Spacer(Modifier.height(dims.spacing.section))

                    // Icon color (stacked card styled similar to WidgetScreen's Background color)
                    Text("Choose icon color", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    OptionCard(
                        title = "Default color",
                        isFirst = true,
                        isLast = false
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            colorOptions.forEach { option ->
                                val isSelected = option.value == selectedColor.value
                                val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(option, RoundedCornerShape(percent = 50))
                                        .border(2.dp, borderColor, RoundedCornerShape(percent = 50))
                                        .clickable { selectedColor = option }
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
                                Icon(Icons.Filled.Casino, contentDescription = "Shuffle colors")
                            }
                        }
                    }

                    OptionCard(
                        title = "Custom icon color",
                        isFirst = false,
                        isLast = true
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { showCustomColor = true },
                                shapes = ButtonDefaults.shapes(),
                            ) { Text("Choose color") }
                        }
                    }

                    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    Spacer(Modifier.height(bottomInset + dims.spacing.navBarContentBottomMargin))
                }
            }

            // Default icons bottom sheet
            if (showDefaultIcons) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showDefaultIcons = false },
                    sheetState = sheetState,
                    shape = topSheetShape(LocalAppDimensions.current.radii.sheetTop),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    dragHandle = { BottomSheetDefaults.DragHandle() },
                ) {
                    val dimsSheet = LocalAppDimensions.current
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = dimsSheet.spacing.md)
                            .padding(bottom = dimsSheet.spacing.lg)
                    ) {
                        Text(
                            text = "Default icons",
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Choose a category icon",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(dimsSheet.spacing.section))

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
                            Icons.Filled.Restaurant
                        )

                        val rows = defaultIcons.chunked(5)
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            rows.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                                            contentAlignment = Alignment.Center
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

                        Spacer(Modifier.height(dimsSheet.spacing.section))

                        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        Spacer(Modifier.height(bottomInset + dimsSheet.spacing.navBarContentBottomMargin))
                    }
                }
            }
        } else {
            CustomColorScreen(
                onBack = { showCustomColor = false },
                onPick = { c -> selectedColor = c },
                showPreview = false
            )
        }
    }

    if (showSaveWarning) {
        AlertDialog(
            onDismissRequest = { showSaveWarning = false },
            title = { Text("Unsaved changes") },
            text = { Text("Do you want to save this changes?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSaveWarning = false
                        performSave()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSaveWarning = false
                        onBack()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceCard(
    title: String,
    description: String? = null,
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    leading: @Composable (() -> Unit)? = null
) {
    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalAppDimensions.current.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) {
                leading()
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
                if (description != null) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionCard(
    title: String,
    isFirst: Boolean,
    isLast: Boolean,
    content: @Composable ColumnScope.() -> Unit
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
    icon: ImageVector
) {
    val dims = LocalAppDimensions.current
    val dashboardTheme = LocalDashboardTheme.current
    AppGroupedStaticCard(
        isFirst = true,
        isLast = true,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dims.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Category icon
            AppIconBadge(backgroundColor = color.copy(alpha = 0.18f)) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(dims.iconSizes.sm),
                    tint = color
                )
            }

            // Category Name
            Text(
                text = name.ifBlank { "Category Name" },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
            )

            // Count badge (mock)
            Box(
                modifier = Modifier
                    .background(
                        color.copy(alpha = 0.18f),
                        RoundedCornerShape(dims.radii.badge)
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "0",
                    style = MaterialTheme.typography.labelLarge,
                    color = color
                )
            }
        }
    }
}
