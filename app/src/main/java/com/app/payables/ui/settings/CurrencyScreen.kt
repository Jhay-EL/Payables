@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.app.payables.PayablesApplication
import com.app.payables.data.Currency
import com.app.payables.data.CurrencyList
import com.app.payables.theme.*
import com.app.payables.util.SettingsManager
import com.app.payables.widget.WidgetUtils
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrencyScreen(
    onBack: () -> Unit = {}
) {
    val dims = LocalAppDimensions.current
    val titleState = rememberCollapsingTitleState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    var search by remember { mutableStateOf(TextFieldValue("")) }
    var isSearchActive by remember { mutableStateOf(false) }
    val results = remember(search) { CurrencyList.search(search.text) }
    val selectedCurrencyCode = settingsManager.getDefaultCurrency()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AppCollapsingTopBar(
                title = "Currency",
                topBarAlpha = titleState.topBarAlpha,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
            )
        }
    ) { paddingValues ->
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(
            start = dims.spacing.md,
            end = dims.spacing.md,
            top = dims.spacing.default,
        )
        val listBottomPadding = bottomInset + dims.spacing.navBarContentBottomMargin

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(contentPadding)
        ) {
            AppHeroTitle(
                text = "Currency",
                state = titleState,
            )

            // Description
            Text(
                text = "Set the app default currency",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = dims.spacing.section)
            )

            // Search field / Header
            AnimatedContent(
                targetState = isSearchActive,
                transitionSpec = { AppTransitions.contentFade() },
                label = "SearchToggle"
            ) { searchActive ->
                if (searchActive) {
                    val focusRequester = remember { FocusRequester() }
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                        singleLine = true,
                        shape = CircleShape,
                        label = { Text("Search currency") },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    isSearchActive = false
                                    search = TextFieldValue("")
                                },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    )

                    LaunchedEffect(Unit) {
                        awaitFrame() // Wait for the field to be composed
                        focusRequester.requestFocus()
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = dims.spacing.cardToHeader),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SectionHeader()
                        IconButton(
                            onClick = { isSearchActive = true },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                    }
                }
            }

            Spacer(Modifier.height(dims.spacing.md))

            LazyColumn(
                contentPadding = PaddingValues(bottom = listBottomPadding)
            ) {
                itemsIndexed(results, key = { _, c -> c.code }) { index, currency ->
                    val isFirst = index == 0
                    val isLast = index == results.lastIndex
                    CurrencyRow(
                        currency = currency,
                        isSelected = currency.code == selectedCurrencyCode,
                        onSelect = {
                            settingsManager.setDefaultCurrency(currency.code)
                            WidgetUtils.notifyAllWidgetsUpdated(context)
                            val app = context.applicationContext as? PayablesApplication
                            app?.applicationScope?.launch {
                                if (app.currencyExchangeRepository.ensureRatesUpdated(currency.code)) {
                                    WidgetUtils.notifyAllWidgetsUpdated(app)
                                }
                            }
                            onBack()
                        },
                        isFirst = isFirst,
                        isLast = isLast
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader() {
    AppSectionHeader(
        text = "All currencies",
        bottomPadding = 0.dp,
    )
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
            Text(
                text = currency.name,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        trailingContent = if (isSelected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected currency",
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
