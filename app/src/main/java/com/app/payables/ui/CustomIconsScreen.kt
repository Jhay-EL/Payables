@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.app.payables.R
import com.app.payables.data.ImportedIconsStore
import com.app.payables.data.Payable
import com.app.payables.theme.*
import com.app.payables.util.BrandColor
import com.app.payables.util.BrandSearchOutcome
import com.app.payables.util.BrandSearchResult
import com.app.payables.util.LogoKitService
import com.app.payables.util.suppressNextAppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private enum class CustomIconsTabDestination {
    SearchByBrand,
    ImportIcons,
}

private enum class IconSurfaceTone {
    Default,
    LightPlate,
    DarkPlate,
}

private val LightBackdropPlateColor = Color(0xFFEAEFF8)
private val DarkBackdropPlateColor = Color(0xFF1C212C)

@Composable
fun CustomIconsScreen(
    onBack: () -> Unit,
    onPick: (Uri, List<Color>) -> Unit = { _, _ -> },
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val pagerState = rememberPagerState { CustomIconsTabDestination.entries.size }
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    // Shared library state so icons downloaded from Brand Search appear in Import Icons immediately
    var importedIcons by remember { mutableStateOf(ImportedIconsStore.getIcons(context)) }
    var isSelectionMode by remember { mutableStateOf(value = false) }
    var selectedIcons by remember { mutableStateOf(setOf<String>()) }
    var showDeleteDialog by remember { mutableStateOf(value = false) }

    // Top-bar brand search state (morphs TopAppBar into AppSearchTopAppBar)
    var isBrandSearchBarActive by remember { mutableStateOf(value = false) }
    var brandSearchQuery by remember { mutableStateOf("") }
    var brandSearchResults by remember { mutableStateOf<List<BrandSearchResult>>(emptyList()) }
    var isBrandSearchLoading by remember { mutableStateOf(value = false) }
    var isDownloadingLogo by remember { mutableStateOf(value = false) }
    var brandErrorMessage by remember { mutableStateOf<String?>(null) }

    fun triggerBrandSearch() {
        val query = brandSearchQuery.trim()
        if (query.isEmpty() || isBrandSearchLoading || isDownloadingLogo) return
        focusManager.clearFocus()
        isBrandSearchLoading = true
        brandErrorMessage = null
        brandSearchResults = emptyList()
        coroutineScope.launch {
            when (val outcome = LogoKitService.searchBrandsResult(context, query)) {
                is BrandSearchOutcome.Success -> {
                    brandSearchResults = outcome.results
                    if (outcome.results.isEmpty()) {
                        brandErrorMessage = resources.getString(R.string.custom_icon_error_no_logos)
                    }
                }
                is BrandSearchOutcome.NotFound -> {
                    brandErrorMessage = resources.getString(R.string.custom_icon_error_not_found, outcome.domain)
                }
                is BrandSearchOutcome.MissingApiKey -> {
                    brandErrorMessage = resources.getString(R.string.custom_icon_error_missing_key)
                }
                is BrandSearchOutcome.InvalidApiKey -> {
                    brandErrorMessage = resources.getString(R.string.custom_icon_error_invalid_key)
                }
                is BrandSearchOutcome.RateLimitExceeded -> {
                    brandErrorMessage = resources.getString(R.string.custom_icon_error_rate_limit)
                }
                is BrandSearchOutcome.NetworkError -> {
                    brandErrorMessage = resources.getString(R.string.custom_icon_error_network)
                }
                is BrandSearchOutcome.HttpError -> {
                    brandErrorMessage = resources.getString(R.string.custom_icon_error_http, outcome.statusCode)
                }
            }
            isBrandSearchLoading = false
        }
    }

    fun refreshImportedIcons() {
        importedIcons = ImportedIconsStore.getIcons(context)
    }

    fun exitSelectionMode() {
        isSelectionMode = false
        selectedIcons = emptySet()
    }

    fun toggleSelectAll() {
        selectedIcons = if (selectedIcons.size == importedIcons.size) {
            emptySet()
        } else {
            importedIcons.toSet()
        }
        if (selectedIcons.isEmpty()) {
            isSelectionMode = false
        }
    }

    fun deleteSelectedIcons() {
        val toDelete = selectedIcons
        coroutineScope.launch {
            withContext(Dispatchers.IO) {
                toDelete.forEach { iconUri ->
                    ImportedIconsStore.removeIcon(context, iconUri)
                    try {
                        val uri = iconUri.toUri()
                        if (uri.scheme == "file") {
                            File(uri.path ?: "").delete()
                        }
                    } catch (e: Exception) {
                        Log.e("CustomIconsTab", "Failed to delete file: ${e.message}")
                    }
                }
            }
            refreshImportedIcons()
            exitSelectionMode()
        }
    }

    // Exit selection mode / brand search if user switches tabs
    LaunchedEffect(pagerState.currentPage) {
        if ((pagerState.currentPage != CustomIconsTabDestination.ImportIcons.ordinal) && isSelectionMode) {
            exitSelectionMode()
        }
        if ((pagerState.currentPage != CustomIconsTabDestination.SearchByBrand.ordinal) && isBrandSearchBarActive) {
            isBrandSearchBarActive = false
        }
    }

    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()
    val topBarMode = when {
        isSelectionMode -> CustomIconsTopBarMode.Selection
        isBrandSearchBarActive -> CustomIconsTopBarMode.Search
        else -> CustomIconsTopBarMode.Normal
    }

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AnimatedContent(
                targetState = topBarMode,
                transitionSpec = { AppTransitions.contentFade(clipSize = false) },
                label = "CustomIconsTopBarMode",
            ) { mode ->
                when (mode) {
                    CustomIconsTopBarMode.Selection -> {
                        AppCompactTopAppBar(
                            title = stringResource(R.string.custom_icon_selected_count, selectedIcons.size),
                            onBack = { exitSelectionMode() },
                            backContentDescription = stringResource(R.string.custom_icon_cd_cancel_selection),
                            backIcon = Icons.Filled.Close,
                            scrollBehavior = topBarScrollBehavior,
                            colors = appTransparentTopAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                            actions = {
                                if (importedIcons.isNotEmpty()) {
                                    AppIconButton(
                                        onClick = { toggleSelectAll() },
                                        shapes = IconButtonDefaults.shapes(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.SelectAll,
                                            contentDescription = if (selectedIcons.size == importedIcons.size) {
                                                stringResource(R.string.custom_icon_cd_deselect_all)
                                            } else {
                                                stringResource(R.string.custom_icon_cd_select_all)
                                            },
                                        )
                                    }
                                }
                                AppIconButton(
                                    onClick = { showDeleteDialog = true },
                                    shapes = IconButtonDefaults.shapes(),
                                    enabled = selectedIcons.isNotEmpty(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = stringResource(R.string.custom_icon_cd_delete_selected),
                                        tint = if (selectedIcons.isNotEmpty()) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                        },
                                    )
                                }
                            },
                        )
                    }
                    CustomIconsTopBarMode.Search -> {
                        AppSearchTopAppBar(
                            query = brandSearchQuery,
                            onQueryChange = {
                                brandSearchQuery = it
                                if (it.isEmpty()) {
                                    brandErrorMessage = null
                                    brandSearchResults = emptyList()
                                }
                            },
                            placeholder = stringResource(R.string.custom_icon_search_placeholder),
                            onClose = { isBrandSearchBarActive = false },
                            onSubmit = { triggerBrandSearch() },
                            trailingActions = {
                                if (brandSearchQuery.isNotBlank()) {
                                    AppFilledTonalIconButton(
                                        onClick = { triggerBrandSearch() },
                                        shapes = IconButtonDefaults.shapes(),
                                        enabled = !isBrandSearchLoading && !isDownloadingLogo,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = stringResource(R.string.custom_icon_cd_run_search),
                                        )
                                    }
                                }
                            },
                        )
                    }
                    CustomIconsTopBarMode.Normal -> {
                        AppCompactTopAppBar(
                            title = stringResource(R.string.custom_icon_title),
                            onBack = onBack,
                            scrollBehavior = topBarScrollBehavior,
                            actions = {
                                if (pagerState.currentPage == CustomIconsTabDestination.SearchByBrand.ordinal) {
                                    AppIconButton(
                                        onClick = { isBrandSearchBarActive = true },
                                        shapes = IconButtonDefaults.shapes(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = stringResource(R.string.custom_icon_cd_search_brands),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
        ) {
            // M3 Expressive Connected Mode Switcher
            AnimatedVisibility(
                visible = !isSelectionMode,
                enter = AppTransitions.inlinePanelExpandEnter(),
                exit = AppTransitions.inlinePanelShrinkExit(),
            ) {
                val activeTab = CustomIconsTabDestination.entries.getOrElse(pagerState.currentPage) {
                    CustomIconsTabDestination.SearchByBrand
                }
                val searchBrandTabLabel = stringResource(R.string.custom_icon_tab_search_brand)
                val importIconsTabLabel = stringResource(R.string.custom_icon_tab_import)
                AppConnectedButtonGroup(
                    options = CustomIconsTabDestination.entries,
                    selectedOption = activeTab,
                    onOptionSelected = { destination ->
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(destination.ordinal)
                        }
                    },
                    label = { destination ->
                        when (destination) {
                            CustomIconsTabDestination.SearchByBrand -> searchBrandTabLabel
                            CustomIconsTabDestination.ImportIcons -> importIconsTabLabel
                        }
                    },
                    leadingIcon = { destination, _ ->
                        Icon(
                            imageVector = when (destination) {
                                CustomIconsTabDestination.SearchByBrand -> Icons.Default.Search
                                CustomIconsTabDestination.ImportIcons -> Icons.Default.PhotoLibrary
                            },
                            contentDescription = null,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .size(FilledTonalToggleButtonDefaults.IconSize),
                        )
                    },
                    showCheckmarkOnSelected = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.md, vertical = spacing.sm)
                        .height(48.dp),
                )
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isSelectionMode,
                modifier = Modifier.weight(1f),
            ) { page ->
                when (CustomIconsTabDestination.entries[page]) {
                    CustomIconsTabDestination.SearchByBrand -> BrandSearchTab(
                        searchQuery = brandSearchQuery,
                        searchResults = brandSearchResults,
                        isLoading = isBrandSearchLoading,
                        isDownloadingLogo = isDownloadingLogo,
                        onDownloadingChange = { isDownloadingLogo = it },
                        errorMessage = brandErrorMessage,
                        onErrorMessageChange = { brandErrorMessage = it },
                        onOpenTopSearch = { isBrandSearchBarActive = true },
                        onLogoSaved = { refreshImportedIcons() },
                        onPick = onPick,
                    )
                    CustomIconsTabDestination.ImportIcons -> CustomIconsTab(
                        importedIcons = importedIcons,
                        isSelectionMode = isSelectionMode,
                        selectedIcons = selectedIcons,
                        onRefreshIcons = { refreshImportedIcons() },
                        onToggleSelect = { iconUriString ->
                            selectedIcons = if (selectedIcons.contains(iconUriString)) {
                                selectedIcons - iconUriString
                            } else {
                                selectedIcons + iconUriString
                            }
                            if (selectedIcons.isEmpty()) {
                                isSelectionMode = false
                            }
                        },
                        onEnterSelection = { iconUriString ->
                            isSelectionMode = true
                            selectedIcons = setOf(iconUriString)
                        },
                    ) { uri ->
                        val uriStr = uri.toString()
                        val storedHexes = ImportedIconsStore.getBrandColors(context, uriStr)
                        if (storedHexes.isNotEmpty()) {
                            val parsedColors = storedHexes.mapNotNull { hex ->
                                runCatching { Color(hex.toColorInt()) }.getOrNull()
                            }
                            onPick(uri, parsedColors)
                        } else {
                            // Backfill from existing payables in Room if this Brandfetch icon was saved before color persistence
                            coroutineScope.launch {
                                val app = context.applicationContext as? com.app.payables.PayablesApplication
                                val matchedCsv = runCatching {
                                    app?.payableRepository
                                        ?.getAllPayablesList()
                                        ?.firstOrNull { it.hasMatchingBrandColors(uriStr) }
                                        ?.brandColors
                                }.getOrNull()
                                val hexes = matchedCsv
                                    ?.split(",")
                                    ?.asSequence()
                                    ?.map { it.trim() }
                                    ?.filter { it.isNotEmpty() }
                                    ?.toList()
                                    .orEmpty()
                                if (hexes.isNotEmpty()) {
                                    ImportedIconsStore.setBrandColors(context, uriStr, hexes)
                                }
                                val parsedColors = hexes.mapNotNull { hex ->
                                    runCatching { Color(hex.toColorInt()) }.getOrNull()
                                }
                                onPick(uri, parsedColors)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        val dismissDialog = { showDeleteDialog = false }
        AppAlertDialog(
            onDismissRequest = dismissDialog,
            title = { Text(stringResource(R.string.custom_icon_delete_title)) },
            text = {
                Text(
                    if (selectedIcons.size == 1) {
                        stringResource(R.string.custom_icon_delete_message_one, selectedIcons.size)
                    } else {
                        stringResource(R.string.custom_icon_delete_message_other, selectedIcons.size)
                    },
                )
            },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        dismissDialog()
                        deleteSelectedIcons()
                    },
                    shapes = ButtonDefaults.shapes(),
                    tintColor = MaterialTheme.colorScheme.errorContainer,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.custom_icon_delete))
                }
            },
            dismissButton = {
                AppTextButton(
                    onClick = dismissDialog,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.custom_icon_cancel))
                }
            },
        )
    }

    BackHandler(enabled = true) {
        when {
            isSelectionMode -> exitSelectionMode()
            isBrandSearchBarActive -> isBrandSearchBarActive = false
            else -> onBack()
        }
    }
}

private fun Payable.hasMatchingBrandColors(uriStr: String): Boolean =
    (customIconUri == uriStr) && !brandColors.isNullOrBlank()

private enum class CustomIconsTopBarMode {
    Normal,
    Search,
    Selection,
}

@Composable
private fun BrandSearchTab(
    searchQuery: String,
    searchResults: List<BrandSearchResult>,
    isLoading: Boolean,
    isDownloadingLogo: Boolean,
    onDownloadingChange: (Boolean) -> Unit,
    errorMessage: String?,
    onErrorMessageChange: (String?) -> Unit,
    onOpenTopSearch: () -> Unit,
    onLogoSaved: () -> Unit,
    onPick: (Uri, List<Color>) -> Unit,
) {
    val (spacing, radii, iconSizes, cardDimensions) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val coroutineScope = rememberCoroutineScope()

    val totalVariations = remember(searchResults) {
        var count = 0
        for ((_, _, logos) in searchResults) {
            for ((_, _, formats) in logos) {
                count += formats.size
            }
        }
        count
    }
    val bottomClearance = appBarScreenBottomPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.md),
    ) {
        Spacer(Modifier.height(spacing.sm))

        if (errorMessage != null) {
            val useFrostedGlass = LocalUseFrostedGlassCards.current
            val errorShape = MaterialTheme.shapes.large
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (useFrostedGlass) {
                            Modifier.frostedGlassCard(
                                shape = errorShape,
                                customTintColor = MaterialTheme.colorScheme.errorContainer,
                            )
                        } else {
                            Modifier
                        },
                    ),
                shape = errorShape,
                colors = CardDefaults.cardColors(
                    containerColor = if (useFrostedGlass) {
                        Color.Transparent
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                ),
                elevation = if (useFrostedGlass) {
                    zeroCardElevation()
                } else {
                    CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
                },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(spacing.md))
        }

        when {
            searchResults.isNotEmpty() -> {
                if (isDownloadingLogo) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = spacing.sm),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.custom_icon_logos_header),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = stringResource(R.string.custom_icon_logos_available, totalVariations),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = bottomClearance),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    searchResults.forEachIndexed { brandIdx, (brandName, domain, logos, brandColorsList) ->
                        logos.forEachIndexed { logoIdx, (logoType, logoTheme, formats) ->
                            formats.forEachIndexed { formatIdx, (src, format) ->
                                item(key = "${brandIdx}_${logoIdx}_${formatIdx}_${domain}_$src") {
                                    LogoVariationCard(
                                        brandName = brandName,
                                        logoType = logoType,
                                        logoTheme = logoTheme,
                                        logoFormat = format,
                                        logoUrl = src,
                                    ) {
                                        if (isDownloadingLogo) return@LogoVariationCard
                                        onDownloadingChange(true)
                                        onErrorMessageChange(null)
                                        coroutineScope.launch {
                                            val filePath = LogoKitService.downloadAndCacheLogo(
                                                context,
                                                src,
                                                brandName,
                                            )
                                            onDownloadingChange(false)
                                            if (filePath != null) {
                                                val fileUri = File(filePath).toUri()
                                                // Persist both the downloaded icon URI and its Brandfetch hex colors
                                                ImportedIconsStore.addIcon(
                                                    context = context,
                                                    uriString = fileUri.toString(),
                                                    brandColorHexes = brandColorsList.map(BrandColor::hex),
                                                )
                                                onLogoSaved()

                                                val brandColors = buildList {
                                                    for ((hex) in brandColorsList) {
                                                        try {
                                                            add(Color(hex.toColorInt()))
                                                        } catch (_: Exception) {
                                                            // Ignore invalid hex color
                                                        }
                                                    }
                                                }

                                                onPick(fileUri, brandColors)
                                            } else {
                                                onErrorMessageChange(resources.getString(R.string.custom_icon_error_download))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AppContainedLoadingIndicator()
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                stringResource(R.string.custom_icon_searching_query, searchQuery)
                            } else {
                                stringResource(R.string.custom_icon_searching_brands)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            else -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = spacing.lg),
                    ) {
                        AppIconBadge(
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            size = iconSizes.heroBadgeContainer,
                            cornerRadius = radii.largeIncreased,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = stringResource(R.string.custom_icon_empty_brand_title),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = stringResource(R.string.custom_icon_empty_brand_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(spacing.lg))
                        AppButton(
                            onClick = onOpenTopSearch,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(spacing.sm))
                            Text(stringResource(R.string.custom_icon_search_brands_button))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogoVariationCard(
    brandName: String,
    logoType: String,
    logoTheme: String,
    logoFormat: String,
    logoUrl: String,
    onClick: () -> Unit,
) {
    val (_, radii, _, cardDimensions) = LocalAppDimensions.current
    val isDarkTheme = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }

    val previewContainerColor = when {
        isDarkTheme && logoTheme.equals("light", ignoreCase = true) -> LightBackdropPlateColor
        !isDarkTheme && logoTheme.equals("dark", ignoreCase = true) -> DarkBackdropPlateColor
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val cardShape = MaterialTheme.shapes.largeIncreased
    Card(
        onClick = onClick,
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (useFrostedGlass) {
                Color.Transparent
            } else {
                LocalDashboardTheme.current.cardContainerColor
            },
        ),
        border = if (useFrostedGlass) {
            null
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        },
        elevation = if (useFrostedGlass) {
            zeroCardElevation()
        } else {
            CardDefaults.cardElevation(defaultElevation = cardDimensions.elevation)
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .pressableCard(interactionSource = interactionSource)
            .then(
                if (useFrostedGlass) {
                    Modifier.frostedGlassCard(shape = cardShape)
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(radii.md))
                    .background(previewContainerColor)
                    .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = stringResource(R.string.custom_icon_cd_brand_logo, brandName),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = brandName,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${logoType.capitalize()} • ${logoTheme.capitalize()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp),
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(radii.chip),
                ) {
                    Text(
                        text = logoFormat.uppercase(),
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

private fun String.capitalize(): String {
    return this.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}

@Composable
private fun CustomIconsTab(
    importedIcons: List<String>,
    isSelectionMode: Boolean,
    selectedIcons: Set<String>,
    onRefreshIcons: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onEnterSelection: (String) -> Unit,
    onPick: (Uri) -> Unit,
) {
    val (spacing, radii) = LocalAppDimensions.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isImporting by remember { mutableStateOf(value = false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        uri?.let { sourceUri ->
            isImporting = true
            coroutineScope.launch {
                try {
                    val savedPath = copyImageToInternalStorage(context, sourceUri)
                    savedPath?.let { path ->
                        val fileUri = File(path).toUri()
                        ImportedIconsStore.addIcon(context, fileUri.toString())
                        onRefreshIcons()
                        onPick(fileUri)
                    }
                } catch (e: Exception) {
                    Log.e("CustomIconsTab", "Failed to import image: ${e.message}", e)
                } finally {
                    isImporting = false
                }
            }
        }
    }

    val bottomClearance = appBarScreenBottomPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.md),
    ) {
        when {
            isImporting -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AppContainedLoadingIndicator()
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = stringResource(R.string.custom_icon_importing),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            importedIcons.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = spacing.lg),
                    ) {
                        AppIconBadge(
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            size = 72.dp,
                            cornerRadius = radii.groupOuter,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddPhotoAlternate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = stringResource(R.string.custom_icon_empty_saved_title),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = stringResource(R.string.custom_icon_empty_saved_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(spacing.lg))
                        AppButton(
                            onClick = {
                                context.suppressNextAppLock()
                                imagePickerLauncher.launch("image/*")
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Upload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(spacing.sm))
                            Text(stringResource(R.string.custom_icon_import_button))
                        }
                    }
                }
            }
            else -> {
                val uniqueIcons = remember(importedIcons) { importedIcons.distinct() }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = spacing.xs,
                        bottom = bottomClearance,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!isSelectionMode) {
                        item(
                            key = "import_from_device_card",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            ImportFromDeviceCard {
                                context.suppressNextAppLock()
                                imagePickerLauncher.launch("image/*")
                            }
                        }
                    }

                    item(
                        key = "saved_icons_header",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = spacing.xs),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                Text(
                                    text = stringResource(R.string.custom_icon_saved_header),
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = CircleShape,
                                ) {
                                    Text(
                                        text = uniqueIcons.size.toString(),
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = if (isSelectionMode) {
                                    stringResource(R.string.custom_icon_hint_tap_toggle)
                                } else {
                                    stringResource(R.string.custom_icon_hint_hold_select)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    items(uniqueIcons, key = { it }) { iconUriString ->
                        val isSelected = selectedIcons.contains(iconUriString)
                        IconPreviewCard(
                            uri = iconUriString.toUri(),
                            modifier = Modifier.animateItem(),
                            isSelected = isSelected,
                            isSelectionMode = isSelectionMode,
                            onClick = {
                                if (isSelectionMode) {
                                    onToggleSelect(iconUriString)
                                } else {
                                    onPick(iconUriString.toUri())
                                }
                            },
                        ) {
                            if (!isSelectionMode) {
                                onEnterSelection(iconUriString)
                            } else {
                                onToggleSelect(iconUriString)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportFromDeviceCard(
    onClick: () -> Unit,
) {
    val (spacing, radii, iconSizes) = LocalAppDimensions.current
    AppGroupedCard(
        onClick = onClick,
        isFirst = true,
        isLast = true,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                size = iconSizes.badgeContainer,
                cornerRadius = radii.badge,
            ) {
                Icon(
                    imageVector = Icons.Filled.AddPhotoAlternate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(iconSizes.md),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = spacing.md),
            ) {
                Text(
                    text = stringResource(R.string.custom_icon_import_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.custom_icon_import_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = CircleShape,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Upload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.custom_icon_browse),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

/**
 * Copy an image from a content URI to internal storage.
 * Returns the path to the saved file, or null if failed.
 */
private suspend fun copyImageToInternalStorage(context: Context, sourceUri: Uri): String? =
    withContext(Dispatchers.IO) {
        try {
            val inputStream = context.contentResolver.openInputStream(sourceUri) ?: return@withContext null

            val fileName = "imported_${System.currentTimeMillis()}.png"
            val iconsDir = File(context.filesDir, "brand_logos")
            iconsDir.mkdirs()
            val outputFile = File(iconsDir, fileName)

            inputStream.use { input ->
                FileOutputStream(outputFile).use { output ->
                    input.copyTo(output)
                }
            }

            Log.d("CustomIconsTab", "Imported icon saved to: ${outputFile.absolutePath}")
            return@withContext outputFile.absolutePath
        } catch (e: Exception) {
            Log.e("CustomIconsTab", "Error copying image: ${e.message}", e)
            return@withContext null
        }
    }

@Composable
private fun rememberIconSurfaceTone(uri: Uri, isDarkTheme: Boolean): IconSurfaceTone {
    val state by produceState(
        initialValue = IconSurfaceTone.Default,
        key1 = uri,
        key2 = isDarkTheme,
    ) {
        value = withContext(Dispatchers.IO) {
            detectIconSurfaceTone(uri, isDarkTheme)
        }
    }
    return state
}

private fun detectIconSurfaceTone(uri: Uri, isDarkTheme: Boolean): IconSurfaceTone {
    if (uri.scheme != "file") return IconSurfaceTone.Default
    val path = uri.path ?: return IconSurfaceTone.Default
    val file = File(path)
    if (!file.exists()) return IconSurfaceTone.Default

    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if ((bounds.outWidth <= 0) || (bounds.outHeight <= 0)) return IconSurfaceTone.Default

        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while ((maxDim / sampleSize) > 48) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeFile(path, decodeOpts) ?: return IconSurfaceTone.Default

        try {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

            var transparentCount = 0
            var visibleCount = 0
            var darkNeutralCount = 0
            var lightNeutralCount = 0

            for (pixel in pixels) {
                val alpha = (pixel ushr 24) and 0xFF
                if (alpha < 48) {
                    transparentCount++
                } else {
                    val r = ((pixel ushr 16) and 0xFF) / 255.0
                    val g = ((pixel ushr 8) and 0xFF) / 255.0
                    val b = (pixel and 0xFF) / 255.0
                    val maxC = maxOf(r, g, b)
                    val minC = minOf(r, g, b)
                    if (maxC < 0.25) darkNeutralCount++
                    if (minC > 0.78) lightNeutralCount++
                    visibleCount++
                }
            }

            if (visibleCount == 0) return IconSurfaceTone.Default
            val transparentRatio = transparentCount.toFloat() / pixels.size
            if (transparentRatio < 0.12f) return IconSurfaceTone.Default

            val darkRatio = darkNeutralCount.toFloat() / visibleCount
            val lightRatio = lightNeutralCount.toFloat() / visibleCount

            when {
                isDarkTheme && (darkRatio >= 0.60f) -> IconSurfaceTone.LightPlate
                !isDarkTheme && (lightRatio >= 0.60f) -> IconSurfaceTone.DarkPlate
                else -> IconSurfaceTone.Default
            }
        } finally {
            bitmap.recycle()
        }
    } catch (_: Throwable) {
        IconSurfaceTone.Default
    }
}

@Composable
private fun IconPreviewCard(
    uri: Uri,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val (_, radii) = LocalAppDimensions.current
    val isDarkTheme = LocalIsDarkTheme.current
    val surfaceTone = rememberIconSurfaceTone(uri = uri, isDarkTheme = isDarkTheme)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val cardScale by animateFloatAsState(
        targetValue = when {
            isSelected -> 0.94f
            isPressed -> 0.96f
            else -> 1f
        },
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "iconCardScale",
    )

    val cornerRadius by animateDpAsState(
        targetValue = when {
            isPressed -> radii.groupPressed
            isSelected -> radii.lg
            else -> radii.largeIncreased
        },
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "iconCardRadius",
    )

    val cardContainerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            LocalDashboardTheme.current.cardContainerColor
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "iconCardContainerColor",
    )

    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "iconCardBorderColor",
    )

    val useFrostedGlass = LocalUseFrostedGlassCards.current
    val cardShape = RoundedCornerShape(cornerRadius)

    Surface(
        shape = cardShape,
        color = if (useFrostedGlass) Color.Transparent else cardContainerColor,
        border = BorderStroke(if (isSelected) 2.5.dp else 1.dp, borderColor),
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
            }
            .then(
                if (useFrostedGlass) {
                    Modifier.frostedGlassCard(
                        shape = cardShape,
                        customTintColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
                        } else {
                            null
                        },
                        drawBorder = false,
                    )
                } else {
                    Modifier.clip(cardShape)
                },
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (surfaceTone) {
                IconSurfaceTone.Default -> {
                    AsyncImage(
                        model = uri,
                        contentDescription = stringResource(R.string.custom_icon_cd_imported_icon),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp)
                            .clip(RoundedCornerShape(radii.md)),
                    )
                }
                IconSurfaceTone.LightPlate, IconSurfaceTone.DarkPlate -> {
                    val plateColor = if (surfaceTone == IconSurfaceTone.LightPlate) {
                        LightBackdropPlateColor
                    } else {
                        DarkBackdropPlateColor
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                            .clip(RoundedCornerShape(radii.md))
                            .background(plateColor)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = uri,
                            contentDescription = stringResource(R.string.custom_icon_cd_imported_icon),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .background(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                            },
                            shape = CircleShape,
                        )
                        .then(
                            if (!isSelected) {
                                Modifier.border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = stringResource(R.string.custom_icon_cd_selected),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}
