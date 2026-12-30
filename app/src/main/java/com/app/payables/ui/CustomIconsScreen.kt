@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.ImportedIconsStore
import com.app.payables.data.Payable
import com.app.payables.data.TheSVGBrand
import com.app.payables.data.TheSVGCatalogService
import com.app.payables.theme.*
import com.app.payables.ui.settings.AppApiSettingsScreen
import com.app.payables.ui.settings.BrandLogoSettingsScreen
import com.app.payables.util.BrandColor
import com.app.payables.util.BrandLogoProvider
import com.app.payables.util.BrandSearchOutcome
import com.app.payables.util.BrandSearchResult
import com.app.payables.util.LogoKitService
import com.app.payables.util.SettingsManager
import com.app.payables.util.SvgBitmapContrastTone
import com.app.payables.util.SvgBrandRasterizer
import com.app.payables.util.suppressNextAppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.time.Duration.Companion.milliseconds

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

private data class TheSvgGridItem(
    val brand: TheSVGBrand,
    val variant: String,
    val isSummaryCard: Boolean,
) {
    val id: String
        get() = "${brand.slug}/$variant${if (isSummaryCard) "_summary" else ""}"
}

private enum class InlineBrandSettingsOverlay {
    None,
    BrandLogos,
    AppApi,
}

@Composable
fun CustomIconsScreen(
    onBack: () -> Unit,
    initialQuery: String = "",
    onOpenBrandLogoSettings: (() -> Unit)? = null,
    onPick: (Uri, List<Color>) -> Unit = { _, _ -> },
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val pagerState = rememberPagerState { CustomIconsTabDestination.entries.size }
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember(app, context) { app?.settingsManager ?: SettingsManager(context) }
    val catalogService = remember(app, context, settingsManager) {
        app?.theSvgCatalogService ?: TheSVGCatalogService(context, settingsManager)
    }

    // Inline settings overlay used when launched inside AddPayableScreen (preserves form state)
    var inlineOverlay by remember { mutableStateOf(InlineBrandSettingsOverlay.None) }

    // Provider & catalog state
    var configuredProvider by remember { mutableStateOf(settingsManager.getBrandLogoProvider()) }
    var viewingProvider by remember { mutableStateOf(configuredProvider) }
    var hasBrandfetchKey by remember { mutableStateOf(LogoKitService.isBrandfetchConfigured(context)) }
    var catalogRefreshNonce by remember { mutableIntStateOf(0) }

    // Shared library state so icons downloaded from Brand Search appear in Import Icons immediately
    var importedIcons by remember { mutableStateOf(ImportedIconsStore.getIcons(context)) }
    var isSelectionMode by remember { mutableStateOf(value = false) }
    var selectedIcons by remember { mutableStateOf(setOf<String>()) }
    var showDeleteDialog by remember { mutableStateOf(value = false) }

    // Top-bar brand search state (morphs TopAppBar into AppSearchTopAppBar)
    val initialTrimmed = remember(initialQuery) { initialQuery.trim() }
    var isBrandSearchBarActive by remember { mutableStateOf(value = initialTrimmed.isNotEmpty()) }
    var brandSearchQuery by remember { mutableStateOf(initialTrimmed) }

    // Offline theSVG state
    var offlineCatalogMatches by remember { mutableStateOf<List<TheSVGBrand>>(emptyList()) }
    var isLoadingOfflineCatalog by remember { mutableStateOf(value = true) }
    var focusedBrandForVariants by remember { mutableStateOf<TheSVGBrand?>(null) }
    var savingSvgItemId by remember { mutableStateOf<String?>(null) }

    // Brandfetch cloud state
    var brandSearchResults by remember { mutableStateOf<List<BrandSearchResult>>(emptyList()) }
    var isBrandSearchLoading by remember { mutableStateOf(value = false) }
    var isDownloadingLogo by remember { mutableStateOf(value = false) }
    var brandErrorMessage by remember { mutableStateOf<String?>(null) }

    fun syncProviderFromSettings() {
        val latest = settingsManager.getBrandLogoProvider()
        val latestKey = LogoKitService.isBrandfetchConfigured(context)
        hasBrandfetchKey = latestKey
        if (latest != configuredProvider) {
            configuredProvider = latest
            viewingProvider = latest
            focusedBrandForVariants = null
            brandErrorMessage = null
        }
        catalogRefreshNonce++
    }

    // Refresh provider/key when returning from external BrandLogos route
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                syncProviderFromSettings()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            SvgBrandRasterizer.clearPreviewCache()
        }
    }

    fun openBrandSettings() {
        if (onOpenBrandLogoSettings != null) {
            onOpenBrandLogoSettings()
        } else {
            inlineOverlay = InlineBrandSettingsOverlay.BrandLogos
        }
    }

    fun triggerBrandfetchSearch(queryOverride: String? = null) {
        val query = (queryOverride ?: brandSearchQuery).trim()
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

    // Debounced offline theSVG search / featured load
    LaunchedEffect(brandSearchQuery, viewingProvider, catalogRefreshNonce) {
        if (viewingProvider != BrandLogoProvider.THE_SVG) return@LaunchedEffect
        val q = brandSearchQuery.trim()
        if (q.isNotEmpty()) {
            delay(120.milliseconds)
        }
        val matches = withContext(Dispatchers.IO) {
            if (q.isEmpty()) catalogService.featuredBrands() else catalogService.search(q, limit = 60)
        }
        offlineCatalogMatches = matches
        isLoadingOfflineCatalog = false
    }

    // Auto-run Brandfetch if Brandfetch is primary, configured, and an initialQuery was supplied
    LaunchedEffect(viewingProvider, hasBrandfetchKey) {
        if (viewingProvider == BrandLogoProvider.BRANDFETCH &&
            hasBrandfetchKey &&
            brandSearchQuery.isNotBlank() &&
            brandSearchResults.isEmpty() &&
            !isBrandSearchLoading
        ) {
            triggerBrandfetchSearch()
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

    // Inline settings overlay (when opened from AddPayableScreen)
    if (inlineOverlay != InlineBrandSettingsOverlay.None) {
        BackHandler(enabled = true) {
            if (inlineOverlay == InlineBrandSettingsOverlay.AppApi) {
                inlineOverlay = InlineBrandSettingsOverlay.BrandLogos
            } else {
                inlineOverlay = InlineBrandSettingsOverlay.None
                syncProviderFromSettings()
            }
        }
        when (inlineOverlay) {
            InlineBrandSettingsOverlay.BrandLogos -> {
                BrandLogoSettingsScreen(
                    onBack = {
                        inlineOverlay = InlineBrandSettingsOverlay.None
                        syncProviderFromSettings()
                    },
                    onOpenAppApi = { inlineOverlay = InlineBrandSettingsOverlay.AppApi },
                )
            }
            InlineBrandSettingsOverlay.AppApi -> {
                AppApiSettingsScreen(
                    onBack = {
                        inlineOverlay = InlineBrandSettingsOverlay.BrandLogos
                        syncProviderFromSettings()
                    },
                    onOpenBrandLogos = {
                        inlineOverlay = InlineBrandSettingsOverlay.BrandLogos
                        syncProviderFromSettings()
                    },
                )
            }
            InlineBrandSettingsOverlay.None -> Unit
        }
        return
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
                                focusedBrandForVariants = null
                                if (it.isEmpty()) {
                                    brandErrorMessage = null
                                    brandSearchResults = emptyList()
                                }
                            },
                            placeholder = stringResource(R.string.custom_icon_search_placeholder),
                            onClose = { isBrandSearchBarActive = false },
                            onSubmit = {
                                if (viewingProvider == BrandLogoProvider.BRANDFETCH) {
                                    triggerBrandfetchSearch()
                                } else {
                                    focusManager.clearFocus()
                                }
                            },
                            trailingActions = {
                                if (viewingProvider == BrandLogoProvider.BRANDFETCH && brandSearchQuery.isNotBlank()) {
                                    AppFilledTonalIconButton(
                                        onClick = { triggerBrandfetchSearch() },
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
                                    AppIconButton(
                                        onClick = { openBrandSettings() },
                                        shapes = IconButtonDefaults.shapes(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Tune,
                                            contentDescription = stringResource(R.string.custom_icon_cd_brand_settings),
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
                        viewingProvider = viewingProvider,
                        hasBrandfetchKey = hasBrandfetchKey,
                        catalogService = catalogService,
                        offlineMatches = offlineCatalogMatches,
                        isLoadingOffline = isLoadingOfflineCatalog,
                        focusedBrand = focusedBrandForVariants,
                        onFocusBrand = { focusedBrandForVariants = it },
                        savingSvgItemId = savingSvgItemId,
                        onSavingSvgItemIdChange = { savingSvgItemId = it },
                        searchQuery = brandSearchQuery,
                        searchResults = brandSearchResults,
                        isLoadingBrandfetch = isBrandSearchLoading,
                        isDownloadingLogo = isDownloadingLogo,
                        onDownloadingChange = { isDownloadingLogo = it },
                        errorMessage = brandErrorMessage,
                        onErrorMessageChange = { brandErrorMessage = it },
                        onOpenTopSearch = { isBrandSearchBarActive = true },
                        onOpenBrandSettings = { openBrandSettings() },
                        onSwitchToBrandfetch = {
                            brandErrorMessage = null
                            focusedBrandForVariants = null
                            viewingProvider = BrandLogoProvider.BRANDFETCH
                            if (hasBrandfetchKey && brandSearchQuery.isNotBlank()) {
                                triggerBrandfetchSearch()
                            }
                        },
                        onSwitchToTheSvg = {
                            brandErrorMessage = null
                            focusedBrandForVariants = null
                            viewingProvider = BrandLogoProvider.THE_SVG
                        },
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
            focusedBrandForVariants != null -> focusedBrandForVariants = null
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
    viewingProvider: BrandLogoProvider,
    hasBrandfetchKey: Boolean,
    catalogService: TheSVGCatalogService,
    offlineMatches: List<TheSVGBrand>,
    isLoadingOffline: Boolean,
    focusedBrand: TheSVGBrand?,
    onFocusBrand: (TheSVGBrand?) -> Unit,
    savingSvgItemId: String?,
    onSavingSvgItemIdChange: (String?) -> Unit,
    searchQuery: String,
    searchResults: List<BrandSearchResult>,
    isLoadingBrandfetch: Boolean,
    isDownloadingLogo: Boolean,
    onDownloadingChange: (Boolean) -> Unit,
    errorMessage: String?,
    onErrorMessageChange: (String?) -> Unit,
    onOpenTopSearch: () -> Unit,
    onOpenBrandSettings: () -> Unit,
    onSwitchToBrandfetch: () -> Unit,
    onSwitchToTheSvg: () -> Unit,
    onLogoSaved: () -> Unit,
    onPick: (Uri, List<Color>) -> Unit,
) {
    if (viewingProvider == BrandLogoProvider.THE_SVG) {
        TheSvgOfflineCatalogBody(
            catalogService = catalogService,
            offlineMatches = offlineMatches,
            isLoading = isLoadingOffline,
            focusedBrand = focusedBrand,
            onFocusBrand = onFocusBrand,
            savingSvgItemId = savingSvgItemId,
            onSavingSvgItemIdChange = onSavingSvgItemIdChange,
            searchQuery = searchQuery,
            hasBrandfetchKey = hasBrandfetchKey,
            errorMessage = errorMessage,
            onErrorMessageChange = onErrorMessageChange,
            onOpenBrandSettings = onOpenBrandSettings,
            onSwitchToBrandfetch = onSwitchToBrandfetch,
            onLogoSaved = onLogoSaved,
            onPick = onPick,
        )
    } else {
        BrandfetchCloudSearchBody(
            hasBrandfetchKey = hasBrandfetchKey,
            searchQuery = searchQuery,
            searchResults = searchResults,
            isLoading = isLoadingBrandfetch,
            isDownloadingLogo = isDownloadingLogo,
            onDownloadingChange = onDownloadingChange,
            errorMessage = errorMessage,
            onErrorMessageChange = onErrorMessageChange,
            onOpenTopSearch = onOpenTopSearch,
            onOpenBrandSettings = onOpenBrandSettings,
            onSwitchToTheSvg = onSwitchToTheSvg,
            onLogoSaved = onLogoSaved,
            onPick = onPick,
        )
    }
}

@Composable
private fun TheSvgOfflineCatalogBody(
    catalogService: TheSVGCatalogService,
    offlineMatches: List<TheSVGBrand>,
    isLoading: Boolean,
    focusedBrand: TheSVGBrand?,
    onFocusBrand: (TheSVGBrand?) -> Unit,
    savingSvgItemId: String?,
    onSavingSvgItemIdChange: (String?) -> Unit,
    searchQuery: String,
    hasBrandfetchKey: Boolean,
    errorMessage: String?,
    onErrorMessageChange: (String?) -> Unit,
    onOpenBrandSettings: () -> Unit,
    onSwitchToBrandfetch: () -> Unit,
    onLogoSaved: () -> Unit,
    onPick: (Uri, List<Color>) -> Unit,
) {
    val (spacing, radii, iconSizes, cardDimensions) = LocalAppDimensions.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val coroutineScope = rememberCoroutineScope()
    val bottomClearance = appBarScreenBottomPadding()
    val trimmedQuery = searchQuery.trim()

    val displayedItems = remember(focusedBrand, offlineMatches, trimmedQuery) {
        when {
            focusedBrand != null -> focusedBrand.variants.map { variant ->
                TheSvgGridItem(brand = focusedBrand, variant = variant, isSummaryCard = false)
            }
            trimmedQuery.isNotEmpty() && offlineMatches.size <= 3 -> offlineMatches.flatMap { brand ->
                brand.variants.map { variant ->
                    TheSvgGridItem(brand = brand, variant = variant, isSummaryCard = false)
                }
            }
            else -> offlineMatches.map { brand ->
                TheSvgGridItem(
                    brand = brand,
                    variant = brand.primaryVariant,
                    isSummaryCard = true,
                )
            }
        }
    }

    fun handleSvgTap(item: TheSvgGridItem) {
        if (savingSvgItemId != null) return
        if (item.isSummaryCard && item.brand.variants.size > 1) {
            onFocusBrand(item.brand)
            return
        }
        onSavingSvgItemIdChange(item.id)
        onErrorMessageChange(null)
        coroutineScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                val svgString = catalogService.loadSVGString(slug = item.brand.slug, variant = item.variant)
                    ?: return@withContext null
                val monoColor = if (item.variant.equals("mono", ignoreCase = true)) {
                    item.brand.normalizedHexColor ?: "#111111"
                } else {
                    null
                }
                SvgBrandRasterizer.rasterizeAndSaveLogo(
                    context = context,
                    svgString = svgString,
                    brandTitle = item.brand.title,
                    brandColorHexes = item.brand.brandColorHexes,
                    monoColorHex = monoColor,
                    pixelSize = 512,
                )
            }
            onSavingSvgItemIdChange(null)
            if (savedPath != null) {
                val fileUri = File(savedPath).toUri()
                onLogoSaved()
                val colors = item.brand.brandColorHexes.mapNotNull { hex ->
                    runCatching { Color(hex.toColorInt()) }.getOrNull()
                }
                onPick(fileUri, colors)
            } else {
                onErrorMessageChange(resources.getString(R.string.custom_icon_error_download))
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = spacing.md),
    ) {
        Spacer(Modifier.height(spacing.sm))

        if (errorMessage != null) {
            BrandErrorBanner(
                errorMessage = errorMessage,
                cardElevation = cardDimensions.elevation,
            )
            Spacer(Modifier.height(spacing.md))
        }

        when {
            isLoading && displayedItems.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    AppContainedLoadingIndicator()
                }
            }
            displayedItems.isNotEmpty() -> {
                if (savingSvgItemId != null) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = spacing.sm),
                    )
                }

                // Header row (Back pill when viewing a brand's variants, or Popular Brands / Matches)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (focusedBrand != null) {
                        Surface(
                            onClick = { onFocusBrand(null) },
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = stringResource(R.string.custom_icon_all_results),
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Text(
                            text = focusedBrand.title,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Text(
                            text = if (trimmedQuery.isEmpty()) {
                                stringResource(R.string.custom_icon_popular_brands)
                            } else {
                                stringResource(R.string.custom_icon_matches_header)
                            },
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = stringResource(R.string.custom_icon_logos_count, displayedItems.size),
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
                    items(displayedItems, key = { it.id }) { item ->
                        TheSvgBrandCard(
                            item = item,
                            catalogService = catalogService,
                            isSaving = savingSvgItemId == item.id,
                            onClick = { handleSvgTap(item) },
                        )
                    }

                    if (trimmedQuery.isNotEmpty()) {
                        item(
                            key = "brandfetch_fallback_footer",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            BrandfetchFallbackBannerCard(
                                hasBrandfetchKey = hasBrandfetchKey,
                                onTryBrandfetch = onSwitchToBrandfetch,
                                onOpenSettings = onOpenBrandSettings,
                            )
                        }
                    }
                }
            }
            else -> {
                // Empty offline match state with Brandfetch fallback & update check CTA
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = spacing.lg),
                    ) {
                        AppIconBadge(
                            backgroundColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            size = iconSizes.heroBadgeContainer,
                            cornerRadius = radii.largeIncreased,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(Modifier.height(spacing.md))
                        Text(
                            text = stringResource(R.string.custom_icon_no_offline_match_title, trimmedQuery),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = stringResource(R.string.custom_icon_no_offline_match_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(spacing.lg))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppButton(
                                onClick = {
                                    if (hasBrandfetchKey) {
                                        onSwitchToBrandfetch()
                                    } else {
                                        onOpenBrandSettings()
                                    }
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cloud,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (hasBrandfetchKey) {
                                            R.string.custom_icon_search_with_brandfetch
                                        } else {
                                            R.string.custom_icon_configure_brandfetch
                                        },
                                    ),
                                )
                            }
                            AppTextButton(
                                onClick = onOpenBrandSettings,
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(R.string.custom_icon_check_updates_short))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TheSvgBrandCard(
    item: TheSvgGridItem,
    catalogService: TheSVGCatalogService,
    isSaving: Boolean,
    onClick: () -> Unit,
) {
    val (_, radii, _, cardDimensions) = LocalAppDimensions.current
    val isDarkTheme = LocalIsDarkTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val variantLower = item.variant.lowercase()
    val monoHex = if (variantLower == "mono") {
        if (isDarkTheme) "#FFFFFF" else "#111111"
    } else {
        null
    }
    val cacheKey = "thesvg_${item.brand.slug}_${item.variant}"

    val renderedState by produceState<Pair<Bitmap?, SvgBitmapContrastTone>>(
        initialValue = run {
            val cached = SvgBrandRasterizer.getCachedPreview(cacheKey, 128, monoHex)
            val tone = if (cached != null) {
                SvgBrandRasterizer.analyzeBitmapContrast(cached, isDarkTheme)
            } else {
                SvgBitmapContrastTone.Default
            }
            cached to tone
        },
        key1 = cacheKey,
        key2 = isDarkTheme,
    ) {
        val existing = SvgBrandRasterizer.getCachedPreview(cacheKey, 128, monoHex)
        if (existing != null) {
            value = existing to SvgBrandRasterizer.analyzeBitmapContrast(existing, isDarkTheme)
            return@produceState
        }
        val svg = withContext(Dispatchers.IO) {
            catalogService.loadSVGString(slug = item.brand.slug, variant = item.variant)
        } ?: return@produceState
        val bitmap = SvgBrandRasterizer.renderPreviewBitmap(
            svgString = svg,
            cacheKey = cacheKey,
            pixelSize = 128,
            currentColorHex = monoHex,
        )
        val tone = bitmap?.let { SvgBrandRasterizer.analyzeBitmapContrast(it, isDarkTheme) }
            ?: SvgBitmapContrastTone.Default
        value = bitmap to tone
    }

    val previewContainerColor = when {
        isDarkTheme && (variantLower == "light" || variantLower == "wordmarklight") -> LightBackdropPlateColor
        !isDarkTheme && (variantLower == "dark" || variantLower == "wordmarkdark") -> DarkBackdropPlateColor
        renderedState.second == SvgBitmapContrastTone.LightPlate -> LightBackdropPlateColor
        renderedState.second == SvgBitmapContrastTone.DarkPlate -> DarkBackdropPlateColor
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val brandDotColor = remember(item.brand.normalizedHexColor) {
        item.brand.normalizedHexColor?.let { hex -> runCatching { Color(hex.toColorInt()) }.getOrNull() }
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
                val bmp = renderedState.first
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(R.string.custom_icon_cd_brand_logo, item.brand.title),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (isSaving) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (brandDotColor != null) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(brandDotColor)
                            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                }
                Text(
                    text = item.brand.title,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val subtitle = if (item.isSummaryCard && item.brand.variants.size > 1) {
                    stringResource(R.string.custom_icon_variants_count, item.brand.variants.size)
                } else {
                    formatSvgVariantName(item.variant)
                }
                Text(
                    text = subtitle,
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
                        text = "SVG",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

private fun formatSvgVariantName(variant: String): String = when (variant.lowercase()) {
    "default" -> "Default"
    "color" -> "Color"
    "dark" -> "Dark"
    "light" -> "Light"
    "mono" -> "Mono"
    "wordmark" -> "Wordmark"
    "wordmarklight" -> "Wordmark Light"
    "wordmarkdark" -> "Wordmark Dark"
    else -> variant.capitalize()
}

@Composable
private fun BrandfetchFallbackBannerCard(
    hasBrandfetchKey: Boolean,
    onTryBrandfetch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    AppGroupedStaticCard(
        isFirst = true,
        isLast = true,
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.card),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconBadge(backgroundColor = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(
                    imageVector = Icons.Default.Cloud,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.custom_icon_fallback_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        if (hasBrandfetchKey) {
                            R.string.custom_icon_fallback_subtitle_ready
                        } else {
                            R.string.custom_icon_fallback_subtitle_unconfigured
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AppTextButton(
                onClick = if (hasBrandfetchKey) onTryBrandfetch else onOpenSettings,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    text = stringResource(
                        if (hasBrandfetchKey) {
                            R.string.custom_icon_try_brandfetch
                        } else {
                            R.string.custom_icon_open_settings
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun BrandfetchCloudSearchBody(
    hasBrandfetchKey: Boolean,
    searchQuery: String,
    searchResults: List<BrandSearchResult>,
    isLoading: Boolean,
    isDownloadingLogo: Boolean,
    onDownloadingChange: (Boolean) -> Unit,
    errorMessage: String?,
    onErrorMessageChange: (String?) -> Unit,
    onOpenTopSearch: () -> Unit,
    onOpenBrandSettings: () -> Unit,
    onSwitchToTheSvg: () -> Unit,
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

        // Quick banner to switch back to offline theSVG catalog anytime
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                shape = CircleShape,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Cloud,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.custom_icon_provider_brandfetch_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            AppTextButton(
                onClick = onSwitchToTheSvg,
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.Default.GridView,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.custom_icon_switch_to_offline))
            }
        }

        if (!hasBrandfetchKey) {
            AppGroupedStaticCard(
                isFirst = true,
                isLast = true,
                modifier = Modifier.padding(bottom = spacing.md),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.custom_icon_brandfetch_key_required_title),
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.custom_icon_brandfetch_key_required_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    AppButton(
                        onClick = onOpenBrandSettings,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.custom_icon_configure_brandfetch))
                    }
                }
            }
        }

        if (errorMessage != null) {
            BrandErrorBanner(
                errorMessage = errorMessage,
                cardElevation = cardDimensions.elevation,
            )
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
private fun BrandErrorBanner(
    errorMessage: String,
    cardElevation: androidx.compose.ui.unit.Dp,
) {
    val (spacing) = LocalAppDimensions.current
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
            CardDefaults.cardElevation(defaultElevation = cardElevation)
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
