@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.Currency
import com.app.payables.data.CurrencyList
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.launch

@Composable
fun CurrencyScreen(
    onBack: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current

    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchActive by remember { mutableStateOf(value = false) }
    val results = remember(searchQuery) { CurrencyList.search(searchQuery) }
    val selectedCurrencyCode = settingsManager.getDefaultCurrency()
    val listState = rememberLazyListState()
    val titleTransitionState = rememberTitleTransitionState(lazyListState = listState)
    rememberTitleMagnetEffect(
        lazyListState = listState,
        enabled = !isSearchActive,
    )
    val titleFlingBehavior = rememberTitleFlingBehavior(
        lazyListState = listState,
        enabled = !isSearchActive,
    )
    val scrollBehavior = rememberPinnedTopBarScrollBehavior()
    val keyboardController = LocalSoftwareKeyboardController.current

    BackHandler(enabled = isSearchActive) {
        isSearchActive = false
        searchQuery = ""
        keyboardController?.hide()
    }

    AppTopBarScaffold(
        scrollBehavior = scrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = stringResource(R.string.curr_title),
                titleTransitionState = titleTransitionState,
                forceTitleVisible = isSearchActive,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
                actions = {
                    AppIconButton(
                        onClick = {
                            if (isSearchActive) {
                                isSearchActive = false
                                searchQuery = ""
                                keyboardController?.hide()
                            } else {
                                isSearchActive = true
                            }
                        },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = if (isSearchActive) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = if (isSearchActive) {
                                stringResource(R.string.curr_close_search_cd)
                            } else {
                                stringResource(R.string.curr_search_cd)
                            },
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .padding(horizontal = spacing.md),
        ) {
            AnimatedVisibility(
                visible = isSearchActive,
                enter = AppTransitions.inlinePanelExpandEnter(),
                exit = AppTransitions.inlinePanelShrinkExit(),
            ) {
                CurrencySearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onClose = {
                        isSearchActive = false
                        searchQuery = ""
                        keyboardController?.hide()
                    },
                    modifier = Modifier.padding(top = spacing.sm, bottom = spacing.sm),
                )
            }

            LazyColumn(
                state = listState,
                flingBehavior = titleFlingBehavior,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = spacing.default,
                    bottom = appBarScreenBottomPadding(),
                ),
            ) {
                if (!isSearchActive) {
                    item(key = "currency_header") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AppHeroTitle(
                                text = stringResource(R.string.curr_title),
                                titleTransitionState = titleTransitionState,
                            )

                            Text(
                                text = stringResource(R.string.curr_description),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = spacing.section),
                            )

                            AppSectionHeader(text = stringResource(R.string.curr_section_all))
                        }
                    }
                }

                if (results.isEmpty()) {
                    item(key = "currency_empty_search") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = spacing.xl),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Icon(
                                imageVector = Icons.Default.SearchOff,
                                contentDescription = null,
                                modifier = Modifier.size(44.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                            Text(
                                text = stringResource(R.string.curr_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(R.string.curr_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                } else {
                    itemsIndexed(results, key = { _, (code) -> code }) { index, currency ->
                        val isFirst = index == 0
                        val isLast = index == results.lastIndex
                        CurrencyRow(
                            currency = currency,
                            isSelected = currency.code == selectedCurrencyCode,
                            onSelect = {
                                settingsManager.setDefaultCurrency(currency.code)
                                val app = context.applicationContext as? PayablesApplication
                                if (app != null) {
                                    app.applicationScope.launch {
                                        app.currencyExchangeRepository.ensureRatesUpdated(currency.code)
                                        WidgetUtils.notifyAllWidgetsUpdated(app)
                                    }
                                } else {
                                    WidgetUtils.notifyAllWidgetsUpdated(context)
                                }
                                onBack()
                            },
                            isFirst = isFirst,
                            isLast = isLast,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrencySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dims = LocalAppDimensions.current
    val spacing = dims.spacing
    val cardDimensions = dims.cardDimensions
    val frostedGlass = rememberFrostedCardsEnabled()
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val scale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "currencySearchBarScale",
    )

    LaunchedEffect(Unit) {
        awaitFrame()
        focusRequester.requestFocus()
    }

    Surface(
        shape = CircleShape,
        color = if (frostedGlass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = if (frostedGlass) 0.dp else cardDimensions.topBarElevation,
        shadowElevation = if (frostedGlass) 0.dp else 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (frostedGlass) {
                    Modifier.frostedGlassCard(shape = CircleShape, emphasized = true)
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = spacing.md, end = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = stringResource(R.string.curr_search_icon_cd),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = spacing.sm)
                    .focusRequester(focusRequester),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { keyboardController?.hide() },
                ),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.curr_search_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Default.Clear,
                        contentDescription = stringResource(R.string.curr_clear_search_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        keyboardController?.hide()
                        onClose()
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.curr_close_search_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CurrencyRow(
    currency: Currency,
    isSelected: Boolean,
    onSelect: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
) {
    AppSegmentedListItem(
        selected = isSelected,
        onClick = onSelect,
        isFirst = isFirst,
        isLast = isLast,
        leadingContent = {
            AppIconBadge(
                backgroundColor = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
            ) {
                Text(
                    text = currency.symbol,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                )
            }
        },
        supportingContent = {
            AppHoldMarqueeText(
                text = currency.name,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        trailingContent = if (isSelected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = stringResource(R.string.curr_selected_cd),
                )
            }
        } else {
            null
        },
    ) {
        Text(
            text = currency.code,
            style = if (isSelected) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
        )
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun CurrencyScreenPreview() {
    AppTheme {
        CurrencyScreen()
    }
}
